package com.hyperfix.misoundx.hook

import de.robv.android.xposed.XC_MethodHook
import com.hyperfix.misoundx.Config
import com.hyperfix.misoundx.core.HookEnv
import com.hyperfix.misoundx.core.HookLog

/**
 * 偏好层观察器（v0.3.0）——绕开"档位存在哪"的问题。
 *
 * 为什么换到这里：实测日志证明 `effect_selection` 恒为 0、其余 9 个候选键全 null，
 * 切换音效时系统设置**一个字节都没动**。目标应用的 dex 字符串里能看到真正的链路：
 *
 *   click vSoundEffectSelection → onEffectSelectionPreferenceChanged(): value
 *   → setEffect / setEffectActive / setEffectData（对 AudioEffectCenter 的反射调用）
 *
 * 也就是说：**档位是 Preference 的 UI 状态 + 服务内存态，不落 Settings**。
 * 那就直接盯 Preference 层：只要用户点了档位，`callChangeListener` / `setValue` 必然被调用。
 * 这条路径与"存哪里"无关，也不需要知道它内部类名。
 */
class PreferenceChangeHook : EffectRule {

    override val id: String = "pref"

    @Volatile
    private var engine: EffectSwitchEngine? = null

    /** 由 ModuleEntry 注入：捕获到的偏好对象与回调交给切换引擎复用 */
    fun bindEngine(e: EffectSwitchEngine) {
        engine = e
    }

    /** 只关心这些关键字，避免把全部偏好项刷进日志 */
    private val INTERESTING = listOf(
        "effect", "sound", "scenario", "mode", "spatial", "dolby", "misound", "harman", "e_s"
    )

