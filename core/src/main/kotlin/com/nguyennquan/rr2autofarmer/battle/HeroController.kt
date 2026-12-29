package com.nguyennquan.rr2autofarmer.battle

import com.nguyennquan.rr2autofarmer.automation.HeroMove
import com.nguyennquan.rr2autofarmer.core.FrameSize
import com.nguyennquan.rr2autofarmer.core.PointPx
import com.nguyennquan.rr2autofarmer.vision.BattleHud
import com.nguyennquan.rr2autofarmer.vision.CameraMotion
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Dẫn hero về phía cổng thành.
 *
 * Camera của game luôn xoay sao cho hero đứng giữa màn hình và con đường chạy chếch lên bên phải, nên chỉ cần giữ một hướng: hero
 * trượt dọc theo tường ở các khúc cua. Khi nền đứng yên thì thường là hero đang đánh thứ chắn đường. Nếu đứng quá lâu thì đi vòng một
 * chút theo hướng khác rồi quay lại hướng chính.
 *
 * Hướng chính đọc được từ mã của game chứ không phải đo trên màn hình, nên đầu mỗi trận nó phải tự chứng tỏ: nếu hero không rời được
 * chỗ xuất phát thì app thử ngay các hướng khác, và hướng nào thật sự dẫn hero đi thì thay cho hướng chính.
 */
class HeroController(private val frame: FrameSize) {
    /** Hướng chính của trận này. */
    var main = MAIN_WAY
        private set

    /** Trong trận này hướng chính đã dẫn hero đi tiếp được. */
    private var proven = false

    var headingDegrees = main
        private set
    private var sinceMs: Long? = null
    private var holdMs = SHORTEST_MS

    /** Lần gần nhất hero đi, hoặc app không nhìn rõ nền nên không biết. */
    private var movedMs = 0L

    /** Hero đang đi với tốc độ bình thường, không phải bò dọc theo tường. */
    private var walks = false
    private var walkedMs: Long? = null
    private var walked = 0f

    /** Hướng đi vòng vừa dẫn hero đi xa hơn bề ngang của con đường, và đi được bao xa. */
    private var found: Float? = null
    private var foundFar = 0f
    private var tries = 0

    val isStuck: Boolean get() = tries > 0

    /**
     * Đã một lúc không thấy hero đi: có thứ chắn đường, hoặc quân hai bên đông tới mức che cả mặt đất. Cả hai đều là lúc đang đánh.
     */
    fun isHeldUp(now: Long): Boolean = walkedMs?.let { now - it >= HELD_UP_MS } ?: false

    /** Từ đầu trận hero chưa đi được theo hướng nào. */
    val isLost: Boolean get() = !proven && tries > DETOURS.size

    /** Cú kéo kế tiếp. Gọi mỗi nhịp với HUD mới nhất; [lookMs] là thời gian app vừa mất để nhìn màn hình. */
    fun move(hud: BattleHud, now: Long, fighting: Boolean = false, lookMs: Long = 0): HeroMove {
        if (walkedMs == null) walkedMs = now
        hud.motion?.let { watch(it, now) } ?: run { movedMs = now }
        choose(now, fighting)
        // Hero chỉ đi khi ngón tay còn đặt, nên máy nhìn càng chậm thì càng phải giữ lâu.
        holdMs = (lookMs * 3 / 2).coerceIn(SHORTEST_MS, LONGEST_MS)
        val hero = hud.heroPosition ?: PointPx(frame.width / 2f, frame.height / 2f)
        return HeroMove(beside(hero, NEAR), beside(hero, FAR), holdMs)
    }

    private fun watch(motion: CameraMotion, now: Long) {
        val atFullSpeed = frame.height * FULL_SPEED * (holdMs - UNSEEN_MS) / 1_000
        val step = if (motion.tooFar) atFullSpeed else if (motion.isMoving) hypot(motion.dx, motion.dy) else 0f
        walks = step >= atFullSpeed * CRAWLING
        if (walks) walkedMs = now
        walked += step
        val stands = motion.isClear && if (proven) !motion.isMoving else !walks
        if (!stands) movedMs = now
    }

