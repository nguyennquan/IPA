package com.nguyennquan.rr2autofarmer.ocr

import com.nguyennquan.rr2autofarmer.core.RectPx
import com.nguyennquan.rr2autofarmer.testing.Pictures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.awt.Color

class DigitReaderTest {
    init { Pictures.load() }

    private val reader = DigitReader(DigitGlyphs.fromPictures(('0'..'9').associateWith(Pictures::glyph)))

    private fun read(text: String, digitHeight: Int, seed: Int, fill: Color = Color(255, 250, 235)): DigitReading? {
        val width = digitHeight * (text.length + 2)
        val frame = Pictures.noise(width + 40, digitHeight * 2 + 20, seed)
        Pictures.numberOn(frame, text, 20 + digitHeight / 2, 10 + digitHeight * 3 / 2, digitHeight, fill)
        return reader.read(frame, RectPx(10, 5, width + 30, digitHeight * 2 + 15))
    }

    @Test fun `numbers are read at the sizes used by the game`() {
        val numbers = listOf("0", "1", "7", "38", "100", "432", "499", "500", "501", "1000", "2365", "8096", "15230")
        for (height in listOf(18, 24, 34, 48)) for ((i, n) in numbers.withIndex()) {
            val reading = read(n, height, seed = height + i)
            assertEquals("cao $height px", n, reading?.text)
            assertTrue("độ tin cậy của $n cao $height px: ${reading!!.confidence}", reading.confidence >= 0.8f)
        }
    }

    @Test fun `thousands separators are dropped`() {
        assertEquals("1250", read("1,250", 32, 5)?.text)
        assertEquals("12500", read("12.500", 32, 6)?.text)
    }

    /** Vẽ từng phần của con số với khoảng trống [gap] (tính theo chiều cao chữ số) giữa hai phần. */
    private fun readParts(parts: List<String>, gap: Double, separator: String?, height: Int = 32): DigitReading? {
        val frame = Pictures.noise(420, 90, 21)
        var x = 60
        for ((i, part) in parts.withIndex()) {
            if (i > 0) {
                if (separator != null) Pictures.numberOn(frame, separator, (x + (gap / 2 - 0.12) * height).toInt(), 58, height)
                x += (gap * height).toInt()
            }
            Pictures.numberOn(frame, part, x, 58, height)
            x += Pictures.inkWidth(part, height)
        }
        return reader.read(frame, RectPx(20, 5, x + 40, 85), focusX = x - 30f)
    }

    @Test fun `a wide thousands separator does not drop the leading digits`() {
        for (gap in listOf(0.45, 0.6, 0.75, 0.9)) for (mark in listOf(",", ".")) {
            assertEquals("cách $gap, dấu '$mark'", "1250", readParts(listOf("1", "250"), gap, mark)?.text)
        }
    }

    @Test fun `digits a little apart without a separator are never read as a shorter number`() {
        for (gap in listOf(0.7, 0.9, 1.1)) {
            val reading = readParts(listOf("1", "250"), gap, null)
            assertTrue("cách $gap đọc thành $reading", reading == null || reading.confidence < 0.5f || reading.text == "1250")
        }
    }

    @Test fun `other text colours still work`() {
        assertEquals("432", read("432", 30, 7, Color(120, 230, 90))?.text)
        assertEquals("432", read("432", 30, 8, Color(255, 120, 100))?.text)
    }

    @Test fun `a number cut by the edge of the area is refused instead of shortened`() {
        val frame = Pictures.noise(400, 80, 3)
        Pictures.numberOn(frame, "4320", 100, 55, 34)
        val whole = reader.read(frame, RectPx(80, 5, 300, 75))!!
        assertEquals("4320", whole.text)
        for (right in 125..185 step 4) {
            val cut = reader.read(frame, RectPx(80, 5, right, 75))
            assertTrue("cắt tại x=$right đọc thành $cut", cut == null || cut.confidence < 0.5f || cut.text == "4320")
        }
        for (left in 108..165 step 4) {
            val cut = reader.read(frame, RectPx(left, 5, 300, 75))
            assertTrue("cắt trái tại x=$left đọc thành $cut", cut == null || cut.confidence < 0.5f || cut.text == "4320")
        }
    }

    @Test fun `the number nearest to the focus is chosen`() {
        val frame = Pictures.noise(500, 80, 4)
        Pictures.numberOn(frame, "432", 60, 55, 30); Pictures.numberOn(frame, "27", 300, 55, 30)
        assertEquals("432", reader.read(frame, RectPx(30, 5, 470, 75), focusX = 100f)?.text)
        assertEquals("27", reader.read(frame, RectPx(30, 5, 470, 75), focusX = 330f)?.text)
    }

    @Test fun `letters and noise are never confident numbers`() {
        for ((i, t) in listOf("Arthur", "KING", "x%h", "BATTLE").withIndex()) {
            val reading = read(t, 30, 10 + i)
            assertTrue("$t đọc thành $reading", reading == null || reading.confidence < 0.8f)
        }
        for (seed in 1..20) {
            val reading = reader.read(Pictures.noise(160, 60, seed), RectPx(0, 0, 160, 60))
            assertTrue("nhiễu $seed đọc thành $reading", reading == null || reading.confidence < 0.8f)
        }
    }
}
