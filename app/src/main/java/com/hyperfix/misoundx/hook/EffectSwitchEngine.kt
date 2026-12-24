package com.hyperfix.misoundx.hook

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.Looper
import de.robv.android.xposed.XposedHelpers
import com.hyperfix.misoundx.Config
import com.hyperfix.misoundx.core.HookEnv
import com.hyperfix.misoundx.core.HookLog
import com.hyperfix.misoundx.core.Ipc
import com.hyperfix.misoundx.core.PrefKeys
import com.hyperfix.misoundx.core.RemotePrefs
import java.util.concurrent.Executors

/**
 * 切换引擎（v0.22.0）—— 真正"切档位"的地方。
 *
 * 校准结论不变：档位不落 Settings，状态活在目标应用的 Preference（UI）与服务内存，
 * 唯一被应用认可的入口是 `PreferenceChangeListener.onPreferenceChange(pref, value)`。
 *
 * 本版在 v0.21.0「按设备锁定档位」的基础上，补入四类稳定性机制：
 *
 *  1. 失败不再污染去重状态
 *     v0.21.0 是 `if (devId == lastClass) return` 之后立刻 `lastClass = devId`，
 *     apply 失败（未捕获偏好 / Fragment 已销毁）后，同一设备的后续事件会被永久拦掉，
 *     锁定档位再也不生效，直到换设备。现在 `appliedDevice` 只在**成功**后推进。
 *
 *  2. 目标进队列 + 退避重试 + 等待入口
 *     v0.21.0 在入口为空时直接 return，目标被丢弃。现在写入 desired 队列，
 *     按 2s / 5s / 15s / 30s 重试；4 次仍失败转「等待入口」，2 秒轮询在入口恢复后补执行。
 *
 *  3. 锁定配置变更即时生效
 *     v0.21.0 只看设备是否变化，用户在设置页改了锁定值、而当前设备没变时不会生效。
 *     现在额外比较 `appliedLock`：锁定值变化即执行，且不受最小切换间隔限制
 *     （用户显式配置优先）。
 *
 *  4. Fragment 失效可恢复
 *     `IllegalStateException: Fragment ... not attached to a context` 捕获后
 *     丢弃失效的 pref/listener，等下一次 onAttachedToHierarchy 重新捕获并自动补执行。
 *
 * 设备事件侧沿用「防抖 → 二次采样确认 → 同设备最小间隔」三道闸，
 * 避免 A2DP 断开过渡期的反复横跳。
 */
class EffectSwitchEngine : EffectRule {

    override val id: String = "engine"

    private companion object {
        const val STATE_FILE = "misoundx_state"
        const val KEY_LAST_USER = "last_user_effect"
        const val KEY_LAST_USER_DEVICE = "last_user_device"
        const val KEY_LAST_APPLIED = "last_applied"
        const val KEY_LAST_APPLIED_DEVICE = "last_applied_device"

        /** 上次成功应用时读取到的锁定值（空串 = 无锁定），用于进程重建后恢复判断 */
        const val KEY_LAST_APPLIED_LOCK = "last_applied_lock"

        /** 已消费的 `cmd_effect` 原始值（含时间戳），避免进程重建后重放旧命令 */
        const val KEY_LAST_CMD = "last_cmd"

        /**
         * 执行成功后的记忆静默窗口：应用可能在自己的 listener 返回后异步回写档位
         * （常见是回滚成 misound），这段窗口内收到的档位变化只上报真实值、不写用户记忆。
         */
        const val APPLY_QUIET_MS = 1_000L
        const val KEY_SPATIAL_FORCED = "spatial_forced"

        const val CMD_POLL_MS = 2000L

        /** 首轮防抖：等广播密集期过去 */
        const val EVAL_DEBOUNCE_MS = 1200L

        /** 二次采样间隔：两次设备标识一致才认为稳定 */
        const val EVAL_CONFIRM_MS = 700L

        /** 同一设备、非锁定场景下的最小切换间隔 */
        const val MIN_SWITCH_GAP_MS = 3000L

        /** 失败重试退避 */
        val RETRY_DELAYS = longArrayOf(2_000L, 5_000L, 15_000L, 30_000L)

        /** 设备上报节流：同一设备 10 秒内不重复走 IPC */
        const val DEVICE_REPORT_MIN_GAP_MS = 10_000L

        /** 手动命令优先窗口：这段时间内设备事件不得覆盖用户刚选的档位（换设备除外） */
        const val MANUAL_PRIORITY_MS = 5_000L

        /** 同一沉浸声目标在短时间内的重复内部请求合并（避免 openSpatial + handleSpatial 重复排队） */
        const val SPATIAL_FALLBACK_DEDUPE_MS = 400L

        /** 执行后回读校验延迟：应用内部可能异步回写/回滚，等一拍再读 */
        const val VERIFY_DELAY_MS = 300L

        /**
         * 被应用明确拒绝后的重试冷却：
         * 退避用尽转"等待入口"后，2 秒轮询不会每拍都去撞同一个必然被拒的目标。
         */
        const val REJECT_BACKOFF_MS = 30_000L

        /** 入口失效时静默直写偏好的节流间隔（同值 30 秒内不重复写） */
        const val FALLBACK_THROTTLE_MS = 30_000L

        /** 设备标识"无输出"（与档位 none 同值但语义不同，避免与 Config.EFFECT_NONE 混淆） */
        const val DEV_ID_NONE = "none"
        const val CLS_BLUETOOTH = "蓝牙"
    }

    private val main = Handler(Looper.getMainLooper())

    // ---------- 已捕获的切换入口（随 Fragment 销毁而失效）----------

    @Volatile
    private var pref: Any? = null

    @Volatile
    private var listener: Any? = null

    @Volatile
    private var spatialPref: Any? = null

    @Volatile
    private var spatialListener: Any? = null

    /** 沉浸声偏好从界面移除后的"待验证"标记（与 prefStale 同理，不立即清空） */
    @Volatile
    private var spatialPrefStale = false

    /** 切换序号：B 通道异步结果回到主线程时用于丢弃过期结果 */
    @Volatile
    private var applySeq = 0L

    /** 沉浸声内部降级请求去重（同目标 400ms 内不重复调度） */
    @Volatile
    private var lastSpatialFallbackAt = 0L
    @Volatile
    private var lastSpatialFallbackOn: Boolean? = null

    // ---------- 已成功应用的状态 ----------

    /** 只有 apply 成功才更新；失败保持空，避免把失败当成"已生效" */
    @Volatile
    private var appliedDevice: String = ""

    @Volatile
    private var appliedValue: String? = null

    /** 上次成功应用的锁定值；用于检测「设备没变但锁定配置改了」 */
    @Volatile
    private var appliedLock: String? = null

    @Volatile
    private var lastSwitchAt = 0L

    // ---------- 待执行目标 ----------

    @Volatile
    private var desiredValue: String? = null

    @Volatile
    private var desiredReason: String = ""

    @Volatile
    private var retryAttempt = 0

    /**
     * 下一次允许重试的时间戳。
     * 重试上限用尽后设为 [Long.MAX_VALUE] 转入"等待入口"：
     * 只要之后捕获到可用 Preference，2 秒轮询就会补执行。
     */
    @Volatile
    private var nextRetryAt = Long.MAX_VALUE

    private var retryTask: Runnable? = null

    // ---------- 设备评估 ----------

    private var evalTask: Runnable? = null
    private var confirmTask: Runnable? = null

    @Volatile
    private var attached = false

    private var lastCmd = ""

    // ---------- 设备上报节流 ----------

    @Volatile
    private var lastReportedDevice: String = ""

    @Volatile
    private var lastReportedAt = 0L

    // ---------- 来源隔离 ----------

    /**
     * 引擎正在调用目标应用的 listener / setValue / setChecked。
     *
     * 这些调用会再次穿过 [PreferenceChangeHook]（`callChangeListener`、
     * `ListPreference.setValue`），若不标记来源，模块自己的操作会被当成
     * "用户手动切档"写进 `last_user_effect`，应用内部回写的 `misound` 也会被同样记录，
     * 造成记忆污染 → 断开设备后恢复成小米音效。
     */
    @Volatile
    private var selfCall = false

    internal fun isSelfCall(): Boolean = selfCall

    // ---------- 手动命令优先 ----------

    /** 最近一次手动命令时间与设备：窗口内设备事件不得覆盖 */
    @Volatile
    private var lastManualAt = 0L

    @Volatile
    private var lastManualDevId = ""

    /** 被拒后冷却截止时间（毫秒时间戳）；poll 的兜底补执行在此之前不触发 */
    @Volatile
    private var rejectedBackoffUntil = 0L

    /**
     * 目标应用 `effect_selection` 的合法取值集合（从 ListPreference.getEntryValues 探测）。
     * null = 尚未探测到，此时不做任何限制。
     */
    @Volatile
    private var allowedValues: Set<String>? = null

    /** 记忆静默窗口截止时间（毫秒时间戳）：窗口内不写 `last_user_effect` */
    @Volatile
    private var justAppliedUntil = 0L

