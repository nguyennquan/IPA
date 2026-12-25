package com.nguyennquan.rr2autofarmer.testing

import android.graphics.Bitmap
import android.util.Log
import java.io.File

/** Số đo và ảnh thu được khi chạy, lưu trong thư mục riêng của app để lấy ra sau. Không có dữ liệu của game thật. */
object Evidence {
    private val folder: File by lazy { File(Phone.context.filesDir, "test-evidence").apply { mkdirs() } }

    fun write(name: String, text: String) {
        File(folder, name).writeText(text)
        text.lines().forEach { Log.i("RR2Evidence", "$name: $it") }
    }

    fun picture(name: String) {
        val shot = Phone.screenshot() ?: return
        File(folder, "$name.png").outputStream().use { shot.compress(Bitmap.CompressFormat.PNG, 100, it) }
        shot.recycle()
    }
}
