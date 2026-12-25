package com.nguyennquan.rr2autofarmer.accessibility

import com.nguyennquan.rr2autofarmer.automation.Gesture
import com.nguyennquan.rr2autofarmer.core.PointPx

/** Một ngón tay đặt xuống tại [at] rồi nhấc lên, không di chuyển. */
data class Touch(val at: PointPx, val startMs: Long, val durationMs: Long) {
    val endMs: Long get() = startMs + durationMs
}

/** Đổi một [Gesture] thành các lần chạm của MỘT cử chỉ đa điểm, trong giới hạn hệ thống cho phép. */
object GesturePlan {
    // GestureDescription chỉ bảo đảm nhận được 10 nét; giữ ngắn để lệnh dừng khẩn cấp có hiệu lực nhanh.
    private const val MAX_TOUCHES = 10
    private const val MAX_MS = 5_000L
    private const val FIRST_TAP_MS = 60L
    private const val TAP_MS = 70L
    private const val TAP_STEP_MS = 120L

    fun of(gesture: Gesture): List<Touch> = when (gesture) {
        is Gesture.Tap -> listOf(Touch(gesture.at, 0, gesture.durationMs.coerceIn(1, MAX_MS)))
        is Gesture.Combat -> combat(gesture)
    }

    private fun combat(gesture: Gesture.Combat): List<Touch> {
        val move = gesture.move
        val first = if (move == null) 0 else FIRST_TAP_MS
        val taps = gesture.taps.take(if (move == null) MAX_TOUCHES else MAX_TOUCHES - 1).mapIndexed { i, at -> Touch(at, first + i * TAP_STEP_MS, TAP_MS) }
        if (move == null) return taps
        val hold = maxOf(move.durationMs, (taps.lastOrNull()?.endMs ?: 0) + FIRST_TAP_MS).coerceIn(1, MAX_MS)
        return listOf(Touch(move.to, 0, hold)) + taps
    }
}
