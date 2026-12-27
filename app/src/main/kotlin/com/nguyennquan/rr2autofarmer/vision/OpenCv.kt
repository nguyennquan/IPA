package com.nguyennquan.rr2autofarmer.vision

import org.opencv.android.OpenCVLoader
import org.opencv.core.Core

/** Thư viện native của OpenCV. Phải nạp trước khi tạo bất kỳ `Mat` nào, nên app nạp ngay lúc khởi động. */
object OpenCv {
    @Volatile var isLoaded = false
        private set

    fun load() {
        isLoaded = OpenCVLoader.initLocal()
        // Bản OpenCV cho Android x86 kèm thư viện IPP nhưng IPP chọn nhầm nhánh lệnh chậm: đo trên Android Emulator, phép
        // biến đổi Fourier 64-bit mất 9,7 ms khi có IPP và 0,8 ms khi không. Máy ARM không có IPP nên không đổi gì.
        if (isLoaded) Core.setUseIPP(false)
    }
}
