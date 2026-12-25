package com.nguyennquan.rr2autofarmer.vision

import com.nguyennquan.rr2autofarmer.core.RectPx
import com.nguyennquan.rr2autofarmer.ocr.LabelFinder
import com.nguyennquan.rr2autofarmer.ocr.TextLine
import com.nguyennquan.rr2autofarmer.ocr.line
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Chữ trong các test này lấy từ bảng ngôn ngữ của game 12.11.0; vị trí là giả định của test. */
class ScreenClassifierTest {
    private val battleIcon = IconHit(IconId.BATTLE, RectPx(1100, 560, 1260, 710), 0.93f)
    private val pauseIcon = IconHit(IconId.PAUSE, RectPx(20, 20, 100, 100), 0.92f)

    private fun screen(vararg text: String, icons: List<IconHit> = emptyList()) = classify(text.mapIndexed { i, t -> line(t, y = 60 + 60 * i) }, icons)
    private fun classify(lines: List<TextLine>, icons: List<IconHit> = emptyList()) = ScreenClassifier.classify(LabelFinder.find(lines), icons)
    private fun ScreenGuess.element(e: UiElement) = elements.firstOrNull { it.element == e }

    @Test fun `opponent popup gives attack and next buttons`() {
        for (guess in listOf(screen("Arthur 432", "MAXIMUM REWARD:", "NEW ENEMY", "ATTACK!"), screen("Arthur 432", "Phần thưởng Tối đa:", "Kẻ thù mới", "Tấn công!"))) {
            assertEquals(ScreenKind.OPPONENT, guess.screen)
            assertTrue(guess.element(UiElement.ATTACK_BUTTON) != null)
            assertTrue(guess.element(UiElement.NEXT_OPPONENT_BUTTON) != null)
        }
    }

    @Test fun `result titles map to win and loss`() {
        assertEquals(ScreenKind.RESULT_VICTORY, screen("VICTORY!", "CONTINUE").screen)
        assertEquals(ScreenKind.RESULT_VICTORY, screen("Bao vây!", "Tiếp tục").screen)
        assertEquals(ScreenKind.RESULT_VICTORY, screen("Tấn công!", "Tiếp tục", icons = listOf(IconHit(IconId.CROWN, RectPx(500, 100, 600, 180), 0.9f))).screen)
        assertEquals(ScreenKind.RESULT_DEFEAT, screen("Thất bại!", "Tiếp tục").screen)
    }

    @Test fun `a lone attack word is not enough for any screen`() {
        assertEquals(ScreenKind.UNKNOWN, screen("Tấn công!").screen)
    }

    @Test fun `trap popup never offers a tappable retry`() {
        for (guess in listOf(screen("Better luck next time.", "TRY AGAIN!", "GIVE UP"), screen("Thua keo này ta bày keo khác.", "Thử lại!", "Bỏ cuộc"))) {
            assertEquals(ScreenKind.CHAMBER_TRAP, guess.screen)
            assertNull(guess.element(UiElement.RETRY_BUTTON))
            assertTrue(guess.element(UiElement.TRY_AGAIN_FOR_GEMS_BUTTON) != null)
            assertTrue(guess.element(UiElement.GIVE_UP_BUTTON) != null)
        }
    }

    /** Hộp thoại này chụp được trên game thật 12.11.0 khi máy chủ không trả lời; chạm nút thì game kết nối lại. */
    @Test fun `unreachable server dialog offers retry`() {
        for (guess in listOf(screen("Please check your internet connection", "Take me back!"), screen("Vui lòng kiểm tra kết nối internet của bạn", "Hãy đưa tôi trở lại!"))) {
            assertEquals(ScreenKind.CONNECTION_LOST, guess.screen)
            assertTrue(guess.element(UiElement.RETRY_BUTTON) != null)
        }
    }

    @Test fun `network loss offers retry`() {
        val guess = screen("Mất kết nối", "Thử lại")
        assertEquals(ScreenKind.CONNECTION_LOST, guess.screen)
        assertTrue(guess.element(UiElement.RETRY_BUTTON) != null)
    }

