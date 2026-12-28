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
import org.opencv.core.Rect
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.abs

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

/** Đo nền trôi bao nhiêu pixel giữa hai khung hình bằng phase correlation. */
class CameraMotionEstimator : AutoCloseable {
    private var previous: Mat? = null
    private val window = Mat()

    fun reset() {
        previous?.release()
        previous = null
    }

    override fun close() {
        reset()
        window.release()
    }

    fun update(rgb: Mat): CameraMotion? {
        // Bỏ viền vì HUD đứng yên ở đó.
        val zone = Rect((rgb.cols() * 0.18).toInt(), (rgb.rows() * 0.18).toInt(), (rgb.cols() * 0.64).toInt(), (rgb.rows() * 0.52).toInt())
        val current = Mat()
        val shrink = zone.width.toDouble() / WORK_WIDTH
        matScope {
            val gray = mat()
            Imgproc.cvtColor(own(rgb.submat(zone)), gray, Imgproc.COLOR_RGB2GRAY)
            Imgproc.resize(gray, gray, Size(WORK_WIDTH.toDouble(), Math.round(zone.height / shrink).toDouble()), 0.0, 0.0, Imgproc.INTER_AREA)
            gray.convertTo(current, CvType.CV_32F)
        }
        val before = previous
        previous = current
        if (before == null || before.size() != current.size()) {
            before?.release()
            return null
        }
        if (window.size() != current.size()) Imgproc.createHanningWindow(window, current.size(), CvType.CV_32F)
        val response = DoubleArray(1)
        val shift = Imgproc.phaseCorrelate(before, current, window, response)
        val measured = CameraMotion((shift.x * shrink).toFloat(), (shift.y * shrink).toFloat(), response[0].coerceIn(0.0, 1.0).toFloat())
        // Không có chỗ nào khớp thì phép đo vẫn trả về một con số, có khi lớn hơn cả khung hình.
        val possible = abs(shift.x) < current.cols() / 2 && abs(shift.y) < current.rows() / 2
        val motion = if (measured.isMoving && possible && backgroundMoved(before, current, shift.x, shift.y)) measured
        else CameraMotion(0f, 0f, measured.confidence, tooFar = isAnotherPlace(before, current))
        before.release()
        return motion
    }

    /** Hero và quân chạy trên nền đứng yên cũng tạo đỉnh tương quan; chỉ tin khi đa số các ô nền cùng dịch theo. */
    private fun backgroundMoved(before: Mat, current: Mat, dx: Double, dy: Double): Boolean = matScope {
        val shifted = mat(); val withShift = mat(); val without = mat()
        val matrix = own(Mat.eye(2, 3, CvType.CV_64F)).apply { put(0, 2, dx); put(1, 2, dy) }
        Imgproc.warpAffine(before, shifted, matrix, before.size(), Imgproc.INTER_LINEAR, Core.BORDER_REPLICATE)
        Core.absdiff(shifted, current, withShift)
        Core.absdiff(before, current, without)
        val better = cells(current).count { Core.mean(own(withShift.submat(it))).`val`[0] < Core.mean(own(without.submat(it))).`val`[0] * 0.9 }
        better * 2 > ROWS * COLUMNS
    }

    /**
     * Đi quá xa thì hai khung hình không còn phần nền chung để so, và gần như ô nào cũng là cảnh khác. Hiệu ứng nổ chỉ đổi vài
     * ô; chớp sáng thì đổi độ sáng chứ không đổi hình, mà phép so này không tính độ sáng.
     */
    private fun isAnotherPlace(before: Mat, current: Mat): Boolean = matScope {
        val score = mat()
        val different = cells(current).count {
            Imgproc.matchTemplate(own(current.submat(it)), own(before.submat(it)), score, Imgproc.TM_CCOEFF_NORMED)
            score.get(0, 0)[0] < SAME_PLACE
        }
        different * 4 >= ROWS * COLUMNS * 3
    }

    private fun cells(of: Mat): List<Rect> = List(ROWS * COLUMNS) {
        Rect(it % COLUMNS * of.cols() / COLUMNS, it / COLUMNS * of.rows() / ROWS, of.cols() / COLUMNS, of.rows() / ROWS)
    }

    private companion object {
        const val WORK_WIDTH = 256
        const val ROWS = 3
        const val COLUMNS = 4
        const val SAME_PLACE = 0.5
    }
}
