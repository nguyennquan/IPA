package com.nguyennquan.rr2autofarmer.accessibility

import com.nguyennquan.rr2autofarmer.automation.Gesture
import com.nguyennquan.rr2autofarmer.automation.HeroMove
import com.nguyennquan.rr2autofarmer.core.PointPx
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GesturePlanTest {
    private val hero = PointPx(900f, 300f)
    private val slots = listOf(PointPx(100f, 650f), PointPx(1000f, 650f))

    @Test fun `a tap is a single short touch`() =
        assertEquals(listOf(Touch(PointPx(5f, 6f), 0, 80)), GesturePlan.of(Gesture.Tap(PointPx(5f, 6f))))

    @Test fun `the hero finger stays down while slots are tapped one after another`() {
        val plan = GesturePlan.of(Gesture.Combat(HeroMove(hero, 550), slots))
        assertEquals(Touch(hero, 0, 550), plan.first())
        val taps = plan.drop(1)
        assertEquals(slots, taps.map { it.at })
        assertTrue("các ô không được chạm cùng lúc", taps.zipWithNext().all { (a, b) -> b.startMs >= a.endMs })
        assertTrue("mọi cú chạm nằm trong lúc giữ hero", taps.all { it.startMs > 0 && it.endMs <= 550 })
    }

    @Test fun `a hold is extended when the taps need more time`() {
        val plan = GesturePlan.of(Gesture.Combat(HeroMove(hero, 100), slots))
        assertTrue(plan.first().endMs >= plan.last().endMs)
    }

    @Test fun `slots can be tapped without moving the hero`() {
        val plan = GesturePlan.of(Gesture.Combat(null, slots))
        assertEquals(slots, plan.map { it.at })
        assertEquals(0, plan.first().startMs)
    }

    @Test fun `a gesture never exceeds what the system accepts`() {
        val plan = GesturePlan.of(Gesture.Combat(HeroMove(hero, 90_000), List(30) { PointPx(it.toFloat(), 0f) }))
        assertTrue(plan.size <= 10)
        assertTrue(plan.all { it.endMs <= 5_000 })
        assertEquals(emptyList<Touch>(), GesturePlan.of(Gesture.Combat(null, emptyList())))
    }
}
