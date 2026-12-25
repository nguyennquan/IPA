package com.nguyennquan.rr2autofarmer.recovery

import com.nguyennquan.rr2autofarmer.automation.GameState
import com.nguyennquan.rr2autofarmer.automation.HaltCause
import com.nguyennquan.rr2autofarmer.core.FrameSize
import com.nguyennquan.rr2autofarmer.core.RectPx
import com.nguyennquan.rr2autofarmer.settings.FarmSettings
import com.nguyennquan.rr2autofarmer.vision.Cost
import com.nguyennquan.rr2autofarmer.vision.DetectedElement
import com.nguyennquan.rr2autofarmer.vision.ScreenKind
import com.nguyennquan.rr2autofarmer.vision.ScreenObservation
import com.nguyennquan.rr2autofarmer.vision.UiElement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecoveryManagerTest {
    private val recovery = RecoveryManager(FarmSettings()).also { it.begin(Problem.SCREEN, 0) }

    private fun see(screen: ScreenKind, vararg elements: UiElement, cost: Cost = Cost.None) = ScreenObservation(
        1, 0, FrameSize(1280, 720), screen, 1f, elements.mapIndexed { i, e -> DetectedElement(e, RectPx(i * 100, 0, i * 100 + 80, 50), 0.95f, cost) },
    )

    private fun tapOn(s: RecoveryStep) = (s as? RecoveryStep.Tap)?.target?.element

    @Test fun `a known screen resumes the matching state`() {
        val expected = mapOf(
            ScreenKind.MAIN_MENU to GameState.MAIN_MENU, ScreenKind.OPPONENT to GameState.READ_OPPONENT_STATS,
            ScreenKind.SEARCHING to GameState.SEARCH_OPPONENT, ScreenKind.BATTLE to GameState.IN_BATTLE,
            ScreenKind.RESULT_VICTORY to GameState.BATTLE_FINISHED, ScreenKind.CHAMBER_OF_FORTUNE to GameState.OPEN_CHEST,
            ScreenKind.ITEM_FOUND to GameState.COLLECT_ITEMS, ScreenKind.LOADING to GameState.WAIT_LOADING,
        )
        for ((screen, state) in expected) assertEquals("$screen", state, (recovery.plan(see(screen), true, 0) as RecoveryStep.Resume).state)
    }

    @Test fun `a popup is closed by its safest button`() {
        assertEquals(UiElement.CLOSE_BUTTON, tapOn(recovery.plan(see(ScreenKind.OFFER, UiElement.BUY_BUTTON, UiElement.CLOSE_BUTTON), true, 0)))
        assertEquals(UiElement.NO_BUTTON, tapOn(recovery.plan(see(ScreenKind.OFFER, UiElement.YES_BUTTON, UiElement.NO_BUTTON), true, 0)))
    }

    @Test fun `an unidentified popup is closed only after it stays on screen`() {
        val popup = see(ScreenKind.POPUP, UiElement.OK_BUTTON, UiElement.CLOSE_BUTTON)
        assertTrue("hộp thoại có thể chỉ đang chuyển cảnh", recovery.plan(popup, true, 1_000) is RecoveryStep.Wait)
        assertEquals(UiElement.CLOSE_BUTTON, tapOn(recovery.plan(popup, true, 4_000)))
        val noCross = see(ScreenKind.POPUP, UiElement.OK_BUTTON)
        assertTrue("nút OK của hộp thoại lạ không an toàn", recovery.plan(noCross, true, 5_000) is RecoveryStep.Wait)
    }

    @Test fun `a forced break is respected`() {
        val halt = recovery.plan(see(ScreenKind.FORCED_BREAK, UiElement.OK_BUTTON), true, 0) as RecoveryStep.Halt
        assertEquals(HaltCause.FORCED_BREAK, halt.cause); assertFalse(halt.resumable)
    }

    @Test fun `a popup without a safe button waits and then asks the user`() {
        val offer = see(ScreenKind.OFFER, UiElement.BUY_BUTTON, UiElement.YES_BUTTON)
        assertTrue(recovery.plan(offer, true, 1_000) is RecoveryStep.Wait)
        val halt = recovery.plan(offer, true, 30_000) as RecoveryStep.Halt
        assertEquals(HaltCause.UNKNOWN_SCREEN, halt.cause); assertTrue(halt.resumable)
    }

    @Test fun `reconnect waits for the network and backs off`() {
        val lost = see(ScreenKind.CONNECTION_LOST, UiElement.RETRY_BUTTON)
        assertTrue(recovery.plan(lost, online = false, now = 0) is RecoveryStep.Wait)
        val taps = (0L..120_000L step 1_000L).count { tapOn(recovery.plan(lost, true, it)) == UiElement.RETRY_BUTTON }
        assertTrue("taps=$taps", taps in 3..8)
    }

    @Test fun `screens that need the owner end with a clear cause`() {
        fun halt(s: ScreenKind) = recovery.plan(see(s, UiElement.OK_BUTTON, UiElement.CLOSE_BUTTON), true, 0) as RecoveryStep.Halt
        assertEquals(HaltCause.MAINTENANCE, halt(ScreenKind.MAINTENANCE).cause)
        assertEquals(HaltCause.UPDATE_REQUIRED, halt(ScreenKind.UPDATE_REQUIRED).cause)
        assertEquals(HaltCause.LOGGED_OUT, halt(ScreenKind.LOGIN).cause)
        assertEquals(HaltCause.LOGGED_OUT, halt(ScreenKind.CONSENT).cause)
        assertEquals(HaltCause.ACCOUNT_BLOCKED, halt(ScreenKind.ACCOUNT_BLOCKED).cause)
        assertEquals(HaltCause.OUT_OF_FOOD, halt(ScreenKind.NO_FOOD).cause)
        assertEquals(HaltCause.OUT_OF_GOLD, halt(ScreenKind.NO_GOLD).cause)
        assertFalse(halt(ScreenKind.MAINTENANCE).resumable)
    }

    @Test fun `a battle over its time limit is left by pause and retreat`() {
        recovery.begin(Problem.BATTLE_TIMEOUT, 0)
        assertEquals(UiElement.PAUSE_BUTTON, tapOn(recovery.plan(see(ScreenKind.BATTLE, UiElement.PAUSE_BUTTON), true, 0)))
        assertEquals(UiElement.RETREAT_BUTTON, tapOn(recovery.plan(see(ScreenKind.BATTLE_PAUSED, UiElement.RESUME_BUTTON, UiElement.RETREAT_BUTTON), true, 0)))
    }

    @Test fun `a battle paused by accident is resumed`() =
        assertEquals(UiElement.RESUME_BUTTON, tapOn(recovery.plan(see(ScreenKind.BATTLE_PAUSED, UiElement.RESUME_BUTTON, UiElement.RETREAT_BUTTON), true, 0)))

    @Test fun `traps and falls never pay`() {
        assertEquals(UiElement.GIVE_UP_BUTTON, tapOn(recovery.plan(see(ScreenKind.CHAMBER_TRAP, UiElement.TRY_AGAIN_FOR_GEMS_BUTTON, UiElement.GIVE_UP_BUTTON), true, 0)))
        assertEquals(UiElement.RETREAT_BUTTON, tapOn(recovery.plan(see(ScreenKind.REVIVE, UiElement.RESURRECT_BUTTON, UiElement.RETREAT_BUTTON), true, 0)))
    }

    @Test fun `an unknown screen is never tapped`() {
        val unknown = see(ScreenKind.UNKNOWN, UiElement.CLOSE_BUTTON, UiElement.OK_BUTTON)
        assertTrue(recovery.plan(unknown, true, 5_000) is RecoveryStep.Wait)
        assertEquals(HaltCause.UNKNOWN_SCREEN, (recovery.plan(unknown, true, 60_000) as RecoveryStep.Halt).cause)
    }

    @Test fun `a black screen brings the game back before giving up`() {
        val black = see(ScreenKind.BLACK)
        assertTrue(recovery.plan(black, true, 5_000) is RecoveryStep.Wait)
        assertTrue(recovery.plan(black, true, 40_000) is RecoveryStep.Relaunch)
    }

    @Test fun `relaunching is limited`() {
        assertEquals(listOf(true, true, true, false), (1..4).map { recovery.mayRelaunch(it * 1_000L) })
        assertTrue("một giờ sau lại được phép", recovery.mayRelaunch(3_700_000L))
    }
}
