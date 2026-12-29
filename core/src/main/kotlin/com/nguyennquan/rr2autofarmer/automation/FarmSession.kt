package com.nguyennquan.rr2autofarmer.automation

import com.nguyennquan.rr2autofarmer.battle.BattleMonitor
import com.nguyennquan.rr2autofarmer.battle.HeroController
import com.nguyennquan.rr2autofarmer.battle.SpellController
import com.nguyennquan.rr2autofarmer.battle.TroopController
import com.nguyennquan.rr2autofarmer.core.RectPx
import com.nguyennquan.rr2autofarmer.navigation.OpponentScanner
import com.nguyennquan.rr2autofarmer.recovery.Problem
import com.nguyennquan.rr2autofarmer.recovery.RecoveryManager
import com.nguyennquan.rr2autofarmer.reward.ChestManager
import com.nguyennquan.rr2autofarmer.reward.ResourceTracker
import com.nguyennquan.rr2autofarmer.settings.FarmSettings
import com.nguyennquan.rr2autofarmer.statistics.StatisticsManager
import com.nguyennquan.rr2autofarmer.vision.DetectedElement
import com.nguyennquan.rr2autofarmer.vision.ScreenKind
import com.nguyennquan.rr2autofarmer.vision.ScreenObservation
import com.nguyennquan.rr2autofarmer.vision.SlotState

/** Bộ nhớ chung của một phiên farm. Chỉ coroutine của engine đọc/ghi. */
internal class FarmSession(val settings: FarmSettings, val now: () -> Long, private val logger: (LogLevel, String) -> Unit, private val clearView: (List<RectPx>) -> Boolean) {
    val statistics = StatisticsManager(now)
    val scanner = OpponentScanner(settings)
    val resources = ResourceTracker(settings.confidenceThreshold)
    val chests = ChestManager(settings.chestOrder, seed = now(), counted = statistics::chestOpened)
    val monitor = BattleMonitor(settings)
    val troops = TroopController(settings)
    val spells = SpellController(settings)
    val recovery = RecoveryManager(settings)
    var hero: HeroController? = null

    lateinit var device: DeviceStatus
    var observation: ScreenObservation? = null
    var unknownSinceMs: Long? = null
    var menuFrames = 0

    // Đối thủ đang xét
    var searchesForBattle = 0
    var countedOpponent: Any? = null
    var rereads = 0
    var unreadableStreak = 0
    var acceptedKey: Any? = null
    var attacksWithoutBattle = 0
    var pendingSkip: PendingSkip? = null

    /** Đã nhấn Tấn công nhưng chưa thấy trận; lương thực chỉ được tính khi trận thật sự mở. */
    var pendingFood: PendingFood? = null

    // Trận đang đánh
    var battleOpen = false
    var loopOpen = false
    var fightSlot: Pair<SlotState, (Long) -> Unit>? = null

    /** Đã chạy đủ thời gian người dùng đặt. Từ lúc này không tìm thêm đối thủ và không mở trận mới; trận đang đánh vẫn được đánh xong. */
    val timeIsUp: Boolean get() = settings.maximumRuntimeMinutes > 0 && statistics.current.value.runtimeMs(now()) >= settings.maximumRuntimeMinutes * 60_000L

    fun debug(message: String) = logger(LogLevel.DEBUG, message)
    fun info(message: String) = logger(LogLevel.INFO, message)
    fun warn(message: String) = logger(LogLevel.WARNING, message)

    /**
     * Cửa sổ nổi có thể đang che [what], hoặc chắc chắn đang che một phần của [needed]. Trả về `true` nếu vừa dời nó đi: khi đó
     * phải nhìn lại, chưa tính là lỗi.
     */
    fun uncover(what: String, needed: List<RectPx> = emptyList()): Boolean {
        // Khi đã biết đích xác chỗ bị che thì engine dời cửa sổ theo chỗ đó; đưa nó về mép trái nữa chỉ làm nó chạy qua chạy lại.
        if (needed.isEmpty() && !observation?.mustSee.isNullOrEmpty()) return false
        val moved = clearView(needed)
        if (moved) info("Thu nhỏ cửa sổ nổi và ${if (needed.isEmpty()) "đưa về mép trái" else "dời đi"} để không che $what")
        return moved
    }

    /** Đã nhấn "Kẻ thù mới" với đối thủ [key]; chỉ tính là bỏ qua khi đối thủ khác thực sự hiện ra. */
    class PendingSkip(val key: String?, val goldCost: Int?, val atMs: Long, var sawSearching: Boolean = false)

