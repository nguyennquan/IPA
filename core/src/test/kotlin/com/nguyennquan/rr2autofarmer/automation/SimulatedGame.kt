package com.nguyennquan.rr2autofarmer.automation

import com.nguyennquan.rr2autofarmer.core.FrameSize
import com.nguyennquan.rr2autofarmer.core.PointPx
import com.nguyennquan.rr2autofarmer.core.RectPx
import com.nguyennquan.rr2autofarmer.vision.BattleHud
import com.nguyennquan.rr2autofarmer.vision.Cost
import com.nguyennquan.rr2autofarmer.vision.DetectedElement
import com.nguyennquan.rr2autofarmer.vision.NumberField
import com.nguyennquan.rr2autofarmer.vision.NumberReading
import com.nguyennquan.rr2autofarmer.vision.ScreenKind
import com.nguyennquan.rr2autofarmer.vision.ScreenObservation
import com.nguyennquan.rr2autofarmer.vision.SlotState
import com.nguyennquan.rr2autofarmer.vision.UiElement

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
) : ScreenObserver, GestureExecutor, DeviceMonitor, GameLauncher {
    var screen = ScreenKind.LOADING
        private set
    private var since = 0L
    private var frame = 0L
    private var opponent = -1
    private var fights = 0
    private var openedNow = 0
    private var opened = mutableSetOf<Int>()
    private var pearls = 100

    val tapped = mutableListOf<UiElement>()
    val attackedCups = mutableListOf<Int?>()
    var gestures = 0
    var slotTaps = 0
    var cancels = 0
    var launches = 0
    var status = DeviceStatus(true, true, true, true, 90, false, 30f, true, false, true)

    /** Màn hình chèn thêm (popup, mất mạng...). Biến mất khi một nút trong đó được nhấn. */
    var overlay: ScreenKind? = null
    var overlayElements: List<DetectedElement> = emptyList()
    var attackCost: Cost = Cost.Food(120)
    var endless = false
    var heroFallsAt: Long? = null
    var throwOnObserve = false

    val currentCup: Int? get() = cups.getOrElse(opponent) { cups.last() }

    fun button(e: UiElement, x: Int, cost: Cost = Cost.None) = DetectedElement(e, RectPx(x, 600, x + 80, 660), 0.95f, cost)

    fun show(next: ScreenKind) {
        screen = next
        since = now()
    }

    private fun advance() {
        val t = now() - since
        when (screen) {
            ScreenKind.LOADING -> if (t > 3_000) show(ScreenKind.CONNECTING)
            ScreenKind.CONNECTING -> if (t > 2_000) show(ScreenKind.MAIN_MENU)
            ScreenKind.SEARCHING -> if (t > 1_500) { opponent++; show(ScreenKind.OPPONENT) }
            ScreenKind.BATTLE_LOADING -> if (t > 4_000) show(ScreenKind.BATTLE)
            ScreenKind.BATTLE -> when {
                heroFallsAt?.let { t > it } == true -> { heroFallsAt = null; show(ScreenKind.REVIVE) }
                !endless && t > battleMs -> finish(wins(fights))
            }
            else -> Unit
        }
    }

    private fun finish(won: Boolean) {
        fights++
        if (won) pearls += pearlPerBattle
        show(if (won) ScreenKind.RESULT_VICTORY else ScreenKind.RESULT_DEFEAT)
    }

    private fun chestAt(i: Int) = DetectedElement(if (i in opened) UiElement.OPENED_CHEST else UiElement.CHEST, RectPx(200 + 200 * i, 200, 300 + 200 * i, 300), 0.95f)

    private fun elements(): List<DetectedElement> = when (overlay ?: screen) {
        overlay -> overlayElements
        ScreenKind.MAIN_MENU -> listOf(button(UiElement.BATTLE_BUTTON, 1100), button(UiElement.SHOP_BUTTON, 100))
        ScreenKind.OPPONENT -> listOf(button(UiElement.ATTACK_BUTTON, 900, attackCost), button(UiElement.NEXT_OPPONENT_BUTTON, 500, Cost.Gold(75)), button(UiElement.CLOSE_BUTTON, 1150))
        ScreenKind.RESULT_VICTORY, ScreenKind.RESULT_DEFEAT, ScreenKind.REWARD -> listOf(button(UiElement.CONTINUE_BUTTON, 600))
        ScreenKind.CHAMBER_OF_FORTUNE -> (0 until chests).map(::chestAt)
        ScreenKind.CHAMBER_TRAP -> listOf(button(UiElement.TRY_AGAIN_FOR_GEMS_BUTTON, 700, Cost.Gems(5)), button(UiElement.GIVE_UP_BUTTON, 400))
        ScreenKind.ITEM_FOUND -> listOf(button(UiElement.KEEP_BUTTON, 400), button(UiElement.SELL_BUTTON, 700))
        ScreenKind.REVIVE -> listOf(button(UiElement.RESURRECT_BUTTON, 700, Cost.Gems(20)), button(UiElement.RETREAT_BUTTON, 400))
        ScreenKind.BATTLE -> listOf(button(UiElement.PAUSE_BUTTON, 20))
        ScreenKind.BATTLE_PAUSED -> listOf(button(UiElement.RESUME_BUTTON, 700), button(UiElement.RETREAT_BUTTON, 400))
        else -> emptyList()
    }

    override suspend fun observe(request: ObservationRequest): ScreenObservation? {
        if (throwOnObserve) error("lỗi giả lập")
        advance()
        val kind = overlay ?: screen
        fun n(v: Int?) = NumberReading(v, 0.95f, v?.toString() ?: "?")
        val numbers = when (kind) {
            ScreenKind.MAIN_MENU -> mapOf(NumberField.PEARLS to n(pearls), NumberField.GOLD to n(5_000), NumberField.FOOD to n(900))
            ScreenKind.OPPONENT -> mapOf(NumberField.OPPONENT_TROPHIES to n(currentCup))
            else -> emptyMap()
        }
        val t = now() - since
        val hud = if (kind == ScreenKind.BATTLE) BattleHud(
            heroHealth = 1f - (t % 10_000) / 20_000f, progress = (t.toFloat() / battleMs).coerceAtMost(1f),
            troops = (1..3).map { SlotState(it, RectPx(300 + 100 * it, 640, 380 + 100 * it, 700), t % 3_000 < 1_500, 0.95f) },
            spells = (1..3).map { SlotState(it, RectPx(800 + 100 * it, 640, 880 + 100 * it, 700), t % 7_000 < 1_000, 0.95f) },
        ) else null
        return ScreenObservation(++frame, now(), FrameSize(1280, 720), kind, 0.95f, elements(), numbers, hud, if (kind == ScreenKind.OPPONENT) "opponent-$opponent" else null)
    }

    override suspend fun perform(gesture: Gesture): Boolean {
        gestures++
        when (gesture) {
            is Gesture.Tap -> elements().firstOrNull { it.bounds.contains(gesture.at) }?.let(::press)
            is Gesture.Combat -> slotTaps += gesture.taps.size
        }
        return true
    }

    private fun press(e: DetectedElement) {
        tapped += e.element
        if (overlay != null) { overlay = null; return }
        when (e.element) {
            UiElement.BATTLE_BUTTON, UiElement.NEXT_OPPONENT_BUTTON -> show(ScreenKind.SEARCHING)
            UiElement.ATTACK_BUTTON -> { attackedCups += currentCup; openedNow = 0; opened.clear(); show(ScreenKind.BATTLE_LOADING) }
            UiElement.CONTINUE_BUTTON -> show(if (screen == ScreenKind.RESULT_VICTORY && chests > 0) ScreenKind.CHAMBER_OF_FORTUNE else ScreenKind.MAIN_MENU)
            UiElement.CHEST -> { opened += (e.bounds.left - 200) / 200; openedNow++; show(if (openedNow >= trapAt) ScreenKind.CHAMBER_TRAP else ScreenKind.ITEM_FOUND) }
            UiElement.KEEP_BUTTON, UiElement.SELL_BUTTON -> show(ScreenKind.CHAMBER_OF_FORTUNE)
            UiElement.GIVE_UP_BUTTON, UiElement.CLOSE_BUTTON -> show(ScreenKind.MAIN_MENU)
            UiElement.PAUSE_BUTTON -> show(ScreenKind.BATTLE_PAUSED)
            UiElement.RESUME_BUTTON -> show(ScreenKind.BATTLE)
            UiElement.RETREAT_BUTTON -> finish(false)
            else -> error("Engine đã nhấn nút cấm ${e.element}")
        }
    }

    override fun cancel() { cancels++ }
    override fun status() = status
    override fun launch(): Boolean { launches++; status = status.copy(gameInForeground = true, homeInForeground = false); return true }

    fun tapPoint(e: UiElement): PointPx = elements().first { it.element == e }.center
}
