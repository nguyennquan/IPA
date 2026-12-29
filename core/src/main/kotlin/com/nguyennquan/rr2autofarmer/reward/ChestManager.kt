package com.nguyennquan.rr2autofarmer.reward

import com.nguyennquan.rr2autofarmer.core.PointPx
import com.nguyennquan.rr2autofarmer.settings.ChestOrder
import com.nguyennquan.rr2autofarmer.vision.Cost
import com.nguyennquan.rr2autofarmer.vision.DetectedElement
import com.nguyennquan.rr2autofarmer.vision.Look
import com.nguyennquan.rr2autofarmer.vision.NumberField
import com.nguyennquan.rr2autofarmer.vision.ScreenObservation
import com.nguyennquan.rr2autofarmer.vision.UiElement
import kotlin.math.abs
import kotlin.random.Random

sealed interface ChestChoice {
    data class Open(val chest: DetectedElement) : ChestChoice

    /** Vừa nhấn, đang chờ game phản hồi. */
    data object Wait : ChestChoice

    /** Hết rương miễn phí, chờ game đưa ra nút rời phòng. */
    data object Done : ChestChoice

    /** Hết rương miễn phí đã lâu mà game vẫn ở phòng rương. */
    data object Stuck : ChestChoice

    /** Đang ở phòng rương mà không nhận ra rương nào, nên không biết là hết rương hay không nhìn thấy. */
    data object NotFound : ChestChoice

    /** Có rương nhưng không rõ miễn phí hay trả phí: phải tạm dừng. */
    data object UnknownCost : ChestChoice
}

/**
 * Chọn rương trong một lần vào Phòng Vận may. Chỉ mở rương miễn phí, mỗi rương một lần.
 *
 * Một rương chỉ được mở sau khi trông miễn phí ở [SURE_LOOKS] lần nhìn liên tiếp. Rương được coi là đã mở khi game hiện vật
 * phẩm hoặc bẫy, hoặc khi chính nó đổi hình sau cú chạm. [counted] được gọi ngay lúc đó, đúng một lần cho mỗi rương: phiên có
 * thể dừng hoặc rẽ sang bước khôi phục trước khi rời phòng.
 */
class ChestManager(private val order: ChestOrder, seed: Long = 1L, private val counted: () -> Unit = {}) {
    private class Known(val center: PointPx, val reachX: Float, val reachY: Float) {
        var closedLook: Look? = null
        var freeLooks = 0
        var taps = 0
        var opened = false
    }

    private val random = Random(seed)
    private val known = ArrayList<Known>()

    /** Rương vừa chạm mà chưa biết đã mở hay chưa. Hết lúc chờ vẫn nhớ nó, vì game có thể phản hồi muộn. */
    private var tapped: Known? = null
    private var tappedAt = 0L
    private var changedSince: Long? = null
    private var emptySince: Long? = null
    private var unclearSince: Long? = null

    /** Từ lúc này chưa có thêm rương nào để mở. */
    private var idleSince: Long? = null

    fun beginVisit() {
        known.clear()
        tapped = null
        emptySince = null
        unclearSince = null
        idleSince = null
    }

    fun next(observation: ScreenObservation, now: Long): ChestChoice {
        val choice = choose(observation, now)
        val since = (idleSince ?: now).takeIf { choice == ChestChoice.Wait || choice == ChestChoice.Done }
        idleSince = since
        return if (since != null && now - since >= LEAVE_MS) ChestChoice.Stuck else choice
    }

