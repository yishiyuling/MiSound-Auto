package com.hyperfix.misoundx

import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.callbacks.XC_LoadPackage
import com.hyperfix.misoundx.core.HookLog
import com.hyperfix.misoundx.core.PrefKeys
import com.hyperfix.misoundx.core.RemotePrefs
import com.hyperfix.misoundx.hook.AppInitHook
import com.hyperfix.misoundx.hook.RuleHost
import com.hyperfix.misoundx.hook.EffectSwitchEngine
import com.hyperfix.misoundx.hook.EffectWriteObserver
import com.hyperfix.misoundx.hook.PreferenceChangeHook
import com.hyperfix.misoundx.hook.SettingsActivityProbe

/**
 * MiSoundX 入口（assets/xposed_init 登记的就是这个类）。
 *
 * P0 阶段的职责边界：
 *  - 过滤目标包；
 *  - 装 Context 钩子（心跳来源）；
 *  - 装一条只读探针规则（验证 hook 点与设置键是否成立）。
 *
 * 真正的音效切换规则在 P2 接入，不在这里堆逻辑。
 */
class ModuleEntry : IXposedHookLoadPackage {

    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        if (lpparam.packageName !in Config.TARGET_PACKAGES) return

        val proc = lpparam.processName ?: lpparam.packageName
        try {
            HookLog.init(lpparam.packageName, proc)
            HookLog.i("Entry", "MiSound Auto v${Config.VERSION} 加载：$proc")

            val host = RuleHost(lpparam)
            val probe = SettingsActivityProbe()
            val observer = EffectWriteObserver()
            val prefHook = PreferenceChangeHook()
            val engine = EffectSwitchEngine()

            probe.bindObserver(observer)
            prefHook.bindEngine(engine)
            AppInitHook.bindProbe(probe)
            AppInitHook.bindObserver(observer)
            AppInitHook.bindEngine(engine)
            AppInitHook.install(lpparam.classLoader!!)
            // 总开关关闭时连只读探针也不装，符合 UI 上"关闭后所有规则停止工作"的承诺
            val master = RemotePrefs.bool(PrefKeys.ENABLED, true)
            host.install(probe, master && RemotePrefs.bool("rule_probe", true))
            host.install(observer, master && RemotePrefs.bool("rule_observer", true))
            host.install(prefHook, master && RemotePrefs.bool("rule_pref", true))
            host.install(engine, master && RemotePrefs.bool("rule_engine", true))
            host.install(prefHook, master && RemotePrefs.bool("rule_pref", true))
            host.install(engine, master && RemotePrefs.bool("rule_engine", true))

            HookLog.heartbeat(null, "loaded:" + host.installedRules().joinToString("+"))
        } catch (t: Throwable) {
            // 兜底：模块自身失败也不影响目标应用启动
            val detail = "${t.javaClass.name}: ${t.message}"
            runCatching { HookLog.e("Entry", "装载失败 $detail") }
            runCatching {
                XposedBridge.log("[${Config.LOG_TAG}] 装载失败 $detail")
                t.stackTrace.take(8).forEach { XposedBridge.log("[${Config.LOG_TAG}]   at $it") }
            }
        }
    }
}
