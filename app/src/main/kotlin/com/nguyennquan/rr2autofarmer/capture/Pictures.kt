package com.nguyennquan.rr2autofarmer.capture

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.opencv.android.Utils
import org.opencv.core.Mat
import org.opencv.core.MatOfByte
import org.opencv.imgcodecs.Imgcodecs
import org.opencv.imgproc.Imgproc
import java.io.File
import java.io.InputStream

/** Đổi qua lại giữa ảnh PNG, `Bitmap` để hiển thị và `Mat` RGB để nhận diện. */
object Pictures {
    fun save(rgb: Mat, file: File) {
        val bgr = Mat(); val png = MatOfByte()
        Imgproc.cvtColor(rgb, bgr, Imgproc.COLOR_RGB2BGR)
        check(Imgcodecs.imencode(".png", bgr, png)) { "Không nén được ảnh" }
        file.parentFile?.mkdirs()
        file.writeBytes(png.toArray())
        bgr.release(); png.release()
    }

    /** Người gọi giải phóng `Mat`. */
    fun load(file: File): Mat? = BitmapFactory.decodeFile(file.path)?.let { bitmap -> toRgb(bitmap).also { bitmap.recycle() } }

    /** Giải nén ảnh, giảm một nửa liên tiếp tới khi cạnh dài không quá [maxSide]. `null` nếu nội dung không phải ảnh. */
    fun decode(maxSide: Int, open: () -> InputStream?): Bitmap? {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open()?.use { BitmapFactory.decodeStream(it, null, options) }
        var scale = 1
        while (maxOf(options.outWidth, options.outHeight) / scale > maxSide) scale *= 2
        return open()?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = scale }) }
    }

    /** Người gọi giải phóng `Mat`. */
    fun toRgb(bitmap: Bitmap): Mat {
        val rgba = Mat(); val rgb = Mat()
        Utils.bitmapToMat(bitmap, rgba)
        Imgproc.cvtColor(rgba, rgb, Imgproc.COLOR_RGBA2RGB)
        rgba.release()
        return rgb
    }
}
