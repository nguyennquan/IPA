package com.nguyennquan.rr2autofarmer.overlay

import com.nguyennquan.rr2autofarmer.core.FrameSize
import com.nguyennquan.rr2autofarmer.core.GameUiScale
import com.nguyennquan.rr2autofarmer.core.PointPx
import com.nguyennquan.rr2autofarmer.core.RectPx
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OverlayPlacementTest {
    private fun screen(width: Int, height: Int) = RectPx(0, 0, width, height)
    private val display = screen(1920, 1080)
    private val window = RectPx(0, 400, 300, 500)

    @Test fun `a window that is not in the way does not move`() =
        assertEquals(window, OverlayPlacement.makeWay(window, listOf(PointPx(1700f, 1000f)), display, margin = 20))

    @Test fun `a window over a button moves away and stays on the display`() {
        for (point in listOf(PointPx(100f, 450f), PointPx(1800f, 450f), PointPx(960f, 540f))) for (start in listOf(window, RectPx(1620, 400, 1920, 500), RectPx(800, 480, 1100, 580))) {
            val moved = OverlayPlacement.makeWay(start, listOf(point), display, margin = 20)!!
            assertFalse("$moved che $point", moved.expand(20, 20).contains(point))
            assertTrue("$moved ra ngoài màn hình", moved.left >= 0 && moved.top >= 0 && moved.right <= 1920 && moved.bottom <= 1080)
            assertEquals("kích thước giữ nguyên", start.width to start.height, moved.width to moved.height)
        }
    }

    @Test fun `a window avoids every finger of a combat gesture`() {
        val fingers = listOf(PointPx(100f, 450f), PointPx(100f, 60f), PointPx(1800f, 450f), PointPx(960f, 300f), PointPx(200f, 1000f))
        val moved = OverlayPlacement.makeWay(window, fingers, display, margin = 20)!!
        assertTrue("$moved", fingers.none { moved.expand(20, 20).contains(it) })
    }

    @Test fun `a window with no free place says so instead of staying in the way`() =
        assertNull(OverlayPlacement.makeWay(RectPx(100, 100, 1700, 900), listOf(PointPx(960f, 540f)), display, margin = 20))

    /** Sáu rương xếp ba cột hai hàng; chỗ ban đầu của cửa sổ nằm trên rương bên trái. */
    @Test fun `a window over a chest goes to a place that covers no chest at all`() {
        val chests = listOf(200, 760, 1320).flatMap { x -> listOf(260, 620).map { y -> RectPx(x, y, x + 400, y + 300) } }
        val moved = OverlayPlacement.uncover(RectPx(0, 480, 340, 560), chests, display)!!
        assertTrue("$moved", chests.none(moved::intersects))
        assertTrue("$moved ra ngoài màn hình", moved.left >= 0 && moved.top >= 0 && moved.right <= 1920 && moved.bottom <= 1080)
        assertEquals("kích thước giữ nguyên", 340 to 80, moved.width to moved.height)
    }

    @Test fun `a window that covers none of the places that must be seen stays`() =
        assertEquals(window, OverlayPlacement.uncover(window, listOf(RectPx(300, 400, 700, 900)), display))

    @Test fun `places that fill the display leave no room`() =
        assertNull(OverlayPlacement.uncover(window, listOf(RectPx(0, 0, 1920, 1080)), display))

    @Test fun `a window left outside after rotation is brought back`() =
        assertEquals(RectPx(780, 100, 1080, 200), OverlayPlacement.keepInside(RectPx(1600, 100, 1900, 200), screen(1080, 1920)))

    /** Ở lâu đài, bốn thanh tài nguyên của game nằm ở cạnh trái, tới 254 đơn vị UI; trong trận, các ô quân nằm ở 142 đơn vị cuối. */
    @Test fun `the first place covers neither the balances nor the troop slots`() {
        for ((w, h) in listOf(1280 to 720, 1600 to 900, 1920 to 1080, 2400 to 1080, 2560 to 1440)) {
            val unit = GameUiScale.pixelsPerUnit(FrameSize(w, h))
            val height = (90 * unit).toInt()
            val top = OverlayPlacement.firstTop(screen(w, h), height)
            assertTrue("$w x $h: $top", top >= 254 * unit && top + height <= h - 142 * unit)
        }
    }

    @Test fun `turning the phone keeps the window at the same edge and the same relative height`() {
        val portrait = screen(1080, 2400); val landscape = screen(2400, 1080)
        val top = OverlayPlacement.firstTop(portrait, 120)
        val turned = OverlayPlacement.follow(RectPx(0, top, 400, top + 120), portrait, landscape)
        assertEquals(0, turned.left)
        assertEquals(OverlayPlacement.firstTop(landscape, 120).toDouble(), turned.top.toDouble(), 2.0)
        val right = OverlayPlacement.follow(RectPx(680, 0, 1080, 120), portrait, landscape)
        assertEquals(RectPx(2000, 0, 2400, 120), right)
    }

    @Test fun `a window as wide as the display survives turning`() =
        assertEquals(RectPx(0, 0, 1080, 200), OverlayPlacement.follow(RectPx(0, 0, 1080, 200), screen(1080, 200), screen(2400, 1080)))

    /** Camera khoét giữa cạnh trên; khi cầm ngang nó nằm giữa cạnh trái, đúng chỗ ban đầu của cửa sổ. */
    @Test fun `a window never ends up behind the camera`() {
        val portrait = RectPx(0, 128, 1080, 2400); val landscape = RectPx(128, 0, 2400, 1080)
        val start = OverlayPlacement.firstTop(portrait, 120).let { RectPx(0, it, 500, it + 120) }
        val turned = OverlayPlacement.follow(start, portrait, landscape)
        assertEquals(128, turned.left)
        assertEquals(OverlayPlacement.firstTop(landscape, 120).toDouble(), turned.top.toDouble(), 2.0)
        assertEquals(RectPx(128, 480, 628, 600), OverlayPlacement.keepInside(RectPx(0, 480, 500, 600), landscape))
        val moved = OverlayPlacement.makeWay(turned, listOf(PointPx(400f, 540f)), landscape, margin = 20)!!
        assertTrue("$moved", moved.left >= 128)
    }
}