    @Test fun `revive and pause popups are different`() {
        val revive = screen("RESURRECT", "RETREAT")
        assertEquals(ScreenKind.REVIVE, revive.screen)
        assertTrue(revive.element(UiElement.RESURRECT_BUTTON) != null)
        val paused = screen("Battle paused", "RETREAT", "CONTINUE")
        assertEquals(ScreenKind.BATTLE_PAUSED, paused.screen)
        assertTrue(paused.element(UiElement.RESUME_BUTTON) != null)
        assertTrue(paused.element(UiElement.RETREAT_BUTTON) != null)
        assertNull(paused.element(UiElement.CONTINUE_BUTTON))
    }

    @Test fun `icons decide the castle and the battle`() {
        val menu = screen("1.250", icons = listOf(battleIcon))
        assertEquals(ScreenKind.MAIN_MENU, menu.screen)
        assertEquals(battleIcon.bounds, menu.element(UiElement.BATTLE_BUTTON)!!.bounds)
        assertEquals(ScreenKind.BATTLE, screen("12s", icons = listOf(pauseIcon)).screen)
    }

    @Test fun `a popup over the castle wins against the battle icon`() {
        assertEquals(ScreenKind.OFFER, screen("Special offer!", "BUY", icons = listOf(battleIcon)).screen)
        assertEquals(ScreenKind.LEVEL_UP, screen("Rewards Unlocked", icons = listOf(battleIcon)).screen)
        assertEquals(ScreenKind.NO_FOOD, screen("Not enough Food?", "GET FOOD", icons = listOf(battleIcon)).screen)
    }

    @Test fun `an unidentified popup with a close cross hides the castle`() {
        val guess = screen("Something new", icons = listOf(battleIcon, IconHit(IconId.CLOSE, RectPx(900, 80, 960, 140), 0.9f)))
        assertEquals(ScreenKind.POPUP, guess.screen)
        assertTrue(guess.element(UiElement.CLOSE_BUTTON) != null)
    }

    @Test fun `server states`() {
        assertEquals(ScreenKind.MAINTENANCE, screen("Server maintenance. We'll be back soon!").screen)
        assertEquals(ScreenKind.CONNECTING, screen("Connecting...").screen)
        assertEquals(ScreenKind.DOWNLOADING, screen("Đang tải xuống ... (45 %)").screen)
        assertEquals(ScreenKind.LOADING, screen("Loading").screen)
        assertEquals(ScreenKind.ACCOUNT_BLOCKED, screen("Your account has been banned for breaking").screen)
        assertEquals(ScreenKind.UPDATE_REQUIRED, screen("BREAKING NEWS", "We have just released a brand new update").screen)
        assertEquals(ScreenKind.FORCED_BREAK, screen("Break Time!").screen)
        assertEquals(ScreenKind.CONSENT, screen("I have read and agree with the Terms").screen)
    }

    @Test fun `a lost sign-in is recognised but sign-in labels elsewhere are not`() {
        for (text in listOf("DON'T SIGN IN", "KHÔNG ĐĂNG NHẬP", "Session expired. Please log back into", "Phiên đăng nhập đã hết hạn.")) assertEquals(text, ScreenKind.LOGIN, screen(text).screen)
        assertEquals(ScreenKind.MAIN_MENU, screen("Event Login", "Sign in", icons = listOf(battleIcon)).screen)
    }

    @Test fun `reconnecting during a battle is still the battle`() {
        assertEquals(ScreenKind.BATTLE, screen("Please wait. Reconnecting...", icons = listOf(pauseIcon)).screen)
    }

    @Test fun `chamber and item popups`() {
        assertEquals(ScreenKind.CHAMBER_OF_FORTUNE, screen("Chamber of Fortune").screen)
        val item = screen("Đồ vật Mới", "Bán", "Lấy cái đó")
        assertEquals(ScreenKind.ITEM_FOUND, item.screen)
        assertTrue(item.element(UiElement.KEEP_BUTTON) != null)
        assertTrue(item.element(UiElement.SELL_BUTTON) != null)
    }

    @Test fun `nothing recognised is unknown with zero confidence`() {
        val guess = screen("lorem ipsum")
        assertEquals(ScreenKind.UNKNOWN, guess.screen)
        assertEquals(0f, guess.confidence, 0f)
    }

    @Test fun `purchase buttons are reported so that they can be avoided`() {
        val guess = screen("Special offer!", "BUY", "Xem video")
        assertTrue(guess.element(UiElement.BUY_BUTTON) != null)
        assertTrue(guess.element(UiElement.WATCH_VIDEO_BUTTON) != null)
    }
}
