package com.nguyennquan.rr2autofarmer.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FarmSettingsTest {
    @Test fun `defaults match the requested configuration`() {
        val s = FarmSettings()
        assertEquals(0, s.minimumDefenseCup)
        assertEquals(500, s.maximumDefenseCup)
        assertTrue(s.autoSearchOpponent && s.autoBattle && s.autoSummonTroops && s.autoUseSpells)
        assertTrue(s.autoCollectRewards && s.autoOpenFreeChests)
        assertTrue(s.stopOnUnknownScreen && s.stopOnLowBattery && s.dryRunMode)
        assertEquals(20, s.minimumBatteryPercent)
        assertEquals(5, s.maximumConsecutiveLosses)
        assertEquals(3, s.maximumRecognitionRetries)
    }

    @Test fun `the defense figure must be confirmed by the user before real attacks`() =
        assertEquals(DefenseMetric.UNCONFIRMED, FarmSettings().defenseMetric)

    @Test fun `settings survive a round trip`() {
        val s = FarmSettings(maximumDefenseCup = 750, dryRunMode = false, defenseMetric = DefenseMetric.OPPONENT_TROPHIES, spellOrder = listOf(3, 1, 2))
        assertEquals(s, SettingsCodec.decode(SettingsCodec.encode(s)))
    }

    @Test fun `spending premium currency cannot be enabled by an imported file`() {
        val imported = SettingsCodec.decode(
            """{"maximumDefenseCup":400,"allowPremiumCurrencySpending":true,"allowPaidChest":true,"allowPaidRevive":true,"allowInAppPurchase":true}""",
        )
        assertEquals(400, imported.maximumDefenseCup)
        assertFalse(imported.allowPremiumCurrencySpending)
        assertFalse(imported.allowPaidChest)
        assertFalse(imported.allowPaidRevive)
        assertFalse(imported.allowInAppPurchase)
    }

    @Test fun `out of range values are clamped to safe ones`() {
        val s = FarmSettings(
            minimumDefenseCup = -20, maximumDefenseCup = -5, minimumBatteryPercent = 400, maximumRecognitionRetries = 0,
            confidenceThreshold = 5f, maximumBattleSeconds = 3, captureIntervalMs = 1, framesRequired = 0, spellOrder = listOf(9, 1, 1),
        ).sanitized()
        assertEquals(0, s.minimumDefenseCup)
        assertEquals(0, s.maximumDefenseCup)
        assertEquals(100, s.minimumBatteryPercent)
        assertEquals(1, s.maximumRecognitionRetries)
        assertEquals(0.99f, s.confidenceThreshold, 1e-6f)
        assertEquals(30, s.maximumBattleSeconds)
        assertEquals(100, s.captureIntervalMs)
        assertEquals(2, s.framesRequired)
        assertEquals(listOf(1, 2, 3), s.spellOrder)
    }

    @Test fun `swapped limits never widen the range`() {
        val s = FarmSettings(minimumDefenseCup = 600, maximumDefenseCup = 500).sanitized()
        assertEquals(500, s.maximumDefenseCup)
        assertEquals(500, s.minimumDefenseCup)
    }

    @Test fun `a damaged file falls back to defaults instead of crashing`() {
        assertEquals(FarmSettings(), SettingsCodec.decodeOrDefault("{not json"))
        assertEquals(FarmSettings(), SettingsCodec.decodeOrDefault(null))
    }
}
