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
import org.opencv.core.Mat
import org.opencv.imgproc.Imgproc

internal class OpponentInfo(val numbers: Map<NumberField, NumberReading>, val key: String?)

/**
 * Đọc hộp thông tin đối thủ.
 *
 * Trong hộp này có hai con số đi kèm icon cúp: số ở hàng tên là cup của đối thủ, số dưới nhãn "MAXIMUM REWARD" là cup
 * sẽ được cộng nếu thắng. Nhãn đó là mốc phân biệt; không thấy nhãn thì chỉ kết luận khi thấy đủ cả hai hàng.
 */
internal class OpponentReader(private val finder: IconFinder, private val numbers: NumberReader) : AutoCloseable {
    /** Hàng tên của một đối thủ như lần gần nhất nhìn thấy. */
    private class Face(val key: String, val picture: Mat)

    private val faces = ArrayDeque<Face>()
    private var counter = 0

    override fun close() {
        faces.forEach { it.picture.release() }
        faces.clear()
    }

    suspend fun read(scene: Scene, labels: List<LabelHit>): OpponentInfo {
        val size = scene.frame.size; val unit = GameUiScale.pixelsPerUnit(size)
        val buttonsTop = labels.filter { it.text == GameText.NEW_ENEMY || it.text == GameText.ATTACK }.minOfOrNull { it.bounds.top } ?: size.height
        val rewardTop = labels.filter { it.text == GameText.MAXIMUM_REWARD }.minOfOrNull { it.bounds.top }
        val icons = finder.findAll(scene.frame, IconId.TROPHY, RectPx(0, 0, size.width, buttonsTop), limit = 4, expected = 2)
            .map { it.bounds }.filter { it.height <= LARGEST_TROPHY * unit }
        val above: RectPx?
        val below: RectPx?
        if (rewardTop != null) {
            above = icons.filter { it.center.y < rewardTop }.maxByOrNull { it.center.y }
            below = icons.filter { it.center.y > rewardTop }.minByOrNull { it.center.y }
        } else {
            val two = icons.sortedBy { it.center.y }.takeIf { it.size == 2 }
            above = two?.first()
            below = two?.last()
        }
        // Có thể chính cửa sổ nổi đang che hàng tên: khi đó phải bảo nó tránh đi.
        if (above == null) (rewardTop ?: below?.top ?: buttonsTop).let { scene.shows(RectPx(0, it - (NAME_ROW * unit).toInt(), size.width, it).clampTo(size)) }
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
     * Cho mỗi đối thủ một khóa riêng bằng cách so hình của hàng tên, không phụ thuộc OCR hay ngôn ngữ của tên. Nhớ vài hàng tên
     * gần nhất để một lượt nhìn hỏng không biến người đang xem thành người mới.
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
        // Không thấy cúp thì vùng này rất rộng: cửa sổ nổi chạm vào mép nó chưa hẳn đã che gì, nên không bắt cửa sổ phải tránh.
        val hidden = if (trophy == null) scene.frame.covers(row) else !scene.shows(row)
        if (hidden) return null
        val picture = Mat()
        matScope { Imgproc.cvtColor(own(scene.frame.rgb.submat(row.insideOf(scene.frame.rgb).toCv())), picture, Imgproc.COLOR_RGB2GRAY) }
        val slack = (SLACK * GameUiScale.pixelsPerUnit(size)).toInt()
        val known = faces.firstOrNull { similarity(it.picture, picture, slack) >= SAME_FACE }
        val key = known?.key ?: "opponent-${++counter}"
        known?.let { faces.remove(it); it.picture.release() }
        faces.addFirst(Face(key, picture))
        if (faces.size > REMEMBERED) faces.removeLast().picture.release()
        return key
    }

    /**
     * Độ giống nhau, cho phép xê dịch [slack] pixel mỗi phía: vị trí đo được của icon cúp lệch một hai pixel giữa các lượt nhìn.
     * Phải so ở nguyên cỡ, vì trên ảnh thu nhỏ chỉ một pixel lệch cũng làm nét chữ khác hẳn.
     */
    private fun similarity(a: Mat, b: Mat, slack: Int): Double = matScope {
        if (a.size() != b.size()) return@matScope 0.0
        val inner = own(a.submat(slack, a.rows() - slack, slack, a.cols() - slack))
        val result = mat()
        Imgproc.matchTemplate(b, inner, result, Imgproc.TM_CCOEFF_NORMED)
        Core.minMaxLoc(result).maxVal
    }

    private companion object {
        // Các cỡ dưới đây tính theo đơn vị UI.
        const val SLACK = 4

        /**
         * Trong hộp đối thủ, cúp cao 40 ở hàng tên và 36 ở hàng phần thưởng. Thanh cup của chính người chơi ở lâu đài phía sau
         * dùng cùng hình đó nhưng lớn hơn, nên không thể bị nhầm là cup của đối thủ.
         */
        const val LARGEST_TROPHY = 48

        /** Hàng tên nằm ngay trên nhãn phần thưởng, không xa hơn chừng này. */
        const val NAME_ROW = 160

        /** Đo trên chữ của game: cùng một người được từ 0,98 dù có vệt sáng chạy qua, tên khác một chữ thì không quá 0,96. */
        const val SAME_FACE = 0.97
        const val REMEMBERED = 3
    }
}
