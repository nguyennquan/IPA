package com.nguyennquan.rr2autofarmer.reward

import com.nguyennquan.rr2autofarmer.core.PointPx
import com.nguyennquan.rr2autofarmer.settings.ChestOrder
import com.nguyennquan.rr2autofarmer.vision.Cost
import com.nguyennquan.rr2autofarmer.vision.DetectedElement
import com.nguyennquan.rr2autofarmer.vision.NumberField
import com.nguyennquan.rr2autofarmer.vision.ScreenObservation
import com.nguyennquan.rr2autofarmer.vision.UiElement
import kotlin.math.abs
import kotlin.random.Random

sealed interface ChestChoice {
    data class Open(val chest: DetectedElement) : ChestChoice

    /** Vừa nhấn, đang chờ game phản hồi. */
    data object Wait : ChestChoice

    /** Hết rương miễn phí. */
    data object Done : ChestChoice

    /** Có rương nhưng không rõ miễn phí hay trả phí: phải tạm dừng. */
    data object UnknownCost : ChestChoice
}

/** Chọn rương trong một lần vào Phòng may mắn. Chỉ mở rương miễn phí, mỗi rương một lần. */
class ChestManager(private val order: ChestOrder, seed: Long = 1L) {
    private class Known(val center: PointPx, val reachX: Float, val reachY: Float, var taps: Int = 0, var opened: Boolean = false)

    private val random = Random(seed)
    private val known = ArrayList<Known>()
    private var pending: Known? = null
    private var pendingSince = 0L

    val openedCount: Int get() = known.count { it.opened }

    fun beginVisit() {
        known.clear()
        pending = null
    }

    fun next(observation: ScreenObservation, now: Long): ChestChoice {
        if (observation.number(NumberField.FREE_OPENS)?.value == 0) return ChestChoice.Done
        if (pending != null) {
            if (now - pendingSince < RESPONSE_MS) return ChestChoice.Wait
            pending = null
        }
        val drawnOpen = observation.elements.filter { it.element == UiElement.OPENED_CHEST }
        val closed = observation.elements.filter { chest ->
            chest.element == UiElement.CHEST && drawnOpen.none { it.bounds.intersects(chest.bounds) } &&
                recall(chest).let { it == null || !it.opened && it.taps < MAX_TAPS }
        }
        val free = closed.filter { it.cost == Cost.None || it.cost == Cost.Free }
        return when {
            free.isNotEmpty() -> ChestChoice.Open(pick(free, observation.size.width / 2f))
            closed.any { it.cost == Cost.Unknown } -> ChestChoice.UnknownCost
            else -> ChestChoice.Done
        }
    }

    fun onTapped(chest: DetectedElement, now: Long) {
        val entry = recall(chest) ?: Known(chest.center, chest.bounds.width / 2f, chest.bounds.height / 2f).also { known += it }
        entry.taps++
        pending = entry
        pendingSince = now
    }

    /** Game đã phản hồi cú nhấn gần nhất (hiện vật phẩm, phần thưởng hoặc bẫy). */
    fun onOpened() {
        pending?.opened = true
        pending = null
    }

    private fun recall(chest: DetectedElement): Known? =
        known.firstOrNull { abs(it.center.x - chest.center.x) < it.reachX && abs(it.center.y - chest.center.y) < it.reachY }

    private fun pick(chests: List<DetectedElement>, middle: Float): DetectedElement = when (order) {
        ChestOrder.LEFT_TO_RIGHT -> chests.minBy { it.center.x }
        ChestOrder.RIGHT_TO_LEFT -> chests.maxBy { it.center.x }
        ChestOrder.CENTER_FIRST -> chests.minBy { abs(it.center.x - middle) }
        ChestOrder.RANDOM -> chests[random.nextInt(chests.size)]
    }

    private companion object {
        const val RESPONSE_MS = 6_000L
        const val MAX_TAPS = 2
    }
}
