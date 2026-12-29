package com.nguyennquan.rr2autofarmer.battle

import com.nguyennquan.rr2autofarmer.core.RectPx
import com.nguyennquan.rr2autofarmer.vision.CameraMotion
import com.nguyennquan.rr2autofarmer.vision.SlotState
import com.nguyennquan.rr2autofarmer.vision.insideOf
import com.nguyennquan.rr2autofarmer.vision.matScope
import com.nguyennquan.rr2autofarmer.vision.toCv
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Point
import org.opencv.core.Rect
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.abs
import kotlin.math.sqrt

/** Đo phần đã đầy của một thanh ngang (máu hero, máu cổng). */
object BarReader {
    private const val MIN_CONTRAST = 45.0
    private const val EMPTY_LEVEL = 70.0
    private const val MAX_ROUGHNESS = 14.0
    private const val MAX_MISFITS = 0.06

    /** 0..1, hoặc `null` nếu vùng này không giống một thanh liền mạch. */
    fun fill(rgb: Mat, area: RectPx, fromRight: Boolean = false): Float? {
        val zone = area.insideOf(rgb)
        if (zone.width < 12 || zone.height < 3) return null
        return matScope {
            val inset = zone.height / 4
            val core = own(rgb.submat(Rect(zone.left, zone.top + inset, zone.width, zone.height - 2 * inset)))
            // Kênh sáng nhất của từng điểm: màu xanh, đỏ, vàng đều sáng, phần rỗng thì tối.
            val channels = ArrayList<Mat>()
            Core.split(core, channels)
            val value = own(channels[0])
            channels.drop(1).forEach { Core.max(value, own(it), value) }
            // Một thanh thật trơn theo chiều ngang; cảnh vật thì không.
            val step = mat()
            Core.absdiff(own(value.colRange(1, value.cols())), own(value.colRange(0, value.cols() - 1)), step)
            if (Core.mean(step).`val`[0] > MAX_ROUGHNESS) return@matScope null
            val profile = mat()
            Core.reduce(value, profile, 0, Core.REDUCE_AVG, CvType.CV_32F)
            val columns = FloatArray(profile.cols()).also { profile.get(0, 0, it) }
            val low = columns.min().toDouble(); val high = columns.max().toDouble()
            if (high - low < MIN_CONTRAST) return@matScope if (high < EMPTY_LEVEL) 0f else if (low > EMPTY_LEVEL * 1.5) 1f else null
            val limit = (low + high) / 2
            val bright = BooleanArray(columns.size) { columns[if (fromRight) columns.size - 1 - it else it] > limit }
            val filled = (0..bright.size).minBy { edge -> (0 until edge).count { !bright[it] } + (edge until bright.size).count { bright[it] } }
            val misfits = (0 until filled).count { !bright[it] } + (filled until bright.size).count { bright[it] }
            if (misfits > bright.size * MAX_MISFITS) null else filled.toFloat() / bright.size
        }
    }
}

/** Biết ô quân/phép đã sẵn sàng hay chưa bằng cách so với lúc sáng nhất từng thấy của chính ô đó. */
class SlotReader {
    private val brightest = HashMap<Int, Double>()

    fun reset() = brightest.clear()

    fun read(rgb: Mat, area: RectPx, index: Int): SlotState {
        val zone = area.insideOf(rgb)
        if (zone.width < 8 || zone.height < 8) return SlotState(index, area, ready = false, confidence = 0f)
        val level = matScope {
            val gray = mat()
            Imgproc.cvtColor(own(rgb.submat(zone.toCv())), gray, Imgproc.COLOR_RGB2GRAY)
            // Khi hồi chiêu, game phủ tối một phần ô: xét phần tối nhất trong bốn dải ngang là đủ thấy.
            val strip = gray.rows() / 4
            (0 until 4).minOf { Core.mean(own(gray.submat(Rect(0, it * strip, gray.cols(), strip)))).`val`[0] }
        }
        val reference = maxOf(level, brightest[index] ?: 0.0)
        brightest[index] = reference
        val ratio = if (reference < DARK_LEVEL) 0.0 else level / reference
        val confidence = if (ratio >= READY_RATIO) 0.85f + ((ratio - READY_RATIO) / (1 - READY_RATIO) * 0.1).toFloat() else 0.9f
        return SlotState(index, area, ready = ratio >= READY_RATIO, confidence = confidence)
    }

