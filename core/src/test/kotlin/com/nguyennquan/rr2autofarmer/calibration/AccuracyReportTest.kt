package com.nguyennquan.rr2autofarmer.calibration

import com.nguyennquan.rr2autofarmer.core.FrameSize
import com.nguyennquan.rr2autofarmer.vision.NumberField
import com.nguyennquan.rr2autofarmer.vision.NumberReading
import com.nguyennquan.rr2autofarmer.vision.ScreenKind
import com.nguyennquan.rr2autofarmer.vision.ScreenObservation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AccuracyReportTest {
    private fun seen(screen: ScreenKind, cup: Int?, confidence: Float = 0.95f) = ScreenObservation(
        1, 0, FrameSize(1280, 720), screen, 0.9f, numbers = mapOf(NumberField.OPPONENT_TROPHIES to NumberReading(cup, confidence, "$cup")),
    )

    private fun report(vararg cases: Pair<ExpectedScreen, ScreenObservation>) =
        cases.fold(AccuracyReport()) { r, (expected, seen) -> r.plus(expected, seen, NumberField.OPPONENT_TROPHIES, minConfidence = 0.8f, tookMs = 100) }

    @Test fun `a wrong number is never counted as missed`() {
        val r = report(
            ExpectedScreen(ScreenKind.OPPONENT, 312) to seen(ScreenKind.OPPONENT, 312),
            ExpectedScreen(ScreenKind.OPPONENT, 312) to seen(ScreenKind.OPPONENT, 31),
            ExpectedScreen(ScreenKind.OPPONENT, 312) to seen(ScreenKind.OPPONENT, 31, confidence = 0.4f),
            ExpectedScreen(ScreenKind.OPPONENT, 312) to seen(ScreenKind.OPPONENT, null),
        )
        assertEquals(Tally(correct = 1, wrong = 1, missed = 2), r.numbers)
        assertEquals(25.0, r.numbers.correctPercent!!, 0.001)
    }

    @Test fun `screens are judged separately and unknown means missed`() {
        val r = report(
            ExpectedScreen(ScreenKind.MAIN_MENU, null) to seen(ScreenKind.MAIN_MENU, null),
            ExpectedScreen(ScreenKind.MAIN_MENU, null) to seen(ScreenKind.UNKNOWN, null),
            ExpectedScreen(ScreenKind.MAIN_MENU, null) to seen(ScreenKind.BATTLE, null),
        )
        assertEquals(Tally(correct = 1, wrong = 1, missed = 1), r.screens)
        assertEquals("ảnh không ghi đáp án số thì không tính", Tally(), r.numbers)
        assertNull(r.numbers.correctPercent)
        assertEquals(100L, r.averageMs)
    }
}
