package com.nguyennquan.rr2autofarmer.capture

import com.nguyennquan.rr2autofarmer.core.FrameSize
import com.nguyennquan.rr2autofarmer.core.PointPx
import com.nguyennquan.rr2autofarmer.core.RectPx
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class CaptureGeometryTest {
    private fun whole(size: FrameSize) = RectPx(0, 0, size.width, size.height)

    @Test fun `the picture lies sideways like the game, however the phone is held`() {
        for ((w, h) in listOf(1280 to 720, 1920 to 1080, 2400 to 1080)) {
            assertEquals(FrameSize(w, h), CaptureGeometry.picture(FrameSize(w, h)))
            assertEquals(FrameSize(w, h), CaptureGeometry.picture(FrameSize(h, w)))
        }
    }

    @Test fun `larger screens are reduced without changing their shape`() {
        for ((w, h) in listOf(2560 to 1440, 3200 to 1440, 3120 to 1440, 2960 to 1848)) {
            val picture = CaptureGeometry.picture(FrameSize(w, h))
            assertEquals(1080, picture.height)
            assertTrue("$picture", picture.width % 2 == 0)
            assertTrue("$w x $h -> $picture", abs(picture.width.toDouble() / picture.height - w.toDouble() / h) < 0.002)
            assertEquals("màn hình phủ kín ảnh", whole(picture), CaptureGeometry.of(FrameSize(w, h), picture).content)
        }
    }

    @Test fun `a phone held upright sits in the middle of the picture`() {
        val g = CaptureGeometry.of(FrameSize(1080, 2400), FrameSize(2400, 1080))
        assertEquals(RectPx(957, 0, 1443, 1080), g.content)
        assertEquals(FrameSize(486, 1080), g.frame)
    }

    @Test fun `a changed resolution still fits the picture of the running capture`() {
        val old = CaptureGeometry.picture(FrameSize(2400, 1080))
        assertEquals("cùng tỷ lệ thì phủ kín", whole(old), CaptureGeometry.of(FrameSize(1600, 720), old).content)
        val g = CaptureGeometry.of(FrameSize(1280, 720), old)
        assertEquals(RectPx(240, 0, 2160, 1080), g.content)
        assertEquals("giữa khung hình là giữa màn hình", PointPx(640f, 360f), g.toDisplay(PointPx(960f, 540f)))
        assertEquals(RectPx(150, 300, 300, 450), g.toFrame(RectPx(100, 200, 200, 300)))
    }

    @Test fun `a point found in the frame maps back to the same place on the display`() {
        val g = CaptureGeometry.of(FrameSize(2560, 1440), FrameSize(1920, 1080))
        assertEquals(PointPx(1280f, 720f), g.toDisplay(PointPx(960f, 540f)))
        // Không bao giờ ra ngoài màn hình, vì hệ thống từ chối cử chỉ có tọa độ âm hoặc vượt mép.
        assertEquals(PointPx(2559f, 0f), g.toDisplay(PointPx(5000f, -3f)))
    }

    @Test fun `an area of the frame keeps its whole extent on the display`() {
        val g = CaptureGeometry.of(FrameSize(2560, 1440), FrameSize(1920, 1080))
        assertEquals(RectPx(133, 266, 402, 535), g.toDisplay(RectPx(100, 200, 301, 401)))
        assertEquals("không vượt mép màn hình", RectPx(0, 0, 2560, 1440), g.toDisplay(RectPx(0, 0, 1920, 1080)))
    }

    @Test fun `a window on the display covers at least its whole area in the frame`() {
        val g = CaptureGeometry.of(FrameSize(2560, 1440), FrameSize(1920, 1080))
        assertEquals(RectPx(75, 150, 226, 301), g.toFrame(RectPx(101, 201, 301, 401)))
        assertEquals("phần nằm ngoài màn hình bị cắt", RectPx(0, 0, 75, 75), g.toFrame(RectPx(-50, -50, 100, 100)))
    }
}
