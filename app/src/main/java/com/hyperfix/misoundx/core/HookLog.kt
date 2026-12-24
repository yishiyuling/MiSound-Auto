package com.hyperfix.misoundx.core

import de.robv.android.xposed.XposedBridge
import com.hyperfix.misoundx.Config
import com.hyperfix.misoundx.hook.LiveConfig

/**
 * Hook 侧日志：三路输出
 *  1. Xposed 日志（adb logcat 可见，tag 固定）；
 *  2. 跨进程送到模块 UI（失败不影响业务）；
 *  3. 相同内容 300ms 内去重，避免音频设备回调刷屏。
 *
 * 注意：这里绝不能抛出异常 —— 它在目标应用的线程上执行。
 */
object HookLog {

    private var proc = ""
    private val dedupeLock = Any()
    private var lastLine = ""
    private var lastTime = 0L

    fun init(packageName: String, processName: String) {
        proc = processName.ifEmpty { packageName }
    }

    fun processName(): String = proc

    fun i(tag: String, msg: String) = emit("I", tag, msg)

    fun w(tag: String, msg: String) = emit("W", tag, msg)

    fun e(tag: String, msg: String) = emit("E", tag, msg)

    /**
     * 无条件输出，**不受详细日志开关约束**。
     *
     * 用于报告"详细日志开关自身的状态变化"和"配置不可读已按关闭处理" ——
     * 这些是例外：若也被开关拦住，用户就永远无法确认开关到底有没有生效。
     *
     * 用 I 级（普通日志）而不是 D 级，因此关闭详细日志时它照样出现，
     * 便于用户明确看到"已关闭 → 不再有 D 级日志"。
     */
    fun always(tag: String, msg: String) = emit("I", tag, msg)

    /**
     * 仅当"详细日志"打开、且模块总开关没关时输出（**目标应用进程**的 D 行闸门）。
     *
     * v0.6.0 之前这里读的是 XSharedPreferences 的缓存值，
     * 所以 UI 上关掉详细日志后目标进程照样刷 D 级日志 —— 开关形同虚设。
     * 现在走 LiveConfig（provider 实时值，TTL=0）。
     *
     * 注意：模块 UI 进程不走这里，它的 D 行必须走 [LogRepo.d]；
     * 仓库入口 [LogProvider.call] 还会再兜底拦一道。两处缺一都会出现
     * "开关关了但仍冒 D 行"的假象。
     */
    fun d(tag: String, msg: String) {
        // 一次刷新读同一轮快照；TTL=0，开关拨动后立即生效，关闭后不再产生 D 级行
        if (!LiveConfig.detailAllowed(HookEnv.context())) return
        emit("D", tag, msg)
    }

    private fun emit(level: String, tag: String, msg: String) {
        try {
            val now = System.currentTimeMillis()
            val line = "$level/$tag: $msg"
            val duplicate = synchronized(dedupeLock) {
                if (line == lastLine && now - lastTime < 300L) {
                    true
                } else {
                    lastLine = line
                    lastTime = now
                    false
                }
            }
            if (duplicate) return

            if (Config.MIRROR_TO_XPOSED_LOG) {
                runCatching { XposedBridge.log("[${Config.LOG_TAG}][$proc] $line") }
            }
            Ipc.append(HookEnv.context(), level, tag, msg, proc)
        } catch (t: Throwable) {
            // 日志系统自身出错时静默，避免拖垮目标应用
        }
    }

    fun heartbeat(context: android.content.Context?, payload: String) {
        Ipc.heartbeat(context ?: HookEnv.context(), payload)
    }
}
