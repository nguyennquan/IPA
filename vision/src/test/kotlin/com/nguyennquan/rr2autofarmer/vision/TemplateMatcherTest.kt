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
