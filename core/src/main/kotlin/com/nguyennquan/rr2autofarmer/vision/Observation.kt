package com.nguyennquan.rr2autofarmer.vision

import com.nguyennquan.rr2autofarmer.core.FrameSize
import com.nguyennquan.rr2autofarmer.core.RectPx
import com.nguyennquan.rr2autofarmer.core.PointPx
import kotlin.math.hypot

/** Màn hình game mà bộ nhận diện phân biệt được. */
enum class ScreenKind {
    UNKNOWN, BLACK,

    /** Hộp thoại chưa rõ nội dung nhưng thấy nút đóng (X) của game. */
    POPUP,
    LOADING, CONNECTING, DOWNLOADING, LOGIN, CONSENT,
    MAIN_MENU, OPPONENT,
    BATTLE, BATTLE_PAUSED, REVIVE,
    RESULT_VICTORY, RESULT_DEFEAT, REWARD,
    CHAMBER_OF_FORTUNE, CHAMBER_TRAP, ITEM_FOUND,
    LEVEL_UP, OFFER, SHOP,
    NO_FOOD, NO_GOLD, OPPONENT_UNAVAILABLE, NO_OPPONENT,
    CONNECTION_LOST, MAINTENANCE, UPDATE_REQUIRED, ACCOUNT_BLOCKED, FORCED_BREAK, GENERIC_ERROR,
}

/** Thành phần giao diện mà bộ nhận diện báo vị trí. */
enum class UiElement {
    BATTLE_BUTTON, ATTACK_BUTTON, NEXT_OPPONENT_BUTTON,
    CONTINUE_BUTTON, TAP_TO_CONTINUE, COLLECT_BUTTON, CLAIM_BUTTON, OPEN_BUTTON,
    CHEST, GIVE_UP_BUTTON,
    KEEP_BUTTON, SELL_BUTTON, MELT_BUTTON,
    RETREAT_BUTTON, RESUME_BUTTON, PAUSE_BUTTON,
    CLOSE_BUTTON, BACK_BUTTON, OK_BUTTON, NO_BUTTON, CANCEL_BUTTON, RETRY_BUTTON,

    // Nhận ra để TRÁNH, không bao giờ được nhấn.
    YES_BUTTON, RESURRECT_BUTTON, TRY_AGAIN_FOR_GEMS_BUTTON, BUY_BUTTON, SHOP_BUTTON, GET_FOOD_BUTTON, WATCH_VIDEO_BUTTON,
}

/** Giá ghi trên một nút. Không xác định được thì là [Unknown], không coi là miễn phí. */
sealed interface Cost {
    data object None : Cost
    data object Free : Cost
    data class Gold(val amount: Int?) : Cost
    data class Food(val amount: Int?) : Cost
    data class Gems(val amount: Int?) : Cost
    data object RealMoney : Cost
    data object Unknown : Cost
}

/** Hình dạng thô của một vùng ảnh: vài điểm sáng tối đủ để biết vùng đó đã đổi hình hay chưa. */
data class Look(private val levels: List<Int>) {
    /** 0 là giống hệt, 1 là khác hoàn toàn. */
    fun distanceTo(other: Look): Float = if (levels.isEmpty() || levels.size != other.levels.size) 0f else levels.indices.sumOf { kotlin.math.abs(levels[it] - other.levels[it]) } / (255f * levels.size)
}

data class DetectedElement(
    val element: UiElement,
    val bounds: RectPx,
    val confidence: Float,
    val cost: Cost = Cost.None,
    val enabled: Boolean = true,
    val look: Look? = null,
) {
    val center: PointPx get() = bounds.center
}

enum class NumberField {
    CUSTOM_DEFENSE, OPPONENT_TROPHIES, TROPHY_GAIN, SEARCH_COST, ATTACK_COST,
    GOLD, FOOD, GEMS, PEARLS, FREE_OPENS, REWARD_PEARLS,
}

data class NumberReading(val value: Int?, val confidence: Float, val raw: String)

/** Một ô quân hoặc ô phép. [ready] chỉ đúng khi ô sáng và không còn đếm hồi chiêu. [isHeal]: nhận ra icon phép hồi máu. */
data class SlotState(val index: Int, val bounds: RectPx, val ready: Boolean, val confidence: Float, val isHeal: Boolean = false)

/**
 * Độ dịch của nền giữa hai khung hình, dùng để biết hero có đang đi hay không.
 *
 * [tooFar]: nền đã trôi nhưng không đo được bao xa. [unchanged]: phần mặt đất còn y nguyên tại chỗ, ghi vào nhật ký để đối chiếu.
 */
data class CameraMotion(val dx: Float, val dy: Float, val confidence: Float, val tooFar: Boolean = false, val unchanged: Float? = null) {
    /** Nhìn rõ nền nên biết chắc nó trôi hay đứng yên. */
    val isClear: Boolean get() = tooFar || confidence >= 0.3f
    val isMoving: Boolean get() = tooFar || isClear && hypot(dx, dy) >= 2f

    override fun toString(): String {
        val what = when {
            tooFar -> "nền trôi xa quá tầm đo"
            !isClear -> "không nhìn rõ nền"
            isMoving -> "nền trôi ${hypot(dx, dy).toInt()} px"
            else -> "nền đứng yên"
        }
        return unchanged?.let { "$what (y nguyên ${(it * 100).toInt()}%)" } ?: what
    }
}

data class BattleHud(
    val heroHealth: Float? = null,
    /** Chỗ hero đứng trên màn hình, do người dùng đánh dấu. */
    val heroPosition: PointPx? = null,
    val timerSeconds: Int? = null,
    val troops: List<SlotState> = emptyList(),
    val spells: List<SlotState> = emptyList(),
    val motion: CameraMotion? = null,
)

/** Kết quả nhận diện của đúng một khung hình. */
data class ScreenObservation(
    val frameId: Long,
    val timeMs: Long,
    val size: FrameSize,
    val screen: ScreenKind,
    val screenConfidence: Float,
    val elements: List<DetectedElement> = emptyList(),
    val numbers: Map<NumberField, NumberReading> = emptyMap(),
    val battle: BattleHud? = null,
    /** Dấu nhận biết đối thủ đang hiện (tên đã chuẩn hóa), để biết khi nào đối thủ mới đã xuất hiện. */
    val opponentKey: String? = null,
    /**
     * Khác rỗng khi cửa sổ nổi của app đang che ít nhất một vùng phải thấy ở màn hình này: danh sách mọi vùng phải thấy, để chọn
     * được chỗ không che vùng nào.
     */
    val mustSee: List<RectPx> = emptyList(),
) {
    /** Lần phát hiện chắc chắn nhất của một thành phần. */
    fun find(element: UiElement): DetectedElement? = elements.filter { it.element == element }.maxByOrNull { it.confidence }

    fun number(field: NumberField): NumberReading? = numbers[field]
}
