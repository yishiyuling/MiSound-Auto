package com.hyperfix.misoundx.hook

import com.hyperfix.misoundx.Config
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EffectPolicyTest {

    @Test
    fun normalizeTarget_allowedNull_acceptsKnownValuesOnly() {
        assertEquals(
            EffectPolicy.Normalized.Apply(Config.EFFECT_DOLBY),
            EffectPolicy.normalizeTarget(Config.EFFECT_DOLBY, null)
        )
        assertEquals(
            EffectPolicy.Normalized.Apply(Config.EFFECT_NONE),
            EffectPolicy.normalizeTarget(Config.EFFECT_NONE, null)
        )
        assertEquals(
            EffectPolicy.Normalized.Invalid,
            EffectPolicy.normalizeTarget("unknown", null)
        )
    }

    @Test
    fun normalizeTarget_allowedContainsValue_applies() {
        val allowed = setOf(Config.EFFECT_MISOUND, Config.EFFECT_DOLBY)
        assertEquals(
            EffectPolicy.Normalized.Apply(Config.EFFECT_DOLBY),
            EffectPolicy.normalizeTarget(Config.EFFECT_DOLBY, allowed)
        )
    }

    @Test
    fun normalizeTarget_notAllowed_fallsBackToMisoundWhenAvailable() {
        val allowed = setOf(Config.EFFECT_MISOUND, Config.EFFECT_NONE)
        assertEquals(
            EffectPolicy.Normalized.Fallback(Config.EFFECT_MISOUND),
            EffectPolicy.normalizeTarget(Config.EFFECT_DOLBY, allowed)
        )
    }

    @Test
    fun normalizeTarget_notAllowedWithoutMisound_skips() {
        val allowed = setOf(Config.EFFECT_NONE)
        assertEquals(
            EffectPolicy.Normalized.Skip,
            EffectPolicy.normalizeTarget(Config.EFFECT_DOLBY, allowed)
        )
    }

    @Test
    fun normalizeTarget_allowedHasInvalidValue_rejected() {
        val allowed = setOf("weird")
        assertEquals(
            EffectPolicy.Normalized.Invalid,
            EffectPolicy.normalizeTarget("weird", allowed)
        )
    }

    @Test
    fun manualPriorityWindow_sameDeviceWithinWindow_true() {
        val now = 10_000L
        assertTrue(EffectPolicy.inManualPriorityWindow(now, 5_001L, "speaker", "speaker", 5_000L))
        assertTrue(EffectPolicy.inManualPriorityWindow(now, 9_999L, "speaker", "speaker", 5_000L))
    }

    @Test
    fun manualPriorityWindow_boundariesAndOtherDevices_false() {
        val now = 10_000L
        // 恰好满 5s 不再优先
        assertFalse(EffectPolicy.inManualPriorityWindow(now, 4_999L, "speaker", "speaker", 5_000L))
        assertFalse(EffectPolicy.inManualPriorityWindow(now, 9_000L, "bt:AA", "speaker", 5_000L))
        // 时钟回退（now < lastManualAt）不放行
        assertFalse(EffectPolicy.inManualPriorityWindow(4_000L, 9_000L, "speaker", "speaker", 5_000L))
    }

    @Test
    fun manualPriorityWindow_exactBoundaryIsNotInWindow() {
        // now - lastManualAt == windowMs 不在 0 until windowMs 区间内
        assertFalse(EffectPolicy.inManualPriorityWindow(10_000L, 5_000L, "s", "s", 5_000L))
        assertTrue(EffectPolicy.inManualPriorityWindow(14_999L, 10_000L, "s", "s", 5_000L))
    }

    @Test
    fun switchGap_deviceChanged_neverWaits() {
        assertEquals(0L, EffectPolicy.switchGapRemainingMs(1_000L, 999L, true, 3_000L))
    }

    @Test
    fun switchGap_sameDevice_returnsRemaining() {
        assertEquals(2_000L, EffectPolicy.switchGapRemainingMs(1_000L, 0L, false, 3_000L))
        assertEquals(0L, EffectPolicy.switchGapRemainingMs(3_000L, 0L, false, 3_000L))
        assertEquals(0L, EffectPolicy.switchGapRemainingMs(4_000L, 0L, false, 3_000L))
        // 时钟回退不等待（与原有 in 0 until 判定一致）
        assertEquals(0L, EffectPolicy.switchGapRemainingMs(500L, 1_000L, false, 3_000L))
    }

    @Test
    fun retryDelayOrNull_boundedByDelaysSize() {
        val delays = longArrayOf(2_000L, 5_000L, 15_000L, 30_000L)
        assertEquals(2_000L, EffectPolicy.retryDelayOrNull(0, delays))
        assertEquals(30_000L, EffectPolicy.retryDelayOrNull(3, delays))
        assertNull(EffectPolicy.retryDelayOrNull(4, delays))
        assertNull(EffectPolicy.retryDelayOrNull(-1, delays))
    }

    @Test
    fun spatialPolicy_dolbyDependsOnLinkSwitch() {
        assertTrue(EffectPolicy.dolbySpatialWanted(Config.EFFECT_DOLBY, true))
        assertFalse(EffectPolicy.dolbySpatialWanted(Config.EFFECT_DOLBY, false))
        assertFalse(EffectPolicy.dolbySpatialWanted(Config.EFFECT_MISOUND, true))
        assertFalse(EffectPolicy.dolbySpatialWanted(Config.EFFECT_NONE, true))
    }

    @Test
    fun spatialPolicy_restoreOnlyWhenLeavingDolbyAndForcedAndEnabled() {
        assertTrue(EffectPolicy.restoreSpatialWanted(Config.EFFECT_MISOUND, true, true))
        assertTrue(EffectPolicy.restoreSpatialWanted(Config.EFFECT_NONE, true, true))
        assertFalse(EffectPolicy.restoreSpatialWanted(Config.EFFECT_DOLBY, true, true))
        assertFalse(EffectPolicy.restoreSpatialWanted(Config.EFFECT_MISOUND, false, true))
        assertFalse(EffectPolicy.restoreSpatialWanted(Config.EFFECT_MISOUND, true, false))
    }
}
