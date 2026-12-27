package com.nguyennquan.rr2autofarmer.ocr

import com.nguyennquan.rr2autofarmer.assets.GameFont
import com.nguyennquan.rr2autofarmer.assets.NtxTexture
import com.nguyennquan.rr2autofarmer.core.RectPx
import com.nguyennquan.rr2autofarmer.vision.MatScope
import com.nguyennquan.rr2autofarmer.vision.insideOf
import com.nguyennquan.rr2autofarmer.vision.matScope
import com.nguyennquan.rr2autofarmer.vision.toCv
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfDouble
import org.opencv.core.MatOfFloat
import org.opencv.core.MatOfInt
import org.opencv.core.Rect
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** [bounds] là khung của con số trong ảnh gốc. */
data class DigitReading(val text: String, val confidence: Float, val bounds: RectPx)

/** Mẫu của mười chữ số, cùng chiều cao [HEIGHT], canh giữa trên khung [WIDTH]. */
class DigitGlyphs private constructor(shapes: Map<Char, Mat>) {
    private val chars = shapes.keys.toList()

    /** Mỗi hàng là một chữ số ở một vị trí xê dịch, đã trừ trung bình và đưa về độ dài 1. */
    private val table = matScope { Mat().also { Core.vconcat(shapes.values.flatMap { shape -> SHIFTS.map { (x, y) -> own(row(shape, x, y)) } }, it) } }

    init {
        shapes.values.forEach { it.release() }
    }

    fun release() = table.release()

    /** Độ giống (TM_CCOEFF_NORMED) của [canvas] với từng chữ số, ở vị trí khớp nhất khi xê dịch một hai pixel. */
    internal fun scores(canvas: Mat): Map<Char, Double> = matScope {
        val picture = mat(); val mean = own(MatOfDouble()); val deviation = own(MatOfDouble()); val products = mat()
        Core.meanStdDev(canvas, mean, deviation)
        val length = deviation.get(0, 0)[0] * sqrt(canvas.total().toDouble())
        if (length < 1e-6) return@matScope chars.associateWith { 0.0 }
        canvas.convertTo(picture, CvType.CV_32F, 1 / length)
        Core.gemm(table, own(picture.reshape(1, canvas.total().toInt())), 1.0, own(Mat()), 0.0, products)
        val values = FloatArray(products.rows()).also { products.get(0, 0, it) }
        chars.withIndex().associate { (i, char) -> char to (0 until SHIFTS.size).maxOf { values[i * SHIFTS.size + it] }.toDouble() }
    }

