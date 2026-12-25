package com.nguyennquan.rr2autofarmer.vision

import org.opencv.android.OpenCVLoader

/** Thư viện native của OpenCV. Phải nạp trước khi tạo bất kỳ `Mat` nào, nên app nạp ngay lúc khởi động. */
object OpenCv {
    @Volatile var isLoaded = false
        private set

    fun load() {
        isLoaded = OpenCVLoader.initLocal()
    }
}
