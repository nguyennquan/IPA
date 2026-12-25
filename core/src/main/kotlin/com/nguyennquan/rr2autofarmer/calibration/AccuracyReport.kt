package com.nguyennquan.rr2autofarmer.calibration

import com.nguyennquan.rr2autofarmer.vision.NumberField
import com.nguyennquan.rr2autofarmer.vision.ScreenKind
import com.nguyennquan.rr2autofarmer.vision.ScreenObservation
import kotlinx.serialization.Serializable

/** Đáp án người dùng ghi cho một ảnh chụp thử. `null` nghĩa là không kiểm tra mục đó. */
@Serializable
data class ExpectedScreen(val screen: ScreenKind? = null, val number: Int? = null)

data class Tally(val correct: Int = 0, val wrong: Int = 0, val missed: Int = 0) {
    val total: Int get() = correct + wrong + missed
    val correctPercent: Double? get() = total.takeIf { it > 0 }?.let { 100.0 * correct / it }

    internal fun plus(expected: Any, seen: Any?) = when (seen) {
        null -> copy(missed = missed + 1)
        expected -> copy(correct = correct + 1)
        else -> copy(wrong = wrong + 1)
    }
}

/** Kết quả chạy bộ nhận diện trên những ảnh thật đã có đáp án: đúng, sai và không nhận ra được tính riêng. */
data class AccuracyReport(val screens: Tally = Tally(), val numbers: Tally = Tally(), private val frames: Int = 0, private val totalMs: Long = 0) {
    val averageMs: Long get() = if (frames == 0) 0 else totalMs / frames

    fun plus(expected: ExpectedScreen, seen: ScreenObservation, field: NumberField, minConfidence: Float, tookMs: Long): AccuracyReport {
        val number = seen.number(field)?.takeIf { it.confidence >= minConfidence }?.value
        return copy(
            screens = expected.screen?.let { screens.plus(it, seen.screen.takeIf { s -> s != ScreenKind.UNKNOWN }) } ?: screens,
            numbers = expected.number?.let { numbers.plus(it, number) } ?: numbers,
            frames = frames + 1,
            totalMs = totalMs + tookMs,
        )
    }
}