    companion object {
        internal const val HEIGHT = 32
        internal const val WIDTH = 40

        /** Nét chữ cách mép khung ít nhất hai pixel nên xê dịch chừng này không cắt mất nét nào. */
        private val SHIFTS = (-1..1).flatMap { y -> (-2..2).map { x -> x to y } }

        private fun row(shape: Mat, dx: Int, dy: Int): Mat = matScope {
            val moved = own(Mat.zeros(shape.size(), CvType.CV_32F)); val picture = mat(); val norm = mat()
            shape.convertTo(picture, CvType.CV_32F)
            val w = shape.cols() - abs(dx); val h = shape.rows() - abs(dy)
            own(picture.submat(Rect(maxOf(0, -dx), maxOf(0, -dy), w, h))).copyTo(own(moved.submat(Rect(maxOf(0, dx), maxOf(0, dy), w, h))))
            Core.subtract(moved, Scalar(Core.mean(moved).`val`[0]), norm)
            Core.normalize(norm, norm)
            own(norm.reshape(1, 1)).clone()
        }

        /** [pictures] là ảnh xám, nét sáng trên nền tối. */
        fun fromPictures(pictures: Map<Char, Mat>): DigitGlyphs =
            DigitGlyphs(pictures.mapNotNull { (char, picture) -> matScope { canvas(ink(picture), picture) }?.let { char to it } }.toMap())

        /** Lấy hình chữ số từ font của game đang cài trên máy. `null` nếu thiếu chữ số nào đó. */
        fun fromGame(font: GameFont, pages: Map<Int, NtxTexture>): DigitGlyphs? {
            val shapes = ('0'..'9').associateWith { char ->
                val cell = font.glyph(char) ?: return null
                val page = pages[cell.page]?.alpha ?: return null
                if (cell.right > page.cols() || cell.bottom > page.rows()) return null
                matScope {
                    val large = mat()
                    Imgproc.resize(own(page.submat(cell.top, cell.bottom, cell.left, cell.right)), large, Size(), 4.0, 4.0, Imgproc.INTER_CUBIC)
                    Imgproc.threshold(large, large, 127.0, 255.0, Imgproc.THRESH_BINARY)
                    canvas(ink(large), large)
                } ?: return null
            }
            return DigitGlyphs(shapes)
        }

        private fun MatScope.ink(picture: Mat): Rect {
            val binary = mat()
            Imgproc.threshold(picture, binary, 127.0, 255.0, Imgproc.THRESH_BINARY)
            return Imgproc.boundingRect(binary)
        }

        /** Đưa phần [box] của ảnh về kích thước chuẩn; `null` nếu quá rộng để là một chữ số. */
        internal fun canvas(box: Rect, picture: Mat): Mat? {
            if (box.width < 1 || box.height < 1) return null
            val width = (box.width.toDouble() * HEIGHT / box.height).roundToInt().coerceAtLeast(3)
            if (width > WIDTH - 4) return null
            return matScope {
                val shape = mat()
                Imgproc.resize(own(picture.submat(box)), shape, Size(width.toDouble(), HEIGHT.toDouble()), 0.0, 0.0, Imgproc.INTER_AREA)
                Mat.zeros(HEIGHT + 4, WIDTH, CvType.CV_8UC1).also { shape.copyTo(own(it.submat(Rect((WIDTH - width) / 2, 2, width, HEIGHT)))) }
            }
        }
    }
}

/**
 * Bộ đọc số độc lập với ML Kit, so từng chữ số với chính font của game.
 *
 * Hai bộ đọc cho cùng kết quả thì số mới được coi là chắc chắn; xem `NumberReader`.
 */
class DigitReader(private val glyphs: DigitGlyphs) {
    private class Digit(val char: Char, val score: Double, val margin: Double)

    private data class Part(val box: Rect, val label: Int)

    /**
     * Đọc con số gần [focusX] nhất trong [area].
     *
     * Vùng phải rộng hơn con số một chút. Nếu con số quá sát mép, hoặc mép cắt ngang một chữ số, thì kết quả là `null`
     * chứ không bao giờ là con số bị cụt. [closedLeft]/[closedRight] báo rằng bên ngoài mép đó là icon, chắc chắn không còn chữ số.
     */
    fun read(rgb: Mat, area: RectPx, focusX: Float = area.center.x, closedLeft: Boolean = false, closedRight: Boolean = false): DigitReading? {
        val zone = area.insideOf(rgb)
        if (zone.width < 6 || zone.height < 8) return null
        return matScope {
            val gray = mat()
            Imgproc.cvtColor(own(rgb.submat(zone.toCv())), gray, Imgproc.COLOR_RGB2GRAY)
            val zoom = (WORK_HEIGHT / gray.rows()).coerceIn(0.5, 6.0)
            val large = mat()
            Imgproc.resize(gray, large, Size(), zoom, zoom, if (zoom > 1) Imgproc.INTER_CUBIC else Imgproc.INTER_AREA)
            val peak = percentile(large, 0.985)
            val otsu = Imgproc.threshold(large, mat(), 0.0, 255.0, Imgproc.THRESH_BINARY or Imgproc.THRESH_OTSU)
            val focus = (focusX - zone.left) * zoom
            fun original(at: Rect) = RectPx(zone.left + (at.x / zoom).toInt(), zone.top + (at.y / zoom).toInt(), zone.left + (at.right / zoom).toInt(), zone.top + (at.bottom / zoom).toInt())
            agree(listOf(otsu, peak * 0.62, peak * 0.75, peak * 0.86).mapNotNull { segment(large, it, focus, closedLeft, closedRight, ::original) })
        }
    }

