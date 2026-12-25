package com.nguyennquan.rr2autofarmer.reward

import com.nguyennquan.rr2autofarmer.core.FrameSize
import com.nguyennquan.rr2autofarmer.core.RectPx
import com.nguyennquan.rr2autofarmer.settings.ChestOrder
import com.nguyennquan.rr2autofarmer.vision.Cost
import com.nguyennquan.rr2autofarmer.vision.DetectedElement
import com.nguyennquan.rr2autofarmer.vision.Look
import com.nguyennquan.rr2autofarmer.vision.NumberField
import com.nguyennquan.rr2autofarmer.vision.NumberReading
import com.nguyennquan.rr2autofarmer.vision.ScreenKind
import com.nguyennquan.rr2autofarmer.vision.ScreenObservation
import com.nguyennquan.rr2autofarmer.vision.UiElement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RewardLogicTest {
    private fun chest(x: Int, cost: Cost = Cost.None, brightness: Int = CLOSED) =
        DetectedElement(UiElement.CHEST, RectPx(x, 300, x + 100, 400), 0.95f, cost, look = Look(List(64) { brightness }))

    private fun chamber(vararg chests: DetectedElement, freeOpens: Int? = null) = ScreenObservation(
        1, 0, FrameSize(1280, 720), ScreenKind.CHAMBER_OF_FORTUNE, 1f, chests.toList(),
        freeOpens?.let { mapOf(NumberField.FREE_OPENS to NumberReading(it, 0.95f, "$it")) } ?: emptyMap(),
    )

    private fun manager(order: ChestOrder = ChestOrder.LEFT_TO_RIGHT) = ChestManager(order, seed = 7).also { it.beginVisit() }

    private fun ChestManager.pick(o: ScreenObservation, now: Long = 0) = (next(o, now) as? ChestChoice.Open)?.chest?.bounds?.left

    @Test fun `free chests are opened in the configured order`() {
        val o = chamber(chest(500), chest(100), chest(900))
        assertEquals(100, manager().pick(o))
        assertEquals(900, manager(ChestOrder.RIGHT_TO_LEFT).pick(o))
        assertEquals(500, manager(ChestOrder.CENTER_FIRST).pick(o))
        assertTrue(manager(ChestOrder.RANDOM).pick(o) in setOf(100, 500, 900))
    }

    @Test fun `an opened chest is never chosen again`() {
        val m = manager(); val o = chamber(chest(100), chest(500))
        m.onTapped(chest(100), 0); m.onOpened()
        assertEquals(500, m.pick(o))
        m.onTapped(chest(500), 0); m.onOpened()
        assertEquals(ChestChoice.Done, m.next(o, 60_000))
        assertEquals(2, m.openedCount)
    }

    @Test fun `a chest that changed its look after the tap is open and the next one is chosen`() {
        val m = manager(); val after = chamber(chest(100, brightness = OPEN), chest(500))
        m.onTapped(chest(100), 0)
        assertEquals("vật phẩm có thể sắp hiện ra nên chưa chạm vội", ChestChoice.Wait, m.next(after, 1_000))
        assertEquals(500, m.pick(after, 3_000))
        assertEquals(1, m.openedCount)
    }

    @Test fun `the last chest is not tapped again after it opened on the spot`() {
        val m = manager(); val after = chamber(chest(100, brightness = OPEN))
        m.onTapped(chest(100), 0)
        m.next(after, 1_000)
        assertEquals(listOf(ChestChoice.Done, ChestChoice.Done), listOf(m.next(after, 3_000), m.next(after, 60_000)))
        assertEquals(1, m.openedCount)
    }

    @Test fun `a slight shimmer is not an opening`() {
        val m = manager(); val shimmer = chamber(chest(100, brightness = CLOSED + 8))
        m.onTapped(chest(100), 0)
        assertEquals(ChestChoice.Wait, m.next(shimmer, 1_000)); assertEquals(ChestChoice.Wait, m.next(shimmer, 5_000))
        assertEquals(0, m.openedCount)
    }

    @Test fun `a chamber where no chest is recognised is reported after a short while`() {
        val m = manager()
        assertEquals(listOf(ChestChoice.Wait, ChestChoice.Wait), listOf(m.next(chamber(), 1_000), m.next(chamber(), 8_000)))
        assertEquals(ChestChoice.NotFound, m.next(chamber(), 12_000))
        assertEquals("rương hiện ra muộn vẫn được mở", 100, m.pick(chamber(chest(100)), 13_000))
    }

    @Test fun `paid chests are never opened`() =
        assertEquals(ChestChoice.Done, manager().next(chamber(chest(100, Cost.Gems(10)), chest(500, Cost.Gold(10))), 0))

    @Test fun `an unknown price pauses`() =
        assertEquals(ChestChoice.UnknownCost, manager().next(chamber(chest(100, Cost.Unknown)), 0))

    @Test fun `no free opens left means done`() =
        assertEquals(ChestChoice.Done, manager().next(chamber(chest(100), freeOpens = 0), 0))

    @Test fun `it waits for the result of a tap and retries a missed tap only once`() {
        val m = manager(); val o = chamber(chest(100))
        m.onTapped(chest(100), 0)
        assertEquals(ChestChoice.Wait, m.next(o, 1_000))
        assertEquals(100, m.pick(o, 7_000))
        m.onTapped(chest(100), 7_000)
        assertEquals(ChestChoice.Done, m.next(o, 14_000))
        assertEquals(0, m.openedCount)
    }

    // --- tài nguyên ---

    private fun ResourceTracker.see(pearls: Int?, confidence: Float = 0.95f) =
        offer(mapOf(NumberField.PEARLS to NumberReading(pearls, confidence, "$pearls")))

    @Test fun `earned pearls are the difference to the first stable value`() {
        val t = ResourceTracker(0.8f)
        repeat(2) { t.see(100) }; repeat(2) { t.see(103) }
        assertEquals(100, t.initial(NumberField.PEARLS)); assertEquals(103, t.current(NumberField.PEARLS)); assertEquals(3, t.earnedPearls)
    }

    @Test fun `seeing the same amount again adds nothing`() {
        val t = ResourceTracker(0.8f)
        repeat(2) { t.see(100) }; repeat(50) { t.see(105) }
        assertEquals(5, t.earnedPearls)
    }

    @Test fun `a battle without pearls earns none`() {
        val t = ResourceTracker(0.8f)
        repeat(6) { t.see(100) }
        assertEquals(0, t.earnedPearls)
    }

    @Test fun `one misread frame changes nothing`() {
        val t = ResourceTracker(0.8f)
        repeat(2) { t.see(100) }; t.see(1008); repeat(2) { t.see(100) }; t.see(null); t.see(700, confidence = 0.2f)
        assertEquals(100, t.current(NumberField.PEARLS)); assertEquals(0, t.earnedPearls)
    }

    @Test fun `pearls spent by the player do not hide pearls earned later`() {
        val t = ResourceTracker(0.8f)
        repeat(2) { t.see(100) }; repeat(2) { t.see(110) }; repeat(4) { t.see(40) }; repeat(2) { t.see(45) }
        assertEquals(15, t.earnedPearls)
    }

    @Test fun `a digit lost for two frames is not a loss followed by a gain`() {
        val t = ResourceTracker(0.8f)
        repeat(2) { t.see(100) }; repeat(2) { t.see(10) }; repeat(2) { t.see(100) }
        assertEquals(0, t.earnedPearls)
    }

    @Test fun `unknown resources stay unknown`() {
        val t = ResourceTracker(0.8f)
        assertNull(t.current(NumberField.GOLD)); assertEquals(0, t.earnedPearls)
    }

    private companion object {
        const val CLOSED = 90
        const val OPEN = 150
    }
}
