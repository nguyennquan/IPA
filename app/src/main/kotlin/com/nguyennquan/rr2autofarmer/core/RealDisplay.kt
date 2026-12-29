package com.nguyennquan.rr2autofarmer.core

import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.util.DisplayMetrics
import android.view.Display

/** Màn hình vật lý theo hướng xoay hiện tại, gồm cả tai thỏ và thanh điều hướng: đúng hệ tọa độ của cử chỉ. */
class RealDisplay(context: Context) {
    private val displays = context.getSystemService(DisplayManager::class.java)

    val size: FrameSize get() = metrics().let { FrameSize(it.widthPixels, it.heightPixels) }
    val densityDpi: Int get() = metrics().densityDpi

    /** Cả màn hình trừ những dải bị camera hay tai thỏ khoét mất. Android 9 trở xuống không cho app nền hỏi điều này. */
    val clearArea: RectPx get() {
        val whole = size
        val cut = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) display.cutout else null
        if (cut == null) return RectPx(0, 0, whole.width, whole.height)
        return RectPx(cut.safeInsetLeft, cut.safeInsetTop, whole.width - cut.safeInsetRight, whole.height - cut.safeInsetBottom)
    }

    private val display: Display get() = displays.getDisplay(Display.DEFAULT_DISPLAY)

    @Suppress("DEPRECATION") // Cách thay thế chỉ có từ Android 11 và cần một cửa sổ đang hiện.
    private fun metrics() = DisplayMetrics().also(display::getRealMetrics)
}