    override fun init(classLoader: ClassLoader) {
        var hooked = 0

        // ① 通用回调：所有 androidx Preference 的变更都会经过这里
        for (base in listOf("androidx.preference.Preference", "miuix.preference.BasePreference")) {
            val clazz = HookDsl.findClass(classLoader, base) ?: continue
            val ok = HookDsl.findAndChain(clazz, "callChangeListener", Any::class.java,
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        report(param, "callChangeListener")
                    }
                })
            if (ok) hooked++
        }

        // ② 具体控件的赋值：某些实现不经过 callChangeListener
        val listClazz = HookDsl.findClass(classLoader, "androidx.preference.ListPreference")
        if (listClazz != null) {
            if (HookDsl.findAndChain(listClazz, "setValue", String::class.java,
                    object : XC_MethodHook() {
                        override fun beforeHookedMethod(param: MethodHookParam) {
                            log(param.thisObject, param.args.getOrNull(0)?.toString(), "ListPreference.setValue")
                        }
                    })) hooked++
        }

        val seekClazz = HookDsl.findClass(classLoader, "androidx.preference.SeekBarPreference")
        if (seekClazz != null) {
            if (HookDsl.findAndChain(seekClazz, "setValue", Int::class.javaPrimitiveType!!,
                    object : XC_MethodHook() {
                        override fun beforeHookedMethod(param: MethodHookParam) {
                            log(param.thisObject, param.args.getOrNull(0)?.toString(), "SeekBarPreference.setValue")
                        }
                    })) hooked++
        }

        // ③ 提前捕获：偏好挂到界面上时就记下对象，不必等用户点过才拿到
        val prefClazz = HookDsl.findClass(classLoader, "androidx.preference.Preference")
        if (prefClazz != null) {
            HookDsl.chainAllMethods(prefClazz, "onAttachedToHierarchy", object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    runCatching {
                        val p = param.thisObject ?: return
                        val key = HookDsl.callMethod(p, "getKey") as? String ?: return
                        val l = HookDsl.getObjectField(p, "mOnChangeListener")
                        when (key) {
                            Config.EFFECT_KEY -> engine?.onPreferenceTouched(key, p, l, null)
                            Config.SPATIAL_KEY -> engine?.onSpatialTouched(p, l)
                            else -> Unit
                        }
                    }.onFailure { HookLog.d(id, "attach 捕获失败：${it.javaClass.simpleName}") }
                }
            })
            hooked++

            // ④ 偏好从界面移除时立即清理引擎里的引用。
            //    Fragment 销毁后仍调用旧 listener 会抛
            //    IllegalStateException: Fragment ... not attached to a context。
            //    提前清理能少一次注定失败的尝试，也让「捕获到新入口」能立即补执行排队目标。
            val detached = HookDsl.chainAllMethods(
                prefClazz,
                "onDetachedFromHierarchy",
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        runCatching {
                            val p = param.thisObject ?: return
                            val key = HookDsl.callMethod(p, "getKey") as? String ?: return
                            when (key) {
                                Config.EFFECT_KEY -> engine?.onPreferenceDetached(p)
                                Config.SPATIAL_KEY -> engine?.onSpatialDetached(p)
                                else -> Unit
                            }
                        }.onFailure { HookLog.d(id, "detach 清理失败：${it.javaClass.simpleName}") }
                    }
                }
            )
            if (detached > 0) HookLog.d(id, "偏好 detach 监听已就绪")
        }

        if (hooked == 0) {
            HookLog.e(id, "偏好观察器 0 个入口 —— 该应用可能不是 androidx.preference 实现")
        } else {
            HookLog.i(id, "偏好观察器就绪：$hooked 个入口")
        }
    }

    private fun report(param: XC_MethodHook.MethodHookParam, how: String) {
        runCatching {
            val value = param.args.getOrNull(0)?.toString() ?: "null"
            log(param.thisObject, value, how)
        }.onFailure { HookLog.w(id, "回调异常：${it.javaClass.simpleName}") }
    }

    private fun log(pref: Any?, value: String?, how: String) {
        // 引擎自己调用 listener / setValue / setChecked 时产生的回调：
        // 不能当作用户手动切换（否则会被写进 last_user_effect，污染记忆）
        if (engine?.isSelfCall() == true) {
            HookLog.d(id, "忽略模块自触发事件（$how）")
            return
        }
        val key = HookDsl.callMethod(pref, "getKey") as? String
        if (key.isNullOrEmpty()) {
            // 拿不到 key 就把全类名记下来，用于反查容器
            HookLog.d(id, "${pref?.javaClass?.name} → $value（$how，无 key）")
            return
        }
        val lower = key.lowercase()
        val interesting = INTERESTING.any { lower.contains(it) }
        if (!interesting) {
            HookLog.d(id, "$key → $value（$how）")
            return
        }
        // 关键区分：只有音效档位键才进 Cal、才捕获回调。
        // v0.4.0 就是在这里把 spatial_audio_switch 的 Boolean 监听器抓成了档位监听器，
        // 于是记住了 "true" 并在切换时抛 ClassCastException。
        if (!LiveConfig.enabled(HookEnv.context())) return

        if (key != Config.EFFECT_KEY) {
            // 沉浸声开关：单独捕获，切杜比时要用它
            if (key == Config.SPATIAL_KEY && pref != null) {
                engine?.onSpatialTouched(pref, HookDsl.getObjectField(pref, "mOnChangeListener"))
            }
            // 用户在目标应用里直接拨沉浸声时，也要把新值推给主页高亮
            if (key == Config.SPATIAL_KEY) engine?.reportSpatialValue(value)
            HookLog.i("Pref", "$key → $value（$how）")
            return
        }

        HookLog.i("Cal", "$key → $value（$how）")
        HookEnv.context()?.let { HookLog.heartbeat(it, "cal:$key→$value") }

        if (pref != null) {
            val changeListener = HookDsl.getObjectField(pref, "mOnChangeListener")
            // 来源判定：callChangeListener 属于"用户确认选择"路径；
            // ListPreference.setValue 多为应用代码回写（含异步回写），不能记成用户偏好
            val fromUser = how == "callChangeListener"
            engine?.onPreferenceTouched(key, pref, changeListener, value, fromUser)
            if (changeListener == null) HookLog.d(id, "未取到 mOnChangeListener（字段名可能变化）")
        }
    }
}
