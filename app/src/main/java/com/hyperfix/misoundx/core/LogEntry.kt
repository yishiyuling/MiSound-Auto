package com.hyperfix.misoundx.core

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 一条日志。时间用毫秒存，展示时格式化，避免跨进程时区/格式不一致。 */
data class LogEntry(
    val time: Long,
    val level: String,
    val tag: String,
    val msg: String,
    val proc: String = ""
) {
    fun render(): String {
        val head = "${stamp(time)} $level/$tag"
        val body = if (proc.isEmpty()) msg else "$msg  «$proc»"
        return "$head  $body"
    }

    /** 落盘格式：time|level|tag|proc|msg（msg 里的 | 不会被截断，限 5 段） */
    fun toRecord(): String = "$time|$level|$tag|$proc|${msg.replace('\n', ' ')}"

    companion object {
        private val FORMAT = SimpleDateFormat("HH:mm:ss", Locale.US)

        fun stamp(time: Long): String = synchronized(FORMAT) { FORMAT.format(Date(time)) }

        fun fromRecord(line: String): LogEntry? {
            val parts = line.split('|', limit = 5)
            if (parts.size < 5) return null
            return runCatching {
                LogEntry(parts[0].toLong(), parts[1], parts[2], parts[4], parts[3])
            }.getOrNull()
        }
    }
}
