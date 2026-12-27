package com.nguyennquan.rr2autofarmer.ocr

import com.nguyennquan.rr2autofarmer.core.FrameSize
import com.nguyennquan.rr2autofarmer.core.GameUiScale
import com.nguyennquan.rr2autofarmer.core.RectPx

/**
 * Phóng ảnh bao nhiêu lần trước khi đưa cho OCR.
 *
 * Tài liệu ML Kit khuyên mỗi ký tự cao từ 16 đến 24 pixel. Con số nhỏ nhất app phải đọc, cup của đối thủ, chỉ cao 13,4 đơn
 * vị UI, nên cỡ ảnh tính theo đơn vị UI của game chứ không theo bề rộng màn hình.
 */
object TextScale {
    /** Số pixel cho một đơn vị UI khi đọc cả màn hình; lớn hơn nữa thì chậm hơn mà không đọc đúng hơn. */
    const val WHOLE = 1.4

    /** Như trên, khi đọc lại riêng một vùng nhỏ. */
    const val CLOSE = 1.8

    /** ML Kit từ chối ảnh có cạnh dưới 32 pixel. */
    const val MIN_SIDE = 32

    fun of(frame: FrameSize, area: RectPx): Double {
        val whole = area.width * 2 > frame.width && area.height * 2 > frame.height
        val scale = (if (whole) WHOLE else CLOSE) / GameUiScale.pixelsPerUnit(frame)
        return maxOf(scale, MIN_SIDE.toDouble() / minOf(area.width, area.height))
    }
}
