package com.nguyennquan.rr2autofarmer.ocr

import com.nguyennquan.rr2autofarmer.core.GameUiScale
import com.nguyennquan.rr2autofarmer.core.PointPx
import com.nguyennquan.rr2autofarmer.core.RectPx
import com.nguyennquan.rr2autofarmer.navigation.CupTextParser
import com.nguyennquan.rr2autofarmer.vision.NumberReading
import com.nguyennquan.rr2autofarmer.vision.Scene
import org.opencv.core.Mat
import kotlin.math.abs
import kotlin.math.hypot

/** Bộ đọc chữ chạy trên thiết bị. Tọa độ trả về luôn theo khung hình gốc. */
fun interface TextReader {
    suspend fun read(rgb: Mat, area: RectPx): List<TextLine>
}

/**
 * Đọc một con số bằng hai cách độc lập: OCR và font của game.
 *
 * Cùng kết quả thì tin cậy cao; mâu thuẫn hoặc chỉ một bên đọc được thì độ tin cậy bị hạ xuống dưới mọi ngưỡng cho phép,
 * vì đọc sai một chữ số ở đây có thể khiến app tấn công nhầm đối thủ.
 */
internal class NumberReader(private val text: TextReader, private val digits: DigitReader?, private val requireTwoReaders: Boolean) {
    /** Kết quả của hai cách đọc trên cùng một chỗ. */
    private class Look(val token: TextWord?, val font: DigitReading?) {
        val fromText = token?.let { CupTextParser.parse(it.text) }
        val fromFont = font?.text?.let(CupTextParser::parse)
        val agrees get() = fromText != null && fromText == fromFont

        /** Khung chữ số, nới ra mỗi bên một chữ số nữa. */
        val place = listOfNotNull(token?.bounds, font?.bounds).takeIf { it.isNotEmpty() }?.union()?.let { it.expand(it.height, it.height / 2) }
    }

    /**
     * Số nằm trong [area]; nếu có nhiều số thì lấy số gần [near] nhất. [icon] là icon đứng cạnh con số, nếu đã biết.
     * [strict] bật luật "phải đủ hai bộ đọc" cho những con số quyết định có tấn công hay không.
     */
    suspend fun read(scene: Scene, area: RectPx, near: PointPx = area.center, icon: RectPx? = null, strict: Boolean = false): NumberReading? {
        val zone = area.clampTo(scene.frame.size)
        val best = bestLook(scene, zone, near, icon)
        icon?.let(scene::shows)
        // Chữ số nằm trong cửa sổ nổi là của chính app, còn chữ số sát mép nó có thể chưa phải chữ số cuối: "1250" bị che mất số 0
        // thì cả hai bộ đọc cùng thấy 125.
        return if (scene.shows(best.place ?: zone)) combine(best, strict) else null
    }

    private suspend fun bestLook(scene: Scene, zone: RectPx, near: PointPx, icon: RectPx?): Look {
        val glance = look(scene, scene.lines, zone, near, icon)
        if (glance.agrees || digits == null && glance.token != null) return glance
        // OCR đọc cả màn hình một lượt nên dễ sai với chữ nhỏ và chữ dính icon: đọc lại riêng phần bên cạnh icon.
        val spot = if (icon == null) zone else zone.beside(icon, near = zone.center)
        val closer = look(scene, text.read(scene.frame.rgb, spot), zone, near, icon)
        return if (closer.agrees || glance.token == null) closer else glance
    }

    private fun look(scene: Scene, lines: List<TextLine>, zone: RectPx, near: PointPx, icon: RectPx?): Look {
        val token = numberTokens(lines, zone).filter { icon == null || !icon.contains(it.bounds.center) }
            .minByOrNull { hypot(it.bounds.center.x - near.x, (it.bounds.center.y - near.y) * 2) }
        return Look(token, digits?.let { readDigits(it, scene, zone, token, icon) })
    }

    /** Phần của vùng này nằm ở phía [near] của [icon]. */
    private fun RectPx.beside(icon: RectPx, near: PointPx) =
        if (icon.center.x < near.x) copy(left = maxOf(left, icon.right + 1)) else copy(right = minOf(right, icon.left - 1))

