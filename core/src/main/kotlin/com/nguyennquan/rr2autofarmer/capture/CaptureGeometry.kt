package com.nguyennquan.rr2autofarmer.capture

import com.nguyennquan.rr2autofarmer.core.FrameSize
import com.nguyennquan.rr2autofarmer.core.PointPx
import com.nguyennquan.rr2autofarmer.core.RectPx
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * Quan hệ giữa màn hình thật và khung hình đưa cho bộ nhận diện.
 *
 * Suốt một phiên, hệ thống vẽ màn hình vào một ảnh có cỡ không đổi: giữ nguyên tỷ lệ, to nhất có thể, nằm giữa ảnh.
 * [content] là phần có hình của ảnh đó, và cũng là khung hình. Nhờ vậy xoay máy hay đổi độ phân giải đều không phải tạo lại
 * nơi ghi hình.
 */
data class CaptureGeometry(val display: FrameSize, val content: RectPx) {
    val frame: FrameSize get() = FrameSize(content.width, content.height)

    private val sx get() = display.width.toDouble() / content.width
    private val sy get() = display.height.toDouble() / content.height

    /** Tọa độ chạm trên màn hình thật, luôn nằm trong màn hình. */
    fun toDisplay(point: PointPx): PointPx = PointPx(
        (point.x * sx).toFloat().coerceIn(0f, display.width - 1f),
        (point.y * sy).toFloat().coerceIn(0f, display.height - 1f),
    )

    /** Vùng trên màn hình đổi sang khung hình, làm tròn ra ngoài để không để lọt viền cửa sổ nổi. */
    fun toFrame(area: RectPx): RectPx = area.scaled(1 / sx, 1 / sy).clampTo(frame)

    /** Vùng của khung hình đổi sang màn hình thật, cũng làm tròn ra ngoài. */
    fun toDisplay(area: RectPx): RectPx = area.scaled(sx, sy).clampTo(display)

    private fun RectPx.scaled(x: Double, y: Double): RectPx {
        val l = floor(left * x).toInt(); val t = floor(top * y).toInt()
        return RectPx(l, t, maxOf(l, ceil(right * x).toInt()), maxOf(t, ceil(bottom * y).toInt()))
    }

    companion object {
        const val MAX_SHORT_SIDE = 1080

        /** Cỡ ảnh để ghi màn hình này: luôn nằm ngang như game, và nhỏ hơn màn hình khi màn hình quá lớn. */
        fun picture(display: FrameSize): FrameSize {
            val long = maxOf(display.width, display.height); val short = minOf(display.width, display.height)
            if (short <= MAX_SHORT_SIDE) return FrameSize(long, short)
            return FrameSize((long.toDouble() * MAX_SHORT_SIDE / short / 2).roundToInt() * 2, MAX_SHORT_SIDE)
        }

        fun of(display: FrameSize, picture: FrameSize): CaptureGeometry {
            val scale = minOf(picture.width.toDouble() / display.width, picture.height.toDouble() / display.height)
            val width = (display.width * scale).roundToInt(); val height = (display.height * scale).roundToInt()
            val left = (picture.width - width) / 2; val top = (picture.height - height) / 2
            return CaptureGeometry(display, RectPx(left, top, left + width, top + height))
        }
    }
}
