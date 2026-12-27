package com.nguyennquan.rr2autofarmer.vision

import org.opencv.core.CvType
import org.opencv.core.Mat
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Ảnh 8-bit chép ra mảng của Kotlin, kèm tổng cộng dồn theo từng hàng để biết ngay tổng của một đoạn pixel bất kỳ. */
internal class Picture private constructor(val width: Int, val height: Int, val channels: Int, val pixels: ShortArray) {
    /** Tổng của các pixel đứng trước cột x trên hàng y, riêng từng kênh, tại `(y * (width + 1) + x) * channels`. */
    val sums = IntArray((width + 1) * height * channels)

    /** Tương tự cho tổng bình phương của mọi kênh, tại `y * (width + 1) + x`. */
    val squares = IntArray((width + 1) * height)

    init {
        for (y in 0 until height) {
            var pixel = y * width * channels
            var sum = y * (width + 1) * channels
            var square = y * (width + 1)
            for (x in 0 until width) {
                var energy = squares[square]
                repeat(channels) {
                    val value = pixels[pixel++].toInt()
                    sums[sum + channels] = sums[sum] + value
                    sum++
                    energy += value * value
                }
                squares[++square] = energy
            }
        }
    }

    companion object {
        /** [mat] là ảnh 8-bit một hoặc ba kênh. */
        fun of(mat: Mat): Picture {
            require(mat.type() == CvType.CV_8UC1 || mat.type() == CvType.CV_8UC3) { "Kiểu ảnh ${CvType.typeToString(mat.type())} không dùng được" }
            val bytes = ByteArray(mat.rows() * mat.cols() * mat.channels()).also { mat.get(0, 0, it) }
            return Picture(mat.cols(), mat.rows(), mat.channels(), ShortArray(bytes.size) { (bytes[it].toInt() and 0xFF).toShort() })
        }
    }
}

/**
 * Ảnh mẫu ở một cỡ nhất định, chuẩn bị sẵn để so với từng vị trí trên màn hình.
 *
 * Điểm đúng bằng TM_CCOEFF_NORMED có mask của OpenCV. Không dùng `Imgproc.matchTemplate` vì hàm đó đi qua phép biến đổi
 * Fourier số thực 64-bit: với ảnh nhỏ như ở đây, đo trên Android nó chậm hơn cộng thẳng rất nhiều.
 */
internal class Stencil private constructor(val width: Int, val height: Int, private val channels: Int, private val runs: IntArray, private val weights: ShortArray, private val count: Int, val colour: DoubleArray) {
    data class Place(val x: Int, val y: Int, val score: Float)

    /** Phần dư do làm tròn trọng số, theo từng kênh; không bù thì vùng ảnh gần như phẳng bị sai điểm vì độ sáng của nó. */
    private val excess = DoubleArray(channels) { c -> (c until weights.size step channels).sumOf { weights[it].toInt() } / count.toDouble() }

    fun fits(picture: Picture) = picture.channels == channels && picture.width >= width && picture.height >= height

    /** Độ giống từ -1 tới 1 khi góc trên trái của mẫu đặt tại (x, y). Vùng phẳng không giống mẫu nào. */
    fun scoreAt(picture: Picture, x: Int, y: Int): Float {
        val pixels = picture.pixels
        var product = 0L
        var energy = 0L
        var squaredSums = 0.0
        var offset = 0.0
        var weight = 0
        for (run in runs.indices step 3) {
            val row = y + runs[run]; val from = x + runs[run + 1]; val to = x + runs[run + 2]
            val square = row * (picture.width + 1)
            energy += picture.squares[square + to] - picture.squares[square + from]
            val pixel = (row * picture.width + from) * channels
            val length = (to - from) * channels
            // Dạng vòng lặp này để trình biên dịch của Android gộp được nhiều phép nhân vào một lệnh.
            var part = 0
            for (i in 0 until length) part += pixels[pixel + i] * weights[weight + i]
            weight += length
            product += part
        }
        for (channel in 0 until channels) sum(picture, x, y, channel).let { squaredSums += it * it; offset += it * excess[channel] }
        val spread = energy - squaredSums / count
        return if (spread < count * FLAT) -1f else ((product - offset) / (WEIGHT_UNIT * sqrt(spread))).toFloat()
    }

    private fun sum(picture: Picture, x: Int, y: Int, channel: Int): Double {
        var total = 0
        for (run in runs.indices step 3) {
            val start = (y + runs[run]) * (picture.width + 1) + x
            total += picture.sums[(start + runs[run + 2]) * channels + channel] - picture.sums[(start + runs[run + 1]) * channels + channel]
        }
        return total.toDouble()
    }

