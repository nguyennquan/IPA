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
import org.junit.Assert.assertFalse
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

    private var opened = 0

    private fun manager(order: ChestOrder = ChestOrder.LEFT_TO_RIGHT) = ChestManager(order, seed = 7) { opened++ }.also { it.beginVisit() }

    /** Rương được chọn sau hai lần nhìn cùng một cảnh. */
    private fun ChestManager.pick(o: ScreenObservation, now: Long = 0) = next(o, now).let { (next(o, now) as? ChestChoice.Open)?.chest?.bounds?.left }

    @Test fun `free chests are opened in the configured order`() {
        val o = chamber(chest(500), chest(100), chest(900))
        assertEquals(100, manager().pick(o))
        assertEquals(900, manager(ChestOrder.RIGHT_TO_LEFT).pick(o))
        assertEquals(500, manager(ChestOrder.CENTER_FIRST).pick(o))
        assertTrue(manager(ChestOrder.RANDOM).pick(o) in setOf(100, 500, 900))
    }

    @Test fun `a chest is opened only after it looked free twice in a row`() {
        val m = manager(); val free = chamber(chest(100)); val priced = chamber(chest(100, Cost.Gems(5)))
        assertEquals(ChestChoice.Wait, m.next(free, 0))
        assertEquals("giá vừa hiện ra thì những lần thấy miễn phí trước đó không còn giá trị", ChestChoice.Done, m.next(priced, 400))
        assertEquals(ChestChoice.Wait, m.next(free, 800))
        assertTrue(m.next(free, 1_200) is ChestChoice.Open)
    }

    @Test fun `a chest whose price comes and goes is never opened and does not hold the app forever`() {
        val m = manager()
        val choices = (0 until 60).map { m.next(chamber(chest(100, if (it % 2 == 0) Cost.None else Cost.Gems(5))), it * 500L) }
        assertTrue("$choices", choices.none { it is ChestChoice.Open }); assertEquals(ChestChoice.Stuck, choices.last())
    }

    @Test fun `an opened chest is never chosen again`() {
        val m = manager(); val o = chamber(chest(100), chest(500))
        m.onTapped(chest(100), 0); m.onOpened()
        assertEquals(500, m.pick(o))
        m.onTapped(chest(500), 0); m.onOpened()
        assertEquals(ChestChoice.Done, m.next(o, 60_000))
        assertEquals(2, opened)
    }

    @Test fun `a chest that changed its look after the tap is open and the next one is chosen`() {
        val m = manager(); val after = chamber(chest(100, brightness = OPEN), chest(500))
        m.onTapped(chest(100), 0)
        assertEquals("vật phẩm có thể sắp hiện ra nên chưa chạm vội", ChestChoice.Wait, m.next(after, 1_000))
        assertEquals(500, m.pick(after, 3_000))
        assertEquals(1, opened)
    }

    @Test fun `the last chest is not tapped again after it opened on the spot`() {
        val m = manager(); val after = chamber(chest(100, brightness = OPEN))
        m.onTapped(chest(100), 0)
        m.next(after, 1_000)
        assertEquals(listOf(ChestChoice.Done, ChestChoice.Done), listOf(m.next(after, 3_000), m.next(after, 12_000)))
        assertEquals(1, opened)
    }

    @Test fun `a slight shimmer is not an opening`() {
        val m = manager(); val shimmer = chamber(chest(100, brightness = CLOSED + 8))
        m.onTapped(chest(100), 0)
        assertEquals(ChestChoice.Wait, m.next(shimmer, 1_000)); assertEquals(ChestChoice.Wait, m.next(shimmer, 5_000))
        assertEquals(0, opened)
    }

    @Test fun `a chamber where no chest is recognised is reported after a short while`() {
        val m = manager()
        assertEquals(listOf(ChestChoice.Wait, ChestChoice.Wait), listOf(m.next(chamber(), 1_000), m.next(chamber(), 8_000)))
        assertEquals(ChestChoice.NotFound, m.next(chamber(), 12_000))
        assertEquals("rương hiện ra muộn vẫn được mở", 100, m.pick(chamber(chest(100)), 13_000))
    }

    @Test fun `a game that stays in the chamber although nothing is free is reported`() {
        val m = manager(); val o = chamber(chest(100, Cost.Gems(10)), chest(500, Cost.Food(null)))
        assertEquals(listOf(ChestChoice.Done, ChestChoice.Done), listOf(m.next(o, 1_000), m.next(o, 15_000)))
        assertEquals(ChestChoice.Stuck, m.next(o, 25_000))
        assertEquals("một rương miễn phí hiện ra thì mở tiếp", 900, m.pick(chamber(chest(900)), 26_000))
        m.onTapped(chest(900), 26_000); m.onOpened()
        assertEquals("sau rương đó phải chờ lại từ đầu", ChestChoice.Done, m.next(o, 27_000))
    }

    @Test fun `paid chests are never opened`() =
        assertNull(manager().pick(chamber(chest(100, Cost.Gems(10)), chest(500, Cost.Gold(10)))))

    @Test fun `an unknown price is looked at again before it pauses`() {
        val m = manager(); val o = chamber(chest(100, Cost.Unknown))
        assertEquals(List(3) { ChestChoice.Wait }, listOf(m.next(o, 0), m.next(o, 400), m.next(o, 800)))
        assertEquals(ChestChoice.UnknownCost, m.next(o, 4_000))
    }

    @Test fun `one unclear picture does not stop the opening`() {
        val m = manager()
        m.next(chamber(chest(100, Cost.Unknown)), 0)
        assertEquals(100, m.pick(chamber(chest(100)), 5_000))
        m.onTapped(chest(100), 5_000); m.onOpened()
        assertEquals("lần không rõ trước đó đã qua", ChestChoice.Wait, m.next(chamber(chest(100), chest(500, Cost.Unknown)), 9_000))
    }

    @Test fun `free chests are opened before an unknown one matters`() {
        val m = manager(); val o = chamber(chest(100, Cost.Unknown), chest(500))
        assertEquals(500, m.pick(o)); assertEquals(500, m.pick(o, 60_000))
    }

    @Test fun `no free opens left means done`() =
        assertEquals(ChestChoice.Done, manager().next(chamber(chest(100), freeOpens = 0), 0))

    @Test fun `it waits for the result of a tap and retries a missed tap only once`() {
        val m = manager(); val o = chamber(chest(100))
        m.onTapped(chest(100), 0)
        assertEquals(ChestChoice.Wait, m.next(o, 1_000))
        assertEquals(100, m.pick(o, 7_000))
        m.onTapped(chest(100), 7_000)
        assertEquals(ChestChoice.Done, m.next(o, 14_000))
        assertEquals(0, opened)
    }

    @Test fun `a chest is still counted when the game answers after the wait is over`() {
        val m = manager(); val o = chamber(chest(100), chest(500))
        m.onTapped(chest(100), 0)
        assertEquals("đã chờ đủ lâu nên tính chạm lại", 100, m.pick(o, 7_000))
        m.onOpened()
        assertEquals("vật phẩm hiện ra trước khi kịp chạm lại", 500, m.pick(o, 9_000))
        assertEquals(1, opened)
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

    @Test fun `an amount is current only when it was read again in this visit`() {
        val t = ResourceTracker(0.8f)
        repeat(2) { t.see(100) }
        assertTrue(t.isFresh(NumberField.PEARLS))
        t.beginVisit()
        assertFalse(t.isFresh(NumberField.PEARLS)); assertEquals("số cũ vẫn được nhớ", 100, t.current(NumberField.PEARLS))
        t.see(100)
        assertFalse("mới thấy một lần", t.isFresh(NumberField.PEARLS))
        t.see(100)
        assertTrue(t.isFresh(NumberField.PEARLS)); assertEquals(0, t.earnedPearls)
    }

    @Test fun `a drop is believed only after enough looks in the same visit`() {
        val t = ResourceTracker(0.8f)
        repeat(2) { t.see(100) }; repeat(3) { t.see(40) }
        t.beginVisit()
        repeat(3) { t.see(40) }
        assertFalse(t.isFresh(NumberField.PEARLS)); assertEquals(100, t.current(NumberField.PEARLS))
        t.see(40)
        assertTrue(t.isFresh(NumberField.PEARLS)); assertEquals(40, t.current(NumberField.PEARLS))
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
