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
import com.hyperfix.misoundx.core.PrefKeys
import com.hyperfix.misoundx.core.RemotePrefs

/**
 * 切换引擎（P2）—— 真正"切档位"的地方。
 *
 * 校准得到的结论（来自实测日志）：
 *   Preference `effect_selection` 的取值是字符串 `misound` / `dolby` / `none`，
 *   而 `Settings.System.effect_selection` 恒为 0、与档位无关。
 *   所以切档位**不能写设置**，必须回到目标应用自己的回调链路：
 *   `PreferenceChangeListener.onPreferenceChange(pref, "dolby")` 才是应用认可的入口。
 *
 * 做法：
 *  1. 用户在设置页点任意档位时，`callChangeListener` 会被调用 —— 顺手把
 *     Preference 与其 `mOnChangeListener` 抓下来（之后就能复用）；
 *  2. 需要切档位时，在主线程调用该 listener 的 `onPreferenceChange`，再 `setValue` 同步 UI；
 *  3. 监听蓝牙/有线事件，按规则自动切：蓝牙 → 原声，其它 → 恢复用户上次手动选的档位；
 *  4. 记忆存在目标应用自己的 SharedPreferences 里（跨进程写模块偏好是只读的）。
 */
class EffectSwitchEngine : EffectRule {

    override val id: String = "engine"

    private companion object {
        const val STATE_FILE = "misoundx_state"
        const val KEY_LAST_USER = "last_user_effect"
        const val KEY_LAST_APPLIED = "last_applied"
        const val CMD_POLL_MS = 2000L
        const val VALUE_NONE = "none"
        const val KEY_SPATIAL_FORCED = "spatial_forced"
    }

    private val main = Handler(Looper.getMainLooper())

    @Volatile
    private var pref: Any? = null

    @Volatile
    private var listener: Any? = null

    /** 沉浸声开关（spatial_audio_switch）的 Preference 与回调 */
    @Volatile
    private var spatialPref: Any? = null

    @Volatile
    private var spatialListener: Any? = null

    @Volatile
    private var lastClass: String = ""

    private var pending: Runnable? = null

    @Volatile
    private var lastAppliedValue: String? = null

    @Volatile
    private var attached = false

    private var lastCmd = ""

    private val cmdPoll = object : Runnable {
        override fun run() {
            runCatching { pollCommand() }
            if (attached) main.postDelayed(this, CMD_POLL_MS)
        }
    }

    override fun init(classLoader: ClassLoader) {
        HookLog.i(id, "切换引擎已装载（等待捕获偏好回调）")
    }

    /**
     * 由 PreferenceChangeHook 在用户点档位时调用。
     *
     * key 必须校验：v0.4.0 收过一次 `spatial_audio_switch → true`，
     * 结果把布尔型监听器当成了档位监听器，切换时直接 ClassCastException。
     */
    fun onPreferenceTouched(key: String, preference: Any?, changeListener: Any?, value: String?) {
        if (key != Config.EFFECT_KEY) return

        if (preference != null) pref = preference
        if (changeListener != null) listener = changeListener

        // 只认三种合法档位；`true/false` 这类值一律丢弃（防御旧版脏数据）
        if (value == null) {
            HookLog.d(id, "已捕获档位偏好（尚未取值）")
            return
        }
        if (value !in Config.EFFECT_VALUES) {
            HookLog.w(id, "非档位取值，忽略：$value")
            return
        }
        // 用户在「音质音效」里手动切了档位 —— 立即上报，UI 高亮才能跟着变
        reportEffect(value)
        if (value != VALUE_NONE) {
            val ctx = HookEnv.context() ?: return
            state(ctx).edit().putString(KEY_LAST_USER, value).apply()
            HookLog.d(id, "记住用户档位=$value")
        }
    }

    /** 把当前档位推给模块进程（UI 高亮依赖它） */
    private fun reportEffect(value: String) {
        if (value !in Config.EFFECT_VALUES) return
        runCatching {
            com.hyperfix.misoundx.core.Ipc.reportEffect(HookEnv.context(), value)
        }
    }

