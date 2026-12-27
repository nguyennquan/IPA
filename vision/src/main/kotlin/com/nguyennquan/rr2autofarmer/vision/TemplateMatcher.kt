package com.nguyennquan.rr2autofarmer.vision

import com.nguyennquan.rr2autofarmer.core.RectPx
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Point
import org.opencv.core.Rect
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.sqrt

/**
 * Ảnh mẫu RGB 8-bit cùng mask 8-bit (255 là phần thuộc icon).
 *
 * [unitsWide] là bề rộng của icon trong game, tính bằng đơn vị UI; nhờ nó biết trước phải phóng ảnh bao nhiêu lần.
 * [coarseSide] là cạnh ngắn của icon ở bước tìm thô: mẫu có nét mảnh cần cạnh lớn hơn để nét không biến mất.
 */
class IconTemplate(val name: String, val rgb: Mat, val mask: Mat, val unitsWide: Float = rgb.cols().toFloat(), internal val coarseSide: Double = 12.0) {
    init {
        require(rgb.type() == CvType.CV_8UC3 && mask.type() == CvType.CV_8UC1 && rgb.size() == mask.size()) { "Mẫu $name sai định dạng" }
    }

    /** Tỷ lệ phóng ảnh mẫu khi một đơn vị UI bằng [pixelsPerUnit] pixel. */
    fun scaleFor(pixelsPerUnit: Float): Float = pixelsPerUnit * unitsWide / rgb.cols()

    /** Chỉ giữ viền vàng/tím của khung nút, bỏ phần ruột vì ruột bị icon quân hoặc phép che mất. */
    fun rimOnly(): IconTemplate = matScope {
        val solid = mat(); val inside = Mat()
        Imgproc.threshold(mask, solid, 160.0, 255.0, Imgproc.THRESH_BINARY)
        val depth = maxOf(2, minOf(mask.cols(), mask.rows()) / 14)
        // Coi phần ngoài ảnh là nền trống để viền chạm mép vẫn được bào mòn đều.
        Imgproc.erode(solid, inside, own(Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(2.0 * depth + 1, 2.0 * depth + 1))), Point(-1.0, -1.0), 1, Core.BORDER_CONSTANT, Scalar(0.0))
        val rim = Mat()
        Core.subtract(solid, inside, rim)
        inside.release()
        IconTemplate(name, rgb, rim, unitsWide, coarseSide = 32.0)
    }

    fun release() {
        rgb.release()
        mask.release()
    }
}

/** [brightness] là độ sáng so với ảnh mẫu; thấp hơn 1 nhiều nghĩa là icon đang bị phủ tối hoặc bị khóa. */
data class IconMatch(val bounds: RectPx, val score: Float, val scale: Float, val brightness: Float)

/**
 * Tìm trong `area` mọi chỗ khớp với icon ở một trong các cỡ `scales`: tối đa `limit` chỗ không chồng nhau, điểm cao trước.
 *
 * Chỗ nào đạt điểm `goodEnough` ngay ở cỡ được hỏi thì không cần dò thêm cỡ lân cận để khớp hơn nữa.
 */
fun interface IconSearch {
    fun findAll(frame: Mat, icon: IconTemplate, area: RectPx, scales: List<Float>, minScore: Float, limit: Int, goodEnough: Float): List<IconMatch>
}

/** So khớp mẫu có mask, nhiều tỷ lệ, từ thô đến tinh. Không giữ trạng thái và tự giải phóng mọi `Mat` tạm. */
object TemplateMatcher : IconSearch {
    private const val COARSE_SLACK = 0.30f
    private const val MIN_SIDE = 8

    /** Điểm ở đúng tỷ lệ thô mà thấp hơn ngưỡng chừng này thì tinh chỉnh cũng không cứu được. */
    private const val HOPELESS = 0.22f

    /** Khi tinh chỉnh, icon lớn được thu nhỏ còn chừng này lần cạnh tìm thô, vì chi phí tăng theo diện tích. */
    private const val FINE_FACTOR = 3.6

    private class Peak(val x: Double, val y: Double, val scale: Float, val score: Double)

    fun find(frame: Mat, icon: IconTemplate, area: RectPx, scales: List<Float>, minScore: Float): IconMatch? =
        findAll(frame, icon, area, scales, minScore, limit = 1, goodEnough = 1f).firstOrNull()

