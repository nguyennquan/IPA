package com.nguyennquan.rr2autofarmer.capture

import android.graphics.Bitmap
import com.nguyennquan.rr2autofarmer.automation.DiagnosticSink
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Lưu khung hình vào thư mục riêng của app, nơi ứng dụng khác không đọc được. Chỉ giữ [keep] ảnh mới nhất. */
class SnapshotStore(private val folder: File, private val capture: ScreenCaptureManager, private val now: () -> Long, private val keep: Int = 40) : DiagnosticSink {

    fun files(): List<File> = folder.listFiles { f -> f.extension == "png" }.orEmpty().sortedByDescending { it.name }

    override suspend fun save(reason: String): String? = withContext(Dispatchers.IO) {
        val file = newFile(reason)
        capture.withFrame(now()) { frame -> Pictures.save(frame.rgb, file) } ?: return@withContext null
        dropOldest()
        file.path
    }

    /** Chép một ảnh có sẵn trong máy vào đây. @throws IOException khi file không phải ảnh. */
    suspend fun add(open: () -> InputStream?): File = withContext(Dispatchers.IO) {
        val bitmap = Pictures.decode(LONGEST_SIDE, open) ?: throw IOException("File này không phải ảnh")
        val file = newFile("nhap")
        folder.mkdirs()
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        dropOldest()
        file
    }

    private fun newFile(reason: String) = File(folder, "${SimpleDateFormat("yyyyMMdd-HHmmss-SSS", Locale.ROOT).format(Date(now()))}-$reason.png")

    private fun dropOldest() = files().drop(keep).forEach { it.delete() }

    private companion object {
        const val LONGEST_SIDE = 4096
    }
}
