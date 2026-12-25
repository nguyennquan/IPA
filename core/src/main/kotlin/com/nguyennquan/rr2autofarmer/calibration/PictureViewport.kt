package com.nguyennquan.rr2autofarmer.calibration

import com.nguyennquan.rr2autofarmer.core.RelativeRect

/** Phần ảnh đang hiện khi người dùng phóng to để khoanh vùng cho chính xác. Mọi tọa độ tính theo tỷ lệ 0..1. */
data class PictureViewport(val zoom: Float = 1f, val left: Float = 0f, val top: Float = 0f) {

    fun toPicture(x: Float, y: Float): Pair<Float, Float> = (left + x / zoom) to (top + y / zoom)

    fun toView(x: Float, y: Float): Pair<Float, Float> = (x - left) * zoom to (y - top) * zoom

    /** Hai ngón tay phóng ảnh quanh điểm giữa chúng và kéo ảnh đi theo. */
    fun moved(zoomBy: Float, focusX: Float, focusY: Float, panX: Float = 0f, panY: Float = 0f): PictureViewport {
        val next = (zoom * zoomBy).coerceIn(1f, MAX_ZOOM)
        val (x, y) = toPicture(focusX, focusY)
        val room = 1f - 1f / next
        return PictureViewport(next, (x - (focusX + panX) / next).coerceIn(0f, room), (y - (focusY + panY) / next).coerceIn(0f, room))
    }

    companion object {
        private const val MAX_ZOOM = 12f

        /** Vùng giữa hai điểm, cắt theo mép ảnh. `null` khi hai điểm thẳng hàng nên chưa thành vùng. */
        fun selection(from: Pair<Float, Float>, to: Pair<Float, Float>): RelativeRect? = RelativeRect(
            minOf(from.first, to.first).coerceIn(0f, 1f), minOf(from.second, to.second).coerceIn(0f, 1f),
            maxOf(from.first, to.first).coerceIn(0f, 1f), maxOf(from.second, to.second).coerceIn(0f, 1f),
        ).takeIf { it.isValid }
    }
}
