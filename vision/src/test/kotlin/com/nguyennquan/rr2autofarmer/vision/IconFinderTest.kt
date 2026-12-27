package com.nguyennquan.rr2autofarmer.vision

import com.nguyennquan.rr2autofarmer.core.RectPx
import com.nguyennquan.rr2autofarmer.testing.Pictures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Scalar
import kotlin.math.abs

/** Dò một icon ở mọi cỡ tốn gấp nhiều lần so ở một cỡ, mà phần lớn icon không có mặt trên màn hình đang xem. */
class IconFinderTest {
    init { Pictures.load() }

    /** Một icon đang hiện, vẽ to gấp [size] lần cỡ gốc. */
    private class Shown(val id: IconId, val left: Int, val top: Int, val size: Float, val score: Float = 0.95f)

    /** Thay cho phép so ảnh: chỉ thấy icon khi được hỏi đúng cỡ, và ghi lại mỗi lần được hỏi bao nhiêu cỡ. */
    private inner class Search : IconSearch {
        val asked = ArrayList<Pair<String, Int>>()
        var lastGoodEnough = 1f

        override fun findAll(frame: Mat, icon: IconTemplate, area: RectPx, scales: List<Float>, minScore: Float, limit: Int, goodEnough: Float): List<IconMatch> {
            asked += icon.name to scales.size
            lastGoodEnough = goodEnough
            return shown.filter { it.id.name == icon.name && scales.any { s -> abs(s / it.size - 1) < 0.08f } }
                .map { IconMatch(RectPx(it.left, it.top, it.left + (40 * it.size).toInt(), it.top + (40 * it.size).toInt()), it.score, it.size, 1f) }
                .filter { area.contains(it.bounds.center) }.sortedByDescending { it.score }.take(limit)
        }

        /** Số lần dò từ bốn cỡ trở lên. */
        val fullSearches get() = asked.count { it.second > 3 }
    }

    private var shown = emptyList<Shown>()
    private val search = Search()
    private val picture = Mat(720, 1280, CvType.CV_8UC3, Scalar(60.0, 60.0, 60.0))
    private val finder = IconFinder(IconSet(IconId.entries.associateWith { IconTemplate(it.name, Mat(40, 40, CvType.CV_8UC3), Mat(40, 40, CvType.CV_8UC1)) }), search)
    private val everywhere = RectPx(0, 0, 1280, 720)
    private fun look(id: Long) = Frame(id, id * 400, picture)

    @Test fun `an icon that is not there is looked for at every size only now and then`() {
        for (i in 1L..12L) assertNull(finder.find(look(i), IconId.PAUSE, everywhere))
        assertEquals("${search.asked}", 3, search.fullSearches)
    }

    @Test fun `an icon drawn at an unusual size is found soon and then at once`() {
        for (i in 1L..5L) finder.find(look(i), IconId.CLOSE, everywhere)
        shown = listOf(Shown(IconId.CLOSE, 900, 40, 0.7f))
        val found = (6L..20L).first { finder.find(look(it), IconId.CLOSE, everywhere) != null }
        assertTrue("thấy ở lượt $found", found <= 9)
        search.asked.clear()
        for (i in found + 1..found + 10) assertNotNull(finder.find(look(i), IconId.CLOSE, everywhere))
        assertEquals("${search.asked}", 0, search.fullSearches)
        assertTrue("${search.asked}", search.asked.all { it.second <= 2 })
    }

    @Test fun `an icon that matches as well as before needs no refinement`() {
        shown = listOf(Shown(IconId.PAUSE, 100, 30, 1f, score = 0.91f))
        finder.find(look(1), IconId.PAUSE, everywhere)
        assertTrue("chưa biết icon này khớp tới đâu: ${search.lastGoodEnough}", search.lastGoodEnough >= 1f)
        finder.find(look(2), IconId.PAUSE, everywhere)
        assertEquals(0.90f, search.lastGoodEnough, 0.011f)
        finder.find(look(2), IconId.CLOSE, everywhere)
        assertTrue("icon khác không được hưởng theo: ${search.lastGoodEnough}", search.lastGoodEnough >= 1f)
    }

    @Test fun `every kind of money is drawn at the sizes learnt from the others`() {
        val left = RectPx(100, 0, 300, 100); val right = RectPx(700, 0, 900, 100)
        shown = listOf(Shown(IconId.GOLD, 150, 30, 0.65f), Shown(IconId.FOOD, 750, 30, 0.65f))
        assertEquals(IconId.GOLD, finder.currencyIn(look(1), left, MoneyPlace.PRICE)?.first)
        search.asked.clear()
        assertEquals(IconId.FOOD, finder.currencyIn(look(1), right, MoneyPlace.PRICE)?.first)
        assertEquals("${search.asked}", 0, search.fullSearches)
    }

    @Test fun `balances and prices are found at the sizes the game uses without searching`() {
        val balance = RectPx(0, 0, 640, 200); val price = RectPx(0, 400, 640, 720)
        shown = listOf(Shown(IconId.PEARL, 100, 50, 2f), Shown(IconId.GEM, 100, 500, 1f))
        for (i in 1L..6L) {
            assertEquals(IconId.PEARL, finder.currencyIn(look(i), balance, MoneyPlace.BALANCE)?.first)
            assertEquals(IconId.GEM, finder.currencyIn(look(i), price, MoneyPlace.PRICE)?.first)
        }
        assertEquals("${search.asked}", 0, search.fullSearches)
    }

    @Test fun `a size learnt from the balances does not replace the size of the prices`() {
        shown = listOf(Shown(IconId.GOLD, 100, 50, 2.6f))
        assertEquals(IconId.GOLD, finder.currencyIn(look(1), everywhere, MoneyPlace.BALANCE)?.first)
        shown = listOf(Shown(IconId.GOLD, 100, 500, 1f))
        search.asked.clear()
        assertEquals(IconId.GOLD, finder.currencyIn(look(2), everywhere, MoneyPlace.PRICE)?.first)
        assertEquals("${search.asked}", 0, search.fullSearches)
    }

    @Test fun `two kinds of money that look alike are not told apart`() {
        shown = listOf(Shown(IconId.GOLD, 150, 30, 1f, score = 0.90f), Shown(IconId.GEM, 150, 30, 1f, score = 0.88f))
        assertNull(finder.currencyIn(look(1), everywhere, MoneyPlace.PRICE))
    }

    @Test fun `the second trophy is found even when it is drawn smaller than the first`() {
        shown = listOf(Shown(IconId.TROPHY, 600, 100, 1f))
        for (i in 1L..3L) finder.find(look(i), IconId.TROPHY, everywhere)
        shown = shown + Shown(IconId.TROPHY, 600, 300, 0.75f)
        val both = (4L..12L).first { finder.findAll(look(it), IconId.TROPHY, everywhere, limit = 4, expected = 2).size == 2 }
        assertTrue("đủ hai ở lượt $both", both <= 8)
        search.asked.clear()
        for (i in both + 1..both + 8) assertEquals(2, finder.findAll(look(i), IconId.TROPHY, everywhere, limit = 4, expected = 2).size)
        assertEquals("${search.asked}", 0, search.fullSearches)
    }
}
