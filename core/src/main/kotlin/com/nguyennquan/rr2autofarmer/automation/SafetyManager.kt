package com.nguyennquan.rr2autofarmer.automation

import com.nguyennquan.rr2autofarmer.settings.FarmSettings
import com.nguyennquan.rr2autofarmer.vision.Cost
import com.nguyennquan.rr2autofarmer.vision.DetectedElement
import com.nguyennquan.rr2autofarmer.vision.ScreenKind
import com.nguyennquan.rr2autofarmer.vision.UiElement

data class DeviceStatus(
    val accessibilityReady: Boolean,
    val captureReady: Boolean,
    val gameInForeground: Boolean,
    val gameInstalled: Boolean,
    val batteryPercent: Int,
    val charging: Boolean,
    val batteryTemperatureC: Float,
    val screenOn: Boolean,
    val locked: Boolean,
    val online: Boolean,
    /** Màn hình chính của máy đang ở trước, tức là game đã tự đóng hoặc người dùng về Home. */
    val homeInForeground: Boolean = false,
    /** Thứ đang che game, viết để người dùng đọc: nhiều máy có bảng tiện ích hoặc cảnh báo tự mở đè lên game. */
    val inFront: String? = null,
)

enum class HaltCause {
    USER, ACCESSIBILITY_LOST, CAPTURE_LOST, SCREEN_LOCKED, GAME_NOT_FOREGROUND, GAME_NOT_INSTALLED, LOW_BATTERY, OVERHEATED,
    UNKNOWN_SCREEN, BLACK_SCREEN, GAME_FROZEN, RECOGNITION_FAILED, CHESTS_NOT_FOUND, CHAMBER_STUCK, METRIC_NOT_CONFIRMED, UNSAFE_BUTTON,
    OUT_OF_FOOD, OUT_OF_GOLD, GOLD_LIMIT, SEARCH_LIMIT, BATTLE_LIMIT, TIME_LIMIT, PEARL_GOAL, TOO_MANY_LOSSES,
    BATTLE_NOT_STARTED, MAINTENANCE, UPDATE_REQUIRED, LOGGED_OUT, ACCOUNT_BLOCKED, FORCED_BREAK, SERVER_UNREACHABLE, RECOVERY_FAILED, INTERNAL_ERROR,
}

sealed interface DeviceVerdict {
    data object Ok : DeviceVerdict
    /** Game đã tự đóng về màn hình chính của máy, được phép mở lại. */
    data object Relaunch : DeviceVerdict
    data class Pause(val cause: HaltCause) : DeviceVerdict
    data class Stop(val cause: HaltCause) : DeviceVerdict
}

enum class DenyReason { FORBIDDEN_ELEMENT, ELEMENT_NOT_ALLOWED, WRONG_SCREEN, PREMIUM_COST, UNKNOWN_COST, COST_NOT_ALLOWED, LOW_CONFIDENCE, DISABLED }

sealed interface TapDecision {
    data object Allowed : TapDecision
    data class Denied(val reason: DenyReason) : TapDecision
}

/**
 * Cổng duy nhất mà mọi cú nhấn nút phải đi qua. Danh sách cho phép (whitelist) theo trạng thái, màn hình và loại chi phí;
 * không có trong danh sách thì từ chối.
 */
class SafetyManager(private val settings: FarmSettings) {

    /** [pays] là loại tiền nút được phép tốn; nút có [pays] luôn ghi giá, nên không thấy giá thì phải nhìn lại. */
    private class Rule(val states: Set<GameState>, val screens: Set<ScreenKind>, val pays: ((Cost) -> Boolean)? = null)

    fun authorizeTap(state: GameState, screen: ScreenKind, target: DetectedElement): TapDecision {
        fun deny(reason: DenyReason) = TapDecision.Denied(reason)
        when (target.cost) {
            is Cost.Gems, Cost.RealMoney -> return deny(DenyReason.PREMIUM_COST)
            Cost.Unknown -> return deny(DenyReason.UNKNOWN_COST)
            else -> Unit
        }
        val rule = rules[target.element] ?: return deny(DenyReason.FORBIDDEN_ELEMENT)
        return when {
            state !in rule.states -> deny(DenyReason.ELEMENT_NOT_ALLOWED)
            screen !in rule.screens -> deny(DenyReason.WRONG_SCREEN)
            target.cost == Cost.None && rule.pays != null -> deny(DenyReason.UNKNOWN_COST)
            target.cost != Cost.None && target.cost != Cost.Free && rule.pays?.invoke(target.cost) != true -> deny(DenyReason.COST_NOT_ALLOWED)
            target.confidence < settings.confidenceThreshold -> deny(DenyReason.LOW_CONFIDENCE)
            !target.enabled -> deny(DenyReason.DISABLED)
            else -> TapDecision.Allowed
        }
    }

