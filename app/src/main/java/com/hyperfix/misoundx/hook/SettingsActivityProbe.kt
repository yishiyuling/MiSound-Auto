package com.hyperfix.misoundx.hook

import android.content.Context
import android.provider.Settings
import de.robv.android.xposed.XC_MethodHook
import com.hyperfix.misoundx.Config
import com.hyperfix.misoundx.core.HookEnv
import com.hyperfix.misoundx.core.HookLog

/**
 * P0 自检规则：不做任何修改，只验证"能不能挂上、能不能读到"，为 P1/P2 提供基线。
 *
 * 验证三件事：
 *  1. 目标 Activity 能被找到并 hook 到（证明类名/方法名在当前 OS 版本成立）；
 *  2. 目标进程里能读 `Settings.*` 的音效键（证明 P2 的输入通路可用）；
 *  3. 每次进入设置页都记一条带设备信息的日志（证明 Context 与设备 API 可用）。
 *
 * 它的存在意义：如果 P0 只装"空壳"，出问题时无法区分是注入失败还是 hook 点错了。
 */
class SettingsActivityProbe : EffectRule {

    override val id: String = "probe"

    @Volatile
    private var observer: EffectWriteObserver? = null

    @Volatile
    private var engine: EffectSwitchEngine? = null

    /** 由 ModuleEntry 注入，用来在设置页前台时开启值轮询 */
    fun bindObserver(o: EffectWriteObserver) {
        observer = o
    }

    /** 由 ModuleEntry 注入：设置页回到前台时补执行排队中的切换目标 */
    fun bindEngine(e: EffectSwitchEngine) {
        engine = e
    }

    override fun init(classLoader: ClassLoader) {
        val clazz = HookDsl.findClass(
            classLoader,
            Config.TARGET_MAIN_ACTIVITY,
            // 兜底候选：不同版本可能改了包路径
            "com.miui.misound.SettingsActivity",
            "com.miui.misound.HeadsetSettingsActivity"
        ) ?: return

        var hooked = 0
        for (method in listOf("onCreate", "onResume", "onPause")) {
            hooked += HookDsl.chainAllMethods(clazz, method, object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    runCatching {
                        val ctx = param.thisObject as? Context ?: HookEnv.context() ?: return
                        if (method == "onPause") return
                        report(ctx, "activity:$method")
                        // 观察者在 Application 阶段已注册；这里只补一次快照，便于对照
                        observer?.attach(ctx)
                        // 回到设置页即视为入口恢复：无论是否首次捕获都补执行排队目标
                        if (method == "onResume") engine?.onSettingsResumed()
                    }.onFailure {
                        HookLog.w(id, "回调异常：${it.javaClass.simpleName}")
                    }
                }
            })
        }
        HookLog.i(id, "设置页探针已安装（${clazz.name}，$hooked 个方法）")
        if (hooked == 0) HookLog.w(id, "未挂到 onCreate/onResume，可能类已改名")
    }

    /** 打印设备 + 三个候选键的实际值；不写任何东西 */
    fun report(context: Context, reason: String) {
        val devices = AudioProbe.describeOutputs(context)
        val values = Config.EFFECT_KEYS.joinToString(", ") { key ->
            val v = runCatching { Settings.System.getString(context.contentResolver, key) }.getOrNull()
                ?: runCatching { Settings.Secure.getString(context.contentResolver, key) }.getOrNull()
            "$key=${v ?: "null"}"
        }
        HookLog.i(id, "设备=[$devices] $values （$reason）")
    }
}