    private companion object {
        const val READY_RATIO = 0.80
        const val DARK_LEVEL = 40.0
    }
}

/**
 * Biết mặt đất có trôi giữa hai khung hình hay không, và trôi bao nhiêu pixel nếu còn đo được.
 *
 * Hero luôn ở giữa màn hình và quân đi cùng hero, nên khi cả đoàn đang đi thì những gì nổi bật nhất vẫn gần như không rời chỗ trên màn
 * hình. Vì vậy phải hỏi trước rằng mặt đất còn y nguyên hay không; phase correlation chỉ để đo khi nó đã trôi.
 */
class CameraMotionEstimator : AutoCloseable {
    /** Phần mặt đất của một khung hình, đã thu nhỏ, và lúc nó được chụp. */
    private class View(val picture: Mat, val timeMs: Long)

    private var look: View? = null
    private var glance: View? = null
    private val window = Mat()

    fun reset() {
        listOfNotNull(look, glance).forEach { it.picture.release() }
        look = null
        glance = null
    }

    override fun close() {
        reset()
        window.release()
    }

    /** Khung hình lúc ngón tay còn đặt. */
    fun glance(rgb: Mat, timeMs: Long) {
        glance?.picture?.release()
        glance = view(rgb, timeMs)
    }

    /** `null` khi chưa có khung hình nào trước đó để so. */
    fun update(rgb: Mat, timeMs: Long): CameraMotion? {
        val now = view(rgb, timeMs)
        val before = listOfNotNull(glance, look).filter { it.picture.size() == now.picture.size() }
        val motion = if (before.isEmpty()) null else compare(before, now, zone(rgb).width.toFloat() / WORK_WIDTH)
        reset()
        look = now
        return motion
    }

    /**
     * Mặt đất của game ghép từ những ô giống nhau, nên đi trọn một ô thì trông như chưa đi. Vì vậy hero chỉ được coi là đứng khi mặt đất
     * y nguyên so với mọi lần nhìn trước, vốn cách hero những quãng khác nhau; và độ dịch chỉ được đo khi hero chưa thể đi hết một ô.
     */
    private fun compare(before: List<View>, now: View, scale: Float): CameraMotion {
        val unchanged = before.map { unchanged(it.picture, now.picture) ?: return CameraMotion(0f, 0f, confidence = 0f) }.min()
        if (unchanged >= STANDS) return CameraMotion(0f, 0f, confidence = 1f, unchanged = unchanged)
        val last = before.first()
        val shift = if (now.timeMs - last.timeMs <= SHORT_MS) shift(last.picture, now.picture) else null
        return if (shift == null) CameraMotion(0f, 0f, confidence = 1f, tooFar = true, unchanged = unchanged)
        else CameraMotion(shift.x.toFloat() * scale, shift.y.toFloat() * scale, confidence = 1f, unchanged = unchanged)
    }

    /** Mặt đất trôi bao nhiêu điểm của khung hình thu nhỏ; `null` nếu không đo được. */
    private fun shift(before: Mat, current: Mat): Point? {
        if (window.size() != current.size()) Imgproc.createHanningWindow(window, current.size(), CvType.CV_32F)
        val response = DoubleArray(1)
        val shift = Imgproc.phaseCorrelate(before, current, window, response)
        // Không có chỗ nào khớp thì phép đo vẫn trả về một con số, có khi lớn hơn cả khung hình.
        val possible = abs(shift.x) < current.cols() / 2 && abs(shift.y) < current.rows() / 2
        return shift.takeIf { response[0] >= CLEAR && possible && backgroundMoved(before, current, shift.x, shift.y) }
    }

    /** Bỏ viền vì HUD đứng yên ở đó. */
    private fun zone(rgb: Mat) = Rect((rgb.cols() * 0.18).toInt(), (rgb.rows() * 0.18).toInt(), (rgb.cols() * 0.64).toInt(), (rgb.rows() * 0.52).toInt())

