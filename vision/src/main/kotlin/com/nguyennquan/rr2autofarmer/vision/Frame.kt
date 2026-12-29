package com.nguyennquan.rr2autofarmer.vision

import com.nguyennquan.rr2autofarmer.core.FrameSize
import com.nguyennquan.rr2autofarmer.core.RectPx
import com.nguyennquan.rr2autofarmer.ocr.TextLine
import com.nguyennquan.rr2autofarmer.ocr.TextWord
import org.opencv.core.Mat

/** Khung hình RGB 8-bit. Người tạo giải phóng [rgb]. [hidden] là các vùng bị cửa sổ nổi của app che. */
class Frame(val id: Long, val timeMs: Long, val rgb: Mat, val hidden: List<RectPx> = emptyList()) {
    val size = FrameSize(rgb.cols(), rgb.rows())

    /** Vùng theo tỷ lệ của khung hình. */
    internal fun part(left: Float, top: Float, right: Float, bottom: Float) =
        RectPx((left * size.width).toInt(), (top * size.height).toInt(), (right * size.width).toInt(), (bottom * size.height).toInt())

    internal fun covers(area: RectPx) = hidden.any { it.intersects(area) }
}

/** Khung hình cùng phần chữ đã đọc được, bỏ chữ nằm dưới cửa sổ nổi. */
internal class Scene(val frame: Frame, allLines: List<TextLine>) {
    val lines: List<TextLine> = allLines.filterNot { frame.covers(it.bounds) }
    val words: List<TextWord> = lines.flatMap { it.words }

    private val places = ArrayList<RectPx>()
    private var blocked = false

    /** [place] là chỗ ghi một con số cần đọc. Cửa sổ nổi đè lên nó thì trả về `false`: không được kết luận gì từ chỗ ấy. */
    fun shows(place: RectPx): Boolean {
        places += place
        return !frame.covers(place).also { if (it) blocked = true }
    }

    /** Khi cửa sổ nổi đang che một chỗ ghi số: mọi chỗ ghi số của màn hình này. Không che chỗ nào thì rỗng. */
    val mustSee: List<RectPx> get() = if (blocked) places.toList() else emptyList()
}
