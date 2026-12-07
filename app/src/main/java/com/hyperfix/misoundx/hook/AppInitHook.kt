package com.hyperfix.misoundx.hook

import android.content.Context
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import com.hyperfix.misoundx.Config
import com.hyperfix.misoundx.core.HookEnv
import com.hyperfix.misoundx.core.HookLog
import com.hyperfix.misoundx.core.RemotePrefs

/**
 * 尽早拿到目标应用 Context 并发出第一次心跳。
 *
 * 为什么必须有：handleLoadPackage 发生在 Application 创建之前，此时拿不到 Context，
 * 心跳发不出去 —— UI 就只能显示「未检测到注入」，哪怕 hook 全部装好了。
 *
 * 只挂**目标应用自己的 Application**（不是 system_server、不是框架启动链），
 * 因此不需要系统级注入能力。
 */
object AppInitHook {

    @Volatile
    private var announced = false

    @Volatile
    private var lastBeatAt = 0L

    @Volatile
    private var probe: SettingsActivityProbe? = null

    @Volatile
    private var observer: EffectWriteObserver? = null

    fun bindProbe(rule: SettingsActivityProbe) {
        probe = rule
    }

    fun bindObserver(rule: EffectWriteObserver) {
        observer = rule
    }

    @Volatile
    private var engine: EffectSwitchEngine? = null

    fun bindEngine(rule: EffectSwitchEngine) {
        engine = rule
    }

    fun install(classLoader: ClassLoader) {
        val clazz = HookDsl.findClass(classLoader, Config.APP_APPLICATION_CLASS) ?: run {
            HookLog.w("Init", "未找到 ${Config.APP_APPLICATION_CLASS}，等事件触发再取 Context")
            return
        }

        val callback = object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                runCatching { handle(param) }
                    .onFailure { HookLog.w("Init", "取 Context 异常：${it.javaClass.simpleName}") }
            }
        }

        var hooked = 0
        for (method in Config.APP_CONTEXT_METHODS) {
            hooked += hookInHierarchy(clazz, method, callback)
        }
        HookLog.i("Init", if (hooked > 0) "应用侧 Context 入口就绪（$hooked 个）" else "未挂到 Context 入口")
    }

    /** hookAllMethods 只匹配本类声明的方法，attachBaseContext 往往在父类，需沿继承链找 */
    private fun hookInHierarchy(clazz: Class<*>, method: String, callback: XC_MethodHook): Int {
        var cursor: Class<*>? = clazz
        var depth = 0
        while (cursor != null && depth < 6) {
            val n = runCatching { XposedBridge.hookAllMethods(cursor, method, callback).size }.getOrDefault(0)
            if (n > 0) return n
            cursor = cursor.superclass
            depth++
        }
        return 0
    }

    private fun handle(param: XC_MethodHook.MethodHookParam) {
        val context = (param.args.getOrNull(0) as? Context) ?: (param.thisObject as? Context) ?: HookEnv.context()
        if (context == null) {
            HookLog.w("Init", "回调里没取到 Context")
            return
        }
        HookEnv.attach(context)

        if (!announced) {
            announced = true
            HookLog.i("Init", "已取得目标应用 Context，注入链路打通")
            runCatching { RemotePrefs.reload() }
            // 首次拿到 Context：打基线快照 + 注册设置监听（后者是校准记录的唯一可靠来源）
            runCatching { probe?.report(context, "app-init") }
            runCatching { observer?.attach(context) }
            runCatching { engine?.attach(context) }
        }
        heartbeat(context, "app-init")
    }

    private fun heartbeat(context: Context, payload: String) {
        val now = System.currentTimeMillis()
        if (now - lastBeatAt < Config.HEARTBEAT_MIN_INTERVAL_MS) return
        lastBeatAt = now
        HookLog.heartbeat(context, payload)
    }
}
