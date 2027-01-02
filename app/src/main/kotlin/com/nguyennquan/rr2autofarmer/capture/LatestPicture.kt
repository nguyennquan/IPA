package com.nguyennquan.rr2autofarmer.capture

import android.annotation.SuppressLint
import android.graphics.PixelFormat
import android.media.Image
import android.media.ImageReader
import android.os.Handler
import android.view.Surface
import com.nguyennquan.rr2autofarmer.core.FrameSize
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Nơi hệ thống vẽ màn hình vào, luôn giữ ảnh mới nhất.
 *
 * Ảnh nào cũng phải được lấy ra ngay khi tới, kể cả lúc chưa ai cần xem. Một ảnh nằm lại trong hàng đợi thì các ảnh sau chỉ lặng lẽ
 * thay chỗ nó: [ImageReader] không báo thêm lần nào nữa, và app không còn thấy gì cho tới hết phiên ghi hình.
 */
internal class LatestPicture(size: FrameSize, handler: Handler) : AutoCloseable {
    private val lock = Any()
    private val arrived = MutableStateFlow(0L)
    private var held: Image? = null
    private var closed = false

    // PixelFormat.RGBA_8888 là định dạng VirtualDisplay vẽ ra; chú thích của ImageReader chỉ liệt kê ImageFormat.
    @SuppressLint("WrongConstant")
    private val reader = ImageReader.newInstance(size.width, size.height, PixelFormat.RGBA_8888, MAX_IMAGES)

    val surface: Surface get() = reader.surface

    init {
        reader.setOnImageAvailableListener({ keepNewest() }, handler)
    }

    /** Đưa ảnh đang giữ cho [block]; ảnh chỉ dùng được trong lúc [block] chạy. `null` nếu chưa có ảnh nào. */
    fun <T> read(block: (Image) -> T): T? = synchronized(lock) { held?.let(block) }

    /** Chờ hệ thống vẽ xong một ảnh mới. Hết [limitMs] mà chưa có nghĩa là màn hình đứng yên, ảnh đang giữ vẫn đúng. */
    suspend fun awaitNew(limitMs: Long) {
        val known = arrived.value
        withTimeoutOrNull(limitMs) { arrived.first { it != known } }
    }

    override fun close() = synchronized(lock) {
        closed = true
        held?.close()
        held = null
        reader.close()
    }

    private fun keepNewest() {
        synchronized(lock) {
            if (closed) return
            val newest = reader.acquireLatestImage() ?: return
            held?.close()
            held = newest
        }
        arrived.value++
    }

    private companion object {
        // Một ảnh đang giữ và hai ảnh để acquireLatestImage() bỏ được ảnh cũ.
        const val MAX_IMAGES = 3
    }
}
