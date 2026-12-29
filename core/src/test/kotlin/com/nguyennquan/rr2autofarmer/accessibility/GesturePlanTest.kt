package com.nguyennquan.rr2autofarmer.accessibility

import com.nguyennquan.rr2autofarmer.automation.Gesture
import com.nguyennquan.rr2autofarmer.automation.HeroMove
import com.nguyennquan.rr2autofarmer.core.FrameSize
import com.nguyennquan.rr2autofarmer.core.PointPx
import com.nguyennquan.rr2autofarmer.core.RectPx
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GesturePlanTest {
    private val hero = PointPx(900f, 300f)
    private val start = PointPx(750f, 380f)
    private val slot = PointPx(100f, 650f)

    @Test fun `a tap waits long enough for a popup to be fully drawn before the finger may lift`() {
        val plan = GesturePlan.of(Gesture.Tap(PointPx(5f, 6f)))
        assertEquals(listOf(Finger(PointPx(5f, 6f), PointPx(5f, 6f), downMs = 0, holdMs = 0)), plan.fingers)
        assertTrue("hộp thoại của game hiện hết sau 133 ms", plan.lookMs >= 140)
    }

    @Test fun `in a fight the hero finger comes first and stays after the slot finger has left`() {
        val plan = GesturePlan.of(Gesture.Combat(HeroMove(start, hero, 550), slot))
        assertEquals(listOf(hero, slot), plan.fingers.map { it.at })
        val (steering, tapping) = plan.fingers
        assertEquals("kéo từ cạnh hero ra", start, steering.from); assertEquals("ô quân thì chạm yên một chỗ", slot, tapping.from)
        assertEquals(0, steering.downMs); assertTrue(tapping.downMs > 0)
        assertTrue("tính từ ngón đặt xuống sau cùng", plan.lookMs >= tapping.downMs + 140)
        assertEquals("giữ hero đủ 550 ms", 550, plan.lookMs + steering.holdMs); assertEquals(0, tapping.holdMs)
    }

    @Test fun `the hero can be moved without tapping a slot`() {
        val plan = GesturePlan.of(Gesture.Combat(HeroMove(start, hero, 550), null))
        assertEquals(listOf(hero), plan.fingers.map { it.at }); assertEquals(550, plan.lookMs + plan.fingers.single().holdMs)
    }

    @Test fun `a hold has an end even if the app never comes back to lift the finger`() {
        val plan = GesturePlan.of(Gesture.Combat(HeroMove(start, hero, 90_000), slot))
        assertTrue(plan.lookMs + plan.fingers.maxOf { it.holdMs } <= 2_000)
    }

    @Test fun `a withdrawn finger ends far outside any button and inside the screen`() {
        for (size in listOf(FrameSize(1280, 720), FrameSize(2400, 1080), FrameSize(1080, 2400))) {
            val unit = minOf(size.width, size.height) / 640f
            for (x in listOf(0f, 0.2f, 0.5f, 0.97f, 1f)) for (y in listOf(0f, 0.1f, 0.5f, 0.9f, 1f)) {
                val from = PointPx(x * (size.width - 1), y * (size.height - 1))
                val to = GesturePlan.away(from, size)
                // Nút lớn nhất của game rộng 300, cao 90 đơn vị.
                val button = RectPx((from.x - 300 * unit).toInt(), (from.y - 90 * unit).toInt(), (from.x + 300 * unit).toInt(), (from.y + 90 * unit).toInt())
                assertFalse("$from → $to trên $size", button.contains(to))
                assertTrue("$from → $to trên $size", RectPx(0, 0, size.width, size.height).contains(to))
            }
        }
    }
}
