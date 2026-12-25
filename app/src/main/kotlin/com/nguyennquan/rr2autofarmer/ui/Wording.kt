package com.nguyennquan.rr2autofarmer.ui

import com.nguyennquan.rr2autofarmer.automation.ProbeReading
import com.nguyennquan.rr2autofarmer.automation.label
import com.nguyennquan.rr2autofarmer.statistics.DisplayText
import com.nguyennquan.rr2autofarmer.vision.Cost
import com.nguyennquan.rr2autofarmer.vision.NumberField
import com.nguyennquan.rr2autofarmer.vision.ScreenKind
import com.nguyennquan.rr2autofarmer.vision.ScreenObservation

val NumberField.label: String
    get() = when (this) {
        NumberField.CUSTOM_DEFENSE -> "Vùng phòng thủ tự vẽ"
        NumberField.OPPONENT_TROPHIES -> "Cup đối thủ"
        NumberField.TROPHY_GAIN -> "Cup nhận được"
        NumberField.SEARCH_COST -> "Giá tìm đối thủ"
        NumberField.ATTACK_COST -> "Giá tấn công"
        NumberField.GOLD -> "Vàng"
        NumberField.FOOD -> "Thức ăn"
        NumberField.GEMS -> "Đá quý"
        NumberField.PEARLS -> "Ngọc tím"
        NumberField.FREE_OPENS -> "Lượt mở miễn phí"
        NumberField.REWARD_PEARLS -> "Ngọc tím thưởng"
    }

/** "a", "a và b", "a, b và c". */
fun listed(items: List<String>): String = if (items.size < 2) items.joinToString() else items.dropLast(1).joinToString(", ") + " và " + items.last()

fun percent(confidence: Float): String = "${(confidence * 100).toInt()}%"

/** Những con số đọc được trên một khung hình, mỗi số một dòng. */
fun ScreenObservation.numberLines(): List<Pair<String, String>> = numbers.map { (field, reading) ->
    field.label to (reading.value?.let { "${DisplayText.number(it)}, chắc ${percent(reading.confidence)}" } ?: "không chắc (\"${reading.raw}\")")
}

fun ProbeReading.describe(): String {
    val seen = observation
    val head = if (seen.screen == ScreenKind.UNKNOWN) "Chưa nhận ra màn hình này" else "Độ tin cậy ${percent(seen.screenConfidence)}"
    val numbers = seen.numberLines().joinToString("") { (name, value) -> "\n$name: $value" }
    return "$head, mất $tookMs ms, thấy ${seen.elements.size} nút$numbers"
}

fun Cost.label(): String? = when (this) {
    Cost.None -> null
    Cost.Free -> "miễn phí"
    is Cost.Gold -> "${amount ?: "?"} vàng"
    is Cost.Food -> "${amount ?: "?"} thức ăn"
    is Cost.Gems -> "${amount ?: "?"} đá quý"
    Cost.RealMoney -> "tiền thật"
    Cost.Unknown -> "chưa rõ giá"
}
