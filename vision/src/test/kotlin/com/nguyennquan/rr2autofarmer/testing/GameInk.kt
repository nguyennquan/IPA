package com.nguyennquan.rr2autofarmer.testing

import com.nguyennquan.rr2autofarmer.assets.GameFont
import com.nguyennquan.rr2autofarmer.assets.NtxTexture
import org.opencv.core.Mat
import org.opencv.core.Rect
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.roundToInt

/** Vẽ chữ bằng font thật của game (chỉ có trên máy phân tích) theo cách shader của game vẽ: viền tối rồi tới ruột chữ. */
internal class GameInk {
    val font = GameFont.parse(Pictures.realAsset("font_medium.font"))!!
    val page = NtxTexture.decode(Pictures.realAsset("font_mediumdefaultfont_p00_00.ntx"))!!

    /** [height] là chiều cao chữ số tính bằng pixel. Trả về mép phải. */
    fun draw(frame: Mat, text: String, left: Int, baseline: Int, height: Int, edge: Double = 0.5, fill: Scalar = Scalar(255.0, 250.0, 235.0)): Int {
        val scale = height / 37.0
        for ((limit, color) in listOf(edge - 0.22 to Scalar(35.0, 22.0, 18.0), edge to fill)) {
            var pen = left.toDouble()
            for (c in text) {
                val g = font.glyph(c)
                if (g == null) { pen += SPACE * scale; continue }
                val field = Mat(); val ink = Mat()
                Imgproc.resize(page.alpha.submat(Rect(g.left, g.top, g.right - g.left, g.bottom - g.top)), field, Size(), scale, scale, Imgproc.INTER_LINEAR)
                Imgproc.threshold(field, ink, limit * 255, 255.0, Imgproc.THRESH_BINARY)
                val at = Rect((pen + g.offsetX * scale).roundToInt(), (baseline - g.ascent * scale).roundToInt(), field.cols(), field.rows())
                frame.submat(at).setTo(color, ink)
                pen += g.advance * scale
            }
        }
        return (left + width(text, height)).roundToInt()
    }

    fun width(text: String, height: Int): Double = text.sumOf { font.glyph(it)?.advance?.toDouble() ?: SPACE } * height / 37.0

    /** Font của game không có hình cho dấu cách. */
    private companion object { const val SPACE = 10.0 }
}
