package com.hyperfix.misoundx.core

import android.content.Context
import com.hyperfix.misoundx.Config
import java.io.File
import java.util.ArrayDeque
import java.util.concurrent.CopyOnWriteArrayList

/**
 * 模块进程内的日志仓库：内存环形缓冲 + 文件落盘 + 变更通知。
 *
 * 心跳额外**持久化**到 SharedPreferences —— 否则模块进程被系统回收再打开，
 * UI 会丢掉"上次注入时间"，从而把"已注入但暂时没事件"误报成"未检测到注入"。
 */
object LogRepo {

    private const val FILE_SOFT_LIMIT = 256 * 1024
    private const val BEAT_PREFS = "hyperfix_beat"
    private const val KEY_BEAT_AT = "beat_at"
    private const val KEY_BEAT_PAYLOAD = "beat_payload"
    private const val KEY_BEAT_PROC = "beat_proc"
    private const val KEY_EFFECT = "current_effect"
    private const val KEY_EFFECT_AT = "effect_at"
    private const val KEY_SPATIAL = "current_spatial"
    private const val KEY_SPATIAL_AT = "spatial_at"
    private const val KEY_HOOK_DIAG = "hook_diag"
    private const val KEY_HOOK_READY = "hook_ready"
    private const val KEY_HOOK_DIAG_AT = "hook_diag_at"

    private val lock = Any()
    private val lines = ArrayDeque<LogEntry>()
    private val listeners = CopyOnWriteArrayList<() -> Unit>()
    private var file: File? = null

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var lastBeatAt = 0L

    @Volatile
    private var lastBeatPayload = ""

    @Volatile
    private var lastBeatProcess = ""

    /** 当前实际档位（Hook 侧上报），空串表示未知 */
    @Volatile
    private var currentEffect = ""

    @Volatile
    private var currentEffectAt = 0L

    /** 沉浸声实际开关（Hook 侧上报）；null 表示尚未收到 */
    @Volatile
    private var spatialOn: Boolean? = null

    @Volatile
    private var spatialOnAt = 0L

    /** Hook 侧实际读到的「详细日志」开关值；null 表示尚未收到上报 */
    @Volatile
    private var hookDiag: Boolean? = null

    @Volatile
    private var hookDiagAt = 0L

    /** Hook 侧切换入口（pref/listener）是否就绪；null 表示尚未上报 */
    @Volatile
    private var hookReady: Boolean? = null

    fun attach(context: Context) {
        val base = context.applicationContext ?: context
        appContext = base
        if (file == null) {
            synchronized(lock) {
                if (file == null) {
                    val f = File(base.filesDir, Config.LOG_FILE_NAME)
                    file = f
                    runCatching {
                        if (f.exists()) {
                            f.readLines().forEach { line -> LogEntry.fromRecord(line)?.let { lines.addLast(it) } }
                        }
                    }
                    while (lines.size > Config.MAX_LOG_LINES) lines.removeFirst()
                }
            }
        }
        restoreBeat(base)
    }

    fun append(entry: LogEntry) {
        // 终极闸门：任何来源的 D 行，只要详细日志关闭就不入仓库。
        // 上游已有 HookLog.d / LogRepo.d / LogProvider 三道闸门，这里是最后一道 ——
        // 防止将来新增的调用点直写 append 又把 D 行带进日志页。
        val ctx = appContext
        if (entry.level == "D" && ctx != null && !Prefs.isDiagnosticEnabled(ctx)) return
        synchronized(lock) {
            lines.addLast(entry)
            while (lines.size > Config.MAX_LOG_LINES) lines.removeFirst()
            val f = file
            if (f != null) {
                runCatching {
                    f.appendText(entry.toRecord() + "\n")
                    if (f.length() > FILE_SOFT_LIMIT) rewrite(f)
                }
            }
        }
        notifyListeners()
    }

    fun snapshot(): List<LogEntry> = synchronized(lock) { lines.toList() }

    fun heartbeat(payload: String, proc: String = "") {
        lastBeatAt = System.currentTimeMillis()
        lastBeatPayload = payload
        if (proc.isNotEmpty()) lastBeatProcess = proc
        val ctx = appContext ?: return
        runCatching {
            ctx.getSharedPreferences(BEAT_PREFS, Context.MODE_PRIVATE).edit()
                .putLong(KEY_BEAT_AT, lastBeatAt)
                .putString(KEY_BEAT_PAYLOAD, lastBeatPayload)
                .putString(KEY_BEAT_PROC, lastBeatProcess)
                .commit()
        }
    }

    /** 距离上次心跳的毫秒数，-1 表示从未收到（含持久记录） */
    fun heartbeatAge(): Long = if (lastBeatAt == 0L) -1L else System.currentTimeMillis() - lastBeatAt

    fun heartbeatPayload(): String = lastBeatPayload

    fun heartbeatProcess(): String = lastBeatProcess

    /**
     * 记录"当前实际档位"（由 Hook 侧通过 provider 上报）。
     *
     * 与心跳一样持久化：模块进程被回收后重新打开，UI 仍能显示上次已知档位，
     * 而不是退化成"三个按钮都不高亮"。
     */
    fun setCurrentEffect(value: String) {
        if (value.isEmpty() || value == currentEffect) return
        currentEffect = value
        currentEffectAt = System.currentTimeMillis()
        val ctx = appContext ?: return
        runCatching {
            ctx.getSharedPreferences(BEAT_PREFS, Context.MODE_PRIVATE).edit()
                .putString(KEY_EFFECT, value)
                .putLong(KEY_EFFECT_AT, currentEffectAt)
                .commit()
        }
        notifyListeners()
    }

