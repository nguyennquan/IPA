package com.nguyennquan.rr2autofarmer.core

import android.content.Context
import android.hardware.display.DisplayManager
import android.util.DisplayMetrics
import android.view.Display

/** Màn hình vật lý theo hướng xoay hiện tại, gồm cả tai thỏ và thanh điều hướng: đúng hệ tọa độ của cử chỉ. */
class RealDisplay(context: Context) {
    private val displays = context.getSystemService(DisplayManager::class.java)

    val size: FrameSize get() = metrics().let { FrameSize(it.widthPixels, it.heightPixels) }
    val densityDpi: Int get() = metrics().densityDpi

    @Suppress("DEPRECATION") // Cách thay thế chỉ có từ Android 11 và cần một cửa sổ đang hiện.
    private fun metrics() = DisplayMetrics().also { displays.getDisplay(Display.DEFAULT_DISPLAY).getRealMetrics(it) }
}
