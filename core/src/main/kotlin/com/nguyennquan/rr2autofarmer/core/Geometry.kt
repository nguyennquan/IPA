package com.nguyennquan.rr2autofarmer.core

import kotlinx.serialization.Serializable

/** Kích thước khung hình đã chụp, luôn tính theo pixel vật lý. */
data class FrameSize(val width: Int, val height: Int) {
    init {
        require(width > 0 && height > 0) { "Kích thước khung hình không hợp lệ: ${width}x$height" }
    }

    val isLandscape: Boolean get() = width >= height
}

data class PointPx(val x: Float, val y: Float)

/** Hình chữ nhật pixel, cạnh phải và cạnh dưới không thuộc hình. */
data class RectPx(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    init {
        require(right >= left && bottom >= top) { "Hình chữ nhật ngược: $left,$top,$right,$bottom" }
    }

    val width: Int get() = right - left
    val height: Int get() = bottom - top
    val center: PointPx get() = PointPx((left + right) / 2f, (top + bottom) / 2f)

    fun contains(p: PointPx): Boolean = p.x >= left && p.x < right && p.y >= top && p.y < bottom

    fun intersects(o: RectPx): Boolean = left < o.right && o.left < right && top < o.bottom && o.top < bottom

    fun clampTo(frame: FrameSize): RectPx {
        val l = left.coerceIn(0, frame.width)
        val t = top.coerceIn(0, frame.height)
        return RectPx(l, t, right.coerceIn(l, frame.width), bottom.coerceIn(t, frame.height))
    }

    fun expand(dx: Int, dy: Int): RectPx {
        val l = left - dx
        val t = top - dy
        return RectPx(l, t, maxOf(l, right + dx), maxOf(t, bottom + dy))
    }
}

/** Vùng tương đối 0..1 để một profile dùng được cho nhiều độ phân giải cùng tỷ lệ. */
@Serializable
data class RelativeRect(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val isValid: Boolean
        get() = left in 0f..1f && top in 0f..1f && right in 0f..1f && bottom in 0f..1f && right > left && bottom > top

    fun toPixels(frame: FrameSize): RectPx = RectPx(
        Math.round(left * frame.width),
        Math.round(top * frame.height),
        Math.round(right * frame.width),
        Math.round(bottom * frame.height),
    )

    companion object {
        fun of(area: RectPx, frame: FrameSize) = RelativeRect(
            area.left.toFloat() / frame.width, area.top.toFloat() / frame.height,
            area.right.toFloat() / frame.width, area.bottom.toFloat() / frame.height,
        )
    }
}
