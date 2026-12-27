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
 * [colourSlack] là độ lệch màu mà icon chuyển động tự tạo ra, ví dụ đồng vàng lúc lóe sáng.
 */
class IconTemplate(
    val name: String,
    val rgb: Mat,
    val mask: Mat,
    val unitsWide: Float = rgb.cols().toFloat(),
    internal val coarseSide: Double = 12.0,
    internal val colourSlack: Double = 0.0,
) {
    init {
        require(rgb.type() == CvType.CV_8UC3 && mask.type() == CvType.CV_8UC1 && rgb.size() == mask.size()) { "Mẫu $name sai định dạng" }
    }

    private data class Cut(val width: Int, val height: Int, val colour: Boolean)

    /** Lượt nhìn nào cũng hỏi lại đúng vài cỡ, mà dựng mẫu ở một cỡ tốn hơn nhiều so với dùng nó để so. */
    private val stencils = object : LinkedHashMap<Cut, Stencil?>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Cut, Stencil?>) = size > MAX_STENCILS
    }

    /** Mẫu đã phóng [scale] lần, có màu hoặc xám; `null` nếu ở cỡ đó không còn đủ nét để so. */
    @Synchronized internal fun stencil(scale: Double, colour: Boolean): Stencil? {
        val cut = Cut(Math.round(rgb.cols() * scale).toInt(), Math.round(rgb.rows() * scale).toInt(), colour)
        if (cut.width < MIN_CUT || cut.height < MIN_CUT) return null
        if (cut !in stencils) stencils[cut] = build(cut)
        return stencils[cut]
    }

    private fun build(cut: Cut): Stencil? = matScope {
        val size = Size(cut.width.toDouble(), cut.height.toDouble())
        val method = if (cut.width < rgb.cols()) Imgproc.INTER_AREA else Imgproc.INTER_LINEAR
        val image = mat(); val cover = mat()
        Imgproc.resize(rgb, image, size, 0.0, 0.0, method)
        Imgproc.resize(mask, cover, size, 0.0, 0.0, method)
        Imgproc.threshold(cover, cover, 160.0, 255.0, Imgproc.THRESH_BINARY)
        if (!cut.colour) Imgproc.cvtColor(image, image, Imgproc.COLOR_RGB2GRAY)
        Stencil.of(image, cover)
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

    companion object {
        private const val MIN_CUT = 4
        private const val MAX_STENCILS = 48

        /**
         * Một mẫu đại diện cho mọi khung hình của icon chuyển động: màu trung bình ở phần mà khung hình nào cũng có.
         *
         * So với một khung hình bất kỳ của chính icon đó, mẫu này vẫn khớp cao, còn mẫu cắt từ riêng một khung thì không.
         */
        fun averageOf(name: String, frames: List<Pair<Mat, Mat>>, unitsWide: Float): IconTemplate = matScope {
            val (first, alpha) = frames.first()
            val same = frames.filter { (rgb, _) -> rgb.size() == first.size() }
            val sum = own(Mat.zeros(first.size(), CvType.CV_32FC3)); val common = alpha.clone(); val picture = mat()
            for ((rgb, mask) in same) {
                rgb.convertTo(picture, CvType.CV_32FC3)
                Core.add(sum, picture, sum)
                Core.min(common, mask, common)
            }
            val average = Mat()
            sum.convertTo(average, CvType.CV_8UC3, 1.0 / same.size)
            fun colour(rgb: Mat) = Core.mean(rgb, common).`val`
            val usual = colour(average)
            IconTemplate(name, average, common, unitsWide, colourSlack = same.maxOf { (rgb, _) -> hueDistance(colour(rgb), usual) })
        }
    }
}

private fun length(v: DoubleArray) = sqrt((0..2).sumOf { v[it] * v[it] })

