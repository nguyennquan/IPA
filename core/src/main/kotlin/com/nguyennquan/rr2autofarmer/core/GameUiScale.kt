package com.nguyennquan.rr2autofarmer.core

/**
 * Tỷ lệ UI của game: số pixel màn hình cho một đơn vị UI.
 *
 * Công thức đọc được từ `keen::Application::updateResolution` của bản 12.11.0. Nhờ nó, icon lấy từ asset
 * được phóng đúng cỡ ngay lần đầu thay vì dò mù nhiều tỷ lệ.
 */
object GameUiScale {
    private const val BASE_WIDTH = 960f
    private const val BASE_HEIGHT = 640f
    private const val SNAP_TO_ONE_ABOVE = 0.86f
    private const val MIN_SCALE = 0.3f

    fun pixelsPerUnit(frame: FrameSize): Float {
        val fit = maxOf(BASE_WIDTH / frame.width, BASE_HEIGHT / frame.height)
        val scale = when {
            fit >= 1f -> fit
            fit > SNAP_TO_ONE_ABOVE -> 1f
            else -> maxOf(fit, MIN_SCALE)
        }
        return 1f / scale
    }
}
