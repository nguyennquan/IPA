package com.nguyennquan.rr2autofarmer.battle

import com.nguyennquan.rr2autofarmer.core.FrameSize
import com.nguyennquan.rr2autofarmer.core.PointPx
import com.nguyennquan.rr2autofarmer.vision.BattleHud
import kotlin.math.cos
import kotlin.math.sin

/**
 * Dẫn hero về phía cổng thành bằng phản hồi, không dựa vào bản đồ dựng sẵn.
 *
 * Giữ nguyên hướng khi nền còn trôi. Khi đứng yên quá lâu thì thử lần lượt các hướng khác quanh hướng cũ và giữ hướng
 * đầu tiên làm hero đi được.
 */
class HeroController(private val frame: FrameSize, private val initialHeadingDegrees: Float = DEFAULT_HEADING) {
    private var baseHeading = initialHeadingDegrees
    private var heading = initialHeadingDegrees
    private var sweepIndex = -1
    private var lastAdvanceMs: Long? = null
    private var headingSinceMs = 0L

    val isStuck: Boolean get() = sweepIndex >= 0
    val headingDegrees: Float get() = heading

    /** Điểm cần giữ ngón tay để hero đi tới. Gọi mỗi nhịp với HUD mới nhất. */
    fun target(hud: BattleHud, now: Long, fighting: Boolean = false): PointPx {
        val previous = lastAdvanceMs
        if (previous == null) {
            lastAdvanceMs = now
            headingSinceMs = now
        } else if (hud.motion?.isMoving == true) {
            lastAdvanceMs = now
            baseHeading = heading
            sweepIndex = -1
        } else {
            val patience = if (fighting) FIGHT_PATIENCE_MS else STALL_MS
            val sinceHeading = now - maxOf(headingSinceMs, previous)
            if (sweepIndex < 0 && now - previous >= patience || sweepIndex >= 0 && sinceHeading >= TRY_MS) nextHeading(now)
        }
        return pointAt(heading, hud.heroPosition ?: PointPx(frame.width * CENTER_X, frame.height * CENTER_Y))
    }

    private fun nextHeading(now: Long) {
        sweepIndex = (sweepIndex + 1) % SWEEP.size
        heading = baseHeading + SWEEP[sweepIndex]
        headingSinceMs = now
    }

    private fun pointAt(degrees: Float, hero: PointPx): PointPx {
        val radians = Math.toRadians(degrees.toDouble())
        val radius = frame.height * RADIUS
        val margin = frame.height * MARGIN
        return PointPx(
            (hero.x + (radius * cos(radians)).toFloat()).coerceIn(margin, frame.width - margin),
            (hero.y - (radius * sin(radians)).toFloat()).coerceIn(margin, frame.height * LOWEST),
        )
    }

    companion object {
        /** 0 là sang phải, 90 là lên trên. */
        const val DEFAULT_HEADING = 30f

        /** Camera đi theo hero nên hero luôn ở gần giữa màn hình, trừ khi người dùng đánh dấu chỗ khác. */
        private const val CENTER_X = 0.5f
        private const val CENTER_Y = 0.46f
        private const val RADIUS = 0.30f
        private const val STALL_MS = 3_000L
        private const val FIGHT_PATIENCE_MS = 9_000L
        private const val TRY_MS = 2_000L

        /** Không chạm sát mép, nơi Android dành cho cử chỉ của hệ thống. */
        private const val MARGIN = 0.07f

        /** Các nút của hộp hồi sinh nằm sát mép dưới, nên ngón dẫn hero không bao giờ xuống tới đó. */
        private const val LOWEST = 0.72f
        private val SWEEP = floatArrayOf(45f, -45f, 90f, -90f, 135f, -135f, 180f, 0f)
    }
}
