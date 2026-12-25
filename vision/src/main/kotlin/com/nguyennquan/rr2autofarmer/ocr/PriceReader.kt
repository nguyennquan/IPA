package com.nguyennquan.rr2autofarmer.ocr

import com.nguyennquan.rr2autofarmer.core.RectPx
import com.nguyennquan.rr2autofarmer.vision.Cost
import com.nguyennquan.rr2autofarmer.vision.IconFinder
import com.nguyennquan.rr2autofarmer.vision.IconId
import com.nguyennquan.rr2autofarmer.vision.NumberReading
import com.nguyennquan.rr2autofarmer.vision.Scene

internal data class Price(val cost: Cost, val reading: NumberReading? = null)

/** Xác định giá ghi trên một nút từ icon tiền tệ và con số quanh nhãn. Thấy số mà không rõ tiền gì thì là [Cost.Unknown]. */
internal class PriceReader(private val finder: IconFinder, private val numbers: NumberReader) {

    fun onButton(scene: Scene, label: RectPx): Price {
        // Giá nằm trong thân nút: cùng hàng hoặc ngay trên/dưới nhãn, không lấn sang nút bên cạnh.
        val h = label.height
        return within(scene, label.expand((h * 1.7f).toInt(), (h * 1.9f).toInt()))
    }

    fun within(scene: Scene, area: RectPx): Price {
        val zone = area.clampTo(scene.frame.size)
        val currency = finder.currencyIn(scene.frame, zone)
        val hasNumber = numbers.numberTokens(scene, zone).isNotEmpty()
        if (currency == null) return Price(if (hasNumber) Cost.Unknown else Cost.None)
        val (icon, match) = currency
        val reading = if (hasNumber) numbers.read(scene, zone, near = match.bounds.center, icon = match.bounds) else null
        val amount = reading?.value
        return Price(
            when (icon) {
                IconId.GEM -> Cost.Gems(amount)
                IconId.GOLD -> Cost.Gold(amount)
                IconId.FOOD -> Cost.Food(amount)
                else -> Cost.Unknown
            },
            reading,
        )
    }
}