    class PendingFood(val amount: Int?)
}

/** Việc engine phải làm sau khi một handler xem xong khung hình. Handler chỉ quyết định, engine mới thực hiện. */
internal sealed interface Step {
    /** Chờ rồi xem lại; `null` là nhịp chụp mặc định. */
    data class Wait(val ms: Long? = null) : Step

    /** [problem] chỉ có ý nghĩa khi [to] là RECOVERY. */
    data class Go(val to: GameState, val reason: String, val problem: Problem = Problem.SCREEN) : Step

    /** Nhấn một nút đã nhận ra. [onDone] chỉ chạy khi cú nhấn thật sự được thực hiện. */
    data class Tap(val target: DetectedElement, val next: GameState? = null, val onDone: () -> Unit = {}) : Step

    data class Fight(val gesture: Gesture.Combat, val summary: String, val onDone: () -> Unit) : Step

    data object Launch : Step

    /** Chưa làm được, thử lại; quá số lần cho phép thì khôi phục. */
    data class Retry(val reason: String) : Step

    data class Halt(val cause: HaltCause, val message: String = cause.label, val resumable: Boolean = true) : Step

    /** Chỉ khi chạy thử: chơi thật thì phiên đã tạm dừng ở đây. Người dùng có thể tự đi qua màn hình đó nên app nhìn tiếp. */
    data class WouldHalt(val cause: HaltCause, val message: String = cause.label) : Step
}

internal interface StateHandler {
    /** Dữ liệu cần đọc ở khung hình này; `null` nếu bước này không cần khung hình mới. */
    fun request(session: FarmSession, state: GameState): ObservationRequest? = ObservationRequest(state)

    /** Bước này đang chờ người dùng tự thao tác, nên không tính quá hạn. */
    fun waitsForUser(session: FarmSession): Boolean = false

    fun handle(session: FarmSession, state: GameState): Step
}

/** Đi tới trạng thái ứng với màn hình đang thấy, hoặc coi là sự cố. */
internal fun FarmSession.follow(state: GameState): Step {
    val screen = observation?.screen ?: return Step.Wait()
    val target = ScreenRouter.stateFor(screen)
    return when {
        screen == ScreenKind.UNKNOWN || screen == ScreenKind.BLACK -> waitUnknown(state)
        screen == ScreenKind.POPUP -> waitPopup(state)
        target == state -> Step.Wait()
        target != null && target in Transitions.from(state) -> Step.Go(target, "thấy màn hình ${screen.label}")
        else -> Step.Go(GameState.RECOVERY, "màn hình ${screen.label} không thuộc bước ${state.label}")
    }
}

/** Lúc tìm đối thủ, game chỉ hiện hộp thoại với vòng xoay, không có chữ, nên phải kiên nhẫn với màn hình chưa rõ. */
private const val SEARCH_PATIENCE_MS = 45_000L

/** Hộp thoại chưa rõ nội dung: có thể đang vẽ dở, chờ rồi mới coi là sự cố. */
private fun FarmSession.waitPopup(state: GameState): Step {
    val since = unknownSinceMs ?: return Step.Wait()
    val limit = if (state == GameState.SEARCH_OPPONENT) SEARCH_PATIENCE_MS else 4_000L
    return if (now() - since < limit) Step.Wait() else Step.Go(GameState.RECOVERY, "hộp thoại lạ quá ${limit / 1000} giây")
}

/** Màn hình lạ: chờ hiệu ứng chuyển cảnh, quá lâu thì dừng. Không nhấn gì cả. */
internal fun FarmSession.waitUnknown(state: GameState): Step {
    val since = unknownSinceMs ?: return Step.Wait()
    val limit = when (state) {
        GameState.WAIT_LOADING, GameState.WAIT_SERVER_CONNECTION, GameState.WAIT_RESOURCE_DOWNLOAD, GameState.WAIT_BATTLE_LOADING -> 45_000L
        GameState.SEARCH_OPPONENT -> SEARCH_PATIENCE_MS
        GameState.IN_BATTLE -> 20_000L
        else -> 12_000L
    }
    val cause = if (observation?.screen == ScreenKind.BLACK) HaltCause.BLACK_SCREEN else HaltCause.UNKNOWN_SCREEN
    return when {
        now() - since < limit -> Step.Wait()
        settings.dryRunMode -> Step.WouldHalt(cause)
        cause == HaltCause.BLACK_SCREEN || settings.stopOnUnknownScreen -> Step.Halt(cause)
        else -> Step.Go(GameState.RECOVERY, "màn hình lạ quá ${limit / 1000} giây")
    }
}