    /** 偏好从界面移除后的"待验证"标记：不立刻清空，apply 先试，失败再清理 */
    @Volatile
    private var prefStale = false

    /** 目标应用档位偏好所在的 SharedPreferences 名（直写兜底用） */
    @Volatile
    private var prefStoreName: String? = null

    /** 静默直写兜底：上次写入时间与值（节流用） */
    private var lastFallbackAt = 0L
    private var lastFallbackValue: String? = null

    /**
     * 最近一次评估/手动命令时的「设备 + 锁定值」签名。
     * 模块 UI 改锁定只写偏好、不会给目标进程发广播；2 秒轮询据此发现锁定配置变化
     * （含解锁），及时重判，不必等下一次设备事件或目标应用重启。
     */
    @Volatile
    private var lastLockSig: String? = null

    /** 最近一次从应用回调收到的档位值（回读时判断应用是否回写/回滚） */
    @Volatile
    private var lastCallbackValue: String? = null

    @Volatile
    private var lastCallbackAt = 0L

    // ---------- B 方案：内部切档通道（主）+ A 直写偏好（默认降级） ----------

    /** 框架 AudioEffectCenter 内部通道；所有反射/回读在工作线程执行 */
    private val internalChannel = InternalEffectChannel()

    private val internalExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "MiSoundAuto-Internal").apply { isDaemon = true }
    }

    /**
     * 设备锁定配置的三态读取结果。
     *
     * provider 不可达且 XSharedPreferences 里也没有该键时无法判断是"没锁"还是"读不到"，
     * 此时必须返回 [Unknown] 而不是把 `null` 当"未锁定"去走自动规则 ——
     * 否则一次读取失败就会把锁定设备的档位改掉。
     */
    private sealed class LockState {
        /** 明确没有锁定（键不存在 / 值为空 / 非法值） */
        object None : LockState()

        /** 读取失败，无法判断 */
        object Unknown : LockState()

        /** 有合法锁定值 */
        data class Value(val value: String) : LockState()
    }

    private val cmdPoll = object : Runnable {
        override fun run() {
            runCatching { pollCommand() }
            if (attached) main.postDelayed(this, CMD_POLL_MS)
        }
    }

    override fun init(classLoader: ClassLoader) {
        HookLog.i(id, "切换引擎已装载（等待捕获偏好回调）")
    }

    // ---------- 偏好捕获 ----------

    /**
     * 由 PreferenceChangeHook 在用户点档位或偏好挂到界面时调用。
     *
     * key 必须校验：v0.4.0 收过一次 `spatial_audio_switch → true`，
     * 结果把布尔型监听器当成了档位监听器，切换时直接 ClassCastException。
     */
    fun onPreferenceTouched(
        key: String,
        preference: Any?,
        changeListener: Any?,
        value: String?,
        fromUser: Boolean = true
    ) {
        if (key != Config.EFFECT_KEY) return

        val firstCapture = pref == null || listener == null
        if (preference != null) {
            if (pref != null && pref !== preference) {
                // 偏好对象被替换（Fragment 重建）：重新探测合法值集合
                allowedValues = null
            }
            pref = preference
            prefStale = false
            probeAllowedValues(preference)
            cacheStoreName(preference)
        }
        if (changeListener != null) listener = changeListener
        if (pref != null && listener != null) reportReady(true)

        if (firstCapture && pref != null && listener != null) {
            HookLog.i(id, "切换入口已就绪，补执行排队目标")
            main.post { flushDesired("capture") }
            // P3：恢复 applied 状态后的首次回读（应用可能把档位重置，需要按记录重切）
            scheduleRestoreVerify("capture")
        }

        // 只认三种合法档位；`true/false` 这类值一律丢弃（防御旧版脏数据）
        if (value == null) {
            HookLog.d(id, "已捕获档位偏好（尚未取值）")
            return
        }
        if (value !in Config.EFFECT_VALUES) {
            HookLog.w(id, "非档位取值，忽略：$value")
            return
        }

        // 记录应用回调值：verifyApplied 据此判断应用是否回写/回滚
        lastCallbackValue = value
        lastCallbackAt = System.currentTimeMillis()

        // P4：来源判定 —— 只有 callChangeListener（用户确认选择）才写用户记忆；
        // ListPreference.setValue 多为应用代码回写（含异步回写），只同步真实值
        if (!fromUser) {
            HookLog.d(id, "非用户选择来源，仅上报真实值不写记忆：$value")
            reportEffect(value)
            return
        }

        // P3：刚执行完切换后的静默窗口内，应用异步回写只上报真实值，不写用户记忆
        if (System.currentTimeMillis() < justAppliedUntil) {
            HookLog.d(id, "刚执行切换（静默窗口内），上报真实值但不写用户记忆：$value")
            reportEffect(value)
            return
        }

        // 用户在「音质音效」里手动切了档位 —— 立即上报，UI 高亮才能跟着变
        reportEffect(value)
        rememberUserChoice(value)
    }

    /**
     * 探测目标应用档位选择的合法取值集合（P2）。
     *
     * 部分 HyperOS 版本 / 机型对 `effect_selection` 只接受部分值（例如不含 dolby），
     * 写入不支持的值会被拒或回退 misound。这里从 `ListPreference.getEntryValues()`
     * 读取一次并缓存；拿不到就不限制（allowedValues 保持 null）。
     */
    private fun probeAllowedValues(preference: Any) {
        if (allowedValues != null) return
        runCatching {
            val raw = HookDsl.callMethod(preference, "getEntryValues")
            val arr = raw as? Array<*> ?: return
            val values = arr.mapNotNull { it?.toString() }.toSet()
            if (values.isNotEmpty()) {
                allowedValues = values
                HookLog.i(id, "档位合法值探测：$values")
            }
        }
    }

    /**
     * 记住"非蓝牙场景下用户手动选的档位"。
     *
     * 蓝牙连接期间目标应用会自己改档位（通常是 misound / none），那不是用户偏好；
     * 写进记忆会让断开蓝牙后的恢复目标变成小米音效。
     * 有设备锁定时以锁定值为准，这里只是未锁定设备的兜底。
     */
    private fun rememberUserChoice(value: String) {
        if (value == Config.EFFECT_NONE) return
        val ctx = HookEnv.context() ?: return
        val cls = AudioProbe.classify(ctx)
        if (cls == CLS_BLUETOOTH) {
            HookLog.d(id, "蓝牙期间的档位=$value 不计入非蓝牙记忆")
            return
        }
        state(ctx).edit()
            .putString(KEY_LAST_USER, value)
            .putString(KEY_LAST_USER_DEVICE, cls)
            .apply()
        HookLog.d(id, "记住用户档位=$value（设备=$cls）")
    }

    /** P3：调度恢复后的首次回读校验 */
    private fun scheduleRestoreVerify(reason: String) {
        if (appliedValue == null || appliedDevice.isEmpty()) return
        val p = pref ?: return
        main.postDelayed({ verifyRestored(p, reason) }, VERIFY_DELAY_MS)
    }

    /**
     * P3：恢复 applied 状态后的首次回读校验。
     *
     * 进程重启后 `restoreApplied` 会认为"已应用"；但如果目标应用把自己的档位重置了
     * （例如数据清理后重建默认值），仅靠 evaluate 的"保持"判断不会纠正。
     * 这里回读控件真实值：不一致则按记录的目标重切一次（verifyRetry 不嵌套校验）。
     */
    private fun verifyRestored(p: Any, reason: String) {
        val expected = appliedValue ?: return
        if (desiredValue != null) return  // 有排队目标时交给 flushDesired
        val actual = readControlValue(p)
        if (actual == null) return
        if (actual == expected) {
            HookLog.d(id, "恢复校验一致：$expected（$reason）")
            return
        }
        val ctx = HookEnv.context() ?: return
        // 设备已变：交给正常评估，不按旧记录重切
        if (AudioProbe.deviceId(ctx) != appliedDevice) return
        HookLog.w(id, "恢复校验不一致：记录 $expected，实际 $actual，按记录重切（$reason）")
        reportEffect(actual)
        val l = listener ?: return
        execute(
            ctx, p, l, expected, "restore-verify", appliedDevice, appliedLock,
            allowSpatialRetry = true, verifyRetry = true
        )
    }

    /** 档位偏好从界面移除 —— 由 PreferenceChangeHook 的 onDetachedFromHierarchy 调用 */
    fun onPreferenceDetached(preference: Any?) {
        if (preference == null) return
        if (pref === preference) {
            // 不立即清空：onDetachedFromHierarchy 发生在 view 销毁，Fragment 可能仍 attached。
            // 标记 stale，apply 时先试；真抛 not attached 才在 onApplyFailure 里清理并上报未就绪。
            prefStale = true
            HookLog.d(id, "档位偏好已从界面移除，标记为待验证（保留引用）")
        }
    }

    /** 设置页回到前台（SettingsActivityProbe 调用）：无论是否首次捕获，都补执行排队目标 */
    fun onSettingsResumed() {
        HookLog.d(id, "设置页回到前台，补执行排队目标")
        main.post { flushDesired("resume") }
    }

    /** 由 PreferenceChangeHook 捕获 spatial_audio_switch 时调用 */
    fun onSpatialTouched(preference: Any?, changeListener: Any?) {
        if (preference != null) {
            spatialPref = preference
            spatialPrefStale = false
        }
        if (changeListener != null) spatialListener = changeListener
        if (preference != null) HookLog.d(id, "已捕获沉浸声开关")
        // 捕获到的当前值立即上报，主页按钮高亮与真实状态对齐
        (preference?.let { HookDsl.callMethod(it, "isChecked") } as? Boolean)?.let {
            reportIpcSpatial(HookEnv.context(), it)
        }
    }

    /** 沉浸声偏好从界面移除：延迟清理，先保留引用尝试（与档位偏好 prefStale 一致） */
    fun onSpatialDetached(preference: Any?) {
        if (preference == null) return
        if (spatialPref === preference) {
            spatialPrefStale = true
            HookLog.d(id, "沉浸声偏好已从界面移除，标记为待验证（保留引用）")
        }
    }

    /**
     * 用户在目标应用里直接拨动沉浸声时，PreferenceChangeHook 会把新值传进来。
     * 只处理 true/false 字符串，避免把档位取值误判成开关状态。
     */
    fun reportSpatialValue(value: String?) {
        val on = when (value?.lowercase()) {
            "true" -> true
            "false" -> false
            else -> return
        }
        reportIpcSpatial(HookEnv.context(), on)
    }

    private fun reportIpcSpatial(context: android.content.Context?, on: Boolean) {
        runCatching { Ipc.reportSpatial(context, on) }
    }

    // ---------- 生命周期 ----------

    fun attach(context: Context) {
        if (attached) return
        attached = true
        restoreApplied(context)
        reportReady(false)
        // B 方案能力探测：可用则入口不再依赖设置页 Preference，直接上报就绪
        val appCtx = context.applicationContext ?: context
        internalExecutor.execute {
            val ok = runCatching { internalChannel.probe(appCtx) }.getOrDefault(false)
            if (ok) main.post { reportReady(true) }
        }
        runCatching { registerReceiver(context) }
            .onFailure { HookLog.w(id, "注册设备广播失败：${it.javaClass.simpleName}") }
        main.postDelayed(cmdPoll, CMD_POLL_MS)
        HookLog.i(id, "切换引擎就绪（记忆=${lastUserEffect(context) ?: "空"}）")
        // 注入时设备可能早已连接且不会再发广播：主动走一次带确认的评估
        scheduleEvaluate(context, "attach")
    }

    // ---------- 设备事件 ----------

    private fun registerReceiver(context: Context) {
        val filter = IntentFilter().apply {
            addAction("android.bluetooth.a2dp.profile.action.CONNECTION_STATE_CHANGED")
            addAction("android.bluetooth.a2dp.profile.action.ACTIVE_DEVICE_CHANGED")
            addAction("android.bluetooth.adapter.action.STATE_CHANGED")
            addAction("android.bluetooth.action.LE_AUDIO_CONNECTION_STATE_CHANGED")
            addAction(Intent.ACTION_HEADSET_PLUG)
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                val action = intent?.action ?: return
                HookLog.d(id, "设备事件 $action")
                scheduleEvaluate(ctx ?: context, "event:$action")
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            context.registerReceiver(receiver, filter)
        }
    }

    /** 第一道闸：防抖。广播密集到达时只保留最后一次。 */
    private fun scheduleEvaluate(context: Context, reason: String) {
        evalTask?.let { main.removeCallbacks(it) }
        confirmTask?.let { main.removeCallbacks(it) }
        val task = Runnable { confirmEvaluate(context, reason) }
        evalTask = task
        main.postDelayed(task, EVAL_DEBOUNCE_MS)
    }

    /**
     * 第二道闸：二次采样确认。
     * A2DP 断开瞬间设备列表会短暂抖动，单次采样容易把"蓝牙"和"扬声器"来回判。
     */
    private fun confirmEvaluate(context: Context, reason: String) {
        val first = AudioProbe.deviceId(context)
        val task = Runnable {
            val second = AudioProbe.deviceId(context)
            if (first != second) {
                HookLog.d(id, "设备标识仍在变化（$first → $second），再等一轮（$reason）")
                scheduleEvaluate(context, "$reason|unstable")
                return@Runnable
            }
            evaluate(context, reason, second, AudioProbe.classify(context))
        }
        confirmTask = task
        main.postDelayed(task, EVAL_CONFIRM_MS)
    }

    /** 按当前输出设备决定要不要切、切到哪 */
    private fun evaluate(context: Context, reason: String, devId: String, cls: String) {
        if (!RemotePrefs.bool(context, PrefKeys.ENABLED, true)) {
            HookLog.d(id, "模块总开关已关闭（$reason）")
            return
        }
        // 新的设备事件：清除被拒冷却，允许重新尝试
        rejectedBackoffUntil = 0L
        // 手动命令优先窗口：用户刚点的档位不能被同设备的自动规则/锁定事件立刻改回去
        val nowMs = System.currentTimeMillis()
        if (EffectPolicy.inManualPriorityWindow(nowMs, lastManualAt, lastManualDevId, devId, MANUAL_PRIORITY_MS)) {
            HookLog.d(
                id,
                "手动命令优先窗口内（${nowMs - lastManualAt}ms），忽略设备事件重判（$reason）"
            )
            return
        }
        // 上报当前设备给模块 UI（设置页据此列出并高亮），失败不影响切换
        reportDevice(context, devId)

        val lock = lockedState(context, devId)
        if (lock === LockState.Unknown) {
            // 读取失败：不重判、不改档位、不清排队目标；下一次事件/轮询会再读一次
            HookLog.w(id, "读取设备锁定失败（provider 不可达且无本地回退），本次不重判（$reason）")
            return
        }
        val locked = (lock as? LockState.Value)?.value
        lastLockSig = lockSig(devId, lock)
        if (locked == null && appliedLock != null) {
            // 已解锁：清掉旧的 appliedLock，避免之后重新锁成同一个值时被误判为"锁定未变"
            appliedLock = null
            persistApplied(context)
        }
        val deviceChanged = devId != appliedDevice
        val lockChanged = locked != null && locked != appliedLock

        // 硬锁优先：用户显式配置高于旧的「蓝牙自动切原声」开关，放在 rule_auto 之前
        if (locked != null) {
            if (!deviceChanged && !lockChanged) {
                HookLog.d(id, "设备=$devId 未变化，锁定 $locked 保持（$reason）")
                clearDesired()
                return
            }
            HookLog.i(
                id,
                "设备=$devId（${AudioProbe.deviceLabel(context, devId)}）→ 硬锁 $locked" +
                    "（$reason，${if (deviceChanged) "换设备" else "锁定变更"}）"
            )
            apply(context, locked, "lock:$reason", devId, locked)
            return
        }

        // 未锁定：回退到原有规则（受 rule_auto 开关控制）
        // 队列里若是旧的锁定目标，解锁后必须丢弃，避免稍后补执行把档位改回锁定值
        if (desiredReason.startsWith("lock:")) clearDesired()
        if (!RemotePrefs.bool(context, PrefKeys.RULE_AUTO, true)) {
            HookLog.d(id, "自动切换已关闭（$reason）")
            return
        }

        val target = if (cls == CLS_BLUETOOTH) Config.EFFECT_NONE else lastUserEffect(context)
        if (target.isNullOrEmpty()) {
            HookLog.i(id, "设备=$devId，未设锁定档位且无可恢复档位（先在设置页选一次）")
            return
        }
        if (!deviceChanged && target == appliedValue) {
            HookLog.d(id, "设备=$devId，当前已是 $target，无需重复切换（$reason）")
            clearDesired()
            return
        }

        // 第三道闸：同一设备内的高频横跳（锁定配置变更不受此限制）
        val now = System.currentTimeMillis()
        val wait = EffectPolicy.switchGapRemainingMs(now, lastSwitchAt, deviceChanged, MIN_SWITCH_GAP_MS)
        if (wait > 0) {
            HookLog.d(id, "设备=$devId 抖动保护，${wait}ms 后再试（$reason）")
            enqueue(target, reason)
            cancelRetry()
            val task = Runnable { flushDesired("gap") }
            retryTask = task
            main.postDelayed(task, wait)
            return
        }

        HookLog.i(id, "设备=$devId → 切换到 $target（$reason，未锁定）")
        apply(context, target, reason, devId, null)
    }

    /**
     * 三态锁定 → apply() 需要的 lockValue。
     * Unknown（读取失败）沿用上次的 appliedLock，避免制造假的 lockChanged。
     */
    private fun lockValueOf(lock: LockState): String? = when (lock) {
        is LockState.Value -> lock.value
        LockState.Unknown -> appliedLock
        LockState.None -> null
    }

    /** 设备 + 锁定值签名：用于轮询发现锁定配置变化（空值 = 未锁定） */
    private fun lockSig(devId: String, lock: LockState): String =
        devId + "|" + ((lock as? LockState.Value)?.value ?: "")

    /**
     * 轮询监听锁定配置变更（含解锁）。
     *
     * 锁定配置写在模块 SP，Hook 侧没有广播可等；这里每 2 秒比对一次签名，
     * 发现变化就立即评估。签名在 [evaluate] 里推进：若本次被手动优先窗口挡下，
     * 签名不会更新，窗口结束后下一拍会再次评估，保证新锁定最终生效。
     */
    private fun watchLockConfig(
        context: Context,
        devId: String = AudioProbe.deviceId(context),
        lockLookup: Ipc.PrefLookup? = null
    ) {
        if (!attached) return
        val lock = lockedState(context, devId, lockLookup)
        if (lock === LockState.Unknown) return
        val sig = lockSig(devId, lock)
        if (lastLockSig == null) {
            lastLockSig = sig
            return
        }
        if (sig == lastLockSig) return
        HookLog.i(id, "锁定配置变化（$sig），立即重判")
        evaluate(context, "lock-watch", devId, AudioProbe.classify(context))
    }

    /** 把批量快照中的锁定键转换为三态读取结果（provider 不可达时返回 Unavailable 以触发 XSP 回退） */
    private fun snapshotLockLookup(snapshot: Map<String, Ipc.PrefValue>?, key: String): Ipc.PrefLookup {
        if (snapshot == null) return Ipc.PrefLookup.Unavailable
        return when (val v = snapshot[key]) {
            is Ipc.PrefValue.Str -> Ipc.PrefLookup.Value(v.value)
            else -> Ipc.PrefLookup.NotFound
        }
    }

    /**
     * 读取设备锁定档位（三态）。
     *
     * 配置写在模块 SP（UI 可直接读写），优先走 provider 实时读：
     *  - provider 给出明确的 NotFound / Value → 直接采用（UI 改完下一个事件立即生效）
     *  - provider 不可达 → 尝试 XSharedPreferences 回退；那里也没有该键则返回 [LockState.Unknown]，
     *    由调用方决定「沿用上次 appliedLock、不重判」
     *
     * lookup 可由调用方传入（2 秒轮询已通过批量 IPC 取回锁定键，避免重复调用）。
     */
    private fun lockedState(
        context: Context,
        devId: String,
        lookup: Ipc.PrefLookup? = null
    ): LockState {
        if (devId == DEV_ID_NONE) return LockState.None
        val key = PrefKeys.DEVICE_LOCK_PREFIX + devId
        return when (val r = lookup ?: Ipc.lookupPrefString(context, key)) {
            is Ipc.PrefLookup.Value ->
                r.value.takeIf { it in Config.EFFECT_VALUES }
                    ?.let { LockState.Value(it) } ?: LockState.None

            Ipc.PrefLookup.NotFound -> LockState.None

            Ipc.PrefLookup.Unavailable -> {
                if (RemotePrefs.contains(key)) {
                    val v = RemotePrefs.string(key, "")
                    if (v in Config.EFFECT_VALUES) LockState.Value(v) else LockState.None
                } else {
                    LockState.Unknown
                }
            }
        }
    }

    /**
     * 把当前设备标识上报给模块进程（Hook 与目标应用 uid 不同，
     * 各自 getSharedPreferences 落到不同私有目录，必须走 provider 由 UI 侧落盘）。
     * 同一设备 10 秒内不重复上报，避免每个事件都走一次 IPC。
     */
    private fun reportDevice(context: Context, devId: String) {
        if (devId == DEV_ID_NONE) return
        val now = System.currentTimeMillis()
        if (devId == lastReportedDevice && now - lastReportedAt < DEVICE_REPORT_MIN_GAP_MS) return
        lastReportedDevice = devId
        lastReportedAt = now
        runCatching {
            Ipc.reportDevice(context, devId, AudioProbe.deviceLabel(context, devId))
        }
    }

    // ---------- 执行切换 ----------

    private fun apply(
        context: Context,
        value: String,
        reason: String,
        devId: String,
        lockValue: String?
    ) {
        // 能力探测（P2）：目标应用不接受该档位时回退到小米音效（若可用），避免反复被拒
        // 未捕获到 Preference 合法值集合时，用内部通道能力矩阵兜底（none 始终允许）
        val allowed = allowedValues
            ?: internalChannel.supportedEffectValues()?.let { it + Config.EFFECT_NONE }
        val actual: String = when (val normalized = EffectPolicy.normalizeTarget(value, allowed)) {
            is EffectPolicy.Normalized.Apply -> normalized.value
            is EffectPolicy.Normalized.Fallback -> {
                HookLog.w(
                    id,
                    "档位 $value 不在目标应用合法值集合 $allowed 中，回退 ${normalized.value}（$reason）"
                )
                normalized.value
            }
            EffectPolicy.Normalized.Skip -> {
                HookLog.w(
                    id,
                    "档位 $value 不在目标应用合法值集合 $allowed 中，跳过（$reason）"
                )
                return
            }
            EffectPolicy.Normalized.Invalid -> {
                HookLog.w(id, "拒绝切换：$value 不是合法档位（$reason）")
                return
            }
        }
        // B 方案主通道：内部音频 API 不依赖 Preference 页面；失败/不可用再走原偏好路径与 A 直写兜底
        if (internalChannel.shouldTry()) {
            val appCtx = context.applicationContext ?: context
            // 切换序号：worker 结果回主线程时若已有更新的 apply，丢弃过期结果，避免旧回调覆盖新目标
            val seq = ++applySeq
            internalExecutor.execute {
                val result = runCatching { internalChannel.applyAndVerify(appCtx, actual) }
                    .getOrElse { t ->
                        InternalEffectChannel.Result.Mismatch(null, "ex:${t.javaClass.simpleName}")
                    }
                // B 主音效回读确认后，在同一工作线程内联动沉浸声：
                // 必须在 setEffectDeactivate 之后执行，否则刚开的 spatial 可能又被清掉
                val spatialResult = if (result is InternalEffectChannel.Result.Ok) {
                    runCatching { bHandleSpatial(appCtx, actual, reason) }
                        .getOrElse { t ->
                            HookLog.w(
                                "B",
                                "B 通道沉浸声联动异常：${t.javaClass.simpleName}: ${t.message}"
                            )
                            SpatialBResult(SpatialOutcome.FAILED, null)
                        }
                } else {
                    SpatialBResult(SpatialOutcome.SKIPPED, null)
                }
                // 主音效与沉浸声合并为一次偏好同步（一次解析、一次提交、一次广播），仍在工作线程执行
                if (result is InternalEffectChannel.Result.Ok) {
                    syncStoredState(
                        appCtx,
                        effect = actual,
                        spatial = spatialResult.appliedSpatial,
                        reason = reason
                    )
                }
                main.post {
                    if (seq != applySeq) {
                        HookLog.d(id, "丢弃过期的内部通道结果（期望 $actual，$reason）")
                        return@post
                    }
                    when (result) {
                        is InternalEffectChannel.Result.Ok ->
                            onInternalApplied(
                                appCtx, actual, reason, devId, lockValue, spatialResult.outcome
                            )
                        is InternalEffectChannel.Result.Mismatch -> {
                            HookLog.w(
                                "B",
                                "内部通道未生效（期望 $actual，实际 ${result.actual ?: "未知"}，${result.detail}），" +
                                    "降级偏好/直写通道（$reason）"
                            )
                            executeFallback(appCtx, actual, reason, devId, lockValue)
                        }
                        InternalEffectChannel.Result.Unavailable -> {
                            HookLog.d(id, "内部通道不可用，降级偏好/直写通道（$reason）")
                            executeFallback(appCtx, actual, reason, devId, lockValue)
                        }
                    }
                }
            }
            return
        }
        executeFallback(context, actual, reason, devId, lockValue)
    }

    /** B 方案成功（已回读确认）：推进 applied、同步偏好存储、上报与沉浸声联动 */
    private fun onInternalApplied(
        context: Context,
        value: String,
        reason: String,
        devId: String,
        lockValue: String?,
        spatialOutcome: SpatialOutcome
    ) {
        appliedDevice = devId
        appliedValue = value
        appliedLock = lockValue
        lastSwitchAt = System.currentTimeMillis()
        justAppliedUntil = lastSwitchAt + APPLY_QUIET_MS
        clearDesired()
        persistApplied(context)

        reportEffect(value)
        if (spatialOutcome == SpatialOutcome.FAILED) {
            // B 沉浸声未生效：只用偏好入口再试一次（不再回调 B，避免重复）
            handleSpatial(context, value, reason, allowInternal = false)
        }
        HookLog.i("Cal", "$value（engine:$reason, accepted=true, channel=internal）")
        main.postDelayed(
            { verifyInternalApplied(context, value, reason, devId) },
            VERIFY_DELAY_MS
        )
    }

    /** B 主路径中沉浸声联动结果：已处理 / 无需处理 / 失败需转偏好兜底 */
    private enum class SpatialOutcome { HANDLED, SKIPPED, FAILED }

    /** B 主路径沉浸声结果 + 实际生效值（用于合并偏好同步；null 表示不同步 spatial） */
    private data class SpatialBResult(val outcome: SpatialOutcome, val appliedSpatial: Boolean?)

    /** 偏好入口切换沉浸声的结果 */
    private enum class PrefSpatialResult { TOGGLED, ALREADY, UNAVAILABLE }

    /**
     * B 主音效成功后，在工作线程内按开关/还原策略联动沉浸声（框架 spatial 效果）。
     *
     *  - 杜比：联动开关开启时确保 spatial=on（即使主音效切换清掉了 spatial 也会补回）
     *  - 非杜比：仅在「切走还原」开启且沉浸声是模块打开时才关闭
     *  - 已处于目标状态时不改写 KEY_SPATIAL_FORCED（不冒充模块强制开启）
     */
    private fun bHandleSpatial(context: Context, effect: String, reason: String): SpatialBResult {
        val linkEnabled = RemotePrefs.bool(context, Config.PREF_SPATIAL_WITH_DOLBY, true)
        if (EffectPolicy.dolbySpatialWanted(effect, linkEnabled)) {
            val current = runCatching { internalChannel.readSpatialActive(context) }.getOrNull()
            if (current == true) {
                HookLog.d(id, "B 通道：沉浸声已处于开启状态（$reason）")
                reportIpcSpatial(context, true)
                return SpatialBResult(SpatialOutcome.HANDLED, true)
            }
            return applySpatialInternal(context, true, reason, sync = false)
        }
        if (effect == Config.EFFECT_DOLBY) {
            HookLog.d(id, "沉浸声联动已关闭，B 通道跳过（$reason）")
            return SpatialBResult(SpatialOutcome.SKIPPED, null)
        }
        val restore = RemotePrefs.bool(context, Config.PREF_SPATIAL_RESTORE, true)
        val forced = state(context).getBoolean(KEY_SPATIAL_FORCED, false)
        if (!EffectPolicy.restoreSpatialWanted(effect, restore, forced)) {
            return SpatialBResult(SpatialOutcome.SKIPPED, null)
        }
        return applySpatialInternal(context, false, "restore:$reason", sync = false)
    }

    /**
     * 用内部通道设置沉浸声并回读确认；成功写 KEY_SPATIAL_FORCED、上报 UI。
     * sync=true 时同时同步偏好存储（独立调用路径）；B 主路径传 false 由外层合并同步。
     * 必须在工作线程调用。
     */
    private fun applySpatialInternal(
        context: Context,
        on: Boolean,
        reason: String,
        sync: Boolean = true
    ): SpatialBResult {
        val result = runCatching { internalChannel.applySpatialAndVerify(context, on) }
            .getOrElse { t ->
                InternalEffectChannel.SpatialResult.Mismatch(null, "ex:${t.javaClass.simpleName}")
            }
        return when (result) {
            is InternalEffectChannel.SpatialResult.Ok -> {
                state(context).edit().putBoolean(KEY_SPATIAL_FORCED, on).apply()
                reportIpcSpatial(context, on)
                if (sync) syncStoredState(context, spatial = on, reason = reason)
                HookLog.i("Cal", "沉浸声 → $on（$reason, channel=internal）")
                SpatialBResult(SpatialOutcome.HANDLED, on)
            }
            is InternalEffectChannel.SpatialResult.Mismatch -> {
                HookLog.w(
                    "B",
                    "B 通道沉浸声未生效（期望 $on，实际 ${result.actual ?: "未知"}，" +
                        "${result.detail}）（$reason）"
                )
                if (result.actual != null) reportIpcSpatial(context, result.actual)
                val handled = result.actual == on
                SpatialBResult(
                    if (handled) SpatialOutcome.HANDLED else SpatialOutcome.FAILED,
                    if (handled) on else null
                )
            }
            InternalEffectChannel.SpatialResult.Unavailable -> {
                HookLog.d(id, "B 通道不支持沉浸声（$reason），转偏好路径")
                SpatialBResult(SpatialOutcome.FAILED, null)
            }
        }
    }

    /**
     * B 方案执行后二次回读：若框架状态被外部改走，上报真实值、清 applied 并重新排队。
     * 只做一次，不嵌套重试，避免循环。
     */
    private fun verifyInternalApplied(
        context: Context,
        value: String,
        reason: String,
        devId: String
    ) {
        if (appliedDevice != devId || appliedValue != value) return
        if (!internalChannel.shouldTry()) return
        internalExecutor.execute {
            val actual = runCatching { internalChannel.readActiveEffect(context) }.getOrNull()
            main.post {
                if (appliedDevice != devId || appliedValue != value) return@post
                if (actual == null || actual == value) {
                    HookLog.d(id, "内部通道回读一致：$value（$reason）")
                    return@post
                }
                HookLog.w(
                    "B",
                    "内部通道回读不一致：期望 $value，实际 $actual，上报真实值并重新排队（$reason）"
                )
                if (actual in Config.EFFECT_VALUES) reportEffect(actual)
                appliedDevice = ""
                appliedValue = null
                appliedLock = null
                persistApplied(context)
                enqueue(value, "$reason|b-verify")
                scheduleRetry(reason)
            }
        }
    }

    /**
     * 把档位 / 沉浸声状态合并同步到目标应用自己的偏好存储（只在内部通道成功后调用）。
     * 一次解析、一次提交、一次广播；在内部通道工作线程执行，避免主线程 commit。
     */
    private fun syncStoredState(
        context: Context,
        effect: String? = null,
        spatial: Boolean? = null,
        reason: String
    ) {
        if (effect == null && spatial == null) return
        runCatching {
            val name = resolveEffectStoreName(context) ?: (context.packageName + "_preferences")
            val sp = context.getSharedPreferences(name, Context.MODE_PRIVATE)
            val edit = sp.edit()
            var changed = false
            if (effect != null) {
                val old = sp.getString(Config.EFFECT_KEY, null)
                if (old != effect) {
                    edit.putString(Config.EFFECT_KEY, effect)
                    HookLog.d(id, "同步偏好存储：$old → $effect（$name，$reason）")
                    changed = true
                }
            }
            if (spatial != null) {
                val had = sp.contains(Config.SPATIAL_KEY)
                val old = sp.getBoolean(Config.SPATIAL_KEY, false)
                if (!had || old != spatial) {
                    edit.putBoolean(Config.SPATIAL_KEY, spatial)
                    HookLog.d(
                        id,
                        "同步沉浸声偏好：${if (had) old.toString() else "无"} → $spatial（$name，$reason）"
                    )
                    changed = true
                }
            }
            if (changed) edit.commit()
            runCatching {
                context.sendBroadcast(
                    Intent(Config.REFRESH_ACTION).setPackage(Config.TARGET_PACKAGES.first())
                )
            }
        }.onFailure { HookLog.d(id, "同步偏好存储失败：${it.javaClass.simpleName}") }
    }

    /**
     * 降级路径（保持原逻辑）：
     *  - 有 pref/listener：走 Preference 回调（原有主路径）
     *  - 无入口：A 方案直写偏好 + 刷新广播（fallbackWrite），失败不当作已生效并排队重试
     */
    private fun executeFallback(
        context: Context,
        actual: String,
        reason: String,
        devId: String,
        lockValue: String?
    ) {
        val p = pref
        val l = listener
        if (p == null || l == null) {
            // 无 UI 入口：静默尝试直写目标偏好 + 刷新广播；但不当作已生效（不上报/不推进 applied）
            val wrote = fallbackWrite(context, actual, reason)
            HookLog.w(
                id,
                "切换入口未就绪（pref=${p != null}, listener=${l != null}），目标 $actual 已排队" +
                    (if (wrote) "，已静默直写偏好等待目标应用重读" else "，等待入口恢复") + "（$reason）"
            )
            // 关键：不丢弃目标，进队列等重试（等真实入口或应用回写后再上报真实值）
            enqueue(actual, reason)
            scheduleRetry(reason)
            return
        }
        if (prefStale) HookLog.d(id, "入口处于待验证状态（页面已关闭），先尝试执行（$reason）")
        main.post { execute(context, p, l, actual, reason, devId, lockValue) }
    }

    private fun execute(
        context: Context,
        p: Any,
        l: Any,
        value: String,
        reason: String,
        devId: String,
        lockValue: String?,
        allowSpatialRetry: Boolean = true,
        verifyRetry: Boolean = false
    ) {
        try {
            // 切杜比前先把沉浸声打开：部分版本会校验 spatial_audio_switch 已开才接受 dolby。
            // 返回 true 表示本次确实从关切到了开。
            val spatialOpened =
                if (value == Config.EFFECT_DOLBY) openSpatialBeforeDolby(context, reason) else false

            val accepted: Boolean
            val prevSelf = selfCall
            selfCall = true
            try {
                accepted = XposedHelpers.callMethod(l, "onPreferenceChange", p, value) as? Boolean ?: true
                // listener 只负责应用效果，不会改控件值；这里同步一次 UI。
                // 仅在 accepted 时 setValue：拒绝时不能把界面强行改成未生效的值。
                if (accepted) {
                    runCatching { XposedHelpers.callMethod(p, "setValue", value) }
                        .onFailure { HookLog.d(id, "同步档位控件失败：${it.javaClass.simpleName}") }
                }
            } finally {
                selfCall = prevSelf
            }

            if (!accepted) {
                if (value == Config.EFFECT_DOLBY && spatialOpened && allowSpatialRetry) {
                    // 沉浸声刚开，应用可能还没刷新状态：200ms 后重试一次
                    HookLog.w(
                        id,
                        "目标应用拒绝了 $value（$reason），沉浸声刚开启，200ms 后重试一次"
                    )
                    main.postDelayed(
                        { execute(context, p, l, value, reason, devId, lockValue, false) },
                        200L
                    )
                    return
                }
                HookLog.w(id, "目标应用拒绝了 $value（$reason），不记为已生效，进入重试")
                onApplyRejected(context, p, value, reason)
                return
            }

            appliedDevice = devId
            appliedValue = value
            appliedLock = lockValue
            lastSwitchAt = System.currentTimeMillis()
            // P3：静默窗口内应用异步回写不写用户记忆（只上报真实值）
            justAppliedUntil = lastSwitchAt + APPLY_QUIET_MS
            clearDesired()

            persistApplied(context)

            // 档位已真正生效 —— 上报给模块进程，UI 高亮同步
            reportEffect(value)
            handleSpatial(context, value, reason)
            HookLog.i(
                "Cal",
                "$value（engine:$reason, accepted=$accepted${if (verifyRetry) ", verify-retry" else ""}）"
            )
            // 回读校验：一次性修正（verifyRetry 时不再嵌套校验，避免循环）
            if (!verifyRetry) {
                main.postDelayed(
                    { verifyApplied(context, p, value, reason, devId) },
                    VERIFY_DELAY_MS
                )
            }
        } catch (t: Throwable) {
            onApplyFailure(context, p, value, reason, devId, t)
        }
    }

    /**
     * 执行后回读校验（P1）：300ms 后读回偏好控件真实值。
     *
     * 目标应用可能在 `onPreferenceChange` 后异步回写/回滚（例如条件不满足时改回 misound），
     * 仅凭 `accepted=true` 无法保证控件状态与内部状态一致。
     *  - 回读一致：确认，无操作
     *  - 回读不一致：按真实值上报 UI，并重试一次目标（不再嵌套校验）
     *  - 控件没有 getValue / 已被新状态覆盖：跳过，不误判
     */
    private fun verifyApplied(
        context: Context,
        p: Any,
        value: String,
        reason: String,
        devId: String
    ) {
        if (appliedDevice != devId || appliedValue != value) {
            HookLog.d(id, "回读跳过：目标已被新状态覆盖（$reason）")
            return
        }
        // 注意：execute 已主动 setValue(value)，控件值等于 value 不能证明应用内部已生效；
        // 只有"应用回调把值改走（回滚）"或控件值被改走才判定失败。
        val callbackValue = lastCallbackValue
        val rolledBackByCallback =
            lastCallbackAt > lastSwitchAt && callbackValue != null && callbackValue != value
        val actual = readControlValue(p)
        val rolledBackByControl = actual != null && actual != value
        if (!rolledBackByCallback && !rolledBackByControl) {
            HookLog.d(id, "回读未发现回滚（$value，$reason）")
            return
        }
        val real = if (rolledBackByCallback) callbackValue else actual
        HookLog.w(id, "回读发现回写/回滚：期望 $value，实际 $real，重试一次并按实际值上报（$reason）")
        if (real != null && real in Config.EFFECT_VALUES) reportEffect(real)
        val l = listener
        if (l != null) {
            execute(
                context, p, l, value, "$reason|verify", devId, appliedLock,
                allowSpatialRetry = true, verifyRetry = true
            )
        }
    }

    private fun onApplyRejected(context: Context, p: Any, value: String, reason: String) {
        appliedDevice = ""
        appliedValue = null
        appliedLock = null
        persistApplied(context)
        // 拒绝后回读真实值上报，避免 UI 停在目标值上
        reportActualValue(p)
        rejectedBackoffUntil = System.currentTimeMillis() + REJECT_BACKOFF_MS
        enqueue(value, reason)
        scheduleRetry(reason)
    }

    /** 回读控件当前值并上报（失败静默）；用于失败/拒绝路径同步 UI 与真实状态 */
    private fun reportActualValue(p: Any) {
        val actual = readControlValue(p) ?: return
        if (actual in Config.EFFECT_VALUES) reportEffect(actual)
    }

    /** 读回档位控件的当前值（控件无 getValue / 调用失败返回 null） */
    private fun readControlValue(p: Any): String? =
        runCatching { HookDsl.callMethod(p, "getValue") }.getOrNull() as? String

    /**
     * 切杜比前的沉浸声预处理。返回 true 表示本次确实把沉浸声从关切到了开。
     */
    private fun openSpatialBeforeDolby(context: Context, reason: String): Boolean =
        runCatching { setSpatial(context, true, "pre:$reason") }.getOrDefault(false)

    private fun onApplyFailure(
        context: Context,
        p: Any,
        value: String,
        reason: String,
        devId: String,
        t: Throwable
    ) {
        val cause = t.cause ?: t
        val msg = cause.message.orEmpty()
        // Fragment/Activity 已销毁的特征：不限异常类型，按消息判定（不同 ROM 抛的类型不同）
        val detached = msg.contains("not attached", ignoreCase = true) ||
            msg.contains("has been destroyed", ignoreCase = true)

        HookLog.e(id, "切换失败（$reason）：${cause.javaClass.simpleName}: $msg")

        if (detached && pref === p) {
            pref = null
            listener = null
            allowedValues = null
            prefStale = false
            reportReady(false)
            HookLog.w(id, "切换入口已失效（Fragment 已销毁），清理后等待重新捕获")
        }

        // 失败不算"已应用"：清掉内存与持久化状态，回读真实值，保留目标进队列
        appliedDevice = ""
        appliedValue = null
        appliedLock = null
        persistApplied(context)
        reportActualValue(p)
        enqueue(value, reason)
        scheduleRetry(reason)
    }

    private fun handleSpatial(
        context: Context,
        effect: String,
        reason: String,
        allowInternal: Boolean = true
    ) {
        val linkEnabled = RemotePrefs.bool(context, Config.PREF_SPATIAL_WITH_DOLBY, true)
        if (EffectPolicy.dolbySpatialWanted(effect, linkEnabled)) {
            setSpatial(context, true, reason, allowInternal = allowInternal)
            return
        }
        val restore = RemotePrefs.bool(context, Config.PREF_SPATIAL_RESTORE, true)
        val forced = state(context).getBoolean(KEY_SPATIAL_FORCED, false)
        if (EffectPolicy.restoreSpatialWanted(effect, restore, forced)) {
            setSpatial(context, false, "restore:$reason", allowInternal = allowInternal)
        }
    }

    // ---------- 队列与重试 ----------

    private fun enqueue(value: String, reason: String) {
        desiredValue = value
        desiredReason = reason
    }

    private fun clearDesired() {
        desiredValue = null
        desiredReason = ""
        retryAttempt = 0
        cancelRetry()
    }

    private fun scheduleRetry(reason: String) {
        if (desiredValue == null) return
        val index = retryAttempt
        val delay = EffectPolicy.retryDelayOrNull(index, RETRY_DELAYS)
        if (delay == null) {
            // 不丢弃目标：转入"等待入口"。用户下次打开音质音效页，
            // 或 2 秒轮询发现入口可用时会补执行。
            HookLog.w(
                id,
                "重试 ${RETRY_DELAYS.size} 次仍未成功，目标 $desiredValue 转入等待" +
                    "（打开一次「音质音效」页面即可补执行，$reason）"
            )
            retryAttempt = 0
            nextRetryAt = Long.MAX_VALUE
            return
        }
        retryAttempt++
        cancelRetry()
        nextRetryAt = System.currentTimeMillis() + delay
        val task = Runnable {
            // 先释放任务引用：poll 的补执行用它判断"是否已有排定重试"
            retryTask = null
            nextRetryAt = Long.MAX_VALUE
            flushDesired("retry#${index + 1}")
        }
        retryTask = task
        main.postDelayed(task, delay)
        HookLog.d(id, "${delay}ms 后重试（第 ${index + 1}/${RETRY_DELAYS.size} 次，目标 ${desiredValue}）")
    }

    private fun cancelRetry() {
        retryTask?.let { main.removeCallbacks(it) }
        retryTask = null
        nextRetryAt = Long.MAX_VALUE
    }

    private fun flushDesired(reason: String) {
        val target = desiredValue ?: return
        val ctx = HookEnv.context() ?: return
        val devId = AudioProbe.deviceId(ctx)
        // 环境可能已变：优先按当前设备的锁定值执行
        val lock = lockedState(ctx, devId)
        if (lock === LockState.None && desiredReason.startsWith("lock:")) {
            HookLog.d(id, "设备=$devId 已解锁，丢弃过期的锁定目标 ${desiredValue}（$reason）")
            clearDesired()
            return
        }
        val effective = (lock as? LockState.Value)?.value ?: target
        val lockValue = lockValueOf(lock)
        HookLog.i(id, "重试执行目标 $effective（设备=$devId，$reason）")
        apply(ctx, effective, reason, devId, lockValue)
    }

    // ---------- UI 命令通道 ----------

    /**
     * 模块 UI 在另一个进程，不能直接调 listener。
     * 用模块偏好做单向命令槽：UI 写 `cmd_effect = "<value>@<时间戳>"`，这里轮询执行。
     */
    private fun pollCommand() {
        val ctx = HookEnv.context() ?: return
        // 顺带刷新一次配置快照：即使没有任何日志/D 级事件，也能每 2 秒
        // 感知到用户在 UI 里拨动的开关，并及时输出"详细日志 → 开/关"的可见日志
        runCatching { LiveConfig.diagnostic(ctx) }

        // 一次批量 IPC 读齐本轮需要的键：总开关、命令槽、当前设备锁定
        val devId = AudioProbe.deviceId(ctx)
        val lockKey = PrefKeys.DEVICE_LOCK_PREFIX + devId
        val pollKeys = buildList {
            add(PrefKeys.ENABLED)
            add(PrefKeys.CMD_SLOT)
            if (devId != DEV_ID_NONE) add(lockKey)
        }
        val snap = runCatching { Ipc.readPrefs(ctx, pollKeys) }.getOrNull()
        val enabled = when (val v = snap?.get(PrefKeys.ENABLED)) {
            is Ipc.PrefValue.Bool -> v.value
            else -> RemotePrefs.bool(ctx, PrefKeys.ENABLED, true)
        }
        if (!enabled) return
        val lockLookup = snapshotLockLookup(snap, lockKey)

        // 入口失效且排队等待中：静默尝试恢复（直写偏好 + 刷新广播，不启动界面）
        runCatching { maybeSilentRecover(ctx) }

        // 走 provider 批量结果读实时命令；通道不可达时回退 XSharedPreferences
        val raw = when (val v = snap?.get(PrefKeys.CMD_SLOT)) {
            is Ipc.PrefValue.Str -> v.value
            null -> RemotePrefs.string(ctx, PrefKeys.CMD_SLOT, "")
            else -> ""
        }
        if (raw.isNotEmpty() && raw != lastCmd) {
            lastCmd = raw
            // 持久化游标：进程重建后不再重放这条旧命令（新命令的 raw 不同，仍会执行）
            runCatching { state(ctx).edit().putString(KEY_LAST_CMD, raw).apply() }
            val value = raw.substringBefore('@')
            if (value != Config.CMD_SPATIAL_ON && value != Config.CMD_SPATIAL_OFF) {
                if (value in Config.EFFECT_VALUES) {
                    HookLog.i(id, "收到手动命令 → $value")
                    // 手动命令不做设备确认，立即执行；失败会自动进队列重试
                    val lock = lockedState(ctx, devId, lockLookup)
                    val lockValue = lockValueOf(lock)
                    // 记录当前锁定签名：手动切换不改锁定配置，轮询不应把手动结果当成配置变化重判
                    lastLockSig = lockSig(devId, lock)
                    // 新命令覆盖旧排队：取消之前自动目标的重试，避免随后反扑手动结果
                    clearDesired()
                    rejectedBackoffUntil = 0L
                    lastManualAt = System.currentTimeMillis()
                    lastManualDevId = devId
                    apply(ctx, value, "manual", devId, lockValue)
                    return
                }
                HookLog.w(id, "忽略非法手动命令：$value")
            } else {
                // 显式开/关沉浸声（不受"杜比联动"开关限制）
                val on = value == Config.CMD_SPATIAL_ON
                HookLog.i(id, "收到手动命令 → 沉浸声 ${if (on) "开" else "关"}")
                main.post {
                    setSpatial(ctx, on, "manual", manual = true)
                    Unit
                }
                return
            }
        }

        // 锁定配置变更监听（含解锁）：UI 改锁定只写偏好，没有设备广播可依赖
        runCatching { watchLockConfig(ctx, devId, lockLookup) }

        // 兜底补执行：重试上限用尽后目标会转入"等待入口"（retryTask 为 null），
        // 一旦用户打开过「音质音效」页（pref 重新捕获），这里 2 秒内就会补上。
        if (desiredValue != null && retryTask == null && pref != null && listener != null &&
            System.currentTimeMillis() >= rejectedBackoffUntil
        ) {
            flushDesired("poll")
        }
    }

    /**
     * 把沉浸声开关切到指定状态。
     *
     * 入口优先级：
     *  1. 目标应用的 Preference 回调（pref 仍可用时；应用自身状态机与控件同步）
     *  2. B 内部通道 `AudioEffectCenter.setEffectActive("spatial", on)` + 回读确认
     *
     * manual=true 时忽略「杜比联动」总开关 —— 用户在模块里显式点"开/关"属于手动操作，
     * 不该被联动开关拦住。
     *
     * 【v0.22.0 修复】`setChecked` 是 void 方法，成功时也返回 null。
     * 旧实现用 `if (callMethod(...) == null)` 判断失败，于是每次都误入
     * `setValue(Boolean)` 分支抛 NoSuchMethodError。现在改成直接调用 + 异常兜底。
     *
     * @return true 表示本次确实通过 Preference 回调把开关从相反状态切到了 [on]；
     *         已处于 [on] / 前置条件不满足 / 失败 / 已转内部通道异步执行均返回 false。
     */
    private fun setSpatial(
        context: Context,
        on: Boolean,
        reason: String,
        manual: Boolean = false,
        allowInternal: Boolean = true
    ): Boolean {
        val linkEnabled = RemotePrefs.bool(context, Config.PREF_SPATIAL_WITH_DOLBY, true)
        if (!manual && !linkEnabled) {
            HookLog.i(id, "沉浸声联动已关闭（读到 linkEnabled=$linkEnabled），跳过（$reason）")
            return false
        }
        // 1) 优先原 Preference 回调：应用自身状态机与控件同步都由它完成
        //    但页面已关闭（spatialPrefStale）且 B 可用时，旧引用的 isChecked 可能过期，直接以 B 回读为准
        if (!(spatialPrefStale && internalChannel.shouldTry())) {
            when (trySetSpatialByPref(context, on, reason)) {
                PrefSpatialResult.TOGGLED -> return true
                PrefSpatialResult.ALREADY -> return false
                PrefSpatialResult.UNAVAILABLE -> Unit
            }
        }
        // 2) Preference 入口缺失/失效 → B 内部通道降级（框架 spatial 效果）
        if (allowInternal && internalChannel.shouldTry()) {
            val now = System.currentTimeMillis()
            if (on == lastSpatialFallbackOn && now - lastSpatialFallbackAt in 0 until SPATIAL_FALLBACK_DEDUPE_MS) {
                HookLog.d(id, "沉浸声内部请求重复（$on），忽略（$reason）")
                return false
            }
            lastSpatialFallbackOn = on
            lastSpatialFallbackAt = now
            val appCtx = context.applicationContext ?: context
            internalExecutor.execute {
                val outcome = runCatching { applySpatialInternal(appCtx, on, reason).outcome }
                    .getOrElse { t ->
                        HookLog.w(
                            "B",
                            "沉浸声内部通道异常：${t.javaClass.simpleName}: ${t.message}（$reason）"
                        )
                        SpatialOutcome.FAILED
                    }
                if (outcome == SpatialOutcome.FAILED) {
                    HookLog.w(
                        id,
                        "沉浸声无法经偏好或内部通道切换（目标 ${if (on) "开" else "关"}，$reason）"
                    )
                }
            }
            return false
        }
        HookLog.w(id, "未捕获沉浸声开关且内部通道不可用 —— 请打开一次「音质音效」页面（$reason）")
        return false
    }

    /**
     * 尝试通过目标应用的 Preference 回调切换沉浸声。
     */
    private fun trySetSpatialByPref(
        context: Context,
        on: Boolean,
        reason: String
    ): PrefSpatialResult {
        val p = spatialPref ?: return PrefSpatialResult.UNAVAILABLE
        if (spatialPrefStale) {
            HookLog.d(id, "沉浸声入口处于待验证状态（页面已关闭），先尝试执行（$reason）")
        }
        val current = HookDsl.callMethod(p, "isChecked") as? Boolean
        if (current == on) {
            spatialPrefStale = false
            HookLog.d(id, "沉浸声已是 $on，无需操作（$reason）")
            reportIpcSpatial(context, on)
            return PrefSpatialResult.ALREADY
        }
        val l = spatialListener ?: HookDsl.getObjectField(p, "mOnChangeListener")
        if (l == null) {
            HookLog.d(id, "沉浸声开关没有回调（$reason）")
            return PrefSpatialResult.UNAVAILABLE
        }
        return try {
            val prevSelf = selfCall
            selfCall = true
            try {
                XposedHelpers.callMethod(l, "onPreferenceChange", p, on)

                // setChecked 是 void：成功也返回 null，不能用返回值判断成败。
                // 先 setChecked，真抛异常才退回 setValue。
                runCatching { XposedHelpers.callMethod(p, "setChecked", on) }
                    .onFailure { first ->
                        runCatching { XposedHelpers.callMethod(p, "setValue", on) }
                            .onFailure { second ->
                                HookLog.w(
                                    id,
                                    "同步沉浸声控件失败：setChecked=${first.javaClass.simpleName}, " +
                                        "setValue=${second.javaClass.simpleName}"
                                )
                            }
                    }
            } finally {
                selfCall = prevSelf
            }

            spatialPrefStale = false
            state(context).edit().putBoolean(KEY_SPATIAL_FORCED, on).apply()
            // 实际切换成功后立即上报，UI 高亮跟真实状态同步
            reportIpcSpatial(context, on)
            HookLog.i("Cal", "沉浸声 → $on（$reason）")
            PrefSpatialResult.TOGGLED
        } catch (t: Throwable) {
            val cause = t.cause ?: t
            val msg = cause.message.orEmpty()
            HookLog.e(id, "沉浸声偏好切换失败：${cause.javaClass.simpleName}: ${cause.message}（$reason）")
            if (msg.contains("not attached", ignoreCase = true) ||
                msg.contains("has been destroyed", ignoreCase = true)
            ) {
                spatialPref = null
                spatialListener = null
                spatialPrefStale = false
                HookLog.w(id, "沉浸声入口已失效，清理后转内部通道/等待重新捕获")
            }
            PrefSpatialResult.UNAVAILABLE
        }
    }

    // ---------- 存储 ----------

    // ---------- 入口自愈与直写兜底 ----------

    /** 上报切换入口是否就绪（pref/listener 都已捕获） */
    private fun reportReady(ready: Boolean) {
        // 内部通道可用时，即使设置页入口失效，切档仍然可用 → 视为就绪
        val effective = ready || internalChannel.isAvailableCached
        runCatching { Ipc.reportReady(HookEnv.context(), effective) }
    }

    /** 从捕获到的 Preference 读取它所属的 SharedPreferences 名（直写兜底用） */
    private fun cacheStoreName(preference: Any) {
        if (prefStoreName != null) return
        runCatching {
            val pm = HookDsl.callMethod(preference, "getPreferenceManager") ?: return
            val name = HookDsl.callMethod(pm, "getSharedPreferencesName") as? String
            if (!name.isNullOrEmpty()) {
                prefStoreName = name
                HookLog.i(id, "档位偏好存储：$name")
            }
        }
    }

    /** 兜底定位目标应用保存档位的 SharedPreferences（未捕获过 pref 时尝试默认名 / 扫描共享目录） */
    private fun fallbackStoreName(context: Context): String? {
        prefStoreName?.let { return it }
        val candidates = listOf(
            context.packageName + "_preferences",
            "com.miui.misound_preferences"
        )
        for (name in candidates.distinct()) {
            val sp = context.getSharedPreferences(name, Context.MODE_PRIVATE)
            if (sp.contains(Config.EFFECT_KEY)) {
                prefStoreName = name
                return name
            }
        }
        return null
    }

    /**
     * 定位目标应用保存 `effect_selection` 的 SharedPreferences 文件名：
     * 已捕获的 PreferenceManager 名 → 默认候选 → 扫描 shared_prefs 目录中内容包含该键的 xml。
     */
    private fun resolveEffectStoreName(context: Context): String? {
        prefStoreName?.let { return it }
        fallbackStoreName(context)?.let { return it }
        runCatching {
            val dir = java.io.File(context.applicationInfo.dataDir, "shared_prefs")
            val hit = dir.listFiles()?.firstOrNull { f ->
                f.isFile && f.name.endsWith(".xml") &&
                    runCatching { f.readText().contains(Config.EFFECT_KEY) }.getOrDefault(false)
            } ?: return@runCatching
            val name = hit.name.removeSuffix(".xml")
            prefStoreName = name
            HookLog.i(id, "档位偏好存储（扫描）：$name")
            return name
        }
        return null
    }

    /**
     * 无 UI 入口时的兜底：直写目标应用偏好里的档位并发送刷新广播，催目标应用重读。
     * 仅在入口为空/失效时调用；只动应用私有 SP，不碰系统设置。
     */
    private fun fallbackWrite(context: Context, value: String, reason: String): Boolean {
        if (!RemotePrefs.bool(context, PrefKeys.AUTO_WAKE_ENTRY, true)) return false
        val now = System.currentTimeMillis()
        if (value == lastFallbackValue && now - lastFallbackAt < FALLBACK_THROTTLE_MS) return false
        val name = resolveEffectStoreName(context) ?: (context.packageName + "_preferences")
        return runCatching {
            val sp = context.getSharedPreferences(name, Context.MODE_PRIVATE)
            val old = sp.getString(Config.EFFECT_KEY, null)
            sp.edit().putString(Config.EFFECT_KEY, value).commit()
            runCatching {
                context.sendBroadcast(
                    Intent(Config.REFRESH_ACTION).setPackage(Config.TARGET_PACKAGES.first())
                )
            }
            lastFallbackAt = now
            lastFallbackValue = value
            HookLog.i("Cal", "$value（engine:fallback-sp, old=$old, store=$name, $reason）")
            true
        }.getOrDefault(false)
    }

    /**
     * 入口失效且目标排队时，静默尝试恢复：只直写目标应用偏好 + 刷新广播，
     * 不启动任何 Activity、不弹界面。由 pollCommand 每 2 秒调用，内部有节流。
     */
    private fun maybeSilentRecover(context: Context) {
        if (pref != null && listener != null) return
        // B 内部通道可用时不先用 A 直写：交给内部通道 / 重试队列，真正失败时 executeFallback 仍会落到 A
        if (internalChannel.isAvailableCached) return
        val queued = desiredValue ?: return
        // 直写兜底同样遵守硬锁：当前设备有锁定时以锁定值为准
        val lock = lockedState(context, AudioProbe.deviceId(context))
        if (lock === LockState.None && desiredReason.startsWith("lock:")) {
            clearDesired()
            return
        }
        val target = (lock as? LockState.Value)?.value ?: queued
        fallbackWrite(context, target, "silent-recover")
    }

    private fun state(context: Context) =
        context.getSharedPreferences(STATE_FILE, Context.MODE_PRIVATE)

    /**
     * 恢复上次成功应用的状态（P2，进程重建后不重复切）。
     *
     * `applied*` 只存内存时，目标进程重启后首次评估会认为"设备变了"，
     * 再按锁定/规则切一次（多一次写、可能闪一下）。持久化后若设备与锁定都没变，
     * 评估直接判定"保持"。
     */
    private fun restoreApplied(context: Context) {
        val sp = state(context)
        val dev = sp.getString(KEY_LAST_APPLIED_DEVICE, "") ?: ""
        val value = sp.getString(KEY_LAST_APPLIED, null)?.takeIf { it in Config.EFFECT_VALUES }
        val lock = sp.getString(KEY_LAST_APPLIED_LOCK, "")?.takeIf { it.isNotEmpty() }
        appliedDevice = dev
        appliedValue = value
        appliedLock = lock
        // 命令游标一并恢复：不重放上次已消费的手动命令（进程重建后尤其重要）
        lastCmd = sp.getString(KEY_LAST_CMD, "") ?: ""
        if (dev.isNotEmpty() || value != null) {
            HookLog.i(
                id,
                "恢复上次应用状态：device=$dev value=${value ?: "-"} lock=${lock ?: "-"}"
            )
        }
    }

    /** 持久化当前 applied 状态（空值也写，保证与内存一致） */
    private fun persistApplied(context: Context) {
        runCatching {
            state(context).edit()
                .putString(KEY_LAST_APPLIED, appliedValue ?: "")
                .putString(KEY_LAST_APPLIED_DEVICE, appliedDevice)
                .putString(KEY_LAST_APPLIED_LOCK, appliedLock ?: "")
                .apply()
        }
    }

    private fun lastUserEffect(context: Context): String? {
        val v = state(context).getString(KEY_LAST_USER, null) ?: return null
        // 旧版本可能写入过 true/数字之类；只认合法且非 none 的档位
        if (v !in Config.EFFECT_VALUES || v == Config.EFFECT_NONE) {
            state(context).edit().remove(KEY_LAST_USER).remove(KEY_LAST_USER_DEVICE).apply()
            return null
        }
        return v
    }

    /** 把当前档位推给模块进程（UI 高亮依赖它） */
    private fun reportEffect(value: String) {
        if (value !in Config.EFFECT_VALUES) return
        runCatching { Ipc.reportEffect(HookEnv.context(), value) }
    }
}
