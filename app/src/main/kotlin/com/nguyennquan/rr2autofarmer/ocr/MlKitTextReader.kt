package com.nguyennquan.rr2autofarmer.ocr

import android.graphics.Bitmap
import android.graphics.Rect
import androidx.core.graphics.createBitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.nguyennquan.rr2autofarmer.core.FrameSize
import com.nguyennquan.rr2autofarmer.core.RectPx
import kotlinx.coroutines.suspendCancellableCoroutine
import org.opencv.android.Utils
import org.opencv.core.Mat
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.roundToInt

/**
 * Đọc chữ Latin và tiếng Việt bằng mô hình ML Kit đóng gói sẵn trong APK, chạy hoàn toàn trên máy.
 *
 * [scale] cho biết phóng phần cần đọc bao nhiêu lần để chữ vừa cỡ với mô hình.
 */
class MlKitTextReader(private val scale: (FrameSize, RectPx) -> Double = TextScale::of) : TextReader {
    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    private val scaled by lazy { Mat() }

    /** Ảnh lớn nhất từng đọc, tức cả màn hình, để dùng lại giữa các lượt; vùng nhỏ mỗi lần một cỡ nên cứ tạo mới. */
    private var picture: Bitmap? = null

    override suspend fun read(rgb: Mat, area: RectPx): List<TextLine> {
        if (area.width < 1 || area.height < 1) return emptyList()
        val scale = scale(FrameSize(rgb.cols(), rgb.rows()), area)
        val part = rgb.submat(area.top, area.bottom, area.left, area.right)
        // Chênh vài phần trăm thì không đáng để vẽ lại cả ảnh.
        val source = if (scale in NEARLY_SAME) part else scaled.also { Imgproc.resize(part, it, Size(), scale, scale, if (scale < 1) Imgproc.INTER_AREA else Imgproc.INTER_LINEAR) }
        val bitmap = bitmapFor(source.cols(), source.rows())
        Utils.matToBitmap(source, bitmap)
        part.release()
        // Bị hủy giữa chừng thì ML Kit có thể vẫn đang đọc ảnh này, nên lần sau phải dùng ảnh khác.
        if (picture === bitmap) picture = null
        val text = recognize(bitmap)
        if (bitmap.byteCount >= (picture?.byteCount ?: 0)) picture = bitmap
        val zoom = bitmap.width.toDouble() / area.width
        return text.textBlocks.flatMap { it.lines }.mapNotNull { line(it, zoom, area) }
    }

    private fun bitmapFor(width: Int, height: Int): Bitmap =
        picture?.takeIf { it.width == width && it.height == height } ?: createBitmap(width, height)

    private suspend fun recognize(bitmap: Bitmap): Text = suspendCancellableCoroutine { done ->
        recognizer.process(InputImage.fromBitmap(bitmap, 0))
            .addOnSuccessListener { done.resume(it) }
            .addOnFailureListener { done.resumeWithException(it) }
    }

    private fun line(line: Text.Line, zoom: Double, area: RectPx): TextLine? = line.elements
        .mapNotNull { e -> e.boundingBox?.let { box -> TextWord(e.text, box.inFrame(zoom, area), e.confidence) } }
        .sortedBy { it.bounds.left }
        .takeIf { it.isNotEmpty() }
        ?.let(::TextLine)

    private fun Rect.inFrame(zoom: Double, area: RectPx): RectPx {
        fun x(v: Int) = (area.left + v / zoom).roundToInt().coerceIn(area.left, area.right)
        fun y(v: Int) = (area.top + v / zoom).roundToInt().coerceIn(area.top, area.bottom)
        return RectPx(x(left), y(top), maxOf(x(left), x(right)), maxOf(y(top), y(bottom)))
    }

    private companion object {
        val NEARLY_SAME = 0.97..1.03
    }
}
