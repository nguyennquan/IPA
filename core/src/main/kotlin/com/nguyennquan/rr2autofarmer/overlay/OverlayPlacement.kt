package com.nguyennquan.rr2autofarmer.overlay

import com.nguyennquan.rr2autofarmer.core.FrameSize
import com.nguyennquan.rr2autofarmer.core.PointPx
import com.nguyennquan.rr2autofarmer.core.RectPx

/** Tính chỗ đặt cửa sổ nổi để nó không bao giờ nằm trên nút mà app sắp nhấn. */
object OverlayPlacement {
    private const val STEPS = 8
    private const val FIRST_PLACE = 0.5f

    /** Chỗ đầu tiên: giữa cạnh trái, dưới các thanh tài nguyên ở lâu đài và trên các ô quân trong trận. */
    fun firstTop(display: FrameSize, height: Int): Int = (maxOf(0, display.height - height) * FIRST_PLACE).toInt()

    /** Sau khi xoay máy: giữ nguyên tỷ lệ khoảng cách tới các mép, nên cửa sổ đang bám mép nào thì vẫn bám mép đó. */
    fun follow(window: RectPx, from: FrameSize, to: FrameSize): RectPx {
        fun move(at: Int, side: Int, before: Int, after: Int) = if (before <= side) 0 else (at.toLong() * maxOf(0, after - side) / (before - side)).toInt()
        val x = move(window.left, window.width, from.width, to.width); val y = move(window.top, window.height, from.height, to.height)
        return keepInside(RectPx(x, y, x + window.width, y + window.height), to)
    }

    /** Giữ nguyên nếu cửa sổ không che điểm nào trong [points]; ngược lại là chỗ gần nhất không che điểm nào, `null` nếu không có. */
    fun makeWay(window: RectPx, points: List<PointPx>, display: FrameSize, margin: Int): RectPx? {
        fun RectPx.isClear() = expand(margin, margin).let { area -> points.none(area::contains) }
        if (window.isClear()) return window
        val w = window.width; val h = window.height
        val columns = listOf(window.left) + steps(display.width - w)
        val rows = listOf(window.top) + steps(display.height - h)
        return columns.flatMap { x -> rows.map { y -> keepInside(RectPx(x, y, x + w, y + h), display) } }
            .filter { it.isClear() }
            .minByOrNull { distance(it, window) }
    }

    /** Kéo cửa sổ vào trong màn hình. */
    fun keepInside(window: RectPx, display: FrameSize): RectPx {
        val x = window.left.coerceIn(0, maxOf(0, display.width - window.width))
        val y = window.top.coerceIn(0, maxOf(0, display.height - window.height))
        return RectPx(x, y, x + window.width, y + window.height)
    }

    private fun steps(room: Int) = (0..STEPS).map { maxOf(0, room) * it / STEPS }

    private fun distance(a: RectPx, b: RectPx): Long {
        val dx = (a.left - b.left).toLong(); val dy = (a.top - b.top).toLong()
        return dx * dx + dy * dy
    }
}