    private fun view(rgb: Mat, timeMs: Long): View = matScope {
        val zone = zone(rgb)
        val gray = mat()
        Imgproc.cvtColor(own(rgb.submat(zone)), gray, Imgproc.COLOR_RGB2GRAY)
        Imgproc.resize(gray, gray, Size(WORK_WIDTH.toDouble(), Math.round(zone.height * WORK_WIDTH / zone.width.toDouble()).toDouble()), 0.0, 0.0, Imgproc.INTER_AREA)
        View(Mat().also { gray.convertTo(it, CvType.CV_32F) }, timeMs)
    }

    /**
     * Phần mặt đất còn y nguyên tại chỗ, chỉ tính những nơi có hoa văn để so; `null` nếu gần như chẳng nơi nào có. Độ sáng không được
     * tính, vì chớp sáng và hộp thoại chỉ làm màn hình sáng lên hay tối đi.
     */
    private fun unchanged(before: Mat, current: Mat): Float? = matScope {
        fun mean(of: Mat) = mat().also { Imgproc.blur(of, it, Size(PATCH, PATCH)) }
        fun product(a: Mat, b: Mat) = mat().also { Core.multiply(a, b, it) }
        val was = mean(before); val now = mean(current)
        /** Hai hình cùng lên xuống với nhau tới đâu quanh từng điểm; của một hình với chính nó là độ đậm của hoa văn. */
        fun together(a: Mat, b: Mat, meanA: Mat, meanB: Mat): FloatArray {
            val spread = mean(product(a, b)).also { Core.subtract(it, product(meanA, meanB), it) }
            return FloatArray(spread.total().toInt()).also { spread.get(0, 0, it) }
        }
        val old = together(before, before, was, was); val new = together(current, current, now, now); val both = together(before, current, was, now)
        val textured = old.indices.filter { old[it] > TEXTURE && new[it] > TEXTURE }
        if (textured.size < old.size * ENOUGH) null else textured.count { both[it] > SAME * sqrt(old[it] * new[it]) }.toFloat() / textured.size
    }

    /** Hero và quân chạy trên nền cũng tạo đỉnh tương quan; chỉ tin độ dịch khi đa số các ô nền cùng dịch theo. */
    private fun backgroundMoved(before: Mat, current: Mat, dx: Double, dy: Double): Boolean = matScope {
        val shifted = mat(); val withShift = mat(); val without = mat()
        val matrix = own(Mat.eye(2, 3, CvType.CV_64F)).apply { put(0, 2, dx); put(1, 2, dy) }
        Imgproc.warpAffine(before, shifted, matrix, before.size(), Imgproc.INTER_LINEAR, Core.BORDER_REPLICATE)
        Core.absdiff(shifted, current, withShift)
        Core.absdiff(before, current, without)
        val cells = List(ROWS * COLUMNS) {
            Rect(it % COLUMNS * current.cols() / COLUMNS, it / COLUMNS * current.rows() / ROWS, current.cols() / COLUMNS, current.rows() / ROWS)
        }
        cells.count { Core.mean(own(withShift.submat(it))).`val`[0] < Core.mean(own(without.submat(it))).`val`[0] * 0.9 } * 2 > cells.size
    }

    private companion object {
        const val WORK_WIDTH = 256
        const val ROWS = 3
        const val COLUMNS = 4

        /** Cạnh của mảnh nền được so, tính bằng điểm của khung hình thu nhỏ. */
        const val PATCH = 9.0

        /** Độ đậm (phương sai) tối thiểu để một mảnh được coi là có hoa văn, và phần khung hình tối thiểu phải có hoa văn. */
        const val TEXTURE = 4f
        const val ENOUGH = 0.1f
        const val SAME = 0.9f

        /** Đi hết tốc lực trong chừng này thì hero mới qua chưa tới nửa ô đường. */
        const val SHORT_MS = 700L
        const val CLEAR = 0.3

        /**
         * Đo trên mười hai hoa văn mặt đất của game với quân tự vẽ: hero đi thì không quá 5% mặt đất tình cờ giống chỗ cũ, hero đứng thì
         * 16% trở lên vẫn y nguyên dù bốn mươi quân chạy quanh. Đoán nhầm là đang đi thì vô hại, vì hero cứ giữ hướng chính.
         */
        const val STANDS = 0.15f
    }
}
