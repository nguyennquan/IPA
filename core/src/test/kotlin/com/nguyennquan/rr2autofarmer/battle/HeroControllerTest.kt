package com.nguyennquan.rr2autofarmer.battle

import com.nguyennquan.rr2autofarmer.automation.HeroMove
import com.nguyennquan.rr2autofarmer.core.FrameSize
import com.nguyennquan.rr2autofarmer.core.PointPx
import com.nguyennquan.rr2autofarmer.vision.BattleHud
import com.nguyennquan.rr2autofarmer.vision.CameraMotion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

class HeroControllerTest {
    private val frame = FrameSize(1280, 720)
    private val walking = BattleHud(motion = CameraMotion(-70f, 40f, 0.9f))
    private val crawling = BattleHud(motion = CameraMotion(-20f, 5f, 0.9f))
    private val standing = BattleHud(motion = CameraMotion(0f, 0f, 0.9f))
    private val unclear = BattleHud(motion = CameraMotion(0f, 0f, 0.1f))

    private val main = HeroController(frame).headingDegrees

    /** Dẫn hero [seconds] giây, mỗi nhịp [stepMs]. [sees] cho biết theo hướng đó, lúc đó, app thấy gì. Trả về hướng của từng nhịp. */
    private fun HeroController.play(seconds: Int, stepMs: Long = 700, fromMs: Long = 0, fighting: Boolean = false, sees: (Float, Long) -> BattleHud): List<Float> {
        val ways = ArrayList<Float>()
        for (t in fromMs until fromMs + seconds * 1_000L step stepMs) {
            move(if (t == 0L) BattleHud() else sees(headingDegrees, t), t, fighting)
            ways += headingDegrees
        }
        return ways
    }

    /** Hero đã đi được một quãng theo hướng chính rồi mới gặp chuyện, như trong trận bình thường. */
    private fun onTheWay() = HeroController(frame).also { it.play(6) { _, _ -> walking } }

    private fun apart(a: Float, b: Float): Float = abs(((a - b) % 360 + 540) % 360 - 180)

    private fun HeroMove.length() = hypot(to.x - from.x, to.y - from.y)

    // --- ngón tay ---

    @Test fun `the finger is dragged from beside the hero up to the right, where the camera shows the road`() {
        val m = HeroController(frame).move(BattleHud(), 0)
        val hero = PointPx(640f, 360f)
        assertEquals("hướng của con đường trên màn hình", 40f, Math.toDegrees(atan2(hero.y - m.to.y, m.to.x - hero.x).toDouble()).toFloat(), 1f)
        assertEquals("cùng một hướng từ chỗ đặt xuống", 40f, Math.toDegrees(atan2(m.from.y - m.to.y, m.to.x - m.from.x).toDouble()).toFloat(), 1f)
        assertTrue("đủ xa hero để đi nhanh nhất", hypot(m.to.x - hero.x, m.to.y - hero.y) >= frame.height * 0.25f)
        assertTrue("đủ dài để chế độ Cần hiểu là đẩy hết cỡ", m.length() >= frame.height * 0.15f)
    }

    @Test fun `the finger stays inside the playfield and above the row of the revive popup`() {
        for (size in listOf(FrameSize(1280, 720), FrameSize(2400, 1080), FrameSize(1920, 1080))) {
            val c = HeroController(size)
            for (t in 0L..90_000L step 500) for (p in c.move(standing, t).let { listOf(it.from, it.to) }) {
                assertTrue("$size $p", p.x >= size.width * 0.12f && p.x <= size.width * 0.88f && p.y >= size.height * 0.12f && p.y <= size.height * 0.73f)
            }
        }
    }

    @Test fun `the hero is steered from where the user marked it`() {
        val marked = PointPx(400f, 300f)
        val m = HeroController(frame).move(BattleHud(heroPosition = marked), 0)
        assertTrue("đi lên bên phải tính từ hero: $m", m.to.x > marked.x && m.to.y < marked.y)
        assertEquals(frame.height * 0.30f, hypot(m.to.x - marked.x, m.to.y - marked.y), 1f)
    }

    @Test fun `a hero marked near the edge is still steered inside the screen`() {
        for (marked in listOf(PointPx(10f, 10f), PointPx(1270f, 10f), PointPx(1270f, 710f))) {
            val c = HeroController(frame)
            repeat(80) {
                val m = c.move(standing.copy(heroPosition = marked), it * 1_000L)
                for (p in listOf(m.from, m.to)) assertTrue("$marked $p", p.x in 40f..1240f && p.y in 40f..680f)
            }
        }
    }

    @Test fun `on a slow phone the finger stays down longer, so the hero does not stand while the app looks`() {
        val c = HeroController(frame)
        fun hold(lookMs: Long) = c.move(walking, 0, lookMs = lookMs).durationMs
        assertEquals(550, hold(100)); assertTrue(hold(1_000) in 1_000..1_800); assertEquals(2_000, hold(9_000))
    }

    // --- hướng đi ---

    @Test fun `the way is kept while the hero advances`() {
        val c = HeroController(frame)
        assertEquals(setOf(main), c.play(60) { _, _ -> walking }.toSet())
        assertFalse(c.isStuck)
    }

    @Test fun `a hero that stands on his way is first left alone, because he may be fighting`() {
        assertEquals(setOf(main), onTheWay().play(6, fromMs = 6_000) { _, _ -> standing }.toSet())
        assertEquals("biết chắc đang đánh nhau thì chờ lâu hơn", setOf(main), onTheWay().play(9, fromMs = 6_000, fighting = true) { _, _ -> standing }.toSet())
    }

