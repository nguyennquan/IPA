package com.nguyennquan.rr2autofarmer.navigation

/**
 * Đổi chữ OCR thành số cup. Không chắc chắn thì trả `null`, không bao giờ đoán thành 0.
 */
object CupTextParser {
    private val PLAIN = Regex("""\d{1,7}""")
    private val GROUPED = Regex("""\d{1,3}(?:([.,'’ ])\d{3})(?:\1\d{3})?""")

    fun parse(text: String?): Int? {
        val normalized = text?.replace('\u00A0', ' ')?.replace('\u202F', ' ')?.replace('\u2212', '-')?.trim()
        if (normalized.isNullOrEmpty()) return null
        val negative = normalized.startsWith('-')
        val body = if (negative) normalized.drop(1).trim() else normalized
        if (!PLAIN.matches(body) && !GROUPED.matches(body)) return null
        val magnitude = body.filter(Char::isDigit).toInt()
        return if (negative) -magnitude else magnitude
    }
}
