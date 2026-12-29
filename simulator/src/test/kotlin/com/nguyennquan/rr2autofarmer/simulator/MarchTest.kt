package com.nguyennquan.rr2autofarmer.simulator

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Trận đánh mô phỏng phải theo đúng các con số đọc được trong mã của game, nếu không thì dẫn hero đúng ở đây cũng vô nghĩa. */
class MarchTest {
    private fun march(road: String = "S", tiles: Int = 13, fights: Int = 0) = March(Road(road), tiles, fights)

    /** Điểm cách hero [distance] đơn vị UI theo hướng [degrees] trên màn hình. */
    private fun March.hold(degrees: Double, distance: Double = 192.0) {
        val a = Math.toRadians(degrees)
        steer((distance * cos(a)).toFloat(), (distance * sin(a)).toFloat())
    }

    private fun March.run(seconds: Float, frame: Float = 0.05f) {
        repeat((seconds / frame).toInt()) { advance(frame) }
    }

    /** Hướng của con đường trước mặt hero, nhìn trên màn hình. */
    private fun March.roadOnScreen(): Double {
        val ahead = road.at(along + 0.01f); val here = road.at(along)
        val p = camera.project(ahead.x - here.x, ahead.y - here.y)
        return Math.toDegrees(atan2(p.up, p.right).toDouble())
    }

    @Test fun `the hero stands in the middle of the screen and the road leads up to the right`() {
        val m = march()
        val hero = m.camera.project(0f, 0f)
        assertEquals(0f, hero.right, 1e-3f); assertEquals(0f, hero.up, 1e-3f)
        assertEquals(37.7, m.roadOnScreen(), 0.1)
        assertEquals("một đơn vị ngang ở chỗ hero, tính bằng đơn vị UI", 72.8f, hero.scale, 0.1f)
    }

    @Test fun `a point on the screen is found again on the ground`() {
        val c = march().camera
        for ((right, up) in listOf(0f to 0f, 150f to 118f, -400f to 200f, 500f to -300f)) {
            val spot = c.ground(right, up)
            val back = c.project(spot.x, spot.y)
            assertEquals(right, back.right, 0.05f); assertEquals(up, back.up, 0.05f)
        }
    }

    /** Hoa văn mặt đất được vẽ qua ma trận này, còn đường và tường được tính từng điểm; lệch nhau thì hình sẽ trôi sai. */
    @Test fun `the picture of the ground follows the same camera as everything on it`() {
        val m = march("SLLS").apply { hold(37.7); run(6f) }
        val v = m.camera.matrix()
        for ((x, y) in listOf(0f to 0f, 3f to 1f, -2f to 2.5f, 5f to -4f)) {
            val w = v[6] * x + v[7] * y + v[8]
            val there = m.camera.project(x, y)
            assertEquals(there.right, (v[0] * x + v[1] * y + v[2]) / w, 0.05f); assertEquals(-there.up, (v[3] * x + v[4] * y + v[5]) / w, 0.05f)
        }
    }

    @Test fun `a finger held along the road walks three units a second`() {
        val m = march()
        m.hold(37.7)
        m.run(10f)
        assertEquals(30f, m.along, 0.6f)
    }

    @Test fun `the hero walks only while the finger is down`() {
        val m = march()
        m.hold(37.7); m.run(2f)
        m.release(); m.run(0.6f)
        val stopped = m.along
        m.run(2f)
        assertEquals(stopped, m.along, 1e-3f)
    }

    @Test fun `a wall is slid along, not climbed over`() {
        val m = march()
        m.hold(37.7 + 40); m.run(5f)
        assertTrue("vẫn đi tới, nhưng chậm hơn: ${m.along}", m.along in 5f..13f)
        val here = m.road.at(m.along)
        assertTrue("ra khỏi đường", hypot(m.hero.x - here.x, m.hero.y - here.y) <= March.ROOM + 0.01f)
        m.hold(37.7 + 180); m.run(20f)
        assertEquals("quay về đầu đường thì dừng ở đó", 0f, m.along, 1e-3f)
    }

    @Test fun `the camera turns with the road until the way leads up to the right again`() {
        val m = march(road = "SSRSSSSSSSSS")
        m.hold(37.7)
        var worst = 0.0
        repeat(400) { if (m.along < 45) { m.advance(0.05f); worst = maxOf(worst, abs(m.roadOnScreen() - 37.7)) } }
        assertTrue("khúc cua phải làm đường lệch đi lúc đầu: $worst", worst > 15)
        assertTrue("hero phải qua được khúc cua với một hướng cố định: ${m.along}", m.along >= 45)
        assertEquals(37.7, m.roadOnScreen(), 2.0)
    }

    @Test fun `the camera never turns faster than the game allows`() {
        val m = march(road = "SSLRLRSSRR", tiles = 40)
        m.hold(37.7)
        var before = m.camera.angle
        repeat(1_000) {
            m.advance(0.05f)
            val turned = abs(m.camera.angle - before); before = m.camera.angle
            assertTrue("$turned", turned <= 0.05 * sqrt(1.5 * PI) + 1e-4)
        }
    }

    @Test fun `an obstacle holds the hero until he has destroyed it`() {
        val free = march(fights = 0); val blocked = march(fights = 3)
        for (m in listOf(free, blocked)) m.hold(37.7)
        var still = 0f
        var last = 0f
        repeat(800) {
            if (!blocked.arrived) {
                free.advance(0.05f); blocked.advance(0.05f)
                if (blocked.along - last < 0.01f) still += 0.05f
                last = blocked.along
            }
        }
        assertTrue(free.arrived && blocked.arrived)
        assertEquals("ba chướng ngại vật, mỗi cái ${March.FIGHT_SECONDS} giây", 3 * March.FIGHT_SECONDS, still, 1.5f)
    }

    @Test fun `the length does not depend on how often the picture is drawn`() {
        val often = march("SSRSLSS", fights = 2); val seldom = march("SSRSLSS", fights = 2)
        for (m in listOf(often, seldom)) m.hold(37.7)
        often.run(12f, frame = 0.016f); seldom.run(12f, frame = 0.4f)
        assertEquals(often.along, seldom.along, 0.5f)
    }

    @Test fun `a road may be endless`() {
        val m = march("SSRSSL", tiles = Int.MAX_VALUE, fights = 0)
        m.hold(37.7); m.run(600f, frame = 0.2f)
        assertTrue(!m.arrived && m.along > 1_000f)
    }
}
