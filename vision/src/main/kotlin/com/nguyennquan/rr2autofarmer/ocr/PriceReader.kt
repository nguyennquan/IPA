package com.nguyennquan.rr2autofarmer.ocr

import com.nguyennquan.rr2autofarmer.core.GameUiScale
import com.nguyennquan.rr2autofarmer.core.RectPx
import com.nguyennquan.rr2autofarmer.vision.Cost
import com.nguyennquan.rr2autofarmer.vision.IconFinder
import com.nguyennquan.rr2autofarmer.vision.IconId
import com.nguyennquan.rr2autofarmer.vision.MoneyPlace
import com.nguyennquan.rr2autofarmer.vision.NumberReading
import com.nguyennquan.rr2autofarmer.vision.Scene

internal data class Price(val cost: Cost, val reading: NumberReading? = null)

/**
 * Xác định giá ghi trên một nút từ icon tiền tệ và con số quanh nhãn.
 *
 * Chỉ khi quanh nhãn không có icon tiền lẫn chữ số nào thì nút mới là [Cost.None]. Thấy chữ số mà không rõ tiền gì, hoặc chỗ
 * ghi giá bị cửa sổ nổi che, thì là [Cost.Unknown], vì nhầm "không rõ" thành "không mất tiền" có thể khiến app nhấn vào nút tốn ngọc.
 */
internal class PriceReader(private val finder: IconFinder, private val numbers: NumberReader) {

    /** Nút của game ghi giá ở hàng ngay dưới nhãn; một số nút khác ghi cùng hàng, bên phải nhãn. */
    suspend fun onButton(scene: Scene, label: RectPx): Price {
        val unit = GameUiScale.pixelsPerUnit(scene.frame.size)
        val x = label.center.x; val y = label.center.y
        fun zone(left: Float, top: Int, right: Float, bottom: Int) = RectPx(left.toInt(), (y + top * unit).toInt(), right.toInt(), (y + bottom * unit).toInt())
        val below = within(scene, zone(x - ROW_HALF_WIDTH * unit, ROW_TOP, x + ROW_HALF_WIDTH * unit, ROW_BOTTOM))
        if (below.cost != Cost.None) return below
        return within(scene, zone(label.right.toFloat(), -SAME_ROW, label.right + SAME_ROW_WIDTH * unit, SAME_ROW))
    }

    /**
     * Giá ghi trên một rương. Hoa văn của rương có thể giống một icon tiền, nhưng game luôn viết con số cạnh icon giá, nên icon
     * không kèm chữ số nào thì không phải là giá. Riêng icon đá quý vẫn là chưa rõ, vì nhầm ở đây có thể tốn đá quý.
     */
    suspend fun onChest(scene: Scene, area: RectPx): Cost {
        val zone = area.clampTo(scene.frame.size)
        return when {
            numbers.anyDigit(scene, zone) -> within(scene, zone).cost
            finder.currencyIn(scene.frame, zone, MoneyPlace.PRICE, listOf(IconId.GEM)) != null -> Cost.Unknown
            else -> Cost.Free
        }
    }

    private suspend fun within(scene: Scene, area: RectPx): Price {
        val zone = area.clampTo(scene.frame.size)
        val (icon, match) = finder.currencyIn(scene.frame, zone, MoneyPlace.PRICE)
            ?: return Price(if (!scene.shows(zone) || numbers.anyDigit(scene, zone)) Cost.Unknown else Cost.None)
        val reading = numbers.read(scene, zone, near = match.bounds.center, icon = match.bounds)
        val amount = reading?.takeIf { it.confidence >= READABLE }?.value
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

    /** Khoảng cách tính bằng đơn vị UI từ tâm nhãn, theo cách game xếp nút có giá: nhãn cỡ 20, dưới là icon 32 và số cỡ 36. */
    private companion object {
        const val ROW_TOP = 8
        const val ROW_BOTTOM = 62
        const val ROW_HALF_WIDTH = 120

        // Đủ cho icon cao 32 nhưng chưa tới hàng giá của nút bên cạnh.
        const val SAME_ROW = 18
        const val SAME_ROW_WIDTH = 170
        const val READABLE = 0.5f
    }
}
