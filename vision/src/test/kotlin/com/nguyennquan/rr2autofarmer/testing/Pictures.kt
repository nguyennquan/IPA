package com.nguyennquan.rr2autofarmer.testing

import org.junit.Assume
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfInt
import org.opencv.core.MatOfPoint
import org.opencv.core.Point
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Font
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Random

/** Ảnh TỰ VẼ cho unit test thuật toán. Đây không phải ảnh game và không được tính là kiểm thử với game. */
internal object Pictures {
    init {
        nu.pattern.OpenCV.loadLocally()
    }

    fun load() = Unit

    fun noise(width: Int, height: Int, seed: Int = 1, blur: Double = 3.0, low: Double = 20.0, high: Double = 200.0): Mat {
        val m = Mat(height, width, CvType.CV_8UC3)
        Core.setRNGSeed(seed)
        Core.randu(m, low, high)
        Imgproc.GaussianBlur(m, m, Size(0.0, 0.0), blur)
        Core.normalize(m, m, low, high, Core.NORM_MINMAX)
        return m
    }

    /** Icon hình tròn có hoa văn, kèm mask. */
    fun icon(size: Int, base: Scalar, accent: Scalar): Pair<Mat, Mat> {
        val image = Mat.zeros(size, size, CvType.CV_8UC3)
        val mask = Mat.zeros(size, size, CvType.CV_8UC1)
        val c = Point(size / 2.0, size / 2.0)
        Imgproc.circle(mask, c, size / 2 - 1, Scalar(255.0), -1)
        Imgproc.circle(image, c, size / 2 - 1, base, -1)
        Imgproc.line(image, Point(size * 0.2, size * 0.25), Point(size * 0.75, size * 0.8), accent, size / 8)
        val triangle = MatOfPoint(Point(size * 0.5, size * 0.15), Point(size * 0.85, size * 0.45), Point(size * 0.55, size * 0.5))
        Imgproc.fillConvexPoly(image, triangle, Scalar(250.0, 250.0, 240.0))
        return image to mask
    }

    fun paste(frame: Mat, icon: Pair<Mat, Mat>, left: Int, top: Int, scale: Double, brightness: Double = 1.0) {
        val image = Mat(); val mask = Mat()
        Imgproc.resize(icon.first, image, Size(), scale, scale, Imgproc.INTER_AREA)
        Imgproc.resize(icon.second, mask, Size(), scale, scale, Imgproc.INTER_AREA)
        Core.multiply(image, Scalar.all(brightness), image)
        Imgproc.threshold(mask, mask, 127.0, 255.0, Imgproc.THRESH_BINARY)
        image.copyTo(frame.submat(top, top + image.rows(), left, left + image.cols()), mask)
    }

    fun toMat(image: BufferedImage): Mat {
        val m = Mat(image.height, image.width, CvType.CV_8UC3)
        val bytes = ByteArray(image.width * image.height * 3)
        for (y in 0 until image.height) for (x in 0 until image.width) {
            val rgb = image.getRGB(x, y); val o = (y * image.width + x) * 3
            bytes[o] = (rgb shr 16).toByte(); bytes[o + 1] = (rgb shr 8).toByte(); bytes[o + 2] = rgb.toByte()
        }
        m.put(0, 0, bytes)
        return m
    }

    /** Dùng font đóng kèm app thay vì font hệ thống, để mọi máy vẽ ra cùng một ảnh. */
    val font: Font = Font.createFont(Font.TRUETYPE_FONT, File("../app/src/main/res/font/be_vietnam_pro_semibold.ttf")).deriveFont(Font.ITALIC, 100f)

    /** Bề ngang phần mực của [text] khi vẽ bằng [numberOn] với chiều cao chữ số [digitHeight]. */
    fun inkWidth(text: String, digitHeight: Int): Int {
        val context = java.awt.font.FontRenderContext(null, true, true)
        return font.deriveFont(digitHeight / 0.72f).createGlyphVector(context, text).visualBounds.let { it.x + it.width }.toInt()
    }

    /** Chữ sáng viền tối trên nền nhiễu, giống cách game vẽ số. Trả về ảnh và chiều cao chữ số. */
    fun numberOn(background: Mat, text: String, x: Int, baseline: Int, digitHeight: Int, fill: Color = Color(255, 250, 235), outline: Color = Color(40, 25, 20)) {
        val image = BufferedImage(background.cols(), background.rows(), BufferedImage.TYPE_INT_RGB)
        val bytes = ByteArray((background.total() * 3).toInt()); background.get(0, 0, bytes)
        for (y in 0 until image.height) for (px in 0 until image.width) {
            val o = (y * image.width + px) * 3
            image.setRGB(px, y, Color(bytes[o].toInt() and 255, bytes[o + 1].toInt() and 255, bytes[o + 2].toInt() and 255).rgb)
        }
        val g = image.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        val sized = font.deriveFont(digitHeight / 0.72f)
        val shape = sized.createGlyphVector(g.fontRenderContext, text).getOutline(x.toFloat(), baseline.toFloat())
        g.color = outline; g.stroke = BasicStroke(digitHeight / 6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND); g.draw(shape)
        g.color = fill; g.fill(shape); g.dispose()
        toMat(image).copyTo(background)
    }

    fun glyph(char: Char): Mat {
        val image = BufferedImage(140, 140, BufferedImage.TYPE_BYTE_GRAY)
        val g = image.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.font = font; g.color = Color.WHITE; g.drawString(char.toString(), 25, 110); g.dispose()
        val m = Mat(140, 140, CvType.CV_8UC1)
        m.put(0, 0, (image.raster.dataBuffer as java.awt.image.DataBufferByte).data)
        return m
    }

    /** Asset thật chỉ có trên máy phân tích; không có thì test bị bỏ qua (SKIPPED), không tính là PASS. */
    fun realAsset(name: String): ByteArray {
        val dir = System.getenv("RR2_ASSETS_DIR")
        Assume.assumeTrue("Không có asset thật của game trên máy này", dir != null && File(dir, name).isFile)
        return File(dir, name).readBytes()
    }

    fun random(seed: Long) = Random(seed)
    val jpegQuality get() = MatOfInt(org.opencv.imgcodecs.Imgcodecs.IMWRITE_JPEG_QUALITY, 95)
}

/** Dựng container KROF tối thiểu để kiểm tra bộ đọc mà không cần file của game. */
internal fun krof(vararg chunks: Triple<Int, Int, ByteArray>): ByteArray {
    val header = 12 + 12 * chunks.size
    val out = ByteBuffer.allocate(header + chunks.sumOf { it.third.size }).order(ByteOrder.LITTLE_ENDIAN)
    out.put("KROF".toByteArray()).putShort(0x4101).putShort(chunks.size.toShort()).putInt(0)
    var offset = header
    for ((type, flags, data) in chunks) { out.putInt(offset).putInt(data.size).putShort(type.toShort()).putShort(flags.toShort()); offset += data.size }
    chunks.forEach { out.put(it.third) }
    return out.array()
}

internal fun u16(size: Int, vararg values: Pair<Int, Int>): ByteArray {
    val b = ByteBuffer.allocate(size * 2).order(ByteOrder.LITTLE_ENDIAN)
    values.forEach { (index, value) -> b.putShort(index * 2, value.toShort()) }
    return b.array()
}
