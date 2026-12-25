package com.nguyennquan.rr2autofarmer.ocr

import com.nguyennquan.rr2autofarmer.calibration.CalibrationProfile
import com.nguyennquan.rr2autofarmer.calibration.CalibrationRegion
import com.nguyennquan.rr2autofarmer.core.RectPx
import com.nguyennquan.rr2autofarmer.vision.IconFinder
import com.nguyennquan.rr2autofarmer.vision.IconId
import com.nguyennquan.rr2autofarmer.vision.IconMatch
import com.nguyennquan.rr2autofarmer.vision.NumberField
import com.nguyennquan.rr2autofarmer.vision.NumberReading
import com.nguyennquan.rr2autofarmer.vision.Scene

/** Đọc tài nguyên ở lâu đài: mỗi con số được gán theo icon đứng cạnh nó, hoặc theo vùng người dùng đã vẽ. */
internal class ResourceReader(private val finder: IconFinder, private val numbers: NumberReader, private val calibration: CalibrationProfile?) {

    fun read(scene: Scene, wanted: Set<NumberField>): Map<NumberField, NumberReading> {
        val fields = wanted intersect REGIONS.keys
        if (fields.isEmpty()) return emptyMap()
        val result = HashMap<NumberField, NumberReading>()
        for (field in fields) {
            val area = calibration?.pixels(REGIONS.getValue(field), scene.frame.size)?.firstOrNull() ?: continue
            numbers.read(scene, area)?.let { result[field] = it }
        }
        if (fields.all { it in result }) return result

        val top = scene.frame.part(0f, 0f, 1f, 0.30f)
        for (token in numbers.numberTokens(scene, top)) {
            val (icon, match) = iconBeside(scene, token.bounds) ?: continue
            val field = FIELDS[icon] ?: continue
            if (field !in fields || field in result) continue
            numbers.read(scene, token.bounds.expand(2, 2), icon = match.bounds)?.let { result[field] = it }
        }
        return result
    }

    private fun iconBeside(scene: Scene, number: RectPx): Pair<IconId, IconMatch>? {
        val h = number.height
        fun zone(left: Int, right: Int) = RectPx(left, number.top - h, right, number.bottom + h).clampTo(scene.frame.size)
        val left = finder.currencyIn(scene.frame, zone(number.left - (h * 2.6f).toInt(), number.left + h / 5))
        return left ?: finder.currencyIn(scene.frame, zone(number.right - h / 5, number.right + (h * 2.6f).toInt()))
    }

    private companion object {
        val REGIONS = mapOf(
            NumberField.PEARLS to CalibrationRegion.PEARLS, NumberField.GEMS to CalibrationRegion.GEMS,
            NumberField.GOLD to CalibrationRegion.GOLD, NumberField.FOOD to CalibrationRegion.FOOD,
        )
        val FIELDS = mapOf(
            IconId.PEARL to NumberField.PEARLS, IconId.GEM to NumberField.GEMS, IconId.GOLD to NumberField.GOLD, IconId.FOOD to NumberField.FOOD,
        )
    }
}
