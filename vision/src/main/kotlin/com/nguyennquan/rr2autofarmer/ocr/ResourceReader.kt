package com.nguyennquan.rr2autofarmer.ocr

import com.nguyennquan.rr2autofarmer.calibration.CalibrationProfile
import com.nguyennquan.rr2autofarmer.calibration.CalibrationRegion
import com.nguyennquan.rr2autofarmer.core.GameUiScale
import com.nguyennquan.rr2autofarmer.core.RectPx
import com.nguyennquan.rr2autofarmer.vision.IconFinder
import com.nguyennquan.rr2autofarmer.vision.IconId
import com.nguyennquan.rr2autofarmer.vision.MoneyPlace
import com.nguyennquan.rr2autofarmer.vision.NumberField
import com.nguyennquan.rr2autofarmer.vision.NumberReading
import com.nguyennquan.rr2autofarmer.vision.Scene

/**
 * Đọc tài nguyên ở lâu đài, theo vùng người dùng đã vẽ hoặc theo icon.
 *
 * Game xếp các thanh tài nguyên thành một cột từ góc trên trái, mỗi thanh có icon bên trái và con số bên phải. Loại chưa
 * mở khóa thì không có thanh, nên phải tìm từng icon chứ không dựa vào thứ tự.
 */
internal class ResourceReader(private val finder: IconFinder, private val numbers: NumberReader, private val calibration: CalibrationProfile?) {

    suspend fun read(scene: Scene, wanted: Set<NumberField>): Map<NumberField, NumberReading> = buildMap {
        for ((field, source) in SOURCES) {
            if (field !in wanted) continue
            val drawn = calibration?.pixels(source.region, scene.frame.size)?.firstOrNull()
            (drawn?.let { numbers.read(scene, it) } ?: besideIcon(scene, source.icon))?.let { put(field, it) }
        }
    }

    private suspend fun besideIcon(scene: Scene, icon: IconId): NumberReading? {
        val unit = GameUiScale.pixelsPerUnit(scene.frame.size)
        val column = RectPx(0, 0, (COLUMN_WIDTH * unit).toInt(), (COLUMN_HEIGHT * unit).toInt()).clampTo(scene.frame.size)
        val (_, match) = finder.currencyIn(scene.frame, column, MoneyPlace.BALANCE, among = listOf(icon)) ?: return null
        val at = match.bounds; val half = (NUMBER_HALF_HEIGHT * unit).toInt()
        val row = RectPx(at.left, at.center.y.toInt() - half, at.right + (NUMBER_WIDTH * unit).toInt(), at.center.y.toInt() + half)
        return numbers.read(scene, row, icon = at)
    }

    private class Source(val region: CalibrationRegion, val icon: IconId)

    /** Số đo tính bằng đơn vị UI: mỗi thanh rộng 200 cao 61, cách mép 10; số cỡ 20 bắt đầu ngay sau icon. */
    private companion object {
        const val COLUMN_WIDTH = 225
        const val COLUMN_HEIGHT = 380
        const val NUMBER_WIDTH = 134
        const val NUMBER_HALF_HEIGHT = 18

        val SOURCES = mapOf(
            NumberField.PEARLS to Source(CalibrationRegion.PEARLS, IconId.PEARL), NumberField.GEMS to Source(CalibrationRegion.GEMS, IconId.GEM),
            NumberField.GOLD to Source(CalibrationRegion.GOLD, IconId.GOLD), NumberField.FOOD to Source(CalibrationRegion.FOOD, IconId.FOOD),
        )
    }
}
