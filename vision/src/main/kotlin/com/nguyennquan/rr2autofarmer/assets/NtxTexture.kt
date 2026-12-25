package com.nguyennquan.rr2autofarmer.assets

import com.nguyennquan.rr2autofarmer.vision.matScope
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfByte
import org.opencv.imgcodecs.Imgcodecs
import org.opencv.imgproc.Imgproc

/** Texture `.ntx` đã giải mã: ảnh RGB và kênh trong suốt. Người gọi phải [release]. */
class NtxTexture private constructor(val rgb: Mat, val alpha: Mat) {
    val width: Int get() = rgb.cols()
    val height: Int get() = rgb.rows()

    fun release() {
        rgb.release()
        alpha.release()
    }

    companion object {
        private const val MAX_SIDE = 4096

        /** `null` nếu file hỏng hoặc thuộc dạng nén chưa hỗ trợ. */
        fun decode(data: ByteArray): NtxTexture? {
            val file = KrofFile.parse(data) ?: return null
            return when (file.count) {
                2 -> raw(file)
                3 -> jpegWithAlpha(file)
                else -> null
            }
        }

        private fun size(file: KrofFile, widthIndex: Int): Pair<Int, Int>? {
            val meta = file.buffer(file.count - 1)
            if (meta.capacity() < (widthIndex + 2) * 2) return null
            val width = meta.getShort(widthIndex * 2).toInt() and 0xFFFF
            val height = meta.getShort(widthIndex * 2 + 2).toInt() and 0xFFFF
            return if (width in 1..MAX_SIDE && height in 1..MAX_SIDE) width to height else null
        }

        private fun raw(file: KrofFile): NtxTexture? {
            val (width, height) = size(file, 20) ?: return null
            if (file.size(0) != width * height * 4) return null
            return matScope {
                val rgba = own(Mat(height, width, CvType.CV_8UC4)).apply { put(0, 0, file.bytes(0)) }
                val rgb = Mat()
                val alpha = Mat()
                Imgproc.cvtColor(rgba, rgb, Imgproc.COLOR_RGBA2RGB)
                Core.extractChannel(rgba, alpha, 3)
                NtxTexture(rgb, alpha)
            }
        }

        private fun jpegWithAlpha(file: KrofFile): NtxTexture? {
            val (width, height) = size(file, 28) ?: return null
            if (file.size(0) != width * height) return null
            return matScope {
                val bgr = own(Imgcodecs.imdecode(own(MatOfByte(*file.bytes(1))), Imgcodecs.IMREAD_COLOR))
                if (bgr.cols() != width || bgr.rows() != height) return@matScope null
                val rgb = Mat()
                Imgproc.cvtColor(bgr, rgb, Imgproc.COLOR_BGR2RGB)
                NtxTexture(rgb, Mat(height, width, CvType.CV_8UC1).apply { put(0, 0, file.bytes(0)) })
            }
        }
    }
}