    /** 当前实际档位；空串表示未知（从未收到上报） */
    fun currentEffect(): String = currentEffect

    /** 上次档位上报的时间；0 表示从未收到 */
    fun currentEffectAt(): Long = currentEffectAt

    /**
     * 记录沉浸声实际开关（由 Hook 侧通过 provider 上报）。
     * 与档位一样持久化，模块进程重建后仍能正确高亮。
     */
    fun setSpatialOn(on: Boolean) {
        if (spatialOn == on) return
        spatialOn = on
        spatialOnAt = System.currentTimeMillis()
        val ctx = appContext ?: return
        runCatching {
            ctx.getSharedPreferences(BEAT_PREFS, Context.MODE_PRIVATE).edit()
                .putString(KEY_SPATIAL, if (on) "on" else "off")
                .putLong(KEY_SPATIAL_AT, spatialOnAt)
                .commit()
        }
        notifyListeners()
    }

    /** 沉浸声实际开关；null 表示未知 */
    fun spatialOn(): Boolean? = spatialOn

    /** 上次沉浸声上报的时间；0 表示从未收到 */
    fun spatialOnAt(): Long = spatialOnAt

    /**
     * 记录 Hook 侧**实际读到**的「详细日志」开关值（由 provider 上报）。
     *
     * 用途：UI 在「详细日志」行显示"Hook 侧实际：开/关"。
     * 开关拨了之后是否真的生效，从这里一眼可见 —— 不必再靠"日志有没有变多"猜。
     *
     * null 表示尚未收到任何上报（Hook 侧还没跑过、或通道不通）。
     */
    fun setHookDiag(enabled: Boolean) {
        if (hookDiag == enabled) return
        hookDiag = enabled
        hookDiagAt = System.currentTimeMillis()
        // 持久化：Hook 侧用 lastReportedDiag 去重，模块进程重建后不会重发同一值。
        // 不落盘的话设置页会一直显示「Hook 侧：未连接」，用户无法确认开关是否生效。
        val ctx = appContext
        if (ctx != null) {
            runCatching {
                ctx.getSharedPreferences(BEAT_PREFS, Context.MODE_PRIVATE).edit()
                    .putBoolean(KEY_HOOK_DIAG, enabled)
                    .putLong(KEY_HOOK_DIAG_AT, hookDiagAt)
                    .commit()
            }
        }
        notifyListeners()
    }

    /** Hook 侧实际读到的诊断开关值；null 表示未知 */
    fun hookDiag(): Boolean? = hookDiag

    /** 上次诊断值上报时间；0 表示从未收到 */
    fun hookDiagAt(): Long = hookDiagAt

    /**
     * 记录 Hook 侧"切换入口是否就绪"（由 provider 上报）。
     * 用于主页状态卡显示「切换入口：就绪/未就绪」，并持久化供模块进程重建后恢复。
     */
    fun setHookReady(ready: Boolean) {
        if (hookReady == ready) return
        hookReady = ready
        val ctx = appContext
        if (ctx != null) {
            runCatching {
                ctx.getSharedPreferences(BEAT_PREFS, Context.MODE_PRIVATE).edit()
                    .putBoolean(KEY_HOOK_READY, ready)
                    .commit()
            }
        }
        notifyListeners()
    }

    /** 切换入口是否就绪；null 表示尚未收到上报 */
    fun hookReady(): Boolean? = hookReady

    fun addListener(listener: () -> Unit) {
        listeners.addIfAbsent(listener)
    }

    fun removeListener(listener: () -> Unit) {
        listeners.remove(listener)
    }

    private fun restoreBeat(context: Context) {
        runCatching {
            val sp = context.getSharedPreferences(BEAT_PREFS, Context.MODE_PRIVATE)
            // 沉浸声单独恢复，不受"心跳 + 档位已就绪"的提前返回影响
            if (spatialOn == null) {
                val v = sp.getString(KEY_SPATIAL, null)
                if (v == "on" || v == "off") {
                    spatialOn = v == "on"
                    spatialOnAt = sp.getLong(KEY_SPATIAL_AT, 0L)
                }
            }
            // 同理恢复 Hook 侧详细日志的实际值，避免设置页一直显示「未连接」
            if (hookDiag == null && sp.contains(KEY_HOOK_DIAG)) {
                hookDiag = sp.getBoolean(KEY_HOOK_DIAG, false)
                hookDiagAt = sp.getLong(KEY_HOOK_DIAG_AT, 0L)
            }
            if (hookReady == null && sp.contains(KEY_HOOK_READY)) {
                hookReady = sp.getBoolean(KEY_HOOK_READY, false)
            }
        }
        if (lastBeatAt != 0L && currentEffect.isNotEmpty()) return
        runCatching {
            val sp = context.getSharedPreferences(BEAT_PREFS, Context.MODE_PRIVATE)
            if (lastBeatAt == 0L) {
                val at = sp.getLong(KEY_BEAT_AT, 0L)
                if (at > 0L) {
                    lastBeatAt = at
                    lastBeatPayload = sp.getString(KEY_BEAT_PAYLOAD, "").orEmpty()
                    lastBeatProcess = sp.getString(KEY_BEAT_PROC, "").orEmpty()
                }
            }
            if (currentEffect.isEmpty()) {
                currentEffect = sp.getString(KEY_EFFECT, "").orEmpty()
                currentEffectAt = sp.getLong(KEY_EFFECT_AT, 0L)
            }
        }
    }

    private fun rewrite(f: File) {
        val tail = synchronized(lock) { lines.toList() }
        f.writeText(tail.joinToString("\n") { it.toRecord() })
    }

    private fun notifyListeners() {
        listeners.forEach { l -> runCatching { l() } }
    }
}
