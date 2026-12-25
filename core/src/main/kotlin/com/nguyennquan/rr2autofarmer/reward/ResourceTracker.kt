package com.nguyennquan.rr2autofarmer.reward

import com.nguyennquan.rr2autofarmer.vision.NumberField
import com.nguyennquan.rr2autofarmer.vision.NumberReading

/**
 * Theo dõi số dư tài nguyên. Một giá trị chỉ được nhận khi đọc giống nhau nhiều lần liên tiếp; giảm hoặc nhảy vọt
 * phải thấy nhiều lần hơn, vì đó thường là OCR rơi mất chữ số.
 */
class ResourceTracker(private val minConfidence: Float) {
    private class Track {
        var initial: Int? = null
        var current: Int? = null
        var gained = 0
        var candidate: Int? = null
        var seen = 0
    }

    private val tracks = HashMap<NumberField, Track>()

    val earnedPearls: Int get() = tracks[NumberField.PEARLS]?.gained ?: 0

    fun initial(field: NumberField): Int? = tracks[field]?.initial
    fun current(field: NumberField): Int? = tracks[field]?.current

    fun offer(numbers: Map<NumberField, NumberReading>) {
        for (field in FIELDS) numbers[field]?.let { offer(tracks.getOrPut(field, ::Track), it) }
    }

    private fun offer(track: Track, reading: NumberReading) {
        val value = reading.value
        if (value == null || value < 0 || reading.confidence < minConfidence) {
            track.candidate = null
            return
        }
        track.seen = if (value == track.candidate) track.seen + 1 else 1
        track.candidate = value
        val before = track.current
        if (value == before || track.seen < requiredFrames(before, value)) return
        if (before == null) track.initial = value else if (value > before) track.gained += value - before
        track.current = value
    }

    private fun requiredFrames(before: Int?, value: Int): Int =
        if (before != null && (value < before || value > before * 2 + 50)) SUSPICIOUS_FRAMES else NORMAL_FRAMES

    private companion object {
        val FIELDS = listOf(NumberField.PEARLS, NumberField.GEMS, NumberField.GOLD, NumberField.FOOD)
        const val NORMAL_FRAMES = 2
        const val SUSPICIOUS_FRAMES = 4
    }
}
