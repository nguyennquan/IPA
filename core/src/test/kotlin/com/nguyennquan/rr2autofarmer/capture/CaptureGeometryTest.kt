package com.nguyennquan.rr2autofarmer.capture

import com.nguyennquan.rr2autofarmer.core.FrameSize
import com.nguyennquan.rr2autofarmer.core.PointPx
import com.nguyennquan.rr2autofarmer.core.RectPx
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class CaptureGeometryTest {
    @Test fun `screens up to 1080p are captured pixel for pixel`() {
        for ((w, h) in listOf(1280 to 720, 1920 to 1080, 2400 to 1080, 1080 to 2400)) {
            assertEquals(FrameSize(w, h), CaptureGeometry.fit(FrameSize(w, h)).frame)
        }
    }

    @Test fun `larger screens are reduced without changing their shape`() {
        for ((w, h) in listOf(2560 to 1440, 3200 to 1440, 3120 to 1440, 1440 to 3200)) {
            val frame = CaptureGeometry.fit(FrameSize(w, h)).frame
            assertEquals(1080, minOf(frame.width, frame.height))
            assertTrue("$frame", frame.width % 2 == 0 && frame.height % 2 == 0)
            assertTrue("$w x $h -> $frame", abs(frame.width.toDouble() / frame.height - w.toDouble() / h) < 0.002)
        }
    }

    @Test fun `a point found in the frame maps back to the same place on the display`() {
        val g = CaptureGeometry(FrameSize(2560, 1440), FrameSize(1920, 1080))
        assertEquals(PointPx(1280f, 720f), g.toDisplay(PointPx(960f, 540f)))
        // Không bao giờ ra ngoài màn hình, vì hệ thống từ chối cử chỉ có tọa độ âm hoặc vượt mép.
        assertEquals(PointPx(2559f, 0f), g.toDisplay(PointPx(5000f, -3f)))
    }

    @Test fun `a window on the display covers at least its whole area in the frame`() {
        val g = CaptureGeometry(FrameSize(2560, 1440), FrameSize(1920, 1080))
        assertEquals(RectPx(75, 150, 226, 301), g.toFrame(RectPx(101, 201, 301, 401)))
        assertEquals("phần nằm ngoài màn hình bị cắt", RectPx(0, 0, 75, 75), g.toFrame(RectPx(-50, -50, 100, 100)))
    }
}
