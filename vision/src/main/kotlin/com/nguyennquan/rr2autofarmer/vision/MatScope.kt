package com.nguyennquan.rr2autofarmer.vision

import com.nguyennquan.rr2autofarmer.core.RectPx
import org.opencv.core.Mat
import org.opencv.core.Rect

/** Giữ mọi `Mat` tạm và giải phóng bộ nhớ native ngay khi xong, kể cả khi có exception. */
class MatScope : AutoCloseable {
    private val owned = ArrayList<Mat>()

    fun mat(): Mat = own(Mat())

    fun <T : Mat> own(mat: T): T = mat.also { owned += it }

    override fun close() {
        owned.asReversed().forEach { it.release() }
        owned.clear()
    }
}

inline fun <R> matScope(block: MatScope.() -> R): R = MatScope().use { it.block() }

internal fun RectPx.toCv() = Rect(left, top, width, height)

internal fun RectPx.insideOf(frame: Mat): RectPx {
    val l = left.coerceIn(0, frame.cols())
    val t = top.coerceIn(0, frame.rows())
    return RectPx(l, t, right.coerceIn(l, frame.cols()), bottom.coerceIn(t, frame.rows()))
}
