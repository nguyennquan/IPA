package com.nguyennquan.rr2autofarmer.capture

import com.nguyennquan.rr2autofarmer.core.FrameSize
import com.nguyennquan.rr2autofarmer.core.PointPx
import com.nguyennquan.rr2autofarmer.core.RectPx
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/** Quan hệ giữa màn hình thật và khung hình đã chụp; khung hình có thể nhỏ hơn để tiết kiệm bộ nhớ và thời gian. */
data class CaptureGeometry(val display: FrameSize, val frame: FrameSize) {
    private val sx get() = display.width.toDouble() / frame.width
    private val sy get() = display.height.toDouble() / frame.height

    /** Tọa độ chạm trên màn hình thật, luôn nằm trong màn hình. */
    fun toDisplay(point: PointPx): PointPx = PointPx(
        (point.x * sx).toFloat().coerceIn(0f, display.width - 1f),
        (point.y * sy).toFloat().coerceIn(0f, display.height - 1f),
    )

    /** Vùng trên màn hình đổi sang khung hình, làm tròn ra ngoài để không để lọt viền cửa sổ nổi. */
    fun toFrame(area: RectPx): RectPx {
        val l = floor(area.left / sx).toInt(); val t = floor(area.top / sy).toInt()
        return RectPx(l, t, maxOf(l, ceil(area.right / sx).toInt()), maxOf(t, ceil(area.bottom / sy).toInt())).clampTo(frame)
    }

    companion object {
        const val MAX_SHORT_SIDE = 1080

        fun fit(display: FrameSize, maxShortSide: Int = MAX_SHORT_SIDE): CaptureGeometry {
            val short = minOf(display.width, display.height)
            if (short <= maxShortSide) return CaptureGeometry(display, display)
            val scale = maxShortSide.toDouble() / short
            fun even(side: Int) = (side * scale / 2).roundToInt() * 2
            return CaptureGeometry(display, FrameSize(even(display.width), even(display.height)))
        }
    }
}
