package com.nguyennquan.rr2autofarmer.navigation

import com.nguyennquan.rr2autofarmer.settings.DefenseMetric
import com.nguyennquan.rr2autofarmer.settings.FarmSettings
import com.nguyennquan.rr2autofarmer.vision.NumberField
import com.nguyennquan.rr2autofarmer.vision.ScreenObservation

/** Con số được đọc cho lựa chọn này. */
val DefenseMetric.field: NumberField
    get() = when (this) {
        DefenseMetric.CUSTOM_REGION -> NumberField.CUSTOM_DEFENSE
        DefenseMetric.TROPHY_GAIN -> NumberField.TROPHY_GAIN
        DefenseMetric.OPPONENT_TROPHIES, DefenseMetric.UNCONFIRMED -> NumberField.OPPONENT_TROPHIES
    }

/** Gom các lần đọc chỉ số của ĐÚNG MỘT đối thủ, theo chỉ số người dùng đã chọn. */
class OpponentScanner(settings: FarmSettings) {
    private val validator = OpponentValidator(
        OpponentRule(settings.minimumDefenseCup, settings.maximumDefenseCup, settings.confidenceThreshold, settings.framesRequired),
    )
    private val readings = ArrayList<OpponentReading>()

    /** Chưa xác nhận chỉ số thì vẫn đọc cup đối thủ để hiển thị, nhưng [isMetricConfirmed] là false. */
    val field: NumberField = settings.defenseMetric.field
    val isMetricConfirmed: Boolean = settings.defenseMetric != DefenseMetric.UNCONFIRMED

    var opponentKey: String? = null
        private set
    val latest: OpponentReading? get() = readings.lastOrNull()
    val readingCount: Int get() = readings.size

    fun reset() {
        readings.clear()
        opponentKey = null
    }

    fun offer(observation: ScreenObservation): OpponentReading {
        if (observation.opponentKey != opponentKey) {
            readings.clear()
            opponentKey = observation.opponentKey
        }
        val number = observation.number(field)
        val reading = OpponentReading(number?.value, number?.confidence ?: 0f, number?.raw.orEmpty(), observation.frameId)
        readings += reading
        if (readings.size > MAX_READINGS) readings.removeAt(0)
        return reading
    }

    fun verdict(): OpponentVerdict = validator.evaluate(readings)

    private companion object {
        const val MAX_READINGS = 30
    }
}
