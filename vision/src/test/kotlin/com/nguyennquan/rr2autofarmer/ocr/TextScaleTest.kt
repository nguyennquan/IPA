package com.nguyennquan.rr2autofarmer.ocr

import com.nguyennquan.rr2autofarmer.core.FrameSize
import com.nguyennquan.rr2autofarmer.core.GameUiScale
import com.nguyennquan.rr2autofarmer.core.RectPx
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tài liệu ML Kit khuyên mỗi ký tự cao từ 16 đến 24 pixel. */
class TextScaleTest {
    private val sizes = listOf(1280 to 720, 1600 to 900, 1920 to 1080, 2400 to 1080, 2560 to 1440).map { (w, h) -> FrameSize(w, h) }

    /** Chiều cao, tính bằng đơn vị UI, của chữ số cỡ 16 mà game dùng cho cup của đối thủ. */
    private val cup = 16 * 0.84

    private fun FrameSize.whole() = RectPx(0, 0, width, height)

    @Test fun `the smallest figure is large enough in the whole picture`() {
        for (size in sizes) {
            val pixels = cup * GameUiScale.pixelsPerUnit(size) * TextScale.of(size, size.whole())
            assertTrue("$size: $pixels", pixels in 16.0..24.5)
        }
    }

    @Test fun `a close look shows the smallest figure as large as it is useful`() {
        for (size in sizes) {
            val unit = GameUiScale.pixelsPerUnit(size)
            val scale = TextScale.of(size, RectPx(100, 100, 100 + (200 * unit).toInt(), 100 + (36 * unit).toInt()))
            assertEquals("$size", 24.0, cup * unit * scale, 1.0)
        }
    }

    @Test fun `a tiny area still becomes a picture that ML Kit accepts`() {
        for (area in listOf(RectPx(0, 0, 8, 8), RectPx(0, 0, 300, 10), RectPx(5, 5, 20, 200))) {
            val scale = TextScale.of(sizes.first(), area)
            assertTrue("$area x$scale", minOf(area.width, area.height) * scale >= 32)
        }
    }
}
