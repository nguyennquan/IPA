package com.nguyennquan.rr2autofarmer.ocr

import com.nguyennquan.rr2autofarmer.core.RectPx
import java.text.Normalizer

data class TextWord(val text: String, val bounds: RectPx, val confidence: Float)

/** Một dòng chữ do bộ OCR trả về, các từ xếp từ trái sang phải. */
data class TextLine(val words: List<TextWord>) {
    init {
        require(words.isNotEmpty()) { "Dòng chữ rỗng" }
    }

    val text: String get() = words.joinToString(" ") { it.text }
    val bounds: RectPx = words.map { it.bounds }.union()
}

internal fun List<RectPx>.union() = RectPx(minOf { it.left }, minOf { it.top }, maxOf { it.right }, maxOf { it.bottom })

object TextNormalizer {
    private val marks = Regex("\\p{Mn}+")
    private val others = Regex("[^a-z0-9]+")

    /** Chữ thường, bỏ dấu tiếng Việt và dấu câu. */
    fun normalize(text: String): String =
        others.replace(marks.replace(Normalizer.normalize(text.replace("'", "").replace("’", "").lowercase(), Normalizer.Form.NFD), "").replace('đ', 'd'), " ").trim()

    fun compact(text: String): String = normalize(text).replace(" ", "")
}