    /** Trong [area] có chữ số nào không, kể cả khi OCR đọc nó lẫn với ký tự khác hoặc bỏ sót. */
    fun anyDigit(scene: Scene, area: RectPx): Boolean {
        if (scene.words.any { word -> area.contains(word.bounds.center) && word.text.any(Char::isDigit) }) return true
        val seen = digits?.read(scene.frame.rgb, area) ?: return false
        return seen.confidence >= VISIBLE && seen.bounds.height >= SMALLEST_PRICE * GameUiScale.pixelsPerUnit(scene.frame.size)
    }

    /** Cửa sổ rộng hơn khung chữ OCR để thấy được chữ số mà OCR bỏ sót, nhưng dừng ở mép icon. */
    private fun readDigits(reader: DigitReader, scene: Scene, area: RectPx, token: TextWord?, icon: RectPx?): DigitReading? {
        val wide = token?.bounds?.let { it.expand((it.height * 1.1f).toInt(), (it.height * 0.22f).toInt()) } ?: area
        val focus = (token?.bounds ?: area).center.x
        val iconOnLeft = icon != null && icon.center.x < focus
        val iconOnRight = icon != null && !iconOnLeft
        val left = if (iconOnLeft) maxOf(wide.left, icon!!.right + 1) else wide.left
        val right = if (iconOnRight) minOf(wide.right, icon!!.left - 1) else wide.right
        if (right <= left) return null
        return reader.read(scene.frame.rgb, RectPx(left, wide.top, right, wide.bottom), focus, closedLeft = iconOnLeft && left > wide.left, closedRight = iconOnRight && right < wide.right)
    }

    fun numberTokens(scene: Scene, area: RectPx): List<TextWord> = numberTokens(scene.lines, area)

    /** Các số OCR đọc được có tâm nằm trong [area]; "1 250" bị tách thành hai từ được ghép lại. */
    private fun numberTokens(lines: List<TextLine>, area: RectPx): List<TextWord> = lines.flatMap { line ->
        val merged = ArrayList<TextWord>()
        for (word in line.words) {
            val last = merged.lastOrNull()
            val joined = last?.let { TextWord("${it.text} ${word.text}", listOf(it.bounds, word.bounds).union(), minOf(it.confidence, word.confidence)) }
            val close = last != null && word.bounds.left - last.bounds.right < word.bounds.height * 0.6f
            if (joined != null && close && CupTextParser.parse(joined.text) != null) merged[merged.lastIndex] = joined else merged += word
        }
        merged
    }.filter { area.contains(it.bounds.center) && CupTextParser.parse(it.text) != null }

    private fun combine(look: Look, strict: Boolean): NumberReading? {
        val token = look.token; val font = look.font
        val fromText = look.fromText; val fromFont = look.fromFont
        val alone = if (strict && requireTwoReaders) ALONE else 1f
        return when {
            fromText == null && fromFont == null -> null
            digits == null -> NumberReading(fromText, token!!.confidence, token.text)
            look.agrees -> NumberReading(fromText, 1f - (1f - token!!.confidence) * (1f - font!!.confidence), token.text)
            fromText != null && fromFont != null -> NumberReading(fromText, minOf(token!!.confidence, font!!.confidence) * CONFLICT, "${token.text} ≠ ${font.text}")
            fromText != null -> NumberReading(fromText, token!!.confidence * alone, token.text)
            else -> NumberReading(fromFont, font!!.confidence * alone, font.text)
        }
    }

    private companion object {
        // Cả hai hệ số đều giữ kết quả dưới 0,5, ngưỡng thấp nhất người dùng đặt được.
        const val ALONE = 0.5f
        const val CONFLICT = 0.4f

        /** Từ mức này thì hình trong ảnh đã đủ giống chữ số để không thể coi là nút không ghi giá. */
        const val VISIBLE = 0.5f

        /** Con số nhỏ nhất game ghi giá cao 18,5 đơn vị UI; hình nhỏ hơn nữa là hoa văn của nền. */
        const val SMALLEST_PRICE = 16
    }
}

/** Hai hình cùng nằm trên một hàng ngang. */
internal fun RectPx.sameRow(other: RectPx): Boolean = abs(center.y - other.center.y) < maxOf(height, other.height) * 0.5f
