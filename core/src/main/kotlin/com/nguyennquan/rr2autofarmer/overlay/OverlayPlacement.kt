package com.nguyennquan.rr2autofarmer.overlay

import com.nguyennquan.rr2autofarmer.core.PointPx
import com.nguyennquan.rr2autofarmer.core.RectPx

/**
 * Tính chỗ đặt cửa sổ nổi để nó không bao giờ nằm trên nút mà app sắp nhấn.
 *
 * Mọi hàm nhận `room`, phần màn hình được phép đặt cửa sổ: cả màn hình, trừ dải bị camera khoét mất. Ở đó vừa không nhìn thấy,
 * vừa có máy không chuyển cú chạm tới app.
 */
object OverlayPlacement {
    private const val STEPS = 8

    /** Chỗ đầu tiên: giữa cạnh trái, dưới các thanh tài nguyên ở lâu đài và trên các ô quân trong trận. */
    fun firstTop(room: RectPx, height: Int): Int = room.top + maxOf(0, room.height - height) / 2

    /** Sau khi xoay máy: giữ nguyên tỷ lệ khoảng cách tới các mép, nên cửa sổ đang bám mép nào thì vẫn bám mép đó. */
    fun follow(window: RectPx, from: RectPx, to: RectPx): RectPx {
        fun move(at: Int, side: Int, before: Int, after: Int) = if (before <= side) 0 else (at.toLong() * maxOf(0, after - side) / (before - side)).toInt()
        val x = to.left + move(window.left - from.left, window.width, from.width, to.width)
        val y = to.top + move(window.top - from.top, window.height, from.height, to.height)
        return keepInside(RectPx(x, y, x + window.width, y + window.height), to)
    }

    /** Giữ nguyên nếu cửa sổ không che điểm nào trong [points]; ngược lại là chỗ gần nhất không che điểm nào, `null` nếu không có. */
    fun makeWay(window: RectPx, points: List<PointPx>, room: RectPx, margin: Int): RectPx? =
        nearest(window, room) { place -> place.expand(margin, margin).let { area -> points.none(area::contains) } }

    /** Như [makeWay], cho các vùng [areas] phải nhìn thấy trọn vẹn. */
    fun uncover(window: RectPx, areas: List<RectPx>, room: RectPx): RectPx? =
        nearest(window, room) { place -> areas.none(place::intersects) }

    private inline fun nearest(window: RectPx, room: RectPx, isClear: (RectPx) -> Boolean): RectPx? {
        if (isClear(window)) return window
        val w = window.width; val h = window.height
        val columns = listOf(window.left) + steps(room.left, room.width - w)
        val rows = listOf(window.top) + steps(room.top, room.height - h)
        return columns.flatMap { x -> rows.map { y -> keepInside(RectPx(x, y, x + w, y + h), room) } }
            .filter(isClear)
            .minByOrNull { distance(it, window) }
    }

    /** Kéo cửa sổ vào trong [room]. */
    fun keepInside(window: RectPx, room: RectPx): RectPx {
        val x = window.left.coerceIn(room.left, maxOf(room.left, room.right - window.width))
        val y = window.top.coerceIn(room.top, maxOf(room.top, room.bottom - window.height))
        return RectPx(x, y, x + window.width, y + window.height)
    }

    private fun steps(from: Int, length: Int) = (0..STEPS).map { from + maxOf(0, length) * it / STEPS }

    private fun distance(a: RectPx, b: RectPx): Long {
        val dx = (a.left - b.left).toLong(); val dy = (a.top - b.top).toLong()
        return dx * dx + dy * dy
    }
}