    /** Các ngưỡng tách chữ khác nhau mà ra số khác nhau thì lấy số dài nhất nhưng không coi là chắc chắn. */
    private fun agree(readings: List<DigitReading>): DigitReading? {
        val best = readings.maxByOrNull { it.confidence } ?: return null
        val solid = readings.filter { it.confidence >= 0.6f }
        if (solid.map { it.text }.distinct().size <= 1) return best
        val longest = solid.maxWith(compareBy<DigitReading> { it.text.length }.thenBy { it.confidence })
        return longest.copy(confidence = longest.confidence * CONTESTED)
    }

    private fun MatScope.percentile(gray: Mat, part: Double): Double {
        val histogram = mat()
        Imgproc.calcHist(listOf(gray), own(MatOfInt(0)), mat(), histogram, own(MatOfInt(256)), own(MatOfFloat(0f, 256f)))
        var left = gray.total() * (1 - part)
        for (level in 255 downTo 0) { left -= histogram.get(level, 0)[0]; if (left <= 0) return level.toDouble() }
        return 0.0
    }

    private fun segment(gray: Mat, threshold: Double, focus: Double, closedLeft: Boolean, closedRight: Boolean, original: (Rect) -> RectPx): DigitReading? = matScope {
        val binary = mat(); val labels = mat(); val stats = mat()
        Imgproc.threshold(gray, binary, threshold, 255.0, Imgproc.THRESH_BINARY)
        val count = Imgproc.connectedComponentsWithStats(binary, labels, stats, mat(), 8, CvType.CV_32S)
        if (count > 200) return@matScope null
        val parts = (1 until count).map { i ->
            val r = Rect(stats.get(i, 0)[0].toInt(), stats.get(i, 1)[0].toInt(), stats.get(i, 2)[0].toInt(), stats.get(i, 3)[0].toInt())
            Part(r, i)
        }
        val candidates = parts.filter { (r) ->
            r.height >= gray.rows() * 0.28 && r.width >= 3 && r.x > 0 && r.y > 0 && r.right < gray.cols() && r.bottom < gray.rows()
        }
        val row = nearestNumber(candidates, parts, focus) ?: return@matScope null
        if (row.size > MAX_DIGITS || mayBeCut(row, parts, gray.cols(), closedLeft, closedRight)) return@matScope null
        val digits = row.map { part ->
            val ink = mat()
            Core.inRange(own(labels.submat(part.box)), Scalar(part.label.toDouble()), Scalar(part.label.toDouble()), ink)
            classify(ink) ?: return@matScope null
        }
        val weakest = digits.minOf { ((it.score - SCORE_ZERO) / (SCORE_FULL - SCORE_ZERO)).coerceIn(0.0, 1.0) * (0.6 + it.margin / MARGIN_FULL * 0.4).coerceAtMost(1.0) }
        val top = row.minOf { it.box.y }
        val whole = Rect(row.first().box.x, top, row.last().box.right - row.first().box.x, row.maxOf { it.box.bottom } - top)
        DigitReading(digits.joinToString("") { it.char.toString() }, (weakest * MAX_CONFIDENCE).toFloat(), original(whole))
    }

    /** Dãy hình cùng chiều cao, cùng hàng và sát nhau, gần tâm cần đọc nhất; cùng khoảng cách thì lấy dãy lớn hơn. */
    private fun nearestNumber(candidates: List<Part>, parts: List<Part>, focus: Double): List<Part>? {
        val clusters = candidates.flatMap { seed -> split(candidates.filter { it.box.looksLikeNeighbourOf(seed.box) }.sortedBy { it.box.x }, parts) }
        fun distance(c: List<Part>) = maxOf(0.0, c.first().box.x - focus, focus - c.last().box.right)
        return clusters.minWithOrNull(compareBy<List<Part>> { distance(it) }.thenByDescending { c -> c.sumOf { it.box.area() } })
    }