    /** 由 PreferenceChangeHook 捕获 spatial_audio_switch 时调用 */
    fun onSpatialTouched(preference: Any?, changeListener: Any?) {
        if (preference != null) spatialPref = preference
        if (changeListener != null) spatialListener = changeListener
        if (preference != null) HookLog.d(id, "已捕获沉浸声开关")
        // 捕获到的当前值立即上报，主页按钮高亮与真实状态对齐
        (preference?.let { HookDsl.callMethod(it, "isChecked") } as? Boolean)?.let {
            reportIpcSpatial(HookEnv.context(), it)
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
        runCatching { com.hyperfix.misoundx.core.Ipc.reportSpatial(context, on) }
    }

    fun attach(context: Context) {
        if (attached) return
        attached = true
        runCatching { registerReceiver(context) }
            .onFailure { HookLog.w(id, "注册设备广播失败：${it.javaClass.simpleName}") }
        main.postDelayed(cmdPoll, CMD_POLL_MS)
        // 注入时设备可能早已连接且不会再发广播；主动评估一次，让锁定档位立即生效
        main.postDelayed({ runCatching { evaluate(context, "attach") } }, 800L)
        HookLog.i(id, "切换引擎就绪（记忆=${lastUserEffect(context) ?: "空"}）")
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

    /**
     * 防抖：广播密集到达时（A2DP 断开常伴随 ACTIVE_DEVICE_CHANGED），
     * 只保留最后一次，并延后 1.5s 等设备列表稳定再判定。
     */
    private fun scheduleEvaluate(context: Context, reason: String) {
        pending?.let { main.removeCallbacks(it) }
        val task = Runnable { runCatching { evaluate(context, reason) } }
        pending = task
        main.postDelayed(task, 1500)
    }

    /** 按当前输出设备决定要不要切、切到哪 */
    private fun evaluate(context: Context, reason: String) {
        if (!RemotePrefs.bool(context, PrefKeys.ENABLED, true)) return
        val devId = AudioProbe.deviceId(context)
        val cls = AudioProbe.classify(context)
        // 上报当前设备给模块 UI（设置页据此列出并高亮），失败不影响切换
        reportDevice(context, devId)

        // 硬锁优先：该设备有显式锁定档位时，无条件按锁定值切换。
        // 这是用户显式配置，优先级高于旧的「蓝牙自动切原声」开关，
        // 因此放在 rule_auto 判断之前 —— 关掉旧开关不影响已配置的锁定。
        // 用设备标识（而非粗分类）做去重，才能区分不同蓝牙设备。
        val locked = lockedEffect(context, devId)
        if (locked != null) {
            // 设备标识未变化 → 不触碰（用户本次手动切档保持有效）；
            // 只有真正换设备（断开/连入）才按锁定值硬拉回。
            if (devId == lastClass) {
                HookLog.d(id, "设备=$devId 未变化，锁定档位 $locked 不重复应用（$reason）")
                return
            }
            lastClass = devId
            HookLog.i(id, "设备=$devId（${AudioProbe.deviceLabel(context, devId)}）→ 硬锁 $locked（$reason）")
            apply(context, locked, "lock:$reason")
            return
        }

        // 未锁定：回退到原有规则（受 rule_auto 开关控制）
        if (!RemotePrefs.bool(context, "rule_auto", true)) {
            HookLog.d(id, "自动切换已关闭（$reason）")
            return
        }
        if (devId == lastClass) return
        lastClass = devId
        val target = if (cls == "蓝牙") VALUE_NONE else lastUserEffect(context)
        if (target.isNullOrEmpty()) {
            HookLog.i(id, "设备=$devId，未设锁定档位且无可恢复档位（先在设置页选一次）")
            return
        }
        if (target == lastAppliedValue) {
            HookLog.d(id, "设备=$devId，当前已是 $target，无需重复切换")
            return
        }
        HookLog.i(id, "设备=$devId → 切换到 $target（$reason，未锁定）")
        apply(context, target, reason)
    }

    /**
     * 读取设备锁定档位。配置写在模块 SP（UI 可直接读写），
     * 这里用 RemotePrefs 走 provider 实时读，UI 改完下一个事件立即生效。
     */
    private fun lockedEffect(context: Context, devId: String): String? {
        if (devId == "none") return null
        val v = RemotePrefs.string(context, PrefKeys.DEVICE_LOCK_PREFIX + devId, "")
        return v.takeIf { it in Config.EFFECT_VALUES }
    }

    /**
     * 把当前设备标识上报给模块进程（Hook 与目标应用 uid 不同，
     * 各自 getSharedPreferences 落到不同私有目录，必须走 provider 由 UI 侧落盘）。
     * 失败不影响切换——设备列表只是设置页的展示便利。
     */
    private fun reportDevice(context: Context, devId: String) {
        if (devId == "none") return
        runCatching { com.hyperfix.misoundx.core.Ipc.reportDevice(context, devId, AudioProbe.deviceLabel(context, devId)) }
    }

    // ---------- 执行切换 ----------

    private fun apply(context: Context, value: String, reason: String) {
        if (value !in Config.EFFECT_VALUES) {
            HookLog.w(id, "拒绝切换：$value 不是合法档位（$reason）")
            return
        }
        val p = pref
        val l = listener
        if (p == null || l == null) {
            HookLog.w(id, "还没捕获到偏好回调 —— 请先打开一次「音质音效」页面（$reason）")
            return
        }
        main.post {
            runCatching {
                val accepted = XposedHelpers.callMethod(l, "onPreferenceChange", p, value) as? Boolean ?: true
                // 同步 UI 显示（listener 只负责应用效果，不会改控件值）
                HookDsl.callMethod(p, "setValue", value)
                state(context).edit().putString(KEY_LAST_APPLIED, value).apply()
                lastAppliedValue = value
                // 档位已真正生效 —— 上报给模块进程，UI 高亮同步
                reportEffect(value)
                // 杜比全景声必须配合"沉浸声"才有实际效果，切过去顺手打开；
                // 切回其它档位时，如果这个开是模块打的，就还原回去
                if (value == Config.EFFECT_DOLBY) {
                    setSpatial(context, true, reason)
                } else if (RemotePrefs.bool(context, Config.PREF_SPATIAL_RESTORE, true) &&
                    state(context).getBoolean(KEY_SPATIAL_FORCED, false)
                ) {
                    setSpatial(context, false, "restore:$reason")
                }
                HookLog.i("Cal", "$value（engine:$reason, accepted=$accepted）")
            }.onFailure {
                HookLog.e(id, "切换失败：${it.javaClass.simpleName}: ${it.message}")
            }
        }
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
        if (!RemotePrefs.bool(ctx, PrefKeys.ENABLED, true)) return
        // 走 provider 读实时值：XSharedPreferences 的缓存会让长驻进程看不到新命令
        val raw = RemotePrefs.string(ctx, "cmd_effect", "")
        if (raw.isEmpty() || raw == lastCmd) return
        lastCmd = raw
        val value = raw.substringBefore('@')
        if (!value.startsWith("spatial:")) {
            if (value !in Config.EFFECT_VALUES) return
            HookLog.i(id, "收到手动命令 → $value")
            apply(ctx, value, "manual")
            return
        }
        // 显式开/关沉浸声（不受"杜比联动"开关限制）
        val on = value.removePrefix("spatial:") == "on"
        HookLog.i(id, "收到手动命令 → 沉浸声 ${if (on) "开" else "关"}")
        main.post { setSpatial(ctx, on, "manual", manual = true) }
    }

    /**
     * 把沉浸声开关切到指定状态。
     * 只调回调不写设置——这与档位切换走的是同一条"应用认可的入口"。
     */
    /**
     * 统一切换沉浸声。
     *
     * manual=true 时忽略「杜比联动」总开关 —— 用户在模块里显式点"开/关"属于手动操作，
     * 不该被联动开关拦住（v0.5.0 只能开不能关，就是因为这里只有一个方向）。
     *
     * 同时记录"这个开是不是我们打开的"（KEY_SPATIAL_FORCED），
     * 切回其它档位时才能安全还原，不会把用户自己开的关掉。
     */
    private fun setSpatial(context: Context, on: Boolean, reason: String, manual: Boolean = false) {
        val linkEnabled = RemotePrefs.bool(context, Config.PREF_SPATIAL_WITH_DOLBY, true)
        if (!manual && !linkEnabled) {
            HookLog.i(id, "沉浸声联动已关闭（读到 linkEnabled=$linkEnabled），跳过（$reason）")
            return
        }
        val p = spatialPref
        if (p == null) {
            HookLog.w(id, "未捕获沉浸声开关 —— 请打开一次「音质音效」页面（$reason）")
            return
        }
        val current = HookDsl.callMethod(p, "isChecked") as? Boolean
        if (current == on) {
            HookLog.d(id, "沉浸声已是 $on，无需操作（$reason）")
            reportIpcSpatial(context, on)
            return
        }
        val l = spatialListener ?: HookDsl.getObjectField(p, "mOnChangeListener")
        if (l == null) {
            HookLog.w(id, "沉浸声开关没有回调，无法切换（$reason）")
            return
        }
        runCatching {
            XposedHelpers.callMethod(l, "onPreferenceChange", p, on)
            if (HookDsl.callMethod(p, "setChecked", on) == null) {
                HookDsl.callMethod(p, "setValue", on)
            }
            state(context).edit().putBoolean(KEY_SPATIAL_FORCED, on).apply()
            // 实际切换成功后立即上报，UI 高亮跟真实状态同步
            reportIpcSpatial(context, on)
            HookLog.i("Cal", "沉浸声 → $on（$reason）")
        }.onFailure {
            HookLog.e(id, "沉浸声切换失败：${it.javaClass.simpleName}: ${it.message}")
        }
    }

    private fun state(context: Context) =
        context.getSharedPreferences(STATE_FILE, Context.MODE_PRIVATE)

    private fun lastUserEffect(context: Context): String? {
        val v = state(context).getString(KEY_LAST_USER, null) ?: return null
        // 旧版本可能写入过 true/数字之类；只认合法档位
        if (v !in Config.EFFECT_VALUES || v == VALUE_NONE) {
            state(context).edit().remove(KEY_LAST_USER).apply()
            return null
        }
        return v
    }
}
