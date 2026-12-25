package com.nguyennquan.rr2autofarmer.overlay

import com.nguyennquan.rr2autofarmer.core.FrameSize
import com.nguyennquan.rr2autofarmer.core.PointPx
import com.nguyennquan.rr2autofarmer.core.RectPx
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OverlayPlacementTest {
    private val display = FrameSize(1920, 1080)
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

    @Test fun `a window left outside after rotation is brought back`() =
        assertEquals(RectPx(780, 100, 1080, 200), OverlayPlacement.keepInside(RectPx(1600, 100, 1900, 200), FrameSize(1080, 1920)))
}
