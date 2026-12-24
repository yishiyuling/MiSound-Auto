package com.hyperfix.misoundx.hook

import com.hyperfix.misoundx.Config

/**
 * 纯逻辑策略（无 Android 依赖）：从 EffectSwitchEngine 抽出的目标归一化、
 * 闸门窗口、重试延迟与沉浸声联动判定，便于 JVM 单元测试。
 */
object EffectPolicy {

    sealed class Normalized {
        data class Apply(val value: String) : Normalized()
        data class Fallback(val value: String) : Normalized()
        object Skip : Normalized()
        object Invalid : Normalized()
    }

    /** 目标档位归一化：合法值集合不包含时回退小米音效（若可用），否则跳过/拒绝 */
    fun normalizeTarget(value: String, allowed: Set<String>?): Normalized {
        if (allowed != null && value !in allowed) {
            val fallback = if (Config.EFFECT_MISOUND in allowed) Config.EFFECT_MISOUND else null
            return if (fallback == null) Normalized.Skip else Normalized.Fallback(fallback)
        }
        return if (value in Config.EFFECT_VALUES) Normalized.Apply(value) else Normalized.Invalid
    }

    fun inManualPriorityWindow(
        now: Long,
        lastManualAt: Long,
        lastManualDevId: String,
        devId: String,
        windowMs: Long
    ): Boolean = devId == lastManualDevId && now - lastManualAt in 0 until windowMs

    /** 同设备高频切换保护：返回还需等待的毫秒数，0 表示无需等待 */
    fun switchGapRemainingMs(
        now: Long,
        lastSwitchAt: Long,
        deviceChanged: Boolean,
        minGapMs: Long
    ): Long {
        if (deviceChanged) return 0L
        val elapsed = now - lastSwitchAt
        return if (elapsed in 0 until minGapMs) minGapMs - elapsed else 0L
    }

    /** 重试延迟：索引越界返回 null，表示重试次数用尽转入等待 */
    fun retryDelayOrNull(attemptIndex: Int, delays: LongArray): Long? =
        if (attemptIndex in delays.indices) delays[attemptIndex] else null

    fun dolbySpatialWanted(effect: String, linkEnabled: Boolean): Boolean =
        effect == Config.EFFECT_DOLBY && linkEnabled

    fun restoreSpatialWanted(effect: String, restoreEnabled: Boolean, forced: Boolean): Boolean =
        effect != Config.EFFECT_DOLBY && restoreEnabled && forced
}