    private fun choose(now: Long, fighting: Boolean) {
        val since = sinceMs ?: return turn(main, now)
        val stoodMs = now - maxOf(since, movedMs)
        val otherWay = found
        when {
            headingDegrees != main -> if (stoodMs >= DETOUR_MS || now - since >= KEEP_MS) {
                if (walked >= frame.height * FULL_SPEED) { found = headingDegrees; foundFar = walked }
                turn(main, now)
            }
            // Đi được quãng đúng bằng lúc đi vòng thì mới chỉ là quay về chỗ cũ.
            walks && now - since >= MAIN_MS && walked > foundFar * 1.5f -> trust()
            stoodMs < patience(fighting) -> Unit
            otherWay != null && !proven -> {
                main = otherWay
                trust()
                turn(main, now)
            }
            else -> turn(main + DETOURS[tries++ % DETOURS.size], now)
        }
    }

    private fun trust() {
        proven = true
        tries = 0
        found = null
        foundFar = 0f
    }

    private fun patience(fighting: Boolean) = when {
        !proven -> if (tries == 0) MAIN_MS else DETOUR_MS
        tries > 0 -> MAIN_MS
        fighting -> FIGHT_PATIENCE_MS
        else -> PATIENCE_MS
    }

    private fun turn(way: Float, now: Long) {
        headingDegrees = way
        sinceMs = now
        walked = 0f
    }

    private fun beside(hero: PointPx, part: Float): PointPx {
        val radians = Math.toRadians(headingDegrees.toDouble())
        val distance = frame.height * part
        val margin = frame.height * MARGIN
        return PointPx(
            (hero.x + (distance * cos(radians)).toFloat()).coerceIn(margin, frame.width - margin),
            (hero.y - (distance * sin(radians)).toFloat()).coerceIn(margin, frame.height * LOWEST),
        )
    }

    private companion object {
        /**
         * 0 là sang phải, 90 là lên trên. Trong mã của game 12.11.0, con đường nằm ở 38 độ trên màn hình. Ở chế độ điều khiển "Cần" thì
         * phải đẩy 57 độ, nhưng 40 độ vẫn chỉ lệch 17 độ trên mặt đất, và tường đường giữ hero đi đúng lối.
         */
        const val MAIN_WAY = 40f

        /**
         * Kéo từ cạnh hero ra xa. Chế độ "Cổ điển" đi về phía ngón tay, chế độ "Cần" đi theo hướng kéo tính từ chỗ đặt xuống, nên một cú
         * kéo như vậy đúng cho cả hai.
         */
        const val NEAR = 0.10f
        const val FAR = 0.30f

        /** Hero đi 3 đơn vị mỗi giây, trên màn hình là 0,29 chiều cao; app đo từ lúc hero vừa vào đà. */
        const val FULL_SPEED = 0.29f
        const val UNSEEN_MS = 200L

        /** Đi lệch quá 65 độ so với con đường thì hero chỉ còn bò dọc theo tường. */
        const val CRAWLING = 0.45f

        const val PATIENCE_MS = 6_500L
        const val FIGHT_PATIENCE_MS = 10_000L
        const val DETOUR_MS = 1_500L
        const val MAIN_MS = 2_500L
        const val KEEP_MS = 4_000L
        const val HELD_UP_MS = 1_500L

        const val SHORTEST_MS = 550L
        const val LONGEST_MS = 2_000L

        /** Không chạm sát mép, nơi Android dành cho cử chỉ của hệ thống. */
        const val MARGIN = 0.07f

        /** Các nút của hộp hồi sinh nằm sát mép dưới, nên ngón dẫn hero không bao giờ xuống tới đó. */
        const val LOWEST = 0.72f

        /** Lệch ít trước. Hướng quay lui chỉ tới lượt sau khi đã đứng yên hơn hai mươi giây. */
        val DETOURS = floatArrayOf(40f, -40f, 80f, -80f, 120f, -120f, 180f)
    }
}