    private fun split(row: List<Part>, parts: List<Part>): List<List<Part>> {
        val clusters = arrayListOf(arrayListOf(row.first()))
        for (part in row.drop(1)) if (joined(clusters.last().last().box, part.box, parts)) clusters.last() += part else clusters += arrayListOf(part)
        return clusters
    }

    /** Hai chữ số thuộc cùng một số khi sát nhau, hoặc khi giữa chúng có dấu phẩy hay dấu chấm ngăn hàng nghìn. */
    private fun joined(left: Rect, right: Rect, parts: List<Part>): Boolean {
        val height = left.height
        val gap = right.x - left.right
        if (gap <= height * MAX_GAP) return true
        val slack = height * 0.15 // chữ nghiêng nên dấu phẩy có thể lấn xuống dưới chữ số bên cạnh
        return gap <= height * MAX_GAP_WITH_MARK && parts.any { (box) ->
            box.x >= left.right - slack && box.right <= right.x + slack && box.height <= height * 0.5 && box.middleY >= left.middleY + height * 0.25
        }
    }

    private fun Rect.looksLikeNeighbourOf(other: Rect) =
        abs(height - other.height) <= other.height * 0.14 && abs(middleY - other.middleY) <= other.height * 0.12

    /**
     * Dãy số có thể còn chữ số khác: bị mép vùng cắt mất, bị dính vào nền ngay bên cạnh, hoặc đứng cách ra một chút
     * nên không chắc có thuộc cùng con số hay không.
     */
    private fun mayBeCut(row: List<Part>, parts: List<Part>, width: Int, closedLeft: Boolean, closedRight: Boolean): Boolean {
        val height = row.maxOf { it.box.height }
        val top = row.minOf { it.box.y }; val bottom = row.maxOf { it.box.bottom }
        val left = row.first().box.x; val right = row.last().box.right
        if (!closedLeft && left < height * MARGIN || !closedRight && width - right < height * MARGIN) return true
        return parts.any { (box, _) ->
            if (box.x >= left && box.right <= right || minOf(bottom, box.bottom) <= maxOf(top, box.y)) return@any false
            val onLeft = box.x < left
            val gap = if (onLeft) left - box.right else box.x - right
            if (gap <= height * DOUBTFUL_GAP && box.looksLikeNeighbourOf(row.first().box)) return@any true
            val touchesSide = if (onLeft) box.x <= 0 else box.right >= width
            val closed = if (onLeft) closedLeft else closedRight
            if (touchesSide && !closed) gap < height * MAX_GAP && box.height >= height * 0.12 else gap < height * NEAR && box.height >= height * 0.55
        }
    }

    private val Rect.right get() = x + width
    private val Rect.bottom get() = y + height
    private val Rect.middleY get() = y + height / 2.0

    private fun classify(ink: Mat): Digit? = matScope {
        val canvas = own(DigitGlyphs.canvas(Rect(0, 0, ink.cols(), ink.rows()), ink) ?: return@matScope null)
        val ranked = glyphs.scores(canvas).entries.sortedByDescending { it.value }
        Digit(ranked[0].key, ranked[0].value, ranked[0].value - ranked[1].value)
    }

    private companion object {
        const val WORK_HEIGHT = 72.0
        const val MAX_DIGITS = 9
        const val MAX_GAP = 0.6
        const val MAX_GAP_WITH_MARK = 1.0
        const val DOUBTFUL_GAP = 1.5
        const val NEAR = 0.3
        const val MARGIN = 0.35
        const val CONTESTED = 0.6f
        const val SCORE_ZERO = 0.55
        const val SCORE_FULL = 0.86
        const val MARGIN_FULL = 0.10
        const val MAX_CONFIDENCE = 0.97
    }
}
