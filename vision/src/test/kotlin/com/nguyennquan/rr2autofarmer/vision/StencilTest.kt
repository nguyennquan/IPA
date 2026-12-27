package com.nguyennquan.rr2autofarmer.vision

import com.nguyennquan.rr2autofarmer.testing.Pictures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Rect
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc

/** Điểm khớp phải đúng bằng phép TM_CCOEFF_NORMED có mask của OpenCV, chỉ khác ở chỗ không đi qua phép biến đổi Fourier. */
class StencilTest {
    init { Pictures.load() }

    private val icon = Pictures.icon(48, Scalar(230.0, 170.0, 50.0), Scalar(120.0, 70.0, 20.0))

    private fun small(mat: Mat, side: Double, method: Int) = Mat().also { Imgproc.resize(mat, it, Size(side, side), 0.0, 0.0, method) }

    private fun gray(rgb: Mat) = Mat().also { Imgproc.cvtColor(rgb, it, Imgproc.COLOR_RGB2GRAY) }

    private fun compare(picture: Mat, template: Mat, mask: Mat) {
        val stencil = Stencil.of(template, mask)!!
        val seen = Picture.of(picture)
        val wanted = Mat()
        val fullMask = Mat().also { if (template.channels() == 1) mask.copyTo(it) else Imgproc.cvtColor(mask, it, Imgproc.COLOR_GRAY2RGB) }
        Imgproc.matchTemplate(picture, template, wanted, Imgproc.TM_CCOEFF_NORMED, fullMask)
        for (y in 0 until wanted.rows()) for (x in 0 until wanted.cols()) {
            assertEquals("($x, $y)", wanted.get(y, x)[0].toFloat(), stencil.scoreAt(seen, x, y), 3e-4f)
        }
    }

    @Test fun `the score equals OpenCV masked correlation in gray and in colour`() {
        val frame = Pictures.noise(90, 70, seed = 4)
        Pictures.paste(frame, icon, 30, 20, 0.5)
        val template = small(icon.first, 24.0, Imgproc.INTER_AREA)
        val mask = small(icon.second, 24.0, Imgproc.INTER_NEAREST)
        compare(frame, template, mask)
        compare(gray(frame), gray(template), mask)
    }

    @Test fun `a mask made of a thin ring is respected`() {
        val template = small(icon.first, 24.0, Imgproc.INTER_AREA); val ring = Mat.zeros(24, 24, CvType.CV_8UC1)
        Imgproc.circle(ring, org.opencv.core.Point(12.0, 12.0), 10, Scalar(255.0), 3)
        compare(Pictures.noise(60, 50, seed = 9), template, ring)
    }

    @Test fun `a flat area never matches`() {
        val flat = Mat(40, 40, CvType.CV_8UC3, Scalar(90.0, 90.0, 90.0))
        val stencil = Stencil.of(small(icon.first, 24.0, Imgproc.INTER_AREA), small(icon.second, 24.0, Imgproc.INTER_NEAREST))!!
        assertTrue(stencil.scoreAt(Picture.of(flat), 5, 5) <= 0f)
    }

    @Test fun `a template without enough pixels or without contrast is refused`() {
        val template = small(icon.first, 24.0, Imgproc.INTER_AREA)
        assertNull(Stencil.of(template, Mat.zeros(24, 24, CvType.CV_8UC1)))
        assertNull(Stencil.of(Mat(24, 24, CvType.CV_8UC3, Scalar(9.0, 9.0, 9.0)), Mat(24, 24, CvType.CV_8UC1, Scalar(255.0))))
    }

    @Test fun `the best places come first and do not repeat each other`() {
        val frame = Pictures.noise(160, 90, seed = 6)
        Pictures.paste(frame, icon, 20, 30, 0.5); Pictures.paste(frame, icon, 110, 40, 0.5, brightness = 0.8)
        val stencil = Stencil.of(small(icon.first, 24.0, Imgproc.INTER_AREA), small(icon.second, 24.0, Imgproc.INTER_NEAREST))!!
        val places = stencil.places(Picture.of(frame), limit = 5, minScore = 0.7f)
        assertEquals("$places", 2, places.size)
        assertEquals(20f, places.minOf { it.x }.toFloat(), 1f); assertEquals(110f, places.maxOf { it.x }.toFloat(), 1f)
        assertTrue(places[0].score >= places[1].score)
    }

    @Test fun `looking closely finds the exact pixel`() {
        val frame = Pictures.noise(60, 60, seed = 8)
        Pictures.paste(frame, icon, 13, 9, 0.5)
        val stencil = Stencil.of(small(icon.first, 24.0, Imgproc.INTER_AREA), small(icon.second, 24.0, Imgproc.INTER_NEAREST))!!
        val seen = Picture.of(frame.submat(Rect(6, 3, 38, 38)))
        val place = stencil.closest(seen)!!
        assertEquals(7 to 6, place.x to place.y)
        val mean = stencil.meanUnder(seen, place.x, place.y)
        val expected = Core.mean(frame.submat(Rect(13, 9, 24, 24)), small(icon.second, 24.0, Imgproc.INTER_NEAREST)).`val`
        for (c in 0..2) assertEquals(expected[c], mean[c], 0.6)
    }

    /** Icon tìm thô chỉ rộng khoảng 12 pixel nên lệch một pixel đã mất nhiều điểm. */
    @Test fun `no place is missed at any offset and the score is the true peak`() {
        val stencil = Stencil.of(gray(small(icon.first, 12.0, Imgproc.INTER_AREA)), small(icon.second, 12.0, Imgproc.INTER_NEAREST))!!
        for (dy in 0..2) for (dx in 0..2) for (shift in listOf(0.0, 0.5)) {
            val frame = Pictures.noise(640, 360, seed = 11 + dx)
            Pictures.paste(frame, icon, 200 + 4 * dx, 120 + 4 * dy, 1.0)
            val reduced = Mat()
            Imgproc.resize(gray(frame).submat((shift * 4).toInt(), 360, (shift * 4).toInt(), 640), reduced, Size(160.0, 90.0), 0.0, 0.0, Imgproc.INTER_AREA)
            val picture = Picture.of(reduced)
            val everywhere = (0..90 - 12).flatMap { y -> (0..160 - 12).map { x -> Stencil.Place(x, y, stencil.scoreAt(picture, x, y)) } }.maxBy { it.score }
            val found = stencil.places(picture, limit = 3, minScore = 0.45f)
            assertEquals("lệch ($dx, $dy), $shift", everywhere, found.first())
        }
    }
}