    override fun findAll(frame: Mat, icon: IconTemplate, area: RectPx, scales: List<Float>, minScore: Float, limit: Int, goodEnough: Float): List<IconMatch> {
        val zone = area.insideOf(frame)
        val usable = scales.filter { it * minOf(icon.rgb.cols(), icon.rgb.rows()) >= MIN_SIDE && it * icon.rgb.cols() <= zone.width && it * icon.rgb.rows() <= zone.height }
        if (usable.isEmpty()) return emptyList()
        return matScope {
            val roi = own(frame.submat(zone.toCv()))
            val found = coarse(roi, icon, usable, minScore, limit * 2 + 1).mapNotNull { refine(roi, icon, it, minScore, goodEnough) }.filter { it.score >= minScore }.sortedByDescending { it.score }
            val kept = ArrayList<IconMatch>()
            for (m in found) if (kept.size < limit && kept.none { overlap(it.bounds, m.bounds) }) kept += m
            kept.map { it.copy(bounds = RectPx(it.bounds.left + zone.left, it.bounds.top + zone.top, it.bounds.right + zone.left, it.bounds.bottom + zone.top)) }
        }
    }

    private fun overlap(a: RectPx, b: RectPx): Boolean {
        val w = minOf(a.right, b.right) - maxOf(a.left, b.left)
        val h = minOf(a.bottom, b.bottom) - maxOf(a.top, b.top)
        return w > 0 && h > 0 && w.toLong() * h * 3 > minOf(a.width.toLong() * a.height, b.width.toLong() * b.height)
    }

    /** Tìm trên ảnh xám thu nhỏ để không phải quét cả khung hình ở độ phân giải gốc; màu được xét ở bước tinh. */
    private fun coarse(roi: Mat, icon: IconTemplate, scales: List<Float>, minScore: Float, limit: Int): List<Peak> = matScope {
        val side = minOf(icon.rgb.cols(), icon.rgb.rows()) * scales.min().toDouble()
        val factor = (icon.coarseSide / side).coerceAtMost(1.0)
        val small = mat()
        Imgproc.resize(roi, small, Size(ceil(roi.cols() * factor), ceil(roi.rows() * factor)), 0.0, 0.0, Imgproc.INTER_AREA)
        Imgproc.cvtColor(small, small, Imgproc.COLOR_RGB2GRAY)
        val peaks = ArrayList<Peak>()
        for (scale in scales) matScope {
            val (image, mask) = resized(icon, scale * factor) ?: return@matScope
            if (image.cols() > small.cols() || image.rows() > small.rows()) return@matScope
            Imgproc.cvtColor(image, image, Imgproc.COLOR_RGB2GRAY)
            val result = correlate(small, image, mask)
            repeat(limit) {
                val top = Core.minMaxLoc(result)
                if (top.maxVal < minScore - COARSE_SLACK) return@repeat
                peaks += Peak(top.maxLoc.x / factor, top.maxLoc.y / factor, scale, top.maxVal)
                val rx = image.cols() / 2.0; val ry = image.rows() / 2.0
                Imgproc.rectangle(result, Point(top.maxLoc.x - rx, top.maxLoc.y - ry), Point(top.maxLoc.x + rx, top.maxLoc.y + ry), Scalar(-1.0), -1)
            }
        }
        // Cùng một chỗ thường khớp ở vài tỷ lệ kề nhau: chỉ giữ tỷ lệ tốt nhất để dành lượt cho chỗ khác.
        val spread = side / 2
        val kept = ArrayList<Peak>()
        for (p in peaks.sortedByDescending { it.score }) if (kept.size < limit && kept.none { abs(it.x - p.x) < spread && abs(it.y - p.y) < spread }) kept += p
        kept
    }

    private fun refine(roi: Mat, icon: IconTemplate, peak: Peak, minScore: Float, goodEnough: Float): IconMatch? {
        var best = around(roi, icon, peak, peak.scale) ?: return null
        if (best.score < minScore - HOPELESS) return null
        if (best.score >= goodEnough) return best
        for (step in floatArrayOf(0.96f, 1.04f)) around(roi, icon, peak, peak.scale * step)?.let { if (it.score > best.score) best = it }
        val center = best
        val start = Peak(center.bounds.left.toDouble(), center.bounds.top.toDouble(), center.scale, 0.0)
        for (step in floatArrayOf(0.98f, 1.02f)) around(roi, icon, start, center.scale * step)?.let { if (it.score > best.score) best = it }
        return best
    }

