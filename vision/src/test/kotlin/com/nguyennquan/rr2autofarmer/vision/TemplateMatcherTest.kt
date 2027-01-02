package com.nguyennquan.rr2autofarmer.vision

import com.nguyennquan.rr2autofarmer.core.RectPx
import com.nguyennquan.rr2autofarmer.testing.Pictures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.opencv.core.Core
import org.opencv.core.Mat
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.abs

class TemplateMatcherTest {
    init { Pictures.load() }

    private val gold = Pictures.icon(64, Scalar(230.0, 170.0, 50.0), Scalar(120.0, 70.0, 20.0))
    private val purple = Pictures.icon(64, Scalar(120.0, 50.0, 200.0), Scalar(50.0, 20.0, 110.0))
    private fun template(p: Pair<Mat, Mat>, name: String) = IconTemplate(name, p.first, p.second)
    private val all = RectPx(0, 0, 1280, 720)

    @Test fun `an icon is found at the right place for every screen scale`() {
        for (scale in listOf(0.6, 1.0, 1.4, 1.69, 2.25)) {
            val frame = Pictures.noise(1280, 720)
            Pictures.paste(frame, gold, 700, 300, scale)
            val hit = TemplateMatcher.find(frame, template(gold, "gold"), all, scales(scale), 0.8f)
            assertNotNull("tỷ lệ $scale", hit)
            assertTrue("lệch vị trí ở tỷ lệ $scale: $hit", abs(hit!!.bounds.left - 700) <= 3 && abs(hit.bounds.top - 300) <= 3)
            assertEquals(64 * scale, hit.bounds.width.toDouble(), 5.0)
        }
    }

    private fun scales(expected: Double) = listOf(0.85, 0.92, 1.0, 1.08, 1.17).map { (it * expected).toFloat() }

    @Test fun `nothing is reported on a background without the icon`() {
        for (seed in 1..4) assertNull(TemplateMatcher.find(Pictures.noise(1280, 720, seed), template(gold, "gold"), all, scales(1.0), 0.8f))
    }

    @Test fun `the same shape in another colour is rejected`() {
        val frame = Pictures.noise(1280, 720)
        Pictures.paste(frame, purple, 200, 200, 1.0)
        assertNull(TemplateMatcher.find(frame, template(gold, "gold"), all, scales(1.0), 0.8f))
        assertNotNull(TemplateMatcher.find(frame, template(purple, "purple"), all, scales(1.0), 0.8f))
    }

    @Test fun `a dimmed icon is found and reported as dimmed`() {
        val frame = Pictures.noise(1280, 720, high = 90.0)
        Pictures.paste(frame, gold, 200, 200, 1.0, brightness = 0.45)
        val hit = TemplateMatcher.find(frame, template(gold, "gold"), all, scales(1.0), 0.8f)!!
        assertEquals(0.45f, hit.brightness, 0.08f)
    }

    @Test fun `a match that is already good enough is not refined any further`() {
        val frame = Pictures.noise(1280, 720)
        Pictures.paste(frame, gold, 700, 300, 1.03)
        fun scaleWhen(goodEnough: Float) = TemplateMatcher.findAll(frame, template(gold, "gold"), all, listOf(1f), 0.8f, 1, goodEnough).single().scale
        assertEquals(1f, scaleWhen(goodEnough = 0.8f), 0f)
        assertEquals(1.03f, scaleWhen(goodEnough = 1f), 0.015f)
    }

    private val blue = Pictures.button(128, Scalar(245.0, 200.0, 95.0), Scalar(40.0, 110.0, 200.0))
    private val violet = Pictures.button(128, Scalar(170.0, 70.0, 200.0), Scalar(235.0, 190.0, 245.0))

    /** Viền nút gồm những nét rộng hai, ba điểm ảnh: lệch nửa điểm là nét nọ đã đè lên nét kia. */
    @Test fun `a button drawn between two pixels is recognised as surely as one drawn on them`() {
        for (light in listOf(1.0, 0.45)) for (between in listOf(false, true)) {
            val frame = Pictures.noise(1280, 360, seed = 5, blur = 5.0, high = 170.0)
            Pictures.paste(frame, if (between) Pictures.betweenPixels(blue, 1.0) else blue, 700, 190, 1.0, light)
            val hit = TemplateMatcher.find(frame, template(blue, "blue").rimOnly(), RectPx(0, 0, 1280, 360), listOf(1f, 0.8f), 0.6f)
            assertTrue("độ sáng $light, giữa hai điểm ảnh: $between, $hit", hit != null && hit.score >= 0.9f)
        }
    }

