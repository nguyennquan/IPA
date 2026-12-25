package com.nguyennquan.rr2autofarmer.ocr

import com.nguyennquan.rr2autofarmer.assets.GameFont
import com.nguyennquan.rr2autofarmer.assets.NtxTexture
import com.nguyennquan.rr2autofarmer.core.RectPx
import com.nguyennquan.rr2autofarmer.testing.Pictures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.opencv.core.Mat
import org.opencv.core.Rect
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import java.io.File
import kotlin.math.roundToInt

/**
 * Đo bộ đọc số trên chữ số vẽ từ font THẬT của game (distance field) đặt lên nền nhiễu.
 *
 * Chỉ chạy trên máy có asset. Đây là ảnh dựng từ font, chưa phải ảnh chụp màn hình thật, nên con số đo được
 * chỉ nói về thuật toán.
 */
class DigitReaderAccuracyTest {
    init { Pictures.load() }

    private val font by lazy { GameFont.parse(Pictures.realAsset("font_medium.font"))!! }
    private val page by lazy { NtxTexture.decode(Pictures.realAsset("font_mediumdefaultfont_p00_00.ntx"))!! }

    /** Vẽ theo đúng số đo của font: viền tối ở mức trường khoảng cách thấp, ruột chữ ở mức cao hơn. Trả về mép phải. */
    private fun draw(frame: Mat, text: String, left: Int, baseline: Int, height: Int, edge: Double, fill: Scalar): Int {
        val scale = height / 37.0
        for ((limit, color) in listOf(edge - 0.22 to Scalar(35.0, 22.0, 18.0), edge to fill)) {
            var pen = left.toDouble()
            for (c in text) {
                val g = font.glyph(c)!!
                val field = Mat(); val ink = Mat()
                Imgproc.resize(page.alpha.submat(Rect(g.left, g.top, g.right - g.left, g.bottom - g.top)), field, Size(), scale, scale, Imgproc.INTER_LINEAR)
                Imgproc.threshold(field, ink, limit * 255, 255.0, Imgproc.THRESH_BINARY)
                val at = Rect((pen + g.offsetX * scale).roundToInt(), (baseline - g.ascent * scale).roundToInt(), field.cols(), field.rows())
                frame.submat(at).setTo(color, ink)
                pen += g.advance * scale
            }
        }
        return (left + text.sumOf { font.glyph(it)!!.advance } * scale).roundToInt()
    }

    @Test fun `accuracy on numbers drawn with the real font`() {
        val glyphs = DigitGlyphs.fromGame(font, mapOf(0 to page))!!
        val reader = DigitReader(glyphs)
        val random = Pictures.random(7)
        var correct = 0
        val missed = ArrayList<String>(); val unsure = ArrayList<String>(); val wrong = ArrayList<String>()
        val total = 480
        var nanos = 0L
        for (i in 0 until total) {
            val value = when (i % 4) { 0 -> random.nextInt(10); 1 -> random.nextInt(100); 2 -> 100 + random.nextInt(900); else -> 1000 + random.nextInt(99_000) }
            val text = if (value >= 1000 && i % 8 == 3) "%,d".format(java.util.Locale.US, value) else value.toString()
            val height = listOf(16, 20, 26, 34, 44, 58)[i % 6]
            val frame = Pictures.noise(height * 7 + 40, height * 2, seed = 100 + i, blur = 1.0 + random.nextDouble() * 5, low = 10.0, high = 90.0 + random.nextInt(80))
            val fill = listOf(Scalar(255.0, 252.0, 240.0), Scalar(255.0, 225.0, 120.0), Scalar(150.0, 235.0, 110.0))[i % 3]
            val end = draw(frame, text, 20 + height / 2, height * 3 / 2, height, edge = 0.46 + random.nextDouble() * 0.08, fill = fill)
            val area = RectPx(6, height / 5, minOf(frame.cols(), end + height), height * 2 - height / 5)
            val t = System.nanoTime()
            val reading = reader.read(frame, area)
            nanos += System.nanoTime() - t
            when {
                reading == null -> missed += "$text cao $height px"
                reading.confidence < 0.8f -> unsure += "$text cao $height px"
                reading.text == value.toString() -> correct++
                else -> wrong += "$text -> ${reading.text} (cao $height px)"
            }
            frame.release()
        }
        val report = "Chữ số từ font thật, nền nhiễu: tổng $total, đúng và chắc chắn $correct, không chắc ${unsure.size}, không đọc được ${missed.size}, SAI mà chắc chắn ${wrong.size}; " +
            "%.2f ms mỗi lần đọc.\nSai: %s\nKhông chắc: %s\nKhông đọc được: %s".format(java.util.Locale.US, nanos / 1e6 / total, wrong, unsure, missed)
        File("build/reports/vision").apply { mkdirs() }.resolve("digits.txt").writeText(report)
        println(report)
        assertEquals("số đọc sai mà vẫn tự tin: $wrong", 0, wrong.size)
        assertTrue(report, correct >= total * 0.95)
    }

    @Test fun `every digit of the real font is distinguishable`() {
        val reader = DigitReader(DigitGlyphs.fromGame(font, mapOf(0 to page))!!)
        for (d in '0'..'9') {
            val frame = Mat(80, 200, org.opencv.core.CvType.CV_8UC3, Scalar(70.0, 60.0, 90.0))
            draw(frame, "$d", 70, 60, 40, 0.5, Scalar(255.0, 255.0, 255.0))
            assertEquals("$d", reader.read(frame, RectPx(20, 8, 180, 72))?.text)
        }
    }
}
