package com.nguyennquan.rr2autofarmer.ocr

import com.nguyennquan.rr2autofarmer.core.GameUiScale
import com.nguyennquan.rr2autofarmer.core.PointPx
import com.nguyennquan.rr2autofarmer.core.RectPx
import com.nguyennquan.rr2autofarmer.vision.IconFinder
import com.nguyennquan.rr2autofarmer.vision.IconId
import com.nguyennquan.rr2autofarmer.vision.NumberField
import com.nguyennquan.rr2autofarmer.vision.NumberReading
import com.nguyennquan.rr2autofarmer.vision.Scene
import com.nguyennquan.rr2autofarmer.vision.insideOf
import com.nguyennquan.rr2autofarmer.vision.matScope
import com.nguyennquan.rr2autofarmer.vision.toCv
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc

internal class OpponentInfo(val numbers: Map<NumberField, NumberReading>, val key: String?)

/**
 * Đọc hộp thông tin đối thủ.
 *
 * Trong hộp này có hai con số đi kèm icon cúp: số ở hàng tên là cup của đối thủ, số dưới nhãn "MAXIMUM REWARD" là cup
 * sẽ được cộng nếu thắng. Nhãn đó là mốc phân biệt; không thấy nhãn thì chỉ kết luận khi thấy đủ cả hai hàng.
 */
internal class OpponentReader(private val finder: IconFinder, private val numbers: NumberReader) : AutoCloseable {
    private var lastFace: Mat? = null
    private var counter = 0

    override fun close() {
        lastFace?.release()
        lastFace = null
    }

    suspend fun read(scene: Scene, labels: List<LabelHit>): OpponentInfo {
        val buttonsTop = labels.filter { it.text == GameText.NEW_ENEMY || it.text == GameText.ATTACK }.minOfOrNull { it.bounds.top } ?: scene.frame.size.height
        val rewardTop = labels.filter { it.text == GameText.MAXIMUM_REWARD }.minOfOrNull { it.bounds.top }
        val icons = finder.findAll(scene.frame, IconId.TROPHY, RectPx(0, 0, scene.frame.size.width, buttonsTop), limit = 4, expected = 2)
        val above: RectPx?
        val below: RectPx?
        if (rewardTop != null) {
            // Hàng tên là hàng gần nhãn nhất; cup của chính người chơi ở mép trên màn hình không được lẫn vào.
            above = icons.filter { it.bounds.center.y < rewardTop }.maxByOrNull { it.bounds.center.y }?.bounds
            below = icons.filter { it.bounds.center.y > rewardTop }.minByOrNull { it.bounds.center.y }?.bounds
        } else {
            val two = icons.sortedBy { it.bounds.center.y }.takeIf { it.size == 2 }
            above = two?.first()?.bounds
            below = two?.last()?.bounds
        }
        val found = buildMap {
            above?.let { beside(scene, it) }?.let { put(NumberField.OPPONENT_TROPHIES, it) }
            below?.let { beside(scene, it) }?.let { put(NumberField.TROPHY_GAIN, it) }
        }
        return OpponentInfo(found, identify(scene, above, rewardTop ?: buttonsTop))
    }

    private suspend fun beside(scene: Scene, icon: RectPx): NumberReading? {
        // Cúp cao 40 đi với số cỡ 16, nên vùng cao hơn icon sẽ làm con số nhỏ lẫn vào hàng trên hoặc hàng dưới.
        val h = icon.height; val y = icon.center.y.toInt()
        val right = RectPx(icon.right, y - h * 9 / 20, icon.right + h * 5, y + h * 9 / 20).clampTo(scene.frame.size)
        return numbers.read(scene, right, near = PointPx(icon.right.toFloat(), icon.center.y), icon = icon, strict = true)
    }

    /**
     * Cho mỗi đối thủ một khóa riêng bằng cách so hình của hàng tên với lần trước, không phụ thuộc OCR hay ngôn ngữ của tên.
     */
    private fun identify(scene: Scene, trophy: RectPx?, floor: Int): String? {
        val size = scene.frame.size
        val row = if (trophy != null) {
            // Cỡ vùng tính theo đơn vị UI chứ không theo icon vừa đo, để hai lần chụp luôn cùng một khung.
            val unit = GameUiScale.pixelsPerUnit(size)
            val x = trophy.center.x.toInt(); val y = trophy.center.y.toInt()
            RectPx(x - (320 * unit).toInt(), y - (22 * unit).toInt(), x + (180 * unit).toInt(), y + (22 * unit).toInt())
        } else {
            RectPx(size.width / 4, floor / 4, size.width * 3 / 4, floor)
        }.clampTo(size)
        if (row.width < 40 || row.height < 10) return null
        val face = face(scene.frame.rgb, row)
        val before = lastFace
        val same = before != null && similarity(before, face) >= SAME_FACE
        before?.release()
        lastFace = face
        if (!same) counter++
        return "opponent-$counter"
    }

    private fun face(rgb: Mat, area: RectPx): Mat {
        val face = Mat()
        matScope {
            val gray = mat(); val small = mat()
            Imgproc.cvtColor(own(rgb.submat(area.insideOf(rgb).toCv())), gray, Imgproc.COLOR_RGB2GRAY)
            Imgproc.resize(gray, small, FACE, 0.0, 0.0, Imgproc.INTER_AREA)
            small.convertTo(face, CvType.CV_32F)
        }
        return face
    }

    /** Độ giống nhau, cho phép hàng chữ xê dịch vài pixel giữa hai khung hình. */
    private fun similarity(a: Mat, b: Mat): Double = matScope {
        val inner = own(a.submat(2, a.rows() - 2, 6, a.cols() - 6))
        val result = mat()
        Imgproc.matchTemplate(b, inner, result, Imgproc.TM_CCOEFF_NORMED)
        Core.minMaxLoc(result).maxVal
    }

    private companion object {
        val FACE = Size(250.0, 22.0)
        const val SAME_FACE = 0.93
    }
}
