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

    /** Nút tròn có khung như ô quân, ô phép của game: nét tối ngoài cùng, vòng [ring] sáng ở giữa, nét tối bên trong, rồi tới nền. */
    fun button(size: Int, ring: Scalar, inside: Scalar): Pair<Mat, Mat> {
        val image = Mat.zeros(size, size, CvType.CV_8UC3)
        val mask = Mat.zeros(size, size, CvType.CV_8UC1)
        val c = Point(size / 2.0, size / 2.0)
        Imgproc.circle(mask, c, size / 2 - 1, Scalar(255.0), -1)
        val line = Scalar(35.0, 20.0, 15.0); val edge = Scalar(ring.`val`[0] * 0.6, ring.`val`[1] * 0.6, ring.`val`[2] * 0.6)
        for ((depth, colour) in listOf(0 to line, 2 to edge, 4 to ring, 8 to edge, 10 to line, 12 to inside)) {
            Imgproc.circle(image, c, size / 2 - 1 - depth, colour, -1)
        }
        return image to mask
    }

    /** Cùng hình đó nhưng nằm lệch nửa điểm ảnh màn hình theo cả hai chiều, như khi game đặt nó ở toạ độ lẻ. */
    fun betweenPixels(icon: Pair<Mat, Mat>, scale: Double): Pair<Mat, Mat> {
        val move = Mat(2, 3, CvType.CV_64F).also { it.put(0, 0, 1.0, 0.0, 0.5 / scale, 0.0, 1.0, 0.5 / scale) }
        fun moved(m: Mat) = Mat().also { Imgproc.warpAffine(m, it, move, m.size(), Imgproc.INTER_LINEAR, Core.BORDER_REPLICATE) }
        return moved(icon.first) to moved(icon.second)
    }

    /** Chiếc cúp hai quai. */
    fun trophy(size: Int): Pair<Mat, Mat> {
        val image = Mat.zeros(size, size, CvType.CV_8UC3)
        val mask = Mat.zeros(size, size, CvType.CV_8UC1)
        fun at(x: Double, y: Double) = Point(size * x, size * y)
        for ((canvas, colour) in listOf(mask to Scalar(255.0), image to Scalar(225.0, 150.0, 45.0))) {
            Imgproc.ellipse(canvas, at(0.5, 0.3), Size(size * 0.42, size * 0.2), 0.0, 0.0, 360.0, colour, size / 10)
            Imgproc.fillConvexPoly(canvas, MatOfPoint(at(0.24, 0.08), at(0.76, 0.08), at(0.62, 0.6), at(0.38, 0.6)), colour)
            Imgproc.rectangle(canvas, at(0.44, 0.55), at(0.56, 0.8), colour, -1)
            Imgproc.rectangle(canvas, at(0.28, 0.8), at(0.72, 0.94), colour, -1)
        }
        Imgproc.line(image, at(0.34, 0.14), at(0.42, 0.52), Scalar(255.0, 235.0, 170.0), size / 12)
        Imgproc.rectangle(image, at(0.28, 0.87), at(0.72, 0.94), Scalar(120.0, 65.0, 20.0), -1)
        return image to mask
    }

    /** Đồng xu lóe sáng: hình không đổi, còn một vệt sáng trắng quét ngang qua giữa chừng [MOMENTS] khung hình. */
    fun coin(size: Int, moment: Int): Pair<Mat, Mat> {
        val image = Mat.zeros(size, size, CvType.CV_8UC3)
        val mask = Mat.zeros(size, size, CvType.CV_8UC1)
        val c = Point(size * 0.5, size * 0.5); val half = size * 0.45
        Imgproc.ellipse(mask, c, Size(half * 0.9, half), 0.0, 0.0, 360.0, Scalar(255.0), -1)
        Imgproc.ellipse(image, c, Size(half * 0.9, half), 0.0, 0.0, 360.0, Scalar(150.0, 90.0, 25.0), -1)
        Imgproc.ellipse(image, c, Size(half * 0.72, half * 0.8), 0.0, 0.0, 360.0, Scalar(225.0, 175.0, 70.0), -1)
        Imgproc.ellipse(image, Point(c.x, c.y - size * 0.1), Size(half * 0.3, half * 0.32), 0.0, 0.0, 360.0, Scalar(140.0, 80.0, 25.0), -1)
        Imgproc.rectangle(image, Point(c.x - half * 0.4, c.y + half * 0.2), Point(c.x + half * 0.4, c.y + half * 0.45), Scalar(140.0, 80.0, 25.0), -1)
        val glint = Mat.zeros(size, size, CvType.CV_8UC3)
        val x = size * (moment - 3) / 9.0
        Imgproc.line(glint, Point(x + size * 0.2, 0.0), Point(x - size * 0.2, size.toDouble()), Scalar(60.0, 70.0, 90.0), size / 2)
        Imgproc.GaussianBlur(glint, glint, Size(0.0, 0.0), size * 0.12)
        Core.add(image, glint, image, mask)
        return image to mask
    }

    const val MOMENTS = 16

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
