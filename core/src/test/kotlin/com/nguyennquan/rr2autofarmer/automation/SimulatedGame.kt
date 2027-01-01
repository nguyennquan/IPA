package com.nguyennquan.rr2autofarmer.automation

import com.nguyennquan.rr2autofarmer.core.FrameSize
import com.nguyennquan.rr2autofarmer.core.PointPx
import com.nguyennquan.rr2autofarmer.core.RectPx
import com.nguyennquan.rr2autofarmer.vision.BattleHud
import com.nguyennquan.rr2autofarmer.vision.CameraMotion
import com.nguyennquan.rr2autofarmer.vision.Cost
import com.nguyennquan.rr2autofarmer.vision.DetectedElement
import com.nguyennquan.rr2autofarmer.vision.Look
import com.nguyennquan.rr2autofarmer.vision.NumberField
import com.nguyennquan.rr2autofarmer.vision.NumberReading
import com.nguyennquan.rr2autofarmer.vision.ScreenKind
import com.nguyennquan.rr2autofarmer.vision.ScreenObservation
import com.nguyennquan.rr2autofarmer.vision.SlotState
import com.nguyennquan.rr2autofarmer.vision.UiElement
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * MÔ PHỎNG, chỉ để kiểm tra logic của engine. Đây không phải Royal Revolt 2 và kết quả ở đây không được tính là
 * kiểm thử với game thật.
 */