    /** Trên ảnh thu nhỏ, nét mảnh rơi vào đâu so với lưới điểm ảnh là điểm số đổi nhiều; bước lọc thô không được loại nhầm vì thế. */
    @Test fun `a button is found wherever it falls on the pixel grid`() {
        val icon = template(blue, "blue").rimOnly()
        val missed = ArrayList<String>()
        for (size in listOf(1.0, 0.8)) for (light in listOf(1.0, 0.45)) for (x in 0..3) for (y in 0..3) for (between in listOf(false, true)) {
            val frame = Pictures.noise(640, 300, seed = 5, blur = 5.0, high = 170.0)
            Pictures.paste(frame, if (between) Pictures.betweenPixels(blue, size) else blue, 300 + x, 150 + y, size, light)
            val hit = TemplateMatcher.find(frame, icon, RectPx(0, 0, 640, 300), listOf(1f, 0.8f), 0.77f)
            if (hit == null || abs(hit.bounds.left - 300 - x) > 2 || abs(hit.bounds.top - 150 - y) > 2) missed += "cỡ $size, sáng $light, ($x, $y), giữa hai điểm ảnh $between: $hit"
        }
        assertEquals(emptyList<String>(), missed)
    }

    /** So lại từng điểm quanh chỗ đã thấy là phần đắt nhất của phép tìm, tăng theo bình phương của khoảng này. */
    @Test fun `the sharper the first search, the fewer places are compared again`() {
        val icon = template(gold, "gold")
        assertEquals("icon thường", 32, icon.leeway(192))
        assertEquals("viền nút", 19, icon.rimOnly().leeway(192))
        assertEquals("nút nhỏ vẫn còn vài điểm để dò", 4, icon.rimOnly().leeway(20))
    }

    @Test fun `buttons of the same shape in two colours are found by one search`() {
        val frame = Pictures.noise(1280, 360, seed = 5, blur = 5.0, high = 170.0)
        Pictures.paste(frame, blue, 300, 190, 1.0)
        Pictures.paste(frame, violet, 700, 190, 1.0)
        val both = template(blue, "blue").rimOnly().alongside(listOf(template(violet, "violet").rimOnly()))
        val found = TemplateMatcher.findAll(frame, both, RectPx(0, 0, 1280, 360), listOf(1f), 0.72f, 4, 0.8f).map { it.bounds.left }.sorted()
        assertEquals(listOf(300, 700), found)
    }

    @Test fun `a glinting coin is found at any moment`() {
        val moments = List(Pictures.MOMENTS) { Pictures.coin(64, it) }
        val coin = IconTemplate.averageOf("coin", moments, 64f)
        for ((moment, picture) in moments.withIndex()) for (scale in listOf(0.5, 0.84, 1.13)) {
            val frame = Pictures.noise(400, 160, seed = moment + 1, blur = 8.0, low = 30.0, high = 110.0)
            Pictures.paste(frame, picture, 150, 40, scale)
            val hit = TemplateMatcher.find(frame, coin, RectPx(0, 0, 400, 160), listOf(1f, 0.8f).map { it * scale.toFloat() }, 0.68f)
            assertNotNull("thời điểm $moment, tỷ lệ $scale", hit)
            assertEquals("thời điểm $moment, tỷ lệ $scale", scale, hit!!.scale.toDouble(), 0.08 * scale)
        }
    }

    /** Icon chuyển động không bao giờ giống hẳn ảnh mẫu, nên ở ảnh xám thu nhỏ một cỡ sai vẫn có thể trông hợp hơn. */
    @Test fun `a wrong size that looks better in grey does not hide the right one`() {
        val shape = Pictures.icon(64, Scalar.all(120.0), Scalar.all(210.0)).let { (rgb, mask) -> Mat().also { Core.extractChannel(rgb, it, 0) } to mask }
        val smaller = Mat(64, 64, shape.first.type(), Scalar.all(120.0))
        val shrunk = Mat(); Imgproc.resize(shape.first, shrunk, Size(51.0, 51.0), 0.0, 0.0, Imgproc.INTER_AREA)
        shrunk.copyTo(smaller.submat(6, 57, 6, 57), Mat().also { Imgproc.threshold(shrunk, it, 60.0, 255.0, Imgproc.THRESH_BINARY) })
        fun colours(r: Mat, g: Mat, b: Mat) = Mat().also { Core.merge(listOf(r, g, b), it) }
        val template = IconTemplate("shape", colours(shape.first, shape.first, shape.first), shape.second)
        val frame = Pictures.noise(400, 160, blur = 8.0, low = 30.0, high = 110.0)
        Pictures.paste(frame, colours(shape.first, smaller, shape.first) to shape.second, 150, 40, 1.0)
        val hit = TemplateMatcher.find(frame, template, RectPx(0, 0, 400, 160), listOf(1f, 0.8f), 0.68f)
        assertEquals(1f, hit?.scale ?: 0f, 0.05f)
    }

    @Test fun `only the requested area is searched`() {
        val frame = Pictures.noise(1280, 720)
        Pictures.paste(frame, gold, 700, 300, 1.0)
        assertNull(TemplateMatcher.find(frame, template(gold, "gold"), RectPx(0, 0, 640, 720), scales(1.0), 0.8f))
        assertNotNull(TemplateMatcher.find(frame, template(gold, "gold"), RectPx(680, 280, 800, 400), scales(1.0), 0.8f))
        assertNull("vùng nhỏ hơn icon", TemplateMatcher.find(frame, template(gold, "gold"), RectPx(700, 300, 720, 320), scales(1.0), 0.8f))
    }
}
