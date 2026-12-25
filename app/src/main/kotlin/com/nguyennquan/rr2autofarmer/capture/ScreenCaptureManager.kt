package com.nguyennquan.rr2autofarmer.capture

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.os.Handler
import android.os.HandlerThread
import android.util.DisplayMetrics
import android.view.Display
import com.nguyennquan.rr2autofarmer.core.FrameSize
import com.nguyennquan.rr2autofarmer.core.RectPx
import com.nguyennquan.rr2autofarmer.vision.Frame
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.imgproc.Imgproc

/**
 * Giữ khung hình mới nhất của màn hình trong bộ nhớ. Không ghi file, không gửi đi đâu.
 *
 * Ảnh mới liên tục thay ảnh cũ ngay khi hệ thống vẽ xong, nên [withFrame] luôn cho thấy màn hình của hiện tại;
 * màn hình đứng yên thì ảnh đang giữ vẫn đúng.
 */
class ScreenCaptureManager(context: Context) {
    private class Capture(val projection: MediaProjection, val display: VirtualDisplay, var reader: ImageReader, var geometry: CaptureGeometry) {
        var held: Image? = null
    }

    private val displays = context.getSystemService(DisplayManager::class.java)
    private val handler by lazy { Handler(HandlerThread("rr2-capture").apply { start() }.looper) }
    private val lock = Any()
    private val oneReader = Mutex()
    private val rgb by lazy { Mat() }
    private var capture: Capture? = null
    private var frames = 0L

    private val current = MutableStateFlow<CaptureGeometry?>(null)

    /** `null` khi không ghi màn hình. */
    val geometry: StateFlow<CaptureGeometry?> = current.asStateFlow()

    private val rotation = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = Unit
        override fun onDisplayRemoved(displayId: Int) = Unit
        override fun onDisplayChanged(displayId: Int) {
            if (displayId == Display.DEFAULT_DISPLAY) fitToDisplay()
        }
    }

    /** @throws SecurityException khi hệ thống không chấp nhận quyền ghi màn hình này nữa. */
    fun start(projection: MediaProjection) {
        stop()
        val (size, dpi) = displaySize()
        val geometry = CaptureGeometry.fit(size)
        projection.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() = release(projection)
        }, handler)
        val reader = newReader(geometry.frame)
        val display = checkNotNull(
            projection.createVirtualDisplay(
                "RR2 Auto Farmer", geometry.frame.width, geometry.frame.height, dpi, DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, reader.surface, null, handler,
            ),
        ) { "hệ thống không tạo được màn hình ảo để ghi" }
        synchronized(lock) { capture = Capture(projection, display, reader, geometry) }
        displays.registerDisplayListener(rotation, handler)
        current.value = geometry
        // Máy có thể đã xoay trong lúc hộp thoại xin quyền đang đóng lại.
        handler.post(::fitToDisplay)
    }

    fun stop() {
        synchronized(lock) { capture?.projection }?.let(::release)
    }

    /**
     * Đưa khung hình hiện tại cho [block]; ảnh chỉ dùng được trong lúc [block] chạy. [hidden] là các vùng, theo tọa độ
     * màn hình, đang bị cửa sổ nổi che. `null` nếu chưa có khung hình.
     */
    suspend fun <T> withFrame(now: Long, hidden: () -> List<RectPx> = ::emptyList, block: suspend (Frame) -> T): T? = oneReader.withLock {
        val geometry = synchronized(lock) { capture?.let { c -> c.held?.let { copy(it); c.geometry } } } ?: return null
        block(Frame(++frames, now, rgb, hidden().map(geometry::toFrame).filter { it.width > 0 && it.height > 0 }))
    }

    private fun copy(image: Image) {
        val plane = image.planes[0]
        val wrapped = Mat(image.height, image.width, CvType.CV_8UC4, plane.buffer, plane.rowStride.toLong())
        Imgproc.cvtColor(wrapped, rgb, Imgproc.COLOR_RGBA2RGB)
        wrapped.release()
    }

    // PixelFormat.RGBA_8888 là định dạng VirtualDisplay vẽ ra; chú thích của ImageReader chỉ liệt kê ImageFormat.
    @SuppressLint("WrongConstant")
    private fun newReader(size: FrameSize) = ImageReader.newInstance(size.width, size.height, PixelFormat.RGBA_8888, MAX_IMAGES).apply {
        setOnImageAvailableListener(::keepNewest, handler)
    }

    private fun keepNewest(source: ImageReader) = synchronized(lock) {
        val target = capture?.takeIf { it.reader === source } ?: return
        val newest = source.acquireLatestImage() ?: return
        target.held?.close()
        target.held = newest
    }

    private fun fitToDisplay() {
        val (size, dpi) = displaySize()
        val next = CaptureGeometry.fit(size)
        val old: ImageReader
        synchronized(lock) {
            val target = capture ?: return
            if (target.geometry == next) return
            old = target.reader
            target.held?.close()
            target.held = null
            target.geometry = next
            target.reader = newReader(next.frame)
            target.display.resize(next.frame.width, next.frame.height, dpi)
            target.display.surface = target.reader.surface
        }
        old.close()
        current.value = next
    }

    private fun release(projection: MediaProjection) {
        val ended = synchronized(lock) {
            val target = capture?.takeIf { it.projection === projection } ?: return
            capture = null
            target.held?.close()
            target
        }
        current.value = null
        displays.unregisterDisplayListener(rotation)
        ended.display.release()
        ended.reader.close()
        ended.projection.stop()
    }

    private fun displaySize(): Pair<FrameSize, Int> {
        val metrics = DisplayMetrics()
        // Kích thước thật theo hướng xoay hiện tại, gồm cả tai thỏ và thanh điều hướng: đúng hệ tọa độ của cử chỉ.
        @Suppress("DEPRECATION") displays.getDisplay(Display.DEFAULT_DISPLAY).getRealMetrics(metrics)
        return FrameSize(metrics.widthPixels, metrics.heightPixels) to metrics.densityDpi
    }

    private companion object {
        // Một ảnh đang giữ và hai ảnh để acquireLatestImage() bỏ được ảnh cũ.
        const val MAX_IMAGES = 3
    }
}
