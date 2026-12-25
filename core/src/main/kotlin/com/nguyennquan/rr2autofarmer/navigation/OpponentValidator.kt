package com.nguyennquan.rr2autofarmer.navigation

/** Một lần đọc chỉ số trên một khung hình. `value == null` nghĩa là không đọc được. */
data class OpponentReading(val value: Int?, val confidence: Float, val raw: String, val frameId: Long)

data class OpponentRule(val min: Int, val max: Int, val minConfidence: Float, val framesRequired: Int) {
    init {
        require(min in 0..max) { "Khoảng cup không hợp lệ: $min..$max" }
        require(framesRequired >= 1) { "Cần ít nhất một khung hình" }
    }
}

enum class RereadReason { NO_READING, NOT_ENOUGH_FRAMES, UNREADABLE, INVALID_VALUE, LOW_CONFIDENCE, FRAMES_DISAGREE }

enum class SkipReason { ABOVE_MAXIMUM, BELOW_MINIMUM }

sealed interface OpponentVerdict {
    data class Accept(val value: Int) : OpponentVerdict
    data class Skip(val value: Int, val reason: SkipReason) : OpponentVerdict
    data class Reread(val reason: RereadReason) : OpponentVerdict
}

/** Chỉ kết luận khi N khung hình khác nhau mới nhất cùng cho một số, đủ tin cậy. */
class OpponentValidator(private val rule: OpponentRule) {

    fun evaluate(history: List<OpponentReading>): OpponentVerdict {
        if (history.isEmpty()) return OpponentVerdict.Reread(RereadReason.NO_READING)
        val newest = history.associateBy { it.frameId }.values.sortedBy { it.frameId }.takeLast(rule.framesRequired)
        if (newest.size < rule.framesRequired) return OpponentVerdict.Reread(RereadReason.NOT_ENOUGH_FRAMES)

        val values = newest.map { it.value ?: return OpponentVerdict.Reread(RereadReason.UNREADABLE) }
        if (values.any { it < 0 }) return OpponentVerdict.Reread(RereadReason.INVALID_VALUE)
        if (newest.any { it.confidence < rule.minConfidence }) return OpponentVerdict.Reread(RereadReason.LOW_CONFIDENCE)
        if (values.distinct().size != 1) return OpponentVerdict.Reread(RereadReason.FRAMES_DISAGREE)

        val value = values.first()
        return when {
            value > rule.max -> OpponentVerdict.Skip(value, SkipReason.ABOVE_MAXIMUM)
            value < rule.min -> OpponentVerdict.Skip(value, SkipReason.BELOW_MINIMUM)
            else -> OpponentVerdict.Accept(value)
        }
    }
}
