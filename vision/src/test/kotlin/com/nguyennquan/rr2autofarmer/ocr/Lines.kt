package com.nguyennquan.rr2autofarmer.ocr

import com.nguyennquan.rr2autofarmer.core.RectPx

/** Dựng dòng chữ OCR cho test: mỗi từ rộng theo số ký tự, đặt từ (x, y). */
internal fun line(text: String, x: Int = 100, y: Int = 100, charWidth: Int = 14, height: Int = 28, confidence: Float = 0.95f): TextLine {
    var left = x
    val words = text.split(' ').filter { it.isNotEmpty() }.map { word ->
        val right = left + word.length * charWidth
        TextWord(word, RectPx(left, y, right, y + height), confidence).also { left = right + charWidth }
    }
    return TextLine(words)
}
