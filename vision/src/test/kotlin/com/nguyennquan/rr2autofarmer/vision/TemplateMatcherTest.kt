package com.nguyennquan.rr2autofarmer.vision

import com.nguyennquan.rr2autofarmer.core.RectPx
import com.nguyennquan.rr2autofarmer.testing.Pictures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.opencv.core.Mat
import org.opencv.core.Scalar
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

    @Test fun `only the requested area is searched`() {
        val frame = Pictures.noise(1280, 720)
        Pictures.paste(frame, gold, 700, 300, 1.0)
        assertNull(TemplateMatcher.find(frame, template(gold, "gold"), RectPx(0, 0, 640, 720), scales(1.0), 0.8f))
        assertNotNull(TemplateMatcher.find(frame, template(gold, "gold"), RectPx(680, 280, 800, 400), scales(1.0), 0.8f))
        assertNull("vùng nhỏ hơn icon", TemplateMatcher.find(frame, template(gold, "gold"), RectPx(700, 300, 720, 320), scales(1.0), 0.8f))
    }
}
