package com.nguyennquan.rr2autofarmer.testing

import com.nguyennquan.rr2autofarmer.core.FrameSize
import com.nguyennquan.rr2autofarmer.core.GameUiScale
import com.nguyennquan.rr2autofarmer.core.RectPx
import com.nguyennquan.rr2autofarmer.ocr.TextLine
import com.nguyennquan.rr2autofarmer.ocr.TextWord
import com.nguyennquan.rr2autofarmer.vision.IconId
import org.opencv.core.Core
import org.opencv.core.Mat
import org.opencv.core.Point
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc

/**
 * Màn hình thử dựng theo số đo đọc được trong mã của game 12.11.0: cỡ chữ, cỡ icon, khoảng cách và thứ tự.
 *
 * Mọi tọa độ tính bằng đơn vị UI, gốc ở góc trên trái; [moment] là khung hình của những icon chuyển động. Đây là ảnh DỰNG LẠI, không phải ảnh chụp game.
 */
internal class GameScreen(val size: FrameSize, private val art: Art, seed: Int = 2, private val moment: Int = 0) {
    private val unit = GameUiScale.pixelsPerUnit(size)
    val width = size.width / unit
    val height = size.height / unit
    val rgb: Mat = Pictures.noise(size.width, size.height, seed, blur = 8.0, low = 30.0, high = 110.0)

    /** Những gì OCR đọc được từ cả màn hình. */
    val lines = ArrayList<TextLine>()

    private fun px(units: Float) = Math.round(units * unit)

    /** Chữ cỡ [font], nét chữ nằm giữa hai bên đường ngang [y]. Trả về khung của nét chữ. */
    fun text(text: String, left: Float, y: Float, font: Float, seenAs: String? = text): RectPx {
        val height = px(font * INK)
        val baseline = px(y) + height / 2
        art.write(rgb, text, px(left), baseline, height)
        val box = RectPx(px(left), baseline - height, px(left) + art.width(text, height), baseline)
        if (seenAs != null) read(seenAs, box)
        return box
    }

    /** OCR đọc thành [text] ở [box]; các từ chia nhau bề ngang theo số chữ. */
    fun read(text: String, box: RectPx) {
        val step = box.width.toFloat() / text.length
        var at = 0
        lines += TextLine(text.split(' ').map { word ->
            TextWord(word, RectPx(box.left + (at * step).toInt(), box.top, box.left + ((at + word.length) * step).toInt(), box.bottom), 0.9f).also { at += word.length + 1 }
        })
    }

    fun icon(id: IconId, left: Float, y: Float, side: Float, moment: Int = this.moment, light: Double = 1.0): RectPx {
        val (picture, mask) = art.picture(id, moment)
        val scale = side * unit / picture.cols()
        val box = RectPx(px(left), px(y - side / 2), px(left) + Math.round(picture.cols() * scale), px(y - side / 2) + Math.round(picture.rows() * scale))
        val drawn = Mat(); val cover = Mat()
        val to = Size(box.width.toDouble(), box.height.toDouble())
        Imgproc.resize(picture, drawn, to, 0.0, 0.0, if (scale < 1) Imgproc.INTER_AREA else Imgproc.INTER_LINEAR)
        Imgproc.resize(mask, cover, to, 0.0, 0.0, if (scale < 1) Imgproc.INTER_AREA else Imgproc.INTER_LINEAR)
        Imgproc.threshold(cover, cover, 127.0, 255.0, Imgproc.THRESH_BINARY)
        if (light < 1) Core.multiply(drawn, Scalar.all(light), drawn)
        drawn.copyTo(rgb.submat(box.top, box.bottom, box.left, box.right), cover)
        return box
    }

    private fun panel(left: Float, top: Float, right: Float, bottom: Float, color: Scalar) =
        Imgproc.rectangle(rgb, Point(px(left).toDouble(), px(top).toDouble()), Point(px(right).toDouble(), px(bottom).toDouble()), color, -1)

    private fun centred(text: String, x: Float, y: Float, font: Float) = text(text, x - art.width(text, px(font * INK)) / unit / 2, y, font)

    /** Nút thường: chỉ có nhãn cỡ 20 ở giữa. */
    fun button(label: String, x: Float, top: Float, width: Float = 220f): RectPx {
        panel(x - width / 2, top, x + width / 2, top + 90, Scalar(196.0, 128.0, 36.0))
        return centred(label, x, top + 45, 20f)
    }

    /** Lúc ngón tay đang nhấn, game vẽ cả nút thấp xuống 4 đơn vị và nhân màu với 160/255. [draw] vẽ nút ở độ cao nhận được. */
    fun pressed(x: Float, top: Float, width: Float, draw: GameScreen.(top: Float) -> Unit) {
        draw(top + 4)
        dim(RectPx(px(x - width / 2), px(top + 4), px(x + width / 2), px(top + 94)), PRESSED)
    }

    /** Nút chỉ có hình đang bị nhấn: quanh hình là nền của màn hình, không tối đi. */
    fun pressedIcon(id: IconId, left: Float, y: Float, side: Float) = icon(id, left, y + 4, side, light = PRESSED)

