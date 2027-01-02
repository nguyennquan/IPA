package com.nguyennquan.rr2autofarmer.automation

import com.nguyennquan.rr2autofarmer.core.RectPx
import com.nguyennquan.rr2autofarmer.settings.FarmSettings
import com.nguyennquan.rr2autofarmer.vision.Cost
import com.nguyennquan.rr2autofarmer.vision.DetectedElement
import com.nguyennquan.rr2autofarmer.vision.ScreenKind
import com.nguyennquan.rr2autofarmer.vision.UiElement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SafetyManagerTest {
    private val safety = SafetyManager(FarmSettings())

    private fun el(e: UiElement, cost: Cost = Cost.None, confidence: Float = 0.95f, enabled: Boolean = true) =
        DetectedElement(e, RectPx(10, 10, 110, 60), confidence, cost = cost, enabled = enabled)

    private fun decide(state: GameState, screen: ScreenKind, e: DetectedElement) = safety.authorizeTap(state, screen, e)

    private fun denied(d: TapDecision) = (d as? TapDecision.Denied)?.reason

    @Test fun `gems are never spent whatever the button is`() {
        for (e in UiElement.entries) for (s in GameState.entries) for (k in ScreenKind.entries) {
            assertTrue("$s/$k/$e", decide(s, k, el(e, Cost.Gems(5))) is TapDecision.Denied)
            assertTrue("$s/$k/$e", decide(s, k, el(e, Cost.RealMoney)) is TapDecision.Denied)
        }
    }

    @Test fun `forbidden buttons are refused even when they look free`() {
        for (e in listOf(UiElement.RESURRECT_BUTTON, UiElement.TRY_AGAIN_FOR_GEMS_BUTTON, UiElement.BUY_BUTTON, UiElement.SHOP_BUTTON, UiElement.GET_FOOD_BUTTON, UiElement.WATCH_VIDEO_BUTTON)) {
            for (s in GameState.entries) for (k in ScreenKind.entries) assertTrue("$s/$k/$e", decide(s, k, el(e)) is TapDecision.Denied)
        }
    }

    @Test fun `an unknown price pauses instead of guessing`() =
        assertEquals(DenyReason.UNKNOWN_COST, denied(decide(GameState.OPEN_CHEST, ScreenKind.CHAMBER_OF_FORTUNE, el(UiElement.CHEST, Cost.Unknown))))

    @Test fun `free chests may be opened but paid ones may not`() {
        assertEquals(TapDecision.Allowed, decide(GameState.OPEN_CHEST, ScreenKind.CHAMBER_OF_FORTUNE, el(UiElement.CHEST, Cost.None)))
        assertEquals(TapDecision.Allowed, decide(GameState.OPEN_CHEST, ScreenKind.CHAMBER_OF_FORTUNE, el(UiElement.CHEST, Cost.Free)))
        assertEquals(DenyReason.PREMIUM_COST, denied(decide(GameState.OPEN_CHEST, ScreenKind.CHAMBER_OF_FORTUNE, el(UiElement.CHEST, Cost.Gems(10)))))
        assertEquals(DenyReason.COST_NOT_ALLOWED, denied(decide(GameState.OPEN_CHEST, ScreenKind.CHAMBER_OF_FORTUNE, el(UiElement.CHEST, Cost.Gold(10)))))
    }

    @Test fun `food pays only for the attack and gold only for the search`() {
        assertEquals(TapDecision.Allowed, decide(GameState.START_BATTLE, ScreenKind.OPPONENT, el(UiElement.ATTACK_BUTTON, Cost.Food(120))))
        assertEquals(DenyReason.COST_NOT_ALLOWED, denied(decide(GameState.START_BATTLE, ScreenKind.OPPONENT, el(UiElement.ATTACK_BUTTON, Cost.Gold(5)))))
        assertEquals(TapDecision.Allowed, decide(GameState.SKIP_OPPONENT, ScreenKind.OPPONENT, el(UiElement.NEXT_OPPONENT_BUTTON, Cost.Gold(75))))
    }

    /** Trong game hai nút này luôn ghi giá, kể cả khi giá là 0, nên không thấy giá nghĩa là nhìn sót chứ không phải miễn phí. */
    @Test fun `a button that always shows its price is not free when none is seen`() {
        assertEquals(DenyReason.UNKNOWN_COST, denied(decide(GameState.START_BATTLE, ScreenKind.OPPONENT, el(UiElement.ATTACK_BUTTON, Cost.None))))
        assertEquals(DenyReason.UNKNOWN_COST, denied(decide(GameState.SKIP_OPPONENT, ScreenKind.OPPONENT, el(UiElement.NEXT_OPPONENT_BUTTON, Cost.None))))
        assertEquals(TapDecision.Allowed, decide(GameState.START_BATTLE, ScreenKind.OPPONENT, el(UiElement.ATTACK_BUTTON, Cost.Food(0))))
    }

    @Test fun `the attack button is dead outside the start battle state`() {
        for (s in GameState.entries - GameState.START_BATTLE) {
            assertEquals("$s", DenyReason.ELEMENT_NOT_ALLOWED, denied(decide(s, ScreenKind.OPPONENT, el(UiElement.ATTACK_BUTTON, Cost.Food(1)))))
        }
    }

    @Test fun `a button seen on the wrong screen is refused`() =
        assertEquals(DenyReason.WRONG_SCREEN, denied(decide(GameState.START_BATTLE, ScreenKind.SHOP, el(UiElement.ATTACK_BUTTON))))

    @Test fun `weak detections and disabled buttons are refused`() {
        assertEquals(DenyReason.LOW_CONFIDENCE, denied(decide(GameState.OPEN_BATTLE_MENU, ScreenKind.MAIN_MENU, el(UiElement.BATTLE_BUTTON, confidence = 0.4f))))
        assertEquals(DenyReason.DISABLED, denied(decide(GameState.OPEN_BATTLE_MENU, ScreenKind.MAIN_MENU, el(UiElement.BATTLE_BUTTON, enabled = false))))
    }

    private val healthy = DeviceStatus(
        accessibilityReady = true, captureReady = true, gameInForeground = true, gameInstalled = true, batteryPercent = 80,
        charging = false, batteryTemperatureC = 30f, screenOn = true, locked = false, online = true,
    )

    @Test fun `a healthy phone may continue`() = assertEquals(DeviceVerdict.Ok, safety.checkDevice(healthy, GameState.MAIN_MENU))

    @Test fun `each device problem stops or pauses with its own reason`() {
        fun verdict(s: DeviceStatus, state: GameState = GameState.IN_BATTLE) = safety.checkDevice(s, state)
        assertEquals(DeviceVerdict.Pause(HaltCause.ACCESSIBILITY_LOST), verdict(healthy.copy(accessibilityReady = false)))
        assertEquals(DeviceVerdict.Pause(HaltCause.CAPTURE_LOST), verdict(healthy.copy(captureReady = false)))
        assertEquals(DeviceVerdict.Pause(HaltCause.SCREEN_LOCKED), verdict(healthy.copy(locked = true)))
        assertEquals(DeviceVerdict.Pause(HaltCause.SCREEN_LOCKED), verdict(healthy.copy(screenOn = false)))
        assertEquals(DeviceVerdict.Pause(HaltCause.GAME_NOT_FOREGROUND), verdict(healthy.copy(gameInForeground = false)))
        assertEquals(DeviceVerdict.Stop(HaltCause.GAME_NOT_INSTALLED), verdict(healthy.copy(gameInstalled = false)))
        assertEquals(DeviceVerdict.Stop(HaltCause.LOW_BATTERY), verdict(healthy.copy(batteryPercent = 19)))
        assertEquals(DeviceVerdict.Pause(HaltCause.OVERHEATED), verdict(healthy.copy(batteryTemperatureC = 46f)))
    }

    /** Các bản Android mới tự ngắt ghi màn hình khi khóa máy. Điều người dùng cần biết là máy đã khóa, không phải quyền vừa mất. */
    @Test fun `locking the phone is the reason even when the lock also ends the screen capture`() {
        listOf(healthy.copy(locked = true), healthy.copy(screenOn = false)).forEach {
            assertEquals(DeviceVerdict.Pause(HaltCause.SCREEN_LOCKED), safety.checkDevice(it.copy(captureReady = false), GameState.IN_BATTLE))
        }
    }

    @Test fun `a game that fell back to the home screen is relaunched only when allowed`() {
        val home = healthy.copy(gameInForeground = false, homeInForeground = true)
        assertEquals(DeviceVerdict.Relaunch, safety.checkDevice(home, GameState.IN_BATTLE))
        assertEquals(DeviceVerdict.Pause(HaltCause.GAME_NOT_FOREGROUND), SafetyManager(FarmSettings(relaunchWhenGameCloses = false)).checkDevice(home, GameState.IN_BATTLE))
    }

    @Test fun `the pause button is only for leaving an endless battle`() {
        assertEquals(TapDecision.Allowed, decide(GameState.RECOVERY, ScreenKind.BATTLE, el(UiElement.PAUSE_BUTTON)))
        assertEquals(DenyReason.ELEMENT_NOT_ALLOWED, denied(decide(GameState.IN_BATTLE, ScreenKind.BATTLE, el(UiElement.PAUSE_BUTTON))))
    }

    @Test fun `the low battery rule can be switched off and ignores a charging phone`() {
        val low = healthy.copy(batteryPercent = 5)
        assertEquals(DeviceVerdict.Ok, safety.checkDevice(low.copy(charging = true), GameState.IN_BATTLE))
        assertEquals(DeviceVerdict.Ok, SafetyManager(FarmSettings(stopOnLowBattery = false)).checkDevice(low, GameState.IN_BATTLE))
    }

    @Test fun `the game need not be in front before it has been launched`() {
        val home = healthy.copy(gameInForeground = false)
        for (s in listOf(GameState.INITIALIZING, GameState.CHECK_PERMISSIONS, GameState.LAUNCH_GAME)) {
            assertEquals("$s", DeviceVerdict.Ok, safety.checkDevice(home, s))
        }
    }
}