/** 0 khi hai màu chỉ khác nhau độ sáng, tối đa là căn bậc hai của 2. */
private fun hueDistance(a: DoubleArray, b: DoubleArray): Double {
    val la = length(a); val lb = length(b)
    return if (la < 1 || lb < 1) sqrt(2.0) else sqrt((0..2).sumOf { (a[it] / la - b[it] / lb).let { d -> d * d } })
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

    /** Ở ảnh thô, icon thường trông hợp nhất ở một cỡ lệch tới chừng này lần so với cỡ thật. */
    private const val NEXT_SIZE = 1.3f

    /** Khi tinh chỉnh, icon lớn được thu nhỏ còn chừng này lần cạnh tìm thô, vì chi phí tăng theo diện tích. */
    private const val FINE_FACTOR = 3.6

    /** Cỡ sau chỉ cần ảnh nhỏ hơn chừng này lần thì mới đáng thu nhỏ thêm một bậc. */
    private const val LEVEL = 0.8

    private class Peak(val x: Double, val y: Double, val scale: Float, val score: Float)

    fun find(frame: Mat, icon: IconTemplate, area: RectPx, scales: List<Float>, minScore: Float): IconMatch? =
        findAll(frame, icon, area, scales, minScore, limit = 1, goodEnough = 1f).firstOrNull()

    override fun findAll(frame: Mat, icon: IconTemplate, area: RectPx, scales: List<Float>, minScore: Float, limit: Int, goodEnough: Float): List<IconMatch> {
        val zone = area.insideOf(frame)
        val usable = scales.filter { it * minOf(icon.rgb.cols(), icon.rgb.rows()) >= MIN_SIDE && it * icon.rgb.cols() <= zone.width && it * icon.rgb.rows() <= zone.height }
        if (usable.isEmpty()) return emptyList()
        return matScope {
            val roi = own(frame.submat(zone.toCv()))
            val found = coarse(roi, icon, usable, minScore, limit * 2 + 1).mapNotNull { refine(roi, icon, it, usable, minScore, goodEnough) }.filter { it.score >= minScore }.sortedByDescending { it.score }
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

    /**
     * Tìm trên ảnh xám thu nhỏ để không phải quét cả khung hình ở độ phân giải gốc; màu được xét ở bước tinh.
     *
     * Icon cỡ lớn được tìm trên ảnh thu nhỏ hơn nữa, nên cỡ nào cũng chỉ phải so chừng ấy điểm ảnh.
     */
    private fun coarse(roi: Mat, icon: IconTemplate, scales: List<Float>, minScore: Float, limit: Int): List<Peak> = matScope {
        val side = minOf(icon.rgb.cols(), icon.rgb.rows())
        fun wanted(scale: Float) = (icon.coarseSide / (side * scale)).coerceAtMost(1.0)
        fun MatScope.reduced(from: Mat, factor: Double) = mat().also { Imgproc.resize(from, it, Size(ceil(roi.cols() * factor), ceil(roi.rows() * factor)), 0.0, 0.0, Imgproc.INTER_AREA) }
        var factor = wanted(scales.min())
        val finest = reduced(roi, factor).also { Imgproc.cvtColor(it, it, Imgproc.COLOR_RGB2GRAY) }
        var seen = Picture.of(finest)
        val peaks = scales.sorted().flatMap { scale ->
            if (wanted(scale) <= factor * LEVEL) {
                factor = wanted(scale)
                seen = Picture.of(reduced(finest, factor))
            }
            icon.stencil(scale * factor, colour = false)?.places(seen, limit, minScore - COARSE_SLACK).orEmpty().map { Peak(it.x / factor, it.y / factor, scale, it.score) }
        }
        // Cùng một chỗ thường khớp ở vài tỷ lệ kề nhau: chỉ giữ tỷ lệ tốt nhất để dành lượt cho chỗ khác.
        val spread = side * scales.min() / 2
        val kept = ArrayList<Peak>()
        for (p in peaks.sortedByDescending { it.score }) if (kept.size < limit && kept.none { abs(it.x - p.x) < spread && abs(it.y - p.y) < spread }) kept += p
        kept
    }

    /** Ảnh thô chỉ đáng tin về vị trí. Vì vậy mỗi chỗ được so lại ở mọi cỡ gần đó trong [sizes] rồi mới tinh chỉnh quanh cỡ tốt nhất. */
    private fun refine(roi: Mat, icon: IconTemplate, peak: Peak, sizes: List<Float>, minScore: Float, goodEnough: Float): IconMatch? {
        var best = around(roi, icon, peak, peak.scale)
        for (size in sizes) {
            if (best != null && best.score >= goodEnough) return best
            if (size == peak.scale || maxOf(size / peak.scale, peak.scale / size) > NEXT_SIZE) continue
            around(roi, icon, peak, size)?.let { if (it.score > (best?.score ?: -1f)) best = it }
        }
        var top = best ?: return null
        if (top.score < minScore - HOPELESS) return null
        if (top.score >= goodEnough) return top
        for (steps in listOf(floatArrayOf(0.96f, 1.04f), floatArrayOf(0.98f, 1.02f))) {
            val start = Peak(top.bounds.left.toDouble(), top.bounds.top.toDouble(), top.scale, 0f)
            for (step in steps) around(roi, icon, start, start.scale * step)?.let { if (it.score > top.score) top = it }
        }
        return top
    }

    /** So ở cỡ [scale] quanh tâm của chỗ [peak]. */
    private fun around(roi: Mat, icon: IconTemplate, peak: Peak, scale: Float): IconMatch? = matScope {
        val width = Math.round(icon.rgb.cols() * scale); val height = Math.round(icon.rgb.rows() * scale)
        val nearX = peak.x + icon.rgb.cols() * (peak.scale - scale) / 2; val nearY = peak.y + icon.rgb.rows() * (peak.scale - scale) / 2
        val shrink = (icon.coarseSide * FINE_FACTOR / minOf(width, height)).coerceAtMost(1.0)
        val stencil = icon.stencil(scale * shrink, colour = true) ?: return@matScope null
        val margin = maxOf(4, minOf(width, height) / 6)
        val left = floor(nearX - margin).toInt().coerceIn(0, roi.cols()); val top = floor(nearY - margin).toInt().coerceIn(0, roi.rows())
        val right = ceil(nearX + width + margin).toInt().coerceAtMost(roi.cols()); val bottom = ceil(nearY + height + margin).toInt().coerceAtMost(roi.rows())
        if (right - left < width || bottom - top < height) return@matScope null
        val full = own(roi.submat(Rect(left, top, right - left, bottom - top)))
        val window = if (shrink == 1.0) full else mat().also { Imgproc.resize(full, it, Size(ceil(full.cols() * shrink), ceil(full.rows() * shrink)), 0.0, 0.0, Imgproc.INTER_AREA) }
        val picture = Picture.of(window)
        val hit = stencil.closest(picture) ?: return@matScope null
        val seen = stencil.meanUnder(picture, hit.x, hit.y)
        val score = hit.score * colourAgreement(seen, stencil.colour, icon.colourSlack)
        val x = (left + Math.round(hit.x / shrink).toInt()).coerceAtMost(roi.cols() - width)
        val y = (top + Math.round(hit.y / shrink).toInt()).coerceAtMost(roi.rows() - height)
        IconMatch(RectPx(x, y, x + width, y + height), score.toFloat(), scale, (length(seen) / length(stencil.colour)).toFloat())
    }

    /** 1 khi cùng sắc độ, giảm về 0 khi khác màu. Không phụ thuộc độ sáng. */
    private fun colourAgreement(a: DoubleArray, b: DoubleArray, slack: Double): Double =
        (1.0 - (hueDistance(a, b) - 0.08 - slack).coerceAtLeast(0.0) * 2.5).coerceIn(0.0, 1.0)
}
