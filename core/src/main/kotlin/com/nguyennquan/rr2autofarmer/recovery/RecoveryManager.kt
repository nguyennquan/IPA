package com.nguyennquan.rr2autofarmer.recovery

import com.nguyennquan.rr2autofarmer.automation.GameState
import com.nguyennquan.rr2autofarmer.automation.HaltCause
import com.nguyennquan.rr2autofarmer.automation.ScreenRouter
import com.nguyennquan.rr2autofarmer.automation.label
import com.nguyennquan.rr2autofarmer.settings.FarmSettings
import com.nguyennquan.rr2autofarmer.vision.DetectedElement
import com.nguyennquan.rr2autofarmer.vision.ScreenKind
import com.nguyennquan.rr2autofarmer.vision.ScreenObservation
import com.nguyennquan.rr2autofarmer.vision.UiElement

enum class Problem { SCREEN, TIMEOUT, BATTLE_TIMEOUT }

sealed interface RecoveryStep {
    data class Tap(val target: DetectedElement) : RecoveryStep
    data class Wait(val ms: Long, val why: String) : RecoveryStep
    data class Resume(val state: GameState, val why: String) : RecoveryStep
    data class Halt(val cause: HaltCause, val message: String, val resumable: Boolean) : RecoveryStep
}

/**
 * Quyết định bước khôi phục từ màn hình đang thấy. Không có cú nhấn "đoán": chỉ nhấn nút đã nhận ra trên màn hình
 * đã nhận ra, còn lại thì chờ rồi giao cho người dùng.
 */
class RecoveryManager(private val settings: FarmSettings) {
    private var problem = Problem.SCREEN
    private var screenSince = 0L

    /** Lần đầu thấy màn hình này mà không có nút an toàn nào, kể từ cú nhấn gần nhất. */
    private var helplessSince: Long? = null
    private var lastScreen: ScreenKind? = null
    private var reconnects = 0
    private var nextReconnectMs = 0L
    private val relaunches = ArrayDeque<Long>()

    fun begin(problem: Problem, now: Long) {
        this.problem = problem
        screenSince = now
        helplessSince = null
        lastScreen = null
    }

    /** Vòng farm đã chạy lại bình thường, nên lần mất kết nối sau không phải chờ tiếp nhịp của lần trước. */
    fun settled() {
        reconnects = 0
        nextReconnectMs = 0
    }

    /** Tối đa [MAX_RELAUNCHES] lần mở lại game trong một giờ, để không lặp vô hạn khi game liên tục crash. */
    fun mayRelaunch(now: Long): Boolean {
        while (relaunches.isNotEmpty() && now - relaunches.first() > HOUR_MS) relaunches.removeFirst()
        if (relaunches.size >= MAX_RELAUNCHES) return false
        relaunches.addLast(now)
        return true
    }

