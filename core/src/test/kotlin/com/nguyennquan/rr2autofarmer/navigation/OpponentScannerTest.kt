package com.nguyennquan.rr2autofarmer.navigation

import com.nguyennquan.rr2autofarmer.core.FrameSize
import com.nguyennquan.rr2autofarmer.settings.DefenseMetric
import com.nguyennquan.rr2autofarmer.settings.FarmSettings
import com.nguyennquan.rr2autofarmer.vision.NumberField
import com.nguyennquan.rr2autofarmer.vision.NumberReading
import com.nguyennquan.rr2autofarmer.vision.ScreenKind
import com.nguyennquan.rr2autofarmer.vision.ScreenObservation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OpponentScannerTest {
    private var frame = 0L

    private fun see(vararg numbers: Pair<NumberField, Int?>, key: String? = "abc", confidence: Float = 0.95f) = ScreenObservation(
        frameId = ++frame, timeMs = frame * 100, size = FrameSize(1280, 720), screen = ScreenKind.OPPONENT, screenConfidence = 1f,
        numbers = numbers.associate { (f, v) -> f to NumberReading(v, confidence, v?.toString() ?: "?") }, opponentKey = key,
    )

    private fun scanner(metric: DefenseMetric) = OpponentScanner(FarmSettings(defenseMetric = metric))

    @Test fun `with several figures on screen the calibrated one decides`() {
        val s = scanner(DefenseMetric.CUSTOM_REGION)
        repeat(3) { s.offer(see(NumberField.CUSTOM_DEFENSE to 320, NumberField.OPPONENT_TROPHIES to 2900, NumberField.TROPHY_GAIN to 25)) }
        assertEquals(OpponentVerdict.Accept(320), s.verdict())
    }

    @Test fun `trophies are used only when the user chose them`() {
        val s = scanner(DefenseMetric.OPPONENT_TROPHIES)
        repeat(3) { s.offer(see(NumberField.OPPONENT_TROPHIES to 2900, NumberField.TROPHY_GAIN to 25)) }
        assertTrue(s.verdict() is OpponentVerdict.Skip)
        assertTrue(s.isMetricConfirmed)
    }

    @Test fun `an unconfirmed metric is reported for display but marked as not usable`() {
        val s = scanner(DefenseMetric.UNCONFIRMED)
        repeat(3) { s.offer(see(NumberField.OPPONENT_TROPHIES to 300)) }
        assertFalse(s.isMetricConfirmed)
        assertEquals(300, s.latest?.value)
    }

    @Test fun `a missing figure is an unreadable one`() {
        val s = scanner(DefenseMetric.CUSTOM_REGION)
        repeat(3) { s.offer(see(NumberField.OPPONENT_TROPHIES to 100)) }
        assertEquals(RereadReason.UNREADABLE, (s.verdict() as OpponentVerdict.Reread).reason)
    }

    @Test fun `readings of two opponents are never mixed`() {
        val s = scanner(DefenseMetric.OPPONENT_TROPHIES)
        repeat(2) { s.offer(see(NumberField.OPPONENT_TROPHIES to 100, key = "first")) }
        s.offer(see(NumberField.OPPONENT_TROPHIES to 100, key = "second"))
        assertEquals(RereadReason.NOT_ENOUGH_FRAMES, (s.verdict() as OpponentVerdict.Reread).reason)
    }

    @Test fun `reset forgets everything`() {
        val s = scanner(DefenseMetric.OPPONENT_TROPHIES)
        s.offer(see(NumberField.OPPONENT_TROPHIES to 100)); s.reset()
        assertNull(s.latest)
        assertEquals(RereadReason.NO_READING, (s.verdict() as OpponentVerdict.Reread).reason)
    }
}
