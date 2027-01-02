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

/** Mẫu được dời nửa điểm ảnh theo chiều nào. */
internal enum class Shift(val x: Double, val y: Double) { NONE(0.0, 0.0), RIGHT(1.0, 0.0), DOWN(0.0, 1.0), BOTH(1.0, 1.0) }

/**
 * Ảnh mẫu RGB 8-bit cùng mask 8-bit (255 là phần thuộc icon).
 *
 * [unitsWide] là bề rộng của icon trong game, tính bằng đơn vị UI; nhờ nó biết trước phải phóng ảnh bao nhiêu lần.
 * [colourSlack] là độ lệch màu mà icon chuyển động tự tạo ra, ví dụ đồng vàng lúc lóe sáng.
 * [thin]: mẫu chỉ gồm những nét mảnh. Thu nhỏ nhiều thì nét biến mất, còn lệch nửa điểm ảnh thì nét nọ đè lên nét kia; vì vậy phải tìm
 * thô trên ảnh nét hơn và chấm điểm ở đúng độ phân giải màn hình.
 * [twins] là những mẫu cùng hình dạng nhưng khác màu. Bước tìm thô chỉ xét độ sáng nên tìm một lần là đủ cho tất cả.
 */
class IconTemplate(
    val name: String,
    val rgb: Mat,
    val mask: Mat,
    val unitsWide: Float = rgb.cols().toFloat(),
    internal val colourSlack: Double = 0.0,
    internal val thin: Boolean = false,
    internal val twins: List<IconTemplate> = emptyList(),
) {
    init {
        require(rgb.type() == CvType.CV_8UC3 && mask.type() == CvType.CV_8UC1 && rgb.size() == mask.size()) { "Mẫu $name sai định dạng" }
    }

    /** Cạnh ngắn của icon trên ảnh thu nhỏ: ở bước tìm thô, rồi ở bước so lại quanh chỗ đã thấy. */
    internal val coarseSide = if (thin) 32.0 else 12.0
    internal val fineSide = if (thin) 64.0 else 43.2

    /**
     * Ở bước tìm thô, chỗ nào thấp hơn mức này thì bỏ qua. Nét mảnh được bao nhiêu điểm còn tùy nó rơi vào lưới điểm ảnh ra sao, nhưng đo
     * trên nút thật của game thì chỗ đúng luôn nằm trong vài hạng đầu: vì vậy với mẫu mảnh chỉ thứ hạng là đáng tin.
     */
    internal fun coarseFloor(minScore: Float) = if (thin) 0f else minScore - 0.30f

    /** Mức đó ở bước so lại. */
    internal fun fineFloor(minScore: Float) = minScore - if (thin) 0.37f else 0.22f

    private data class Cut(val width: Int, val height: Int, val colour: Boolean, val shift: Shift)

    /** Lượt nhìn nào cũng hỏi lại đúng vài cỡ, mà dựng mẫu ở một cỡ tốn hơn nhiều so với dùng nó để so. */
    private val stencils = object : LinkedHashMap<Cut, Stencil?>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Cut, Stencil?>) = size > MAX_STENCILS
    }

    /** Mẫu đã phóng [scale] lần, có màu hoặc xám; `null` nếu ở cỡ đó không còn đủ nét để so. */
    @Synchronized internal fun stencil(scale: Double, colour: Boolean, shift: Shift = Shift.NONE): Stencil? {
        val cut = Cut(Math.round(rgb.cols() * scale).toInt(), Math.round(rgb.rows() * scale).toInt(), colour, shift)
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
        if (cut.shift != Shift.NONE) {
            // Hình nằm giữa hai điểm ảnh thì mỗi điểm nhận trung bình của hai điểm kề nhau.
            val pair = Size(1 + cut.shift.x, 1 + cut.shift.y); val last = Point(cut.shift.x, cut.shift.y)
            Imgproc.blur(image, image, pair, last, Core.BORDER_REPLICATE)
            Imgproc.blur(cover, cover, pair, last, Core.BORDER_CONSTANT)
        }
        Imgproc.threshold(cover, cover, 160.0, 255.0, Imgproc.THRESH_BINARY)
        if (!cut.colour) Imgproc.cvtColor(image, image, Imgproc.COLOR_RGB2GRAY)
        Stencil.of(image, cover)
    }

    /** Chỗ thấy ở bước tìm thô có thể lệch hai, ba điểm của ảnh thô; khi cạnh ngắn của icon dài [side] pixel thì đó là chừng này pixel. */
    internal fun leeway(side: Int): Int = maxOf(4, side / if (thin) 10 else 6)

    /** Mẫu này cùng [others], là những mẫu có cùng hình dạng nhưng khác màu. */
    fun alongside(others: List<IconTemplate>) = IconTemplate(name, rgb, mask, unitsWide, colourSlack, thin, others)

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
        IconTemplate(name, rgb, rim, unitsWide, thin = true)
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
    private const val MIN_SIDE = 8

    /** Ở ảnh thô, icon thường trông hợp nhất ở một cỡ lệch tới chừng này lần so với cỡ thật. */
    private const val NEXT_SIZE = 1.3f

    /** Cỡ sau chỉ cần ảnh nhỏ hơn chừng này lần thì mới đáng thu nhỏ thêm một bậc. */
    private const val LEVEL = 0.8

    private class Peak(val x: Double, val y: Double, val scale: Float, val score: Float) {
        constructor(match: IconMatch) : this(match.bounds.left.toDouble(), match.bounds.top.toDouble(), match.scale, match.score)
    }

    fun find(frame: Mat, icon: IconTemplate, area: RectPx, scales: List<Float>, minScore: Float): IconMatch? =
        findAll(frame, icon, area, scales, minScore, limit = 1, goodEnough = 1f).firstOrNull()

    override fun findAll(frame: Mat, icon: IconTemplate, area: RectPx, scales: List<Float>, minScore: Float, limit: Int, goodEnough: Float): List<IconMatch> {
        val zone = area.insideOf(frame)
        val usable = scales.filter { it * minOf(icon.rgb.cols(), icon.rgb.rows()) >= MIN_SIDE && it * icon.rgb.cols() <= zone.width && it * icon.rgb.rows() <= zone.height }
        if (usable.isEmpty()) return emptyList()
        return matScope {
            val roi = own(frame.submat(zone.toCv()))
            val looks = listOf(icon) + icon.twins
            fun best(peak: Peak) = looks.mapNotNull { refine(roi, it, peak, usable, minScore, goodEnough) }.maxByOrNull { it.score }
            val found = coarse(roi, icon, usable, minScore, limit * 2 + 1).mapNotNull(::best).filter { it.score >= minScore }.sortedByDescending { it.score }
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
        fun MatScope.grey(factor: Double) = reduced(roi, factor).also { Imgproc.cvtColor(it, it, Imgproc.COLOR_RGB2GRAY) }
        var factor = wanted(scales.min())
        val finest = grey(factor)
        var seen = Picture.of(finest)
        val peaks = scales.sorted().flatMap { scale ->
            if (wanted(scale) <= factor * LEVEL) {
                factor = wanted(scale)
                // Thu nhỏ tiếp từ ảnh đã thu nhỏ thì nhanh, nhưng làm nhòe nét mảnh tới mức chỗ thấy bị xê dịch.
                seen = Picture.of(if (icon.thin) grey(factor) else reduced(finest, factor))
            }
            icon.stencil(scale * factor, colour = false)?.places(seen, limit, icon.coarseFloor(minScore)).orEmpty().map { Peak(it.x / factor, it.y / factor, scale, it.score) }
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
            if (best != null && best.score >= goodEnough) break
            if (size == peak.scale || maxOf(size / peak.scale, peak.scale / size) > NEXT_SIZE) continue
            around(roi, icon, peak, size)?.let { if (it.score > (best?.score ?: -1f)) best = it }
        }
        var top = best ?: return null
        if (top.score < icon.fineFloor(minScore)) return null
        fun closer(from: IconMatch, scale: Float) = if (icon.thin) onScreen(roi, icon, from, scale) else around(roi, icon, Peak(from), scale)
        if (icon.thin) top = closer(top, top.scale) ?: return null
        if (top.score >= goodEnough) return top
        for (steps in listOf(floatArrayOf(0.96f, 1.04f), floatArrayOf(0.98f, 1.02f))) {
            val start = top
            for (step in steps) closer(start, start.scale * step)?.let { if (it.score > top.score) top = it }
        }
        return top
    }

    /** So mẫu nét mảnh ở đúng độ phân giải màn hình. Game đặt nút ở toạ độ lẻ, nên thử cả khi mẫu nằm giữa hai điểm ảnh. */
    private fun onScreen(roi: Mat, icon: IconTemplate, near: IconMatch, scale: Float): IconMatch? {
        val blur = ceil(minOf(near.bounds.width, near.bounds.height) / icon.fineSide).toInt()
        val whole = around(roi, icon, Peak(near), scale, side = Double.MAX_VALUE, reach = blur + 2) ?: return null
        val between = (Shift.entries - Shift.NONE).mapNotNull { around(roi, icon, Peak(whole), scale, side = Double.MAX_VALUE, reach = 1, shift = it) }
        return (between + whole).maxBy { it.score }
    }

    /** So ở cỡ [scale] quanh tâm của chỗ [peak], không xa quá [reach] pixel, trên ảnh thu nhỏ sao cho cạnh ngắn của icon còn [side] điểm. */
    private fun around(
        roi: Mat, icon: IconTemplate, peak: Peak, scale: Float, side: Double = icon.fineSide, reach: Int? = null, shift: Shift = Shift.NONE,
    ): IconMatch? = matScope {
        val width = Math.round(icon.rgb.cols() * scale); val height = Math.round(icon.rgb.rows() * scale)
        val nearX = peak.x + icon.rgb.cols() * (peak.scale - scale) / 2; val nearY = peak.y + icon.rgb.rows() * (peak.scale - scale) / 2
        val shrink = (side / minOf(width, height)).coerceAtMost(1.0)
        val stencil = icon.stencil(scale * shrink, colour = true, shift) ?: return@matScope null
        val margin = reach ?: icon.leeway(minOf(width, height))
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
