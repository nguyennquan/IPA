package com.nguyennquan.rr2autofarmer.ocr

import com.nguyennquan.rr2autofarmer.core.RectPx

data class LabelHit(val text: GameText, val bounds: RectPx, val confidence: Float)

/**
 * Tìm các nhãn đã biết trong kết quả OCR, chịu được lỗi OCR nhỏ và chữ bị dính hoặc tách từ.
 *
 * Độ tin cậy dựa trước hết vào số ký tự khớp: danh sách nhãn đóng, nên đọc trúng từng chữ của một nhãn đã là bằng chứng
 * mạnh, còn điểm mà OCR tự chấm chỉ hạ bớt. Con số thì khác, sai một ký tự vẫn ra một số hợp lệ, nên [NumberReader] có luật riêng.
 */
object LabelFinder {
    private const val DOUBT_WEIGHT = 0.3f

    private class Pattern(val text: GameText, val compact: String, val tokens: Int) {
        val tolerance = when (compact.length) {
            in 0..4 -> 0
            in 5..8 -> 1
            in 9..14 -> 2
            else -> compact.length / 7
        }
    }

    private class Token(val word: TextWord, val compact: String) {
        val isNumber = compact.all { it.isDigit() }
    }

    private class Candidate(val pattern: Pattern, val tokens: List<Token>, val distance: Int, val confidence: Float)

    private val patterns = GameText.entries.flatMap { text ->
        text.variants.map { Pattern(text, TextNormalizer.compact(it), TextNormalizer.normalize(it).split(' ').size) }.distinctBy { it.compact }
    }

    fun find(lines: List<TextLine>): List<LabelHit> {
        val rows = lines.map { line -> line.words.map { Token(it, TextNormalizer.compact(it.text)) }.filter { it.compact.isNotEmpty() } }
        val candidates = ArrayList<Candidate>()
        for (index in lines.indices) {
            search(rows[index], crossesLines = false, candidates)
            val wrapped = wrappedParagraph(index, lines)
            if (wrapped.size > 1) search(wrapped.flatMap { rows[it] }, crossesLines = true, candidates)
        }
        return resolve(candidates)
    }

    /** Dòng [start] và tối đa hai dòng nối tiếp ngay bên dưới, để ghép lại câu bị game ngắt dòng. */
    private fun wrappedParagraph(start: Int, lines: List<TextLine>): List<Int> {
        val chain = arrayListOf(start)
        while (chain.size < 3) {
            val upper = lines[chain.last()].bounds
            val next = lines.indices.filter { it !in chain }.filter {
                val lower = lines[it].bounds
                val gap = lower.top - upper.bottom
                gap > -upper.height / 3 && gap < upper.height && lower.top > upper.top && lower.left < upper.right && upper.left < lower.right
            }.minByOrNull { lines[it].bounds.top } ?: break
            chain += next
        }
        return chain
    }

    private fun search(row: List<Token>, crossesLines: Boolean, out: MutableList<Candidate>) {
        for (pattern in patterns) {
            if (crossesLines && pattern.tokens == 1) continue
            for (size in maxOf(1, pattern.tokens - 1)..pattern.tokens + 1) {
                for (start in 0..row.size - size) {
                    val window = row.subList(start, start + size)
                    val distance = editDistance(window.joinToString("") { it.compact }, pattern.compact, pattern.tolerance)
                    if (distance > pattern.tolerance) continue
                    if (!pattern.text.sentence && !standsAlone(row, start, size)) continue
                    val doubt = 1f - window.map { it.word.confidence }.average().toFloat()
                    val score = (1f - distance.toFloat() / pattern.compact.length) * (1f - doubt * DOUBT_WEIGHT)
                    out += Candidate(pattern, window, distance, score)
                }
            }
        }
    }

    /** Nhãn nút phải đứng riêng, cạnh một con số (giá), hoặc cách xa chữ khác; nếu không thì nó chỉ là một phần của câu. */
    private fun standsAlone(row: List<Token>, start: Int, size: Int): Boolean {
        fun separate(a: Token, b: Token) = b.word.bounds.left - a.word.bounds.right > a.word.bounds.height * 1.2f || b.word.bounds.top > a.word.bounds.bottom
        val before = row.getOrNull(start - 1)
        val after = row.getOrNull(start + size)
        return (before == null || before.isNumber || separate(before, row[start])) && (after == null || after.isNumber || separate(row[start + size - 1], after))
    }

    /** Nhãn dài thắng nhãn ngắn nằm trong nó; các nghĩa khác nhau của cùng một dòng chữ đều được giữ. */
    private fun resolve(candidates: List<Candidate>): List<LabelHit> {
        val accepted = ArrayList<Candidate>()
        for (c in candidates.sortedWith(compareByDescending<Candidate> { it.pattern.compact.length - 2 * it.distance }.thenByDescending { it.confidence })) {
            val rival = accepted.firstOrNull { a -> a.tokens.any { it in c.tokens } }
            val sameWords = rival != null && rival.pattern.compact == c.pattern.compact && rival.tokens == c.tokens
            if (rival == null || sameWords) accepted += c
        }
        return accepted.map { c -> LabelHit(c.pattern.text, c.tokens.map { it.word.bounds }.union(), c.confidence) }
            .groupBy { it.text }.flatMap { (_, same) -> same.distinctBy { it.bounds } }
    }

    private fun editDistance(a: String, b: String, limit: Int): Int {
        if (kotlin.math.abs(a.length - b.length) > limit) return limit + 1
        if (a == b) return 0
        var previous = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val current = IntArray(b.length + 1)
            current[0] = i
            for (j in 1..b.length) {
                val replace = previous[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1
                current[j] = minOf(replace, previous[j] + 1, current[j - 1] + 1)
            }
            if (current.min() > limit) return limit + 1
            previous = current
        }
        return previous[b.length]
    }
}