    fun plan(observation: ScreenObservation, online: Boolean, now: Long): RecoveryStep {
        if (observation.screen != lastScreen) {
            if (lastScreen != null) screenSince = now
            helplessSince = null
            lastScreen = observation.screen
        }
        return when (val screen = observation.screen) {
            ScreenKind.MAINTENANCE -> halt(HaltCause.MAINTENANCE, resumable = false)
            ScreenKind.UPDATE_REQUIRED -> halt(HaltCause.UPDATE_REQUIRED, resumable = false)
            ScreenKind.ACCOUNT_BLOCKED -> halt(HaltCause.ACCOUNT_BLOCKED, resumable = false)
            ScreenKind.FORCED_BREAK -> halt(HaltCause.FORCED_BREAK, resumable = false)
            ScreenKind.LOGIN, ScreenKind.CONSENT -> halt(HaltCause.LOGGED_OUT)
            ScreenKind.NO_FOOD -> halt(HaltCause.OUT_OF_FOOD)
            ScreenKind.NO_GOLD -> halt(HaltCause.OUT_OF_GOLD)
            ScreenKind.CONNECTION_LOST -> reconnect(observation, online, now)
            ScreenKind.BATTLE -> if (problem == Problem.BATTLE_TIMEOUT) press(observation, now, UiElement.PAUSE_BUTTON) else resume(GameState.IN_BATTLE, screen)
            ScreenKind.BATTLE_PAUSED ->
                if (problem == Problem.BATTLE_TIMEOUT) press(observation, now, UiElement.RETREAT_BUTTON) else press(observation, now, UiElement.RESUME_BUTTON)
            ScreenKind.REVIVE -> press(observation, now, UiElement.RETREAT_BUTTON)
            ScreenKind.CHAMBER_TRAP -> press(observation, now, UiElement.GIVE_UP_BUTTON)
            ScreenKind.LEVEL_UP -> press(observation, now, UiElement.CONTINUE_BUTTON, UiElement.TAP_TO_CONTINUE, UiElement.COLLECT_BUTTON, UiElement.CLAIM_BUTTON, UiElement.OK_BUTTON, UiElement.CLOSE_BUTTON)
            ScreenKind.OFFER, ScreenKind.SHOP -> press(observation, now, UiElement.CLOSE_BUTTON, UiElement.NO_BUTTON, UiElement.CANCEL_BUTTON, UiElement.BACK_BUTTON)
            ScreenKind.OPPONENT_UNAVAILABLE, ScreenKind.NO_OPPONENT, ScreenKind.GENERIC_ERROR ->
                press(observation, now, UiElement.OK_BUTTON, UiElement.CLOSE_BUTTON, UiElement.CANCEL_BUTTON, UiElement.BACK_BUTTON, UiElement.RETRY_BUTTON)
            ScreenKind.BLACK ->
                // App không đóng được ứng dụng khác, còn mở lại thì chỉ hiện đúng màn hình đen đó.
                if (now - screenSince < BLACK_LIMIT_MS) RecoveryStep.Wait(1_000, "màn hình đen") else halt(HaltCause.BLACK_SCREEN)
            ScreenKind.UNKNOWN -> patience(observation, now)
            // Chưa biết nội dung nên chỉ dùng đúng nút đóng, và chỉ khi hộp thoại đã đứng yên.
            ScreenKind.POPUP ->
                if (now - screenSince < POPUP_SETTLE_MS) RecoveryStep.Wait(500, "hộp thoại vừa hiện") else press(observation, now, UiElement.CLOSE_BUTTON)
            else -> resume(ScreenRouter.stateFor(screen) ?: return patience(observation, now), screen)
        }
    }

    private fun resume(state: GameState, screen: ScreenKind) = RecoveryStep.Resume(state, "thấy màn hình ${screen.label}")

    private fun halt(cause: HaltCause, resumable: Boolean = true) = RecoveryStep.Halt(cause, cause.label, resumable)

    private fun press(observation: ScreenObservation, now: Long, vararg safest: UiElement): RecoveryStep =
        safest.firstNotNullOfOrNull { wanted -> observation.find(wanted)?.takeIf { it.enabled && it.confidence >= settings.confidenceThreshold } }
            ?.let { helplessSince = null; RecoveryStep.Tap(it) } ?: patience(observation, now)

    private fun reconnect(observation: ScreenObservation, online: Boolean, now: Long): RecoveryStep {
        if (!online) return RecoveryStep.Wait(2_000, "máy đang mất mạng")
        if (now < nextReconnectMs) return RecoveryStep.Wait(1_000, "chờ trước khi kết nối lại")
        val step = press(observation, now, UiElement.RETRY_BUTTON, UiElement.OK_BUTTON)
        if (step is RecoveryStep.Tap) {
            reconnects++
            nextReconnectMs = now + (FIRST_RECONNECT_MS shl reconnects.coerceAtMost(4))
        }
        return step
    }

    private fun patience(observation: ScreenObservation, now: Long): RecoveryStep {
        val since = helplessSince ?: now.also { helplessSince = it }
        // Lúc tự nối lại, game báo lỗi hơn mười giây mà không vẽ nút nào.
        val offline = observation.screen == ScreenKind.CONNECTION_LOST
        return when {
            now - since < if (offline) RETRYING_LIMIT_MS else UNKNOWN_LIMIT_MS -> RecoveryStep.Wait(1_000, "chưa có nút an toàn trên màn hình ${observation.screen.label}")
            offline -> halt(HaltCause.SERVER_UNREACHABLE)
            else -> RecoveryStep.Halt(HaltCause.UNKNOWN_SCREEN, "Không có nút an toàn trên màn hình ${observation.screen.label}", resumable = true)
        }
    }

    private companion object {
        const val HOUR_MS = 3_600_000L
        const val MAX_RELAUNCHES = 3
        const val BLACK_LIMIT_MS = 30_000L
        const val UNKNOWN_LIMIT_MS = 15_000L
        const val RETRYING_LIMIT_MS = 45_000L
        const val POPUP_SETTLE_MS = 3_000L
        const val FIRST_RECONNECT_MS = 3_000L
    }
}
