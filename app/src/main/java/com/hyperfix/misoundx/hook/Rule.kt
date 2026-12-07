package com.hyperfix.misoundx.hook

import de.robv.android.xposed.callbacks.XC_LoadPackage
import com.hyperfix.misoundx.core.HookLog
import com.hyperfix.misoundx.core.RemotePrefs

/**
 * 规则契约 —— 对应 HyperCeiler 的 `x4` + `a5.initHook(rule, enabled)`。
 *
 * 生命周期极简：构造 → [init] 安装 hook → 之后全靠回调驱动。
 * 这样每条规则都可以单独开关、单独失败、单独测试。
 */
interface EffectRule {

    /** 规则标识，同时用作偏好键后缀与日志 tag */
    val id: String

    /** 安装本规则需要的所有 hook。允许抛异常，由 RuleHost 捕获 */
    fun init(classLoader: ClassLoader)
}

/**
 * 规则宿主 —— 对应 `a5.initHook(Lx4;Z)`。
 *
 * 与 HyperCeiler 的差异：这里读的是模块自己的偏好（XSharedPreferences），
 * 而不是宿主应用的 `f60.e(key, def)`，因此规则可以独立发布、独立测试。
 */
class RuleHost(private val lpparam: XC_LoadPackage.LoadPackageParam) {

    private val installed = LinkedHashSet<String>()

    fun install(rule: EffectRule, enabled: Boolean) {
        if (!installed.add(rule.id)) {
            HookLog.w("Host", "规则 ${rule.id} 重复安装，已忽略")
            return
        }
        if (!enabled) {
            HookLog.i("Host", "规则 ${rule.id} 未启用，跳过")
            return
        }
        val ok = runCatching { rule.init(lpparam.classLoader!!) }
        if (ok.isSuccess) {
            HookLog.i("Host", "规则 ${rule.id} 已装载")
        } else {
            val e = ok.exceptionOrNull()
            HookLog.e("Host", "规则 ${rule.id} 装载失败：${e?.javaClass?.simpleName}: ${e?.message}")
        }
    }

    /** 当前已装载的规则 id，用于心跳上报与自检 */
    fun installedRules(): List<String> = installed.toList()

    companion object {
        /** 规则开关：P0 只有总开关，P3 起按 id 细分 */
        fun isRuleEnabled(id: String, default: Boolean = true): Boolean =
            RemotePrefs.bool("rule_$id", default)
    }
}
