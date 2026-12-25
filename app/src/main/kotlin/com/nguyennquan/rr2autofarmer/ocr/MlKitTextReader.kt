package com.nguyennquan.rr2autofarmer.ocr

import android.graphics.Bitmap
import android.graphics.Rect
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.nguyennquan.rr2autofarmer.core.RectPx
import kotlinx.coroutines.suspendCancellableCoroutine
import org.opencv.android.Utils
import org.opencv.core.Mat
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.roundToInt

/** Đọc chữ Latin và tiếng Việt bằng mô hình ML Kit đóng gói sẵn trong APK, chạy hoàn toàn trên máy. */
class MlKitTextReader : TextReader, AutoCloseable {
    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    private val small = Mat()
    private var picture: Bitmap? = null

    override suspend fun read(rgb: Mat, area: RectPx): List<TextLine> {
        if (area.width < MIN_SIDE || area.height < MIN_SIDE) return emptyList()
        val part = rgb.submat(area.top, area.bottom, area.left, area.right)
        val scale = minOf(1.0, READ_WIDTH / area.width)
        val source = if (scale == 1.0) part else small.also { Imgproc.resize(part, it, Size(), scale, scale, Imgproc.INTER_AREA) }
        val bitmap = bitmapFor(source.cols(), source.rows())
        Utils.matToBitmap(source, bitmap)
        part.release()
        // Bị hủy giữa chừng thì ML Kit có thể vẫn đang đọc ảnh này, nên lần sau phải dùng ảnh khác.
        picture = null
        val text = recognize(bitmap)
        picture = bitmap
        return text.textBlocks.flatMap { it.lines }.mapNotNull { line(it, scale, area) }
    }

    private fun bitmapFor(width: Int, height: Int): Bitmap =
        picture?.takeIf { it.width == width && it.height == height } ?: Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)

    private suspend fun recognize(bitmap: Bitmap): Text = suspendCancellableCoroutine { done ->
        recognizer.process(InputImage.fromBitmap(bitmap, 0))
            .addOnSuccessListener { done.resume(it) }
            .addOnFailureListener { done.resumeWithException(it) }
    }

    private fun line(line: Text.Line, scale: Double, area: RectPx): TextLine? = line.elements
        .mapNotNull { e -> e.boundingBox?.let { box -> TextWord(e.text, box.inFrame(scale, area), e.confidence) } }
        .sortedBy { it.bounds.left }
        .takeIf { it.isNotEmpty() }
        ?.let(::TextLine)

    private fun Rect.inFrame(scale: Double, area: RectPx): RectPx {
        fun x(v: Int) = (area.left + v / scale).roundToInt().coerceIn(area.left, area.right)
        fun y(v: Int) = (area.top + v / scale).roundToInt().coerceIn(area.top, area.bottom)
        return RectPx(x(left), y(top), maxOf(x(left), x(right)), maxOf(y(top), y(bottom)))
    }

    override fun close() {
        recognizer.close()
        small.release()
    }

    private companion object {
        // ML Kit từ chối ảnh có cạnh dưới 32 pixel.
        const val MIN_SIDE = 32
        // Chữ trong game đủ lớn để đọc ở cỡ này; ảnh lớn hơn chỉ làm chậm.
        const val READ_WIDTH = 1280.0
    }
}