    private fun around(roi: Mat, icon: IconTemplate, peak: Peak, scale: Float): IconMatch? = matScope {
        val width = Math.round(icon.rgb.cols() * scale); val height = Math.round(icon.rgb.rows() * scale)
        val shrink = (icon.coarseSide * FINE_FACTOR / minOf(width, height)).coerceAtMost(1.0)
        val (image, mask) = resized(icon, scale * shrink) ?: return@matScope null
        val margin = maxOf(4, minOf(width, height) / 6)
        val left = floor(peak.x - margin).toInt().coerceIn(0, roi.cols()); val top = floor(peak.y - margin).toInt().coerceIn(0, roi.rows())
        val right = ceil(peak.x + width + margin).toInt().coerceAtMost(roi.cols()); val bottom = ceil(peak.y + height + margin).toInt().coerceAtMost(roi.rows())
        if (right - left < width || bottom - top < height) return@matScope null
        val full = own(roi.submat(Rect(left, top, right - left, bottom - top)))
        val window = if (shrink == 1.0) full else mat().also { Imgproc.resize(full, it, Size(ceil(full.cols() * shrink), ceil(full.rows() * shrink)), 0.0, 0.0, Imgproc.INTER_AREA) }
        if (window.cols() < image.cols() || window.rows() < image.rows()) return@matScope null
        val result = correlate(window, image, mask)
        val hit = Core.minMaxLoc(result)
        val patch = own(window.submat(Rect(hit.maxLoc.x.toInt(), hit.maxLoc.y.toInt(), image.cols(), image.rows())))
        val seen = Core.mean(patch, mask).`val`; val wanted = Core.mean(image, mask).`val`
        val score = hit.maxVal * colourAgreement(seen, wanted)
        val x = (left + Math.round(hit.maxLoc.x / shrink).toInt()).coerceAtMost(roi.cols() - width)
        val y = (top + Math.round(hit.maxLoc.y / shrink).toInt()).coerceAtMost(roi.rows() - height)
        IconMatch(RectPx(x, y, x + width, y + height), score.toFloat(), scale, (length(seen) / length(wanted)).toFloat())
    }

    private fun MatScope.resized(icon: IconTemplate, scale: Double): Pair<Mat, Mat>? {
        val size = Size(Math.round(icon.rgb.cols() * scale).toDouble(), Math.round(icon.rgb.rows() * scale).toDouble())
        if (size.width < 4 || size.height < 4) return null
        val method = if (scale < 1) Imgproc.INTER_AREA else Imgproc.INTER_LINEAR
        val image = mat(); val mask = mat()
        Imgproc.resize(icon.rgb, image, size, 0.0, 0.0, method)
        Imgproc.resize(icon.mask, mask, size, 0.0, 0.0, method)
        Imgproc.threshold(mask, mask, 160.0, 255.0, Imgproc.THRESH_BINARY)
        return if (Core.countNonZero(mask) < 12) null else image to mask
    }

    private fun MatScope.correlate(image: Mat, template: Mat, mask: Mat): Mat {
        val result = mat()
        val fullMask = if (template.channels() == 1) mask else mat().also { Imgproc.cvtColor(mask, it, Imgproc.COLOR_GRAY2RGB) }
        Imgproc.matchTemplate(image, template, result, Imgproc.TM_CCOEFF_NORMED, fullMask)
        // Vùng phẳng cho mẫu số bằng 0: loại NaN và vô cực, nếu không chúng sẽ thành "khớp tuyệt đối".
        val valid = mat()
        Core.inRange(result, Scalar(-1.0), Scalar(1.001), valid)
        Core.bitwise_not(valid, valid)
        result.setTo(Scalar(-1.0), valid)
        return result
    }

    /** 1 khi cùng sắc độ, giảm về 0 khi khác màu. Không phụ thuộc độ sáng. */
    private fun colourAgreement(a: DoubleArray, b: DoubleArray): Double {
        val la = length(a); val lb = length(b)
        if (la < 1 || lb < 1) return 0.0
        val distance = sqrt((0..2).sumOf { (a[it] / la - b[it] / lb).let { d -> d * d } })
        return (1.0 - (abs(distance) - 0.08).coerceAtLeast(0.0) * 2.5).coerceIn(0.0, 1.0)
    }

    private fun length(v: DoubleArray) = sqrt((0..2).sumOf { v[it] * v[it] })
}