    private fun choose(observation: ScreenObservation, now: Long): ChestChoice {
        val chests = observation.elements.filter { it.element == UiElement.CHEST }
        for (chest in chests) entryOf(chest).let { it.freeLooks = if (chest.isFree) it.freeLooks + 1 else 0 }
        if (observation.number(NumberField.FREE_OPENS)?.value == 0) return ChestChoice.Done
        if (waitsForGame(observation, now)) return ChestChoice.Wait
        if (known.isEmpty()) {
            val since = emptySince ?: now.also { emptySince = it }
            return if (now - since < APPEAR_MS) ChestChoice.Wait else ChestChoice.NotFound
        }
        val closed = chests.filter { chest -> entryOf(chest).let { !it.opened && it.taps < MAX_TAPS } }
        val free = closed.filter { it.isFree }
        val sure = free.filter { entryOf(it).freeLooks >= SURE_LOOKS }
        val unclear = (unclearSince ?: now).takeIf { free.isEmpty() && closed.any { it.cost == Cost.Unknown } }
        unclearSince = unclear
        return when {
            sure.isNotEmpty() -> ChestChoice.Open(pick(sure, observation.size.width / 2f))
            free.isNotEmpty() -> ChestChoice.Wait
            unclear != null -> if (now - unclear < UNCLEAR_MS) ChestChoice.Wait else ChestChoice.UnknownCost
            else -> ChestChoice.Done
        }
    }

    /** Vừa chạm một rương và game chưa phản hồi xong. */
    private fun waitsForGame(observation: ScreenObservation, now: Long): Boolean {
        val chest = tapped ?: return false
        if (!hasChanged(chest, observation)) return now - tappedAt < RESPONSE_MS
        val since = changedSince ?: now.also { changedSince = it }
        if (now - since < REVEAL_MS) return true
        onOpened()
        return false
    }

    fun onTapped(chest: DetectedElement, now: Long) {
        val entry = entryOf(chest)
        entry.closedLook = chest.look
        entry.taps++
        tapped = entry
        tappedAt = now
        changedSince = null
    }

    /** Game đã phản hồi cú nhấn gần nhất (hiện vật phẩm, phần thưởng hoặc bẫy). */
    fun onOpened() {
        tapped?.let { it.opened = true; counted() }
        tapped = null
        idleSince = null
    }

    private fun hasChanged(chest: Known, observation: ScreenObservation): Boolean {
        val before = chest.closedLook ?: return false
        val after = observation.elements.firstOrNull { it.element == UiElement.CHEST && entryOf(it) === chest }?.look ?: return false
        return before.distanceTo(after) >= LOOK_CHANGED
    }

    private fun entryOf(chest: DetectedElement): Known =
        known.firstOrNull { abs(it.center.x - chest.center.x) < it.reachX && abs(it.center.y - chest.center.y) < it.reachY }
            ?: Known(chest.center, chest.bounds.width / 2f, chest.bounds.height / 2f).also { known += it }

    private val DetectedElement.isFree get() = cost == Cost.None || cost == Cost.Free

    private fun pick(chests: List<DetectedElement>, middle: Float): DetectedElement = when (order) {
        ChestOrder.LEFT_TO_RIGHT -> chests.minBy { it.center.x }
        ChestOrder.RIGHT_TO_LEFT -> chests.maxBy { it.center.x }
        ChestOrder.CENTER_FIRST -> chests.minBy { abs(it.center.x - middle) }
        ChestOrder.RANDOM -> chests[random.nextInt(chests.size)]
    }

    private companion object {
        const val SURE_LOOKS = 2

        /** Ánh lấp lánh có thể làm một khung hình không rõ giá; lâu hơn mức này thì không phải do nó. */
        const val UNCLEAR_MS = 3_000L
        const val RESPONSE_MS = 6_000L

        /** Phòng rương có hoạt cảnh mở đầu nên rương có thể hiện ra muộn. */
        const val APPEAR_MS = 10_000L

        /** Sau rương cuối, game còn hoạt cảnh rồi mới tự chuyển màn hình hoặc hiện nút rời phòng. */
        const val LEAVE_MS = 20_000L

        /** Hộp thoại vật phẩm có thể hiện sau khi nắp rương bật ra, nên chờ chừng này rồi mới chạm rương kế tiếp. */
        const val REVEAL_MS = 1_500L

        /** Ánh lấp lánh chỉ làm đổi vài phần trăm; nắp rương mở ra thì đổi nhiều hơn hẳn. */
        const val LOOK_CHANGED = 0.08f
        const val MAX_TAPS = 2
    }
}