    @Test fun `other ways are tried on both sides but the main one keeps most of the time`() {
        val c = onTheWay()
        val ways = c.play(90, fromMs = 6_000) { _, _ -> standing }
        assertTrue(c.isStuck)
        assertTrue("phần thời gian theo hướng chính: ${ways.count { it == main } / ways.size.toFloat()}", ways.count { it == main } > ways.size * 0.55)
        val tried = ways.filter { it != main }.distinct()
        assertTrue("lệch ít trước, hai bên: $tried", tried.take(2).all { apart(it, main) <= 45 } && (tried[0] - main) * (tried[1] - main) < 0)
        assertTrue("$tried", tried.size >= 6 && tried.any { apart(it, main) > 100 })
    }

    @Test fun `after a detour the hero goes back to the main way`() {
        val c = onTheWay()
        // Hướng chính bị chắn trong 12 giây; hướng nào khác cũng đi được.
        val ways = c.play(30, fromMs = 6_000) { way, t -> if (way != main || t > 18_000) walking else standing }
        assertEquals(main, ways.last()); assertFalse(c.isStuck)
        assertTrue("${ways.takeLast(8)}", ways.takeLast(8).all { it == main })
    }

    @Test fun `a detour that only leads back is not repeated at once`() {
        val c = onTheWay()
        // Hero đứng trước tường ở chỗ 0. Hướng lệch sang trái đưa hero lùi, hướng chính đưa hero trở lại đúng chỗ đó.
        var behind = 0
        val ways = c.play(60, fromMs = 6_000) { way, _ ->
            when {
                way == main && behind > 0 -> walking.also { behind-- }
                way > main -> walking.also { behind++ }
                else -> standing
            }
        }
        val detours = ways.fold(ArrayList<Float>()) { list, way -> list.also { if (way != main && it.lastOrNull() != way) it += way } }
        assertTrue("$detours", detours.size >= 3 && detours.zipWithNext().all { (a, b) -> a != b })
    }

    @Test fun `at the start of a battle a hero that does not get away is turned soon`() {
        val ways = HeroController(frame).play(6) { _, _ -> standing }
        assertTrue("$ways", ways.any { it != main })
    }

    @Test fun `creeping along a wall at the start is not getting away`() {
        val ways = HeroController(frame).play(6) { _, _ -> crawling }
        assertTrue("$ways", ways.any { it != main })
        val later = onTheWay().play(20, fromMs = 6_000) { _, _ -> crawling }
        assertEquals("trên đường thì chậm lại là do đánh nhau hoặc khúc cua", setOf(main), later.toSet())
    }

    @Test fun `when only another way leads on, it takes the place of the main one`() {
        for (open in listOf(main + 90, main - 80, main + 170)) {
            val ways = HeroController(frame).play(90) { way, _ -> if (apart(way, open) < 45) walking else standing }
            assertTrue("hướng $open: $ways", ways.takeLast(70).all { apart(it, open) < 45 })
        }
    }

    @Test fun `a way that leads on is remembered even if the hero slows down in a bend just then`() {
        val open = main + 80
        var away = 0
        // Hướng mở dẫn đi tiếp, tới khúc cua thì chậm lại; hướng chính chỉ đưa hero về chỗ cũ rồi đứng.
        val ways = HeroController(frame).play(90) { way, _ ->
            when {
                way == open -> if (away++ % 6 in 3..5) crawling else walking
                way == main && away > 0 -> walking.also { away = (away - 2).coerceAtLeast(0) }
                else -> standing
            }
        }
        assertTrue("$ways", ways.takeLast(60).all { it == open })
    }

    @Test fun `without a clear picture of the ground the main way is kept`() {
        assertEquals(setOf(main), HeroController(frame).play(60) { _, _ -> unclear }.toSet())
        assertEquals(setOf(main), HeroController(frame).play(60) { _, _ -> BattleHud() }.toSet())
    }

    @Test fun `it notices when no way at all leads on`() {
        val c = HeroController(frame)
        c.play(8) { _, _ -> standing }
        assertFalse("chưa thử hết", c.isLost)
        c.play(60, fromMs = 8_000) { _, _ -> standing }
        assertTrue(c.isLost)
        c.play(4, fromMs = 68_000) { _, _ -> walking }
        assertFalse("đi được rồi thì thôi", c.isLost)
        val blocked = onTheWay()
        blocked.play(90, fromMs = 6_000) { _, _ -> standing }
        assertFalse("đã đi được thì chỉ là bị chắn đường", blocked.isLost)
    }

    @Test fun `a slow phone still tries every way`() {
        val ways = HeroController(frame).play(120, stepMs = 5_000) { _, _ -> standing }
        assertTrue("${ways.distinct()}", ways.distinct().size >= 6)
    }

    // --- gặp thứ chắn đường ---

    /** Không cần khoanh thanh máu mới biết là đang đánh: hero đang đi mà dừng lại thì có thứ gì đó chắn đường. */
    @Test fun `a hero who no longer walks is held up, also when a crowd hides the ground`() {
        for (sees in listOf(standing, unclear)) {
            val c = onTheWay()
            assertFalse("đang đi", c.isHeldUp(5_600))
            c.play(1, fromMs = 6_300) { _, _ -> sees }
            assertFalse("mới khựng lại", c.isHeldUp(7_000))
            c.play(2, fromMs = 7_700) { _, _ -> sees }
            assertTrue("đã đứng vài giây", c.isHeldUp(9_100))
            c.play(1, fromMs = 9_800) { _, _ -> walking }
            assertFalse("đi tiếp", c.isHeldUp(10_500))
        }
    }
}