    /** Khi mở hộp thoại, game phủ màu đen trong một nửa lên mọi thứ phía sau. */
    fun darkened() = apply { dim(RectPx(0, 0, size.width, size.height), 0.5) }

    fun dim(area: RectPx, light: Double) {
        val part = rgb.submat(area.top, area.bottom, area.left, area.right)
        Core.multiply(part, Scalar.all(light), part)
        part.release()
    }

    /**
     * Nút có giá: nhãn cỡ 20 ở trên; hàng dưới là icon 32 rồi con số cỡ 36, cả hàng canh giữa nút.
     * [seenAs] là chữ OCR đọc ra từ con số; [glued] là chữ OCR đọc ra khi dính luôn icon vào số.
     */
    fun priced(label: String, id: IconId, amount: String, x: Float, top: Float, width: Float = 300f, seenAs: String? = amount, glued: String? = null, moment: Int = this.moment): RectPx {
        panel(x - width / 2, top, x + width / 2, top + 90, Scalar(196.0, 128.0, 36.0))
        val name = centred(label, x, top + 26.6f, 20f)
        val row = 32f + 8f + art.width(amount, px(36f * INK)) / unit
        val icon = icon(id, x - row / 2, top + 65, 32f, moment)
        val number = text(amount, x - row / 2 + 40, top + 64, 36f, if (glued == null) seenAs else null)
        if (glued != null) read(glued, RectPx(icon.left, number.top, number.right, number.bottom))
        return name
    }

    /** Một thanh tài nguyên ở lâu đài: các thanh cao 61 xếp dọc từ góc trên trái, icon bên trái, số cỡ 20 bên phải. */
    fun balance(row: Int, id: IconId, amount: String, seenAs: String? = amount, moment: Int = this.moment): RectPx {
        val top = 10f + row * 61
        panel(10f, top + 14, 210f, top + 48, Scalar(44.0, 40.0, 62.0))
        val side = if (id == IconId.FOOD) 57.6f else 64f
        icon(id, 10f + (61 - side).coerceAtLeast(0f) / 2, top + maxOf(side, 61f) / 2, side, moment)
        return text(amount, 82f, top + 33.5f, 20f, seenAs)
    }

    /**
     * Hộp thông tin đối thủ. Hàng tên có icon cúp 40 và cup của đối thủ cỡ 16; dưới nhãn "MAXIMUM REWARD:" là hàng phần
     * thưởng với icon 36 và số cỡ 30, trong đó có số cup sẽ được cộng nếu thắng.
     */
    fun opponent(cup: String, gain: String, cupSeenAs: String? = cup, gainSeenAs: String? = gain, name: String = "ROLAND") {
        val left = width / 2 - 60
        panel(left - 40, 60f, left + 420, 560f, Scalar(58.0, 46.0, 40.0))
        text(name, left, 110f, 36f)
        val trophy = left + 250
        icon(IconId.TROPHY, trophy, 110f, 40f)
        cupBox = text(cup, trophy + 48, 110f, 16f, cupSeenAs)
        text("MAXIMUM REWARD:", left, 160f, 16f)
        var x = left + 20
        for ((id, amount) in listOf(IconId.GOLD to "12,500", IconId.GEM to "3", IconId.TROPHY to gain)) {
            icon(id, x, 200f, 36f)
            val number = text(amount, x + 42, 200f, 30f, if (id == IconId.TROPHY) gainSeenAs else amount)
            x += 42 + number.width / unit + 16 + 20
        }
        priced("NEW ENEMY", IconId.GOLD, "75", left + 100, 440f, width = 270f)
        priced("ATTACK!", IconId.FOOD, "120", left + 310, 440f, width = 130f)
    }

    /** Cup của chính người chơi trên màn hình lâu đài, vẽ sáng rõ như khi game không phủ tối nó phía sau hộp thoại. */
    fun ownTrophies(amount: String) {
        icon(IconId.TROPHY, width / 2 + 280, 30f, 52f)
        text(amount, width / 2 + 342, 30f, 20f)
    }

    /**
     * Cửa sổ nổi của app đè lên [area]: nền tối, trên đó có một con số của chính app. OCR không còn thấy gì nằm dưới nó,
     * chỉ còn thấy phần chữ ló ra bên trái mà [leftOver] cho biết.
     */
    fun cover(area: RectPx, own: String = "27", leftOver: TextLine? = null): RectPx {
        Imgproc.rectangle(rgb, Point(area.left.toDouble(), area.top.toDouble()), Point(area.right - 1.0, area.bottom - 1.0), Scalar(24.0, 16.0, 40.0), -1)
        lines.removeAll { it.bounds.intersects(area) }
        leftOver?.let(lines::add)
        text(own, (area.left / unit) + 12, area.center.y / unit, 20f)
        return area
    }

    /** Khung của số cup đối thủ vừa vẽ. */
    lateinit var cupBox: RectPx
        private set

    companion object {
        /** Chiều cao nét của chữ in và chữ số so với cỡ chữ, đo trên font của game. */
        const val INK = 0.84f

        private const val PRESSED = 160 / 255.0

        /** Bốn thanh đầu tiên ở lâu đài, từ trên xuống. */
        val BALANCES = listOf(IconId.GOLD, IconId.GEM, IconId.PEARL, IconId.FOOD)
    }
}