class SimulatedGame(
    private val now: () -> Long,
    val cups: List<Int?> = listOf(100),
    private val wins: (Int) -> Boolean = { true },
    private val chests: Int = 3,
    private val trapAt: Int = 2,
    private val battleMs: Long = 20_000,
    private val pearlPerBattle: Int = 4,
    /** Rương trả ngọc tím ngay tại chỗ, không hiện hộp thoại nào. */
    private val pearlChests: Set<Int> = emptySet(),
    private val searchMs: Long = 1_500,
    /** Lúc đang tìm chỉ có hộp thoại với vòng xoay, không có chữ, nên bộ nhận diện không thể gọi tên màn hình này. */
    private val searchLooksLike: ScreenKind = ScreenKind.POPUP,
    private val battleLoadingMs: Long = 4_000,
    private val battleLoadingLooksLike: ScreenKind = ScreenKind.LOADING,
) : ScreenObserver, GestureExecutor, DeviceMonitor, GameLauncher {
    var screen = ScreenKind.LOADING
        private set
    private var searching = false
    private var enteringBattle = false
    private var since = 0L
    private var frame = 0L
    private var opponent = -1
    private var fights = 0
    private var openedNow = 0
    private var opened = mutableSetOf<Int>()
    private var pearls = 100
    var food = 900

    val tapped = mutableListOf<UiElement>()
    val attackedCups = mutableListOf<Int?>()
    var gestures = 0
    var slotTaps = 0
    var spellTaps = 0
    var reopened = 0
    var cancels = 0
    var launches = 0
    var status = DeviceStatus(true, true, true, true, 90, false, 30f, true, false, true)

    /** Màn hình chèn thêm (popup, mất mạng...). Biến mất khi một nút trong đó được nhấn. */
    var overlay: ScreenKind? = null
    var overlayElements: List<DetectedElement> = emptyList()
    var attackCost: Cost = Cost.Food(120)
    var endless = false

    /** Game treo giữa trận: hình đứng yên và đồng hồ trận không chạy nữa. */
    var hung = false

    /** Thanh máu và đồng hồ chỉ đọc được khi người dùng đã khoanh vùng. */
    var calibrated = true

    /** Có thứ chắn đường nên hero dừng lại đánh. */
    var heldUp = false

    /** `false`: bộ nhận diện không tìm ra rương nào, như khi người dùng chưa khoanh vùng rương. */
    var chestsRecognised = true

    /** Giá mà bộ nhận diện thấy trên mọi rương. */
    var chestCost: Cost = Cost.None

    /** Nhấn Tấn công chỉ hiện một hộp thoại lạ thay vì vào trận. */
    var attackRefused = false
    var heroFallsAt: Long? = null

    /**
     * Máy chủ không trả lời. Diễn biến theo video quay trên game thật: sau cú nhấn là một dòng báo lỗi chưa kèm nút, rồi
     * "đang kết nối", rồi lại hộp thoại cũ.
     */
    var serverDown = false
    private var retrying = false

    /** Nút của hộp hồi sinh và của màn hình kết quả nằm đúng chỗ ngón tay hay chạm trong trận: trên các ô quân, ô phép và quanh hero. */
    var buttonsUnderFingers = false
    var throwOnObserve = false

    /** Chừng này lượt nhìn đầu tiên vào mỗi đối thủ, bộ nhận diện tưởng mỗi lượt là một người khác. */
    var unsteadyLooks = 0
    private var looksAtOpponent = 0

    /** Thời gian máy cần để nhận diện một khung hình. */
    var lookMs = 0L

    /** Thời gian của lần nhìn lại sát lúc nhấc tay. */
    var relookMs = 0L

    /** Nhận diện là phép tính liền một mạch: phiên bị dừng giữa chừng thì nó vẫn chạy tới hết rồi mới trả lời. */
    private suspend fun think(ms: Long) = withContext(NonCancellable) { delay(ms) }

    /**
     * Những gì cửa sổ nổi của app đang che. Không che gì vẫn có thể là đứng sai chỗ, ví dụ trên các ô quân. [noticed]: bộ nhận diện
     * còn thấy icon cạnh con số nên biết đích xác chỗ nào đang bị che.
     */
    data class Cover(val screen: ScreenKind? = null, val number: NumberField? = null, val price: Boolean = false, val noticed: Boolean = false)

    /** Khác `null` khi người dùng đã kéo cửa sổ nổi khỏi chỗ ban đầu. */
    var cover: Cover? = null

    /** Rương nằm dưới chỗ ban đầu của cửa sổ nổi, nên chỉ thấy được khi cửa sổ dời đi vì chính nó. */
    var chestUnderFirstPlace: Int? = null

    /** Con số ở lâu đài nằm dưới chỗ mà cửa sổ nổi dời tới để nhường cho chiếc rương ấy. */
    var numberUnderSecondPlace: NumberField? = null
    private var awayFromFirstPlace = false

    /** Con số không đọc được dù cửa sổ nổi ở đâu, ví dụ vì hiệu ứng của game chạy qua nó. */
    var unreadable: NumberField? = null

    /** Màn hình đang hiện mỗi lần app tự dời cửa sổ nổi. */
    val movedAwayOn = mutableListOf<ScreenKind>()

    /** Như cửa sổ thật: đang ở nơi khác thì về chỗ ban đầu; đang ở chỗ ban đầu thì chỉ dời khi ngay ở đó nó che thứ phải thấy. */
    override fun clearView(needed: List<RectPx>): Boolean {
        if (now() < heldUntilMs) return false
        val atFirstPlace = cover == null && !awayFromFirstPlace
        if (atFirstPlace && needed.isEmpty()) return false
        if (!alwaysInTheWay) cover = null
        awayFromFirstPlace = atFirstPlace
        movedAwayOn += screen
        return true
    }

    /** Người dùng cầm cửa sổ nổi tới lúc này, và app không giành nó với người dùng. */
    var heldUntilMs = 0L

    /** Màn hình chật tới mức cửa sổ nổi dời tới đâu cũng che mất [cover]. */
    var alwaysInTheWay = false

    private fun hiddenChest() = chestUnderFirstPlace?.takeIf { !awayFromFirstPlace }

    /** Mỗi lần về lâu đài là một hộp quảng cáo hiện ngay, nên app thấy hộp đó trước khi kịp thấy lâu đài. */
    var offersAtCastle = false

    val currentCup: Int? get() = cups.getOrElse(opponent) { cups.last() }

    fun button(e: UiElement, x: Int, cost: Cost = Cost.None) = DetectedElement(e, RectPx(x, 600, x + 80, 660), 0.95f, cost)

    private fun wide(e: UiElement, cost: Cost = Cost.None) = DetectedElement(e, RectPx(300, 80, 1260, 710), 0.95f, cost)

    fun show(next: ScreenKind, at: Long = now()) {
        screen = next
        looksAtOpponent = 0
        since = at
        if (next == ScreenKind.MAIN_MENU && offersAtCastle) {
            overlay = ScreenKind.OFFER
            overlayElements = listOf(button(UiElement.BUY_BUTTON, 600, Cost.RealMoney), button(UiElement.CLOSE_BUTTON, 1100))
        }
    }

    fun search() {
        show(searchLooksLike)
        searching = true
    }

    /** Game chạy theo giờ của nó chứ không theo nhịp nhìn: màn hình nào qua đi giữa hai lượt nhìn thì app không bao giờ thấy. */
    private fun advance() {
        while (true) {
            val (after, change) = nextChange() ?: return
            if (now() - since <= after) return
            change(since + after)
        }
    }

    /** Màn hình đang hiện sẽ tự đổi sau bao lâu và đổi thành gì. */
    private fun nextChange(): Pair<Long, (Long) -> Unit>? = when {
        serverDown -> when {
            screen == ScreenKind.CONNECTING -> 24_000L to { at -> retrying = false; show(ScreenKind.CONNECTION_LOST, at) }
            screen != ScreenKind.CONNECTION_LOST -> 3_000L to { at -> show(ScreenKind.CONNECTING, at) }
            retrying -> 14_000L to { at -> show(ScreenKind.CONNECTING, at) }
            else -> null
        }
        searching -> searchMs to { at -> searching = false; opponent++; show(ScreenKind.OPPONENT, at) }
        enteringBattle -> battleLoadingMs to { at -> enteringBattle = false; show(ScreenKind.BATTLE, at) }
        screen == ScreenKind.LOADING -> 3_000L to { at -> show(ScreenKind.CONNECTING, at) }
        screen == ScreenKind.CONNECTING -> 2_000L to { at -> show(ScreenKind.MAIN_MENU, at) }
        screen == ScreenKind.BATTLE -> {
            val falls = heroFallsAt; val lasts = battleMs.takeUnless { endless || hung }
            when {
                falls != null && (lasts == null || falls <= lasts) -> falls to { at -> heroFallsAt = null; show(ScreenKind.REVIVE, at) }
                lasts != null -> lasts to { at -> finish(wins(fights), at) }
                else -> null
            }
        }
        else -> null
    }

    private fun finish(won: Boolean, at: Long = now()) {
        fights++
        if (won) pearls += pearlPerBattle
        show(if (won) ScreenKind.RESULT_VICTORY else ScreenKind.RESULT_DEFEAT, at)
    }

    private fun chestAt(i: Int) =
        DetectedElement(UiElement.CHEST, RectPx(200 + 200 * i, 200, 300 + 200 * i, 300), 0.95f, chestCost, look = Look(List(64) { if (i in opened) 150 else 90 }))

    private fun elements(): List<DetectedElement> = when (overlay ?: screen) {
        overlay -> overlayElements
        ScreenKind.MAIN_MENU -> listOf(button(UiElement.BATTLE_BUTTON, 1100), button(UiElement.SHOP_BUTTON, 100))
        ScreenKind.POPUP -> listOf(button(UiElement.CLOSE_BUTTON, 1150))
        ScreenKind.OPPONENT -> listOf(button(UiElement.ATTACK_BUTTON, 900, attackCost), button(UiElement.NEXT_OPPONENT_BUTTON, 500, Cost.Gold(75)), button(UiElement.CLOSE_BUTTON, 1150))
        ScreenKind.RESULT_VICTORY, ScreenKind.RESULT_DEFEAT, ScreenKind.REWARD -> listOf(if (buttonsUnderFingers) wide(UiElement.CONTINUE_BUTTON) else button(UiElement.CONTINUE_BUTTON, 600))
        ScreenKind.CHAMBER_OF_FORTUNE -> if (chestsRecognised) (0 until chests).minus(setOfNotNull(hiddenChest())).map(::chestAt) else emptyList()
        ScreenKind.CHAMBER_TRAP -> listOf(button(UiElement.TRY_AGAIN_FOR_GEMS_BUTTON, 700, Cost.Gems(5)), button(UiElement.GIVE_UP_BUTTON, 400))
        ScreenKind.ITEM_FOUND -> listOf(button(UiElement.KEEP_BUTTON, 400), button(UiElement.SELL_BUTTON, 700))
        ScreenKind.REVIVE -> listOf(if (buttonsUnderFingers) wide(UiElement.RESURRECT_BUTTON, Cost.Gems(20)) else button(UiElement.RESURRECT_BUTTON, 700, Cost.Gems(20)), button(UiElement.RETREAT_BUTTON, if (buttonsUnderFingers) 100 else 400))
        ScreenKind.CONNECTION_LOST -> if (retrying) emptyList() else listOf(button(UiElement.RETRY_BUTTON, 600))
        ScreenKind.BATTLE -> listOf(button(UiElement.PAUSE_BUTTON, 20))
        ScreenKind.BATTLE_PAUSED -> listOf(button(UiElement.RESUME_BUTTON, 700), button(UiElement.RETREAT_BUTTON, 400))
        else -> emptyList()
    }

    override suspend fun observe(request: ObservationRequest): ScreenObservation? {
        if (throwOnObserve) error("lỗi giả lập")
        advance()
        if (!pictureShowsTheGame()) return think(lookMs).let { ScreenObservation(++frame, now(), FrameSize(1280, 720), ScreenKind.REWARD, 0.93f) }
        val hidden = cover
        val kind = (overlay ?: screen).takeUnless { it == hidden?.screen } ?: ScreenKind.UNKNOWN
        fun n(v: Int?) = NumberReading(v, 0.95f, v?.toString() ?: "?")
        val numbers = when (kind) {
            ScreenKind.MAIN_MENU -> mapOf(NumberField.PEARLS to n(pearls), NumberField.GOLD to n(5_000), NumberField.FOOD to n(food))
            ScreenKind.OPPONENT -> mapOf(NumberField.OPPONENT_TROPHIES to n(currentCup))
            else -> emptyMap()
        } - setOfNotNull(hidden?.number, unreadable, numberUnderSecondPlace.takeIf { awayFromFirstPlace })
        val elements = when {
            kind == hidden?.screen || kind == ScreenKind.UNKNOWN && overlay == null -> emptyList()
            hidden?.price == true -> elements().map { if (it.element == UiElement.ATTACK_BUTTON) it.copy(cost = Cost.Unknown) else it }
            else -> elements()
        }
        val t = now() - since
        val hud = if (kind == ScreenKind.BATTLE) BattleHud(
            heroHealth = if (!calibrated) null else if (hung) 1f else 1f - (t % 10_000) / 20_000f,
            timerSeconds = if (!calibrated) null else if (hung) 42 else 180 - (t / 1_000).toInt(),
            motion = if (hung || heldUp) CameraMotion(0f, 0f, 0.9f) else CameraMotion(-70f, 40f, 0.9f),
            troops = (1..3).map { SlotState(it, RectPx(300 + 100 * it, 640, 380 + 100 * it, 700), t % 3_000 < 1_500, 0.95f) },
            spells = (1..3).map { SlotState(it, RectPx(800 + 100 * it, 640, 880 + 100 * it, 700), t % 7_000 < 1_000, 0.95f) },
        ) else null
        val key = if (kind != ScreenKind.OPPONENT) null else if (looksAtOpponent++ < unsteadyLooks) "opponent-$opponent-$looksAtOpponent" else "opponent-$opponent"
        val mustSee = when {
            kind == ScreenKind.CHAMBER_OF_FORTUNE && hiddenChest() != null -> (0 until chests).map { chestAt(it).bounds }
            kind == ScreenKind.OPPONENT && hidden?.noticed == true -> elements.map { it.bounds }
            else -> emptyList()
        }
        val seenAt = now()
        think(lookMs)
        return ScreenObservation(++frame, seenAt, FrameSize(1280, 720), kind, 0.95f, elements, numbers, hud, key, mustSee)
    }

    /** Số lần app rút tay ra vì thấy màn hình đã đổi. */
    var withdrawn = 0

    /** Hình của nút luôn khác đi khi bị ngón tay nhấn, nên lần nhìn lại nào cũng thấy không giống. */
    var looksDifferentWhenPressed = false

    override suspend fun stillThere(anchor: DetectedElement, pressed: Boolean): Boolean {
        think(relookMs)
        advance()
        return !looksDifferentWhenPressed && elements().any { it.element == anchor.element && it.bounds == anchor.bounds && it.cost == anchor.cost }
    }

    /** Như game thật: một nút chỉ được nhấn khi ngón tay đặt xuống trên nó rồi nhấc lên cũng trên nó. */
    override suspend fun perform(gesture: Gesture, stillRight: suspend () -> Boolean): GestureResult {
        gestures++
        advance()
        val fingers = when (gesture) { is Gesture.Tap -> listOf(gesture.at); is Gesture.Combat -> listOfNotNull(gesture.move.to, gesture.slot) }
        val pressed = fingers.mapNotNull { at -> elements().firstOrNull { it.bounds.contains(at) } }
        val slotUnderFinger = gesture is Gesture.Combat && gesture.slot != null && screen == ScreenKind.BATTLE
        delay(150)
        if (!stillRight()) { withdrawn++; return GestureResult.WITHDRAWN }
        advance()
        val shown = elements()
        pressed.filter { it in shown }.forEach(::press)
        if (slotUnderFinger) { slotTaps++; if ((gesture as Gesture.Combat).slot!!.x > 850) spellTaps++ }
        if (gesture is Gesture.Combat) delay(400)
        return GestureResult.DONE
    }

    private fun openChest(index: Int) {
        if (!opened.add(index)) { reopened++; return }
        openedNow++
        when {
            openedNow >= trapAt -> show(ScreenKind.CHAMBER_TRAP)
            index in pearlChests -> pearls += 3
            else -> show(ScreenKind.ITEM_FOUND)
        }
    }

    private fun press(e: DetectedElement) {
        tapped += e.element
        if (overlay != null) { overlay = null; return }
        when (e.element) {
            UiElement.BATTLE_BUTTON, UiElement.NEXT_OPPONENT_BUTTON -> search()
            UiElement.ATTACK_BUTTON -> if (attackRefused) { overlay = ScreenKind.POPUP; overlayElements = listOf(button(UiElement.CLOSE_BUTTON, 1150)) } else { attackedCups += currentCup; openedNow = 0; opened.clear(); show(battleLoadingLooksLike); enteringBattle = true }
            UiElement.CONTINUE_BUTTON -> show(if (screen == ScreenKind.RESULT_VICTORY && chests > 0) ScreenKind.CHAMBER_OF_FORTUNE else ScreenKind.MAIN_MENU)
            UiElement.CHEST -> openChest((e.bounds.left - 200) / 200)
            UiElement.KEEP_BUTTON, UiElement.SELL_BUTTON -> show(ScreenKind.CHAMBER_OF_FORTUNE)
            UiElement.GIVE_UP_BUTTON, UiElement.CLOSE_BUTTON -> { searching = false; show(ScreenKind.MAIN_MENU) }
            UiElement.PAUSE_BUTTON -> show(ScreenKind.BATTLE_PAUSED)
            UiElement.RESUME_BUTTON -> show(ScreenKind.BATTLE)
            UiElement.RETREAT_BUTTON -> finish(false)
            UiElement.RETRY_BUTTON -> { retrying = true; show(ScreenKind.CONNECTION_LOST) }
            else -> error("Engine đã nhấn nút cấm ${e.element}")
        }
    }

    override fun cancel() { cancels++ }

    /** Từ lúc bảo mở game tới lúc game ra trước màn hình. */
    var launchMs = 0L
    var installed = true
    private var frontAtMs = 0L

    override fun status(): DeviceStatus {
        if (launches > 0 && !status.gameInForeground && launching && now() >= frontAtMs) {
            launching = false
            status = status.copy(gameInForeground = true, homeInForeground = false)
        }
        return status
    }
    private var launching = false

    override fun launch(): Boolean {
        if (!installed) return false
        launches++
        launching = true
        frontAtMs = now() + launchMs
        status()
        return true
    }

    /**
     * Trước đó, và thêm nửa giây trong lúc hai cửa sổ còn chuyển cảnh, ảnh chụp cho thấy giao diện của chính app. Trên game
     * thật, bộ nhận diện đã đọc nút "Tiếp tục" của app thành màn hình phần thưởng.
     */
    private fun pictureShowsTheGame() = status().gameInForeground && now() >= frontAtMs + if (launchMs > 0) 500 else 0

    fun tapPoint(e: UiElement): PointPx = elements().first { it.element == e }.center
}
