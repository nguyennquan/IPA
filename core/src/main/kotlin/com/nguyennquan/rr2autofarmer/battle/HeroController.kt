package com.nguyennquan.rr2autofarmer.battle

import com.nguyennquan.rr2autofarmer.core.FrameSize
import com.nguyennquan.rr2autofarmer.core.PointPx
import com.nguyennquan.rr2autofarmer.vision.BattleHud
import kotlin.math.cos
import kotlin.math.sin

/**
 * Dẫn hero về phía cổng thành bằng phản hồi, không dựa vào bản đồ dựng sẵn.
 *
 * Giữ nguyên hướng khi thanh tiến độ còn tăng (hoặc nền còn trôi). Khi đứng yên quá lâu thì thử lần lượt các hướng
 * khác quanh hướng cũ và giữ hướng đầu tiên làm hero tiến lên.
 */
class HeroController(private val frame: FrameSize, private val initialHeadingDegrees: Float = DEFAULT_HEADING) {
    private var baseHeading = initialHeadingDegrees
    private var heading = initialHeadingDegrees
    private var sweepIndex = -1
    private var bestProgress = -1f
    private var lastAdvanceMs: Long? = null
    private var lastProgressMs: Long? = null
    private var headingSinceMs = 0L

    val isStuck: Boolean get() = sweepIndex >= 0
    val headingDegrees: Float get() = heading

    /** Điểm cần giữ ngón tay để hero đi tới. Gọi mỗi nhịp với HUD mới nhất. */
    fun target(hud: BattleHud, now: Long, fighting: Boolean = false): PointPx {
        val previous = lastAdvanceMs
        if (previous == null) {
            lastAdvanceMs = now
            lastProgressMs = now
            headingSinceMs = now
            hud.progress?.let { bestProgress = it }
        } else if (hasAdvanced(hud, now)) {
            lastAdvanceMs = now
            baseHeading = heading
            sweepIndex = -1
        } else {
            val patience = if (fighting) FIGHT_PATIENCE_MS else STALL_MS
            val sinceHeading = now - maxOf(headingSinceMs, previous)
            if (sweepIndex < 0 && now - previous >= patience || sweepIndex >= 0 && sinceHeading >= TRY_MS) nextHeading(now)
        }
        return pointAt(heading)
    }

    private fun hasAdvanced(hud: BattleHud, now: Long): Boolean {
        val progress = hud.progress
        if (progress != null && progress > bestProgress + PROGRESS_STEP) {
            bestProgress = progress
            lastProgressMs = now
            return true
        }
        val moving = hud.motion?.let { it.confidence >= MOTION_CONFIDENCE && it.magnitude >= MOTION_PIXELS } ?: false
        // Nền trôi chỉ là bằng chứng yếu: có thanh tiến độ mà nó không tăng thì hero có thể đang đi vòng.
        return moving && (progress == null || now - (lastProgressMs ?: now) < WANDER_MS)
    }

    private fun nextHeading(now: Long) {
        sweepIndex = (sweepIndex + 1) % SWEEP.size
        heading = baseHeading + SWEEP[sweepIndex]
        headingSinceMs = now
    }

    private fun pointAt(degrees: Float): PointPx {
        val radians = Math.toRadians(degrees.toDouble())
        val radius = frame.height * RADIUS
        return PointPx(
            frame.width * CENTER_X + (radius * cos(radians)).toFloat(),
            frame.height * CENTER_Y - (radius * sin(radians)).toFloat(),
        )
    }

    companion object {
        /** 0 là sang phải, 90 là lên trên. */
        const val DEFAULT_HEADING = 30f
        private const val CENTER_X = 0.5f
        private const val CENTER_Y = 0.46f
        private const val RADIUS = 0.30f
        private const val STALL_MS = 3_000L
        private const val FIGHT_PATIENCE_MS = 9_000L
        private const val TRY_MS = 2_000L
        private const val WANDER_MS = 10_000L
        private const val PROGRESS_STEP = 0.006f
        private const val MOTION_CONFIDENCE = 0.3f
        private const val MOTION_PIXELS = 2f
        private val SWEEP = floatArrayOf(45f, -45f, 90f, -90f, 135f, -135f, 180f, 0f)
    }
}