    /** Màu trung bình của phần ảnh nằm dưới mẫu. */
    fun meanUnder(picture: Picture, x: Int, y: Int) = DoubleArray(channels) { sum(picture, x, y, it) / count }

    /**
     * Nhiều nhất [limit] chỗ giống mẫu nhất, không chỗ nào đè lên quá nửa chỗ khác.
     *
     * Chỉ chấm điểm một phần tư số vị trí, rồi từ những vị trí có triển vọng leo tới đỉnh gần nhất. Icon vắng mặt là
     * trường hợp hay gặp nhất, và khi đó hầu như không có gì để leo.
     */
    fun places(picture: Picture, limit: Int, minScore: Float): List<Place> {
        if (!fits(picture)) return emptyList()
        val columns = (picture.width - width) / GRID + 1; val rows = (picture.height - height) / GRID + 1
        val scores = FloatArray(columns * rows)
        for (y in 0 until rows) for (x in 0 until columns) scores[y * columns + x] = scoreAt(picture, x * GRID, y * GRID)
        val peaks = ArrayList<Place>()
        for (y in 0 until rows) for (x in 0 until columns) {
            val score = scores[y * columns + x]
            if (score < minScore - GRID_LOSS) continue
            val isTop = (maxOf(0, y - 1)..minOf(rows - 1, y + 1)).all { v -> (maxOf(0, x - 1)..minOf(columns - 1, x + 1)).all { u -> scores[v * columns + u] <= score } }
            if (isTop) climb(picture, Place(x * GRID, y * GRID, score)).takeIf { it.score >= minScore }?.let { peaks += it }
        }
        val found = ArrayList<Place>()
        for (p in peaks.sortedByDescending { it.score }) {
            if (found.size < limit && found.none { abs(it.x - p.x) <= width / 2 && abs(it.y - p.y) <= height / 2 }) found += p
        }
        return found
    }

    /** Chỗ giống nhất trong một vùng chỉ rộng hơn mẫu chút ít. */
    fun closest(picture: Picture): Place? {
        if (!fits(picture)) return null
        var best = Place(0, 0, -2f)
        for (y in 0..picture.height - height step GRID) for (x in 0..picture.width - width step GRID) {
            val score = scoreAt(picture, x, y)
            if (score > best.score) best = Place(x, y, score)
        }
        return climb(picture, best)
    }

    private fun climb(picture: Picture, from: Place): Place {
        var top = from
        while (true) {
            val center = top
            for (y in maxOf(0, center.y - 1)..minOf(picture.height - height, center.y + 1)) for (x in maxOf(0, center.x - 1)..minOf(picture.width - width, center.x + 1)) {
                if (x == center.x && y == center.y) continue
                val score = scoreAt(picture, x, y)
                if (score > top.score) top = Place(x, y, score)
            }
            if (top == center) return top
        }
    }

    companion object {
        private const val WEIGHT_UNIT = 32_767.0
        private const val FLAT = 1.0
        private const val GRID = 2

        /** Đỉnh nằm giữa bốn vị trí được chấm thì điểm ở đó thấp hơn đỉnh thật nhiều nhất chừng này. */
        private const val GRID_LOSS = 0.25f
        private const val MIN_PIXELS = 12

        /** `null` nếu mask còn quá ít điểm hoặc mẫu chỉ có một màu. Điểm thuộc mẫu là điểm khác 0 của [mask]. */
        fun of(template: Mat, mask: Mat): Stencil? {
            val picture = Picture.of(template); val cover = Picture.of(mask)
            val channels = picture.channels
            val runs = ArrayList<Int>()
            for (y in 0 until picture.height) {
                var from = -1
                for (x in 0..picture.width) {
                    val inside = x < picture.width && cover.pixels[y * picture.width + x] > 0
                    if (inside && from < 0) from = x
                    if (!inside && from >= 0) { runs += listOf(y, from, x); from = -1 }
                }
            }
            val count = (runs.indices step 3).sumOf { runs[it + 2] - runs[it + 1] }
            if (count < MIN_PIXELS) return null
            val used = (runs.indices step 3).flatMap { i -> (runs[i + 1] until runs[i + 2]).map { runs[i] * picture.width + it } }
            val mean = DoubleArray(channels) { c -> used.sumOf { picture.pixels[it * channels + c].toInt() } / count.toDouble() }
            val centred = DoubleArray(count * channels) { i -> picture.pixels[used[i / channels] * channels + i % channels] - mean[i % channels] }
            val length = sqrt(centred.sumOf { it * it })
            if (length * length < count * FLAT || centred.all { abs(it) < 1e-9 }) return null
            return Stencil(picture.width, picture.height, channels, runs.toIntArray(), ShortArray(centred.size) { (centred[it] / length * WEIGHT_UNIT).roundToInt().toShort() }, count, mean)
        }
    }
}
