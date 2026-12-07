package com.hyperfix.misoundx.hook

import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import de.robv.android.xposed.XC_MethodHook
import com.hyperfix.misoundx.Config
import com.hyperfix.misoundx.core.HookEnv
import com.hyperfix.misoundx.core.HookLog

/**
 * 音效值观察器 v0.2.2 —— 采集通道彻底换掉。
 *
 * 前两版都失败，原因值得记下来：
 *  - v0.2.0：只 hook `putString/putInt/putLong`，漏掉 `*ForUser`；0 个 hook 时还静默；
 *  - v0.2.1：改成轮询，但**只盯 `effect_selection` 一个键**。小米 14 / OS4 上
 *    切「小米音效 / 杜比」写的很可能不是它（更像 `misound_effect` / `dolby_effect`），
 *    值从头到尾没变，自然一条记录都没有。
 *
 * 本版三条硬改动：
 *  1. **ContentObserver 为主**：按「键 × 命名空间」精确注册（30 个 URI），
 *     不管谁写的（目标应用 / system_server / shell），值变了就回调；
 *  2. **全家族监听**：`Config.EFFECT_KEYS` 里 10 个候选键全盯，谁变记谁；
 *  3. 启动时打一次**完整快照**，哪些键存在、当前值是多少，一目了然。
 *
 * 写入拦截保留为快通道（可精确到"哪个方法写的"），不作为唯一依据。
 */
class EffectWriteObserver : EffectRule {

    override val id: String = "observer"

    private companion object {
        const val EXTRA_OLD = "misoundx_old"
        val METHODS = listOf(
            "putString", "putInt", "putLong",
            "putStringForUser", "putIntForUser", "putLongForUser"
        )
        val TARGETS = listOf(
            "android.provider.Settings\$System",
            "android.provider.Settings\$Secure",
            "android.provider.Settings\$Global"
        )
        val NAMESPACES = listOf("system", "secure", "global")
    }

    private val uiHandler = Handler(Looper.getMainLooper())
    private val observers = mutableListOf<ContentObserver>()

    /** key → "ns=value"，用于比较最近值 */
    @Volatile
    private var baseline: Map<String, String?> = emptyMap()

    @Volatile
    private var attached = false

    override fun init(classLoader: ClassLoader) {
        var hooked = 0
        for (target in TARGETS) {
            val clazz = HookDsl.findClass(classLoader, target) ?: continue
            val ns = when {
                target.contains("Secure") -> "secure"
                target.contains("Global") -> "global"
                else -> "system"
            }
            for (method in METHODS) {
                hooked += HookDsl.chainAllMethods(clazz, method, object : XC_MethodHook() {

                    override fun beforeHookedMethod(param: MethodHookParam) {
                        runCatching {
                            val key = param.args.getOrNull(1) as? String ?: return
                            if (key !in Config.EFFECT_KEYS) return
                            val ctx = HookEnv.context() ?: return
                            param.setObjectExtra(EXTRA_OLD, readOne(ctx, key, ns))
                        }
                    }

                    override fun afterHookedMethod(param: MethodHookParam) {
                        runCatching {
                            val key = param.args.getOrNull(1) as? String ?: return
                            if (key !in Config.EFFECT_KEYS) return
                            val ctx = HookEnv.context() ?: return
                            if (!LiveConfig.enabled(ctx)) return
                            val old = param.getObjectExtra(EXTRA_OLD) as? String ?: "?"
                            val now = readOne(ctx, key, ns) ?: "null"
                            if (old == now) return
                            baseline = baseline + (key to "$ns=$now")
                            HookLog.i("Cal", "$key $old → $now [$ns]（write:$method）")
                        }
                    }
                })
            }
        }
        HookLog.i(id, if (hooked > 0) "写入拦截：$hooked 个入口" else "写入拦截 0 个入口（交给观察者）")
    }

    /**
     * 拿到 Context 后立刻注册。挂 Application 阶段而不是设置页阶段 ——
     * 用户可能从控制中心/蓝牙设置里切音效，那时设置页根本没打开。
     */
    fun attach(context: Context) {
        if (attached) return
        attached = true
        runCatching {
            baseline = snapshot(context)
            HookLog.i("Snap", "候选键快照：" + baseline.entries.joinToString(" | ") { "${it.key}=${it.value ?: "null"}" })

            var ok = 0
            for (key in Config.EFFECT_KEYS) {
                for (ns in NAMESPACES) {
                    val uri = runCatching { uriFor(ns, key) }.getOrNull() ?: continue
                    if (register(context, uri, key, ns)) ok++
                }
            }
            HookLog.i(id, "设置监听已注册：$ok 个 URI（${Config.EFFECT_KEYS.size} 键 × ${NAMESPACES.size} 命名空间）")
        }.onFailure { HookLog.e(id, "注册监听失败：${it.javaClass.simpleName}: ${it.message}") }
    }

    fun detach() {
        if (!attached) return
        attached = false
        val cr = HookEnv.context()?.contentResolver
        observers.forEach { o -> runCatching { cr?.unregisterContentObserver(o) } }
        observers.clear()
    }

    private fun uriFor(ns: String, key: String) = when (ns) {
        "secure" -> Settings.Secure.getUriFor(key)
        "global" -> Settings.Global.getUriFor(key)
        else -> Settings.System.getUriFor(key)
    }

    private fun register(context: Context, uri: android.net.Uri, key: String, ns: String): Boolean =
        runCatching {
            val observer = object : ContentObserver(uiHandler) {
                override fun onChange(selfChange: Boolean) {
                    runCatching { onKeyChanged(context, key, ns) }
                }
            }
            context.contentResolver.registerContentObserver(uri, false, observer)
            observers.add(observer)
            true
        }.getOrElse {
            HookLog.w(id, "注册 $uri 失败：${it.javaClass.simpleName}")
            false
        }

    private fun onKeyChanged(context: Context, key: String, ns: String) {
        val now = readOne(context, key, ns) ?: return
        val oldRaw = baseline[key]
        val newRaw = "$ns=$now"
        if (oldRaw == newRaw) return
        baseline = baseline + (key to newRaw)
        val oldValue = oldRaw?.substringAfter("=", "?") ?: "?"
        HookLog.i("Cal", "$key $oldValue → $now [$ns]（observer）")
    }

    /** 一次读全部候选键，格式 "ns=value" */
    private fun snapshot(context: Context): Map<String, String?> {
        val map = LinkedHashMap<String, String?>()
        for (key in Config.EFFECT_KEYS) {
            var found: String? = null
            for (ns in NAMESPACES) {
                val v = readOne(context, key, ns) ?: continue
                found = "$ns=$v"
                break
            }
            map[key] = found
        }
        return map
    }

    private fun readOne(context: Context, key: String, ns: String): String? = runCatching {
        when (ns) {
            "secure" -> Settings.Secure.getString(context.contentResolver, key)
            "global" -> Settings.Global.getString(context.contentResolver, key)
            else -> Settings.System.getString(context.contentResolver, key)
        }
    }.getOrNull()
}
