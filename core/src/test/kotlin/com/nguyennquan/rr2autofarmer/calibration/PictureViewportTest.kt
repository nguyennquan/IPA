package com.nguyennquan.rr2autofarmer.calibration

import com.nguyennquan.rr2autofarmer.core.FrameSize
import com.nguyennquan.rr2autofarmer.core.RectPx
import com.nguyennquan.rr2autofarmer.core.RelativeRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PictureViewportTest {
    private val whole = PictureViewport()

    private fun assertPoint(x: Float, y: Float, actual: Pair<Float, Float>) {
        assertEquals(x, actual.first, 1e-4f)
        assertEquals(y, actual.second, 1e-4f)
    }

    @Test fun `chưa phóng to thì vị trí trên khung xem cũng là vị trí trong ảnh`() = assertPoint(0.3f, 0.7f, whole.toPicture(0.3f, 0.7f))

    @Test fun `phóng to thì điểm nằm giữa hai ngón đứng yên`() {
        val zoomed = whole.moved(zoomBy = 4f, focusX = 0.25f, focusY = 0.5f)
        assertEquals(4f, zoomed.zoom, 0f)
        assertPoint(0.25f, 0.5f, zoomed.toPicture(0.25f, 0.5f))
        assertPoint(0.25f + 0.75f / 4, 0.5f, zoomed.toPicture(1f, 0.5f))
    }

    @Test fun `kéo hai ngón sang phải thì ảnh đi theo`() {
        val zoomed = whole.moved(2f, 0.5f, 0.5f)
        assertPoint(0.5f, 0.5f, zoomed.moved(1f, 0.5f, 0.5f, panX = 0.1f).toPicture(0.6f, 0.5f))
    }

    @Test fun `không kéo được ra ngoài mép ảnh`() {
        val corner = whole.moved(2f, 0.5f, 0.5f).moved(1f, 0.5f, 0.5f, panX = 5f, panY = -5f)
        assertPoint(0f, 0.5f, corner.toPicture(0f, 0f))
        assertPoint(0.5f, 1f, corner.toPicture(1f, 1f))
    }

    @Test fun `mức phóng nằm trong khoảng 1 đến 12 lần`() {
        assertEquals(12f, whole.moved(100f, 0.5f, 0.5f).zoom, 0f)
        assertEquals(whole, whole.moved(3f, 0.9f, 0.1f).moved(0.01f, 0.2f, 0.8f))
    }

    @Test fun `đổi tọa độ khứ hồi ra đúng điểm cũ`() {
        val view = whole.moved(3f, 0.8f, 0.2f)
        val (x, y) = view.toPicture(0.4f, 0.9f)
        assertPoint(0.4f, 0.9f, view.toView(x, y))
    }

    @Test fun `khoanh theo hướng nào cũng ra cùng một vùng và không vượt mép ảnh`() {
        val expected = RelativeRect(0.2f, 0f, 0.6f, 0.5f)
        assertEquals(expected, PictureViewport.selection(0.2f to -0.1f, 0.6f to 0.5f))
        assertEquals(expected, PictureViewport.selection(0.6f to 0.5f, 0.2f to -0.1f))
        assertNull(PictureViewport.selection(0.2f to 0.3f, 0.2f to 0.6f))
    }

    @Test fun `vùng pixel đổi sang tỷ lệ rồi đổi lại vẫn y nguyên`() {
        for (frame in listOf(FrameSize(1280, 720), FrameSize(2400, 1080), FrameSize(1599, 899))) {
            val area = RectPx(13, 7, 351, 422)
            assertEquals(area, RelativeRect.of(area, frame).toPixels(frame))
        }
    }
}
