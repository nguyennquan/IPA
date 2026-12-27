package com.nguyennquan.rr2autofarmer.ocr

import com.nguyennquan.rr2autofarmer.testing.Pictures
import org.junit.Assert.assertEquals
import org.junit.Test
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Point
import org.opencv.core.Rect
import org.opencv.core.Scalar
import org.opencv.imgproc.Imgproc

/** Mười chữ số được so cùng lúc bằng một phép nhân ma trận; điểm phải đúng bằng khi trượt từng mẫu một. */
class DigitGlyphsTest {
    init { Pictures.load() }

    private val shapes = ('0'..'9').associateWith { canvas(Pictures.glyph(it)) }
    private val glyphs = DigitGlyphs.fromPictures(('0'..'9').associateWith(Pictures::glyph))

    private fun canvas(picture: Mat): Mat {
        val binary = Mat(); Imgproc.threshold(picture, binary, 127.0, 255.0, Imgproc.THRESH_BINARY)
        return DigitGlyphs.canvas(Imgproc.boundingRect(binary), picture)!!
    }

    private fun sliding(ink: Mat, shape: Mat): Double {
        val padded = Mat(); val result = Mat()
        Core.copyMakeBorder(ink, padded, 1, 1, 2, 2, Core.BORDER_CONSTANT, Scalar(0.0))
        Imgproc.matchTemplate(padded, shape, result, Imgproc.TM_CCOEFF_NORMED)
        return Core.minMaxLoc(result).maxVal
    }

    @Test fun `comparing all digits at once gives the scores of sliding them one by one`() {
        for ((drawn, shape) in shapes) {
            // Chữ số thật trên màn hình bị méo, sứt và lệch một chút so với mẫu.
            val worn = shape.clone()
            Imgproc.circle(worn, Point(12.0 + (drawn - '0'), 24.0), 3, Scalar(0.0), -1)
            Imgproc.circle(worn, Point(22.0, 8.0), 2, Scalar(255.0), -1)
            val moved = Mat.zeros(worn.size(), CvType.CV_8UC1)
            worn.submat(Rect(0, 1, worn.cols() - 2, worn.rows() - 1)).copyTo(moved.submat(Rect(2, 0, worn.cols() - 2, worn.rows() - 1)))
            for (ink in listOf(shape, worn, moved)) {
                val scores = glyphs.scores(ink)
                assertEquals(shapes.keys, scores.keys)
                for ((char, score) in scores) assertEquals("$drawn so với $char", sliding(ink, shapes.getValue(char)), score, 1e-4)
            }
        }
    }

    @Test fun `an empty picture resembles nothing`() {
        glyphs.scores(Mat.zeros(DigitGlyphs.HEIGHT + 4, DigitGlyphs.WIDTH, CvType.CV_8UC1)).values.forEach { assertEquals(0.0, it, 1e-9) }
    }
}
