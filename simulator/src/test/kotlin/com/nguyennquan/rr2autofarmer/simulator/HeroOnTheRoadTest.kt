package com.nguyennquan.rr2autofarmer.simulator

import com.nguyennquan.rr2autofarmer.battle.HeroController
import com.nguyennquan.rr2autofarmer.core.FrameSize
import com.nguyennquan.rr2autofarmer.core.PointPx
import com.nguyennquan.rr2autofarmer.vision.BattleHud
import com.nguyennquan.rr2autofarmer.vision.CameraMotion
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Bộ dẫn hero của app đi trên con đường, tường và camera có số liệu của game. Thời hạn mỗi trận cũng lấy từ dữ liệu của game:
 * đường 13 ô được 80 giây, đường 25 ô được 150 giây.
 */
class HeroOnTheRoadTest {
    private class Case(
        val lookMs: Long,
        val stick: Boolean = false,
        /** Camera thật xoay khác với điều đọc được trong mã bao nhiêu độ. */
        val wrongBy: Float = 0f,
        val seesGround: Boolean = true,
        /** Đầu trận hero chưa đi được trong bao lâu. */
        val held: Float = 0f,
        val tiles: Int = 13,
        val fights: Int = tiles / 6,
        val fightSeconds: Float = March.FIGHT_SECONDS,
    )

    private val size = FrameSize(1280, 720)
    private val unit = size.height / 640f

    /** Hero có tới được cổng thành trước khi hết giờ không. */
    private fun Case.wins(road: String): Boolean {
        val march = March(Road(road), tiles, fights, stick, fightSeconds)
        val hero = HeroController(size)
        val turned = Math.toRadians(wrongBy.toDouble()).toFloat()
        var seconds = 0f
        fun pass(ms: Long) {
            if (seconds >= held) march.advance(ms / 1_000f)
            seconds += ms / 1_000f
        }
        var hud = BattleHud()
        while (seconds < if (tiles == 13) 80 else 150) {
            pass(lookMs)
            val move = hero.move(hud, (seconds * 1_000).toLong(), lookMs = lookMs)
            for (part in 0..5) {
                val x = (move.from.x + (move.to.x - move.from.x) * part / 5 - size.width / 2) / unit
                val y = (size.height / 2 - move.from.y - (move.to.y - move.from.y) * part / 5) / unit
                march.steer(x * cos(turned) - y * sin(turned), x * sin(turned) + y * cos(turned))
                pass(30)
            }
            val glance = march.hero
            pass(move.durationMs - 180)
            march.release()
            pass(60)
            val shift = march.hero.let { march.camera.project(glance.x - it.x, glance.y - it.y) }
            hud = BattleHud(motion = if (seesGround) CameraMotion(shift.right * unit, -shift.up * unit, 0.9f) else CameraMotion(0f, 0f, 0.1f))
            if (march.arrived) return true
        }
        return false
    }

    private val random = Random(7)
    private val roads = listOf("S", "SL", "SR", "SSLSSR", "SLRSRL", "SSSLSSSR") + List(34) { (1..9).map { "SSSLR"[random.nextInt(5)] }.joinToString("") }

    private fun everyRoadLeadsToTheGate(what: String, case: Case) {
        val lost = roads.filterNot { case.wins(it) }
        assertTrue("$what: hết giờ trên ${lost.size}/${roads.size} đường, ví dụ ${lost.firstOrNull()}", lost.isEmpty())
    }

    @Test fun `the gate is reached in time, on fast and slow phones, with either control mode of the game`() {
        for (stick in listOf(false, true)) for (tiles in listOf(13, 25)) for (look in listOf(150L, 400L, 1_000L, 2_500L)) {
            everyRoadLeadsToTheGate("${if (stick) "Cần" else "Cổ điển"}, $tiles ô, nhìn $look ms", Case(look, stick, tiles = tiles))
        }
    }

    @Test fun `the gate is reached even when the ground cannot be followed`() {
        for (look in listOf(400L, 2_500L)) everyRoadLeadsToTheGate("nhìn $look ms", Case(look, seesGround = false))
    }

    @Test fun `a hero who may not walk yet when the battle opens does not take a wrong way later`() {
        for (seconds in listOf(2f, 4f, 6f)) everyRoadLeadsToTheGate("đứng $seconds giây", Case(400, held = seconds))
    }

    @Test fun `a strong wall is fought, not walked away from`() {
        for (look in listOf(400L, 1_500L)) everyRoadLeadsToTheGate("nhìn $look ms", Case(look, fights = 1, fightSeconds = 25f))
    }

    @Test fun `a camera that looks a little different does no harm`() {
        for (wrong in listOf(-20f, 20f)) for (look in listOf(400L, 1_500L)) everyRoadLeadsToTheGate("lệch $wrong độ, nhìn $look ms", Case(look, wrongBy = wrong))
    }

    @Test fun `with a quite different camera the hero finds another way and still wins most battles`() {
        for (wrong in listOf(-104f, -90f, -40f, 40f, 90f, 104f)) {
            val won = roads.count { Case(400, wrongBy = wrong).wins(it) }
            assertTrue("lệch $wrong độ: thắng $won/${roads.size}", won > roads.size / 2)
        }
    }
}
