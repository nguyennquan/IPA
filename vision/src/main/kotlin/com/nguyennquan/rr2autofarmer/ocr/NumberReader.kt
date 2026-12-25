package com.nguyennquan.rr2autofarmer.ocr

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
internal class NumberReader(private val digits: DigitReader?, private val requireTwoReaders: Boolean) {

    /**
     * Số nằm trong [area]; nếu có nhiều số thì lấy số gần [near] nhất. [icon] là icon đứng cạnh con số, nếu đã biết.
     * [strict] bật luật "phải đủ hai bộ đọc" cho những con số quyết định có tấn công hay không.
     */
    fun read(scene: Scene, area: RectPx, near: PointPx = area.center, icon: RectPx? = null, strict: Boolean = false): NumberReading? {
        val token = numberTokens(scene, area).minByOrNull { hypot(it.bounds.center.x - near.x, (it.bounds.center.y - near.y) * 2) }
        return combine(token, digits?.let { readDigits(it, scene, area, token, icon) }, strict && requireTwoReaders)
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

    /** Các số OCR đọc được có tâm nằm trong [area]; "1 250" bị tách thành hai từ được ghép lại. */
    fun numberTokens(scene: Scene, area: RectPx): List<TextWord> = scene.lines.flatMap { line ->
        val merged = ArrayList<TextWord>()
        for (word in line.words) {
            val last = merged.lastOrNull()
            val joined = last?.let { TextWord("${it.text} ${word.text}", listOf(it.bounds, word.bounds).union(), minOf(it.confidence, word.confidence)) }
            val close = last != null && word.bounds.left - last.bounds.right < word.bounds.height * 0.6f
            if (joined != null && close && CupTextParser.parse(joined.text) != null) merged[merged.lastIndex] = joined else merged += word
        }
        merged
    }.filter { area.contains(it.bounds.center) && CupTextParser.parse(it.text) != null }

    private fun combine(token: TextWord?, digit: DigitReading?, strict: Boolean): NumberReading? {
        val fromText = token?.let { CupTextParser.parse(it.text) }
        val fromFont = digit?.text?.let(CupTextParser::parse)
        return when {
            fromText == null && fromFont == null -> null
            digits == null -> NumberReading(fromText, token!!.confidence, token.text)
            fromText != null && fromText == fromFont ->
                NumberReading(fromText, 1f - (1f - token.confidence) * (1f - digit.confidence), token.text)
            fromText != null && fromFont != null ->
                NumberReading(fromText, minOf(token.confidence, digit.confidence) * CONFLICT, "${token.text} ≠ ${digit.text}")
            fromText != null -> NumberReading(fromText, token!!.confidence * if (strict) ALONE else 1f, token.text)
            else -> NumberReading(fromFont, digit!!.confidence * if (strict) ALONE else 1f, digit.text)
        }
    }

    private companion object {
        // Cả hai hệ số đều giữ kết quả dưới 0,5, ngưỡng thấp nhất người dùng đặt được.
        const val ALONE = 0.5f
        const val CONFLICT = 0.4f
    }
}

/** Hai hình cùng nằm trên một hàng ngang. */
internal fun RectPx.sameRow(other: RectPx): Boolean = abs(center.y - other.center.y) < maxOf(height, other.height) * 0.5f