    fun checkDevice(status: DeviceStatus, state: GameState): DeviceVerdict = when {
        !status.gameInstalled -> DeviceVerdict.Stop(HaltCause.GAME_NOT_INSTALLED)
        settings.stopOnLowBattery && !status.charging && status.batteryPercent < settings.minimumBatteryPercent ->
            DeviceVerdict.Stop(HaltCause.LOW_BATTERY)
        status.batteryTemperatureC >= settings.maximumBatteryTemperatureC -> DeviceVerdict.Pause(HaltCause.OVERHEATED)
        !status.accessibilityReady -> DeviceVerdict.Pause(HaltCause.ACCESSIBILITY_LOST)
        // Xét trước quyền ghi màn hình: các bản Android mới ngắt ghi màn hình ngay khi khóa máy.
        !status.screenOn || status.locked -> DeviceVerdict.Pause(HaltCause.SCREEN_LOCKED)
        !status.captureReady -> DeviceVerdict.Pause(HaltCause.CAPTURE_LOST)
        state !in beforeGame && !status.gameInForeground && status.homeInForeground && settings.relaunchWhenGameCloses ->
            DeviceVerdict.Relaunch
        !status.gameInForeground && state !in beforeGame -> DeviceVerdict.Pause(HaltCause.GAME_NOT_FOREGROUND)
        else -> DeviceVerdict.Ok
    }

    private companion object {
        val beforeGame = setOf(GameState.INITIALIZING, GameState.CHECK_PERMISSIONS, GameState.LAUNCH_GAME)

        val results = setOf(ScreenKind.RESULT_VICTORY, ScreenKind.RESULT_DEFEAT)
        val rewards = results + setOf(ScreenKind.REWARD, ScreenKind.ITEM_FOUND, ScreenKind.CHAMBER_OF_FORTUNE, ScreenKind.LEVEL_UP)
        val collecting = setOf(
            GameState.BATTLE_FINISHED, GameState.CLAIM_REWARD, GameState.OPEN_CHEST, GameState.COLLECT_ITEMS,
            GameState.RETURN_TO_MENU, GameState.RECOVERY,
        )
        val leaving = setOf(GameState.RETURN_TO_MENU, GameState.RECOVERY)
        val dismissible = setOf(
            ScreenKind.POPUP, ScreenKind.OFFER, ScreenKind.SHOP, ScreenKind.OPPONENT, ScreenKind.NO_FOOD, ScreenKind.NO_GOLD, ScreenKind.LEVEL_UP,
            ScreenKind.OPPONENT_UNAVAILABLE, ScreenKind.NO_OPPONENT, ScreenKind.GENERIC_ERROR, ScreenKind.REWARD, ScreenKind.ITEM_FOUND,
        )
        val errors = setOf(ScreenKind.GENERIC_ERROR, ScreenKind.OPPONENT_UNAVAILABLE, ScreenKind.NO_OPPONENT, ScreenKind.CONNECTION_LOST)

        val rules: Map<UiElement, Rule> = mapOf(
            UiElement.BATTLE_BUTTON to Rule(setOf(GameState.OPEN_BATTLE_MENU), setOf(ScreenKind.MAIN_MENU)),
            UiElement.ATTACK_BUTTON to Rule(setOf(GameState.START_BATTLE), setOf(ScreenKind.OPPONENT)) { it is Cost.Food },
            UiElement.NEXT_OPPONENT_BUTTON to Rule(setOf(GameState.SKIP_OPPONENT), setOf(ScreenKind.OPPONENT)) { it is Cost.Gold },
            UiElement.CONTINUE_BUTTON to Rule(collecting, rewards),
            UiElement.TAP_TO_CONTINUE to Rule(collecting, rewards),
            UiElement.COLLECT_BUTTON to Rule(collecting, rewards),
            UiElement.CLAIM_BUTTON to Rule(collecting, rewards),
            UiElement.CHEST to Rule(setOf(GameState.OPEN_CHEST), setOf(ScreenKind.CHAMBER_OF_FORTUNE)),
            UiElement.OPEN_BUTTON to Rule(setOf(GameState.OPEN_CHEST), setOf(ScreenKind.CHAMBER_OF_FORTUNE)),
            UiElement.GIVE_UP_BUTTON to Rule(setOf(GameState.OPEN_CHEST, GameState.RECOVERY), setOf(ScreenKind.CHAMBER_TRAP)),
            UiElement.KEEP_BUTTON to Rule(setOf(GameState.COLLECT_ITEMS), setOf(ScreenKind.ITEM_FOUND)),
            UiElement.SELL_BUTTON to Rule(setOf(GameState.COLLECT_ITEMS), setOf(ScreenKind.ITEM_FOUND)),
            UiElement.RETREAT_BUTTON to Rule(setOf(GameState.CHECK_HERO_HEALTH, GameState.RECOVERY), setOf(ScreenKind.REVIVE, ScreenKind.BATTLE_PAUSED)),
            UiElement.RESUME_BUTTON to Rule(setOf(GameState.IN_BATTLE, GameState.RECOVERY), setOf(ScreenKind.BATTLE_PAUSED)),
            UiElement.PAUSE_BUTTON to Rule(setOf(GameState.RECOVERY), setOf(ScreenKind.BATTLE)),
            UiElement.CLOSE_BUTTON to Rule(leaving, dismissible),
            UiElement.BACK_BUTTON to Rule(leaving, dismissible),
            UiElement.NO_BUTTON to Rule(leaving, dismissible),
            UiElement.CANCEL_BUTTON to Rule(leaving, dismissible),
            UiElement.OK_BUTTON to Rule(leaving, errors + ScreenKind.LEVEL_UP),
            UiElement.RETRY_BUTTON to Rule(setOf(GameState.RECOVERY), errors),
        )
    }
}
