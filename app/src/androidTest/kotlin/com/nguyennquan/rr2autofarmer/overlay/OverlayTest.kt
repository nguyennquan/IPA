package com.nguyennquan.rr2autofarmer.overlay

import android.os.SystemClock
import com.nguyennquan.rr2autofarmer.accessibility.AccessibilityGestureService
import com.nguyennquan.rr2autofarmer.accessibility.GestureDispatcher
import com.nguyennquan.rr2autofarmer.accessibility.OwnWindow
import com.nguyennquan.rr2autofarmer.automation.FarmCommand
import com.nguyennquan.rr2autofarmer.automation.Gesture
import com.nguyennquan.rr2autofarmer.automation.GestureResult
import com.nguyennquan.rr2autofarmer.core.PointPx
import com.nguyennquan.rr2autofarmer.core.RectPx
import com.nguyennquan.rr2autofarmer.testing.Evidence
import com.nguyennquan.rr2autofarmer.testing.FarmRig
import com.nguyennquan.rr2autofarmer.testing.Phone
import com.nguyennquan.rr2autofarmer.testing.Simulator
import com.nguyennquan.rr2autofarmer.testing.await
import com.nguyennquan.rr2autofarmer.testing.awaitTrue
import com.nguyennquan.rr2autofarmer.vision.ScreenKind
import com.nguyennquan.rr2autofarmer.vision.UiElement
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/** Cửa sổ nổi hiện trên game nhưng không cản nhận diện và không cản cú chạm của app. */
class OverlayTest {
    @get:Rule val rig = FarmRig()

    private val overlay get() = rig.app.overlay
    private val window: RectPx get() = await("cửa sổ nổi hiện") { overlay.hiddenAreas().firstOrNull()?.takeIf(Phone::showsOverlayAt) }

    @Before fun look() {
        rig.start(FarmCommand.PROBE)
        awaitTrue("cửa sổ nổi hiện") { overlay.isShown }
        // Cửa sổ giữ chỗ cũ giữa các phiên, nên test trước có thể đã để nó ở nơi khác hoặc đang mở rộng. Lệnh thu nhỏ có hiệu
        // lực ngay, còn cửa sổ chỉ co lại ở lượt vẽ sau, nên phải chờ chính kích thước của nó.
        val oneLine = 80 * Phone.context.resources.displayMetrics.density
        awaitTrue("cửa sổ nổi thu nhỏ ở chỗ ban đầu", 20) { overlay.stepAside(); overlay.isAside && window.height < oneLine }
    }

    @After fun restore() = Phone.restoreDisplay()

    private fun moveTo(center: PointPx) {
        Phone.drag(window.center, center, steps = 30)
        awaitTrue("cửa sổ nổi tới chỗ mới") { window.center.let { abs(it.x - center.x) < 60 && abs(it.y - center.y) < 60 } }
    }

    @Test fun expandsCollapsesAndDrags() {
        val small = window
        Phone.tap(expander)
        awaitTrue("mở rộng") { !overlay.collapsed && window.height > small.height * 2 }
        assertTrue("có đủ nút", Phone.find(FarmCommand.STOP.label) != null && Phone.find(FarmCommand.EMERGENCY_STOP.label) != null)
        Evidence.picture("cua-so-noi-mo-rong")
        Phone.press("Thu nhỏ")
        awaitTrue("thu nhỏ") { overlay.collapsed && window.height < small.height * 2 }

        val screen = Phone.size
        Phone.drag(window.center, PointPx(screen.width - 5f, screen.height - 5f), steps = 30)
        awaitTrue("vẫn nằm trọn trong màn hình") { window.let { it.left >= 0 && it.top >= 0 && it.right <= screen.width && it.bottom <= screen.height && it.left > screen.width / 2 } }
        assertEquals("kéo cửa sổ nổi không chạm vào game", 0, Simulator.journal.touches)
    }

    @Test fun aSlowDragFollowsTheFinger() {
        moveTo(PointPx(Phone.size.width / 2f, Phone.size.height / 2f))
        val from = window; val finger = from.center
        // Mỗi lần nhích chưa tới một pixel, như khi người dùng chỉnh vị trí từng chút.
        Phone.drag(finger, PointPx(finger.x + 120, finger.y + 60), steps = 200)
        val moved = window
        assertEquals("quãng đường ngang", 120f, (moved.left - from.left).toFloat(), 8f)
        assertEquals("quãng đường dọc", 60f, (moved.top - from.top).toFloat(), 8f)
    }

    @Test fun hidesInsideItsOwnApp() {
        Phone.open(Phone.context.packageName)
        awaitTrue("ẩn khi app ở trước") { !overlay.isShown }
        Phone.open(Simulator.PACKAGE)
        awaitTrue("hiện lại trên game") { overlay.isShown }
    }

    @Test fun aServiceThatWasJustTurnedOffDoesNotCrashTheApp() {
        // Hệ thống thu hồi quyền vẽ ngay khi Trợ năng bị tắt, còn app chỉ được báo sau đó một chút.
        val old = AccessibilityGestureService.connected.value!!
        Phone.forbidAccessibility()
        Phone.onMain { overlay.show(old) { } }
        assertFalse(overlay.isShown)
        Phone.allowAccessibility()
        awaitTrue("cửa sổ nổi trở lại cùng dịch vụ") { overlay.isShown }
    }

    @Test fun movesAwayBeforeATapUnderIt() {
        val screen = Phone.size; val middle = PointPx(screen.width / 2f, screen.height / 2f)
        moveTo(middle)
        assertEquals("phải dời trước rồi mới chạm", GestureResult.REFUSED, touchTheMiddle())
        awaitTrue("cửa sổ nổi tránh ra") { !window.contains(middle) }
        assertEquals(GestureResult.DONE, touchTheMiddle())
        awaitTrue("cú chạm tới được game") { Simulator.journal.touches == 1 }
    }

    /** App chạm vào giữa màn hình game. [polite] là chờ người dùng bấm xong trong cửa sổ nổi, như app thật vẫn làm. */
    private fun touchTheMiddle(polite: Boolean = true): GestureResult {
        val window = if (polite) overlay else object : OwnWindow by overlay { override val isInUse get() = false }
        val hand = GestureDispatcher({ rig.app.capture.geometry.value }, window)
        val frame = rig.app.capture.geometry.value!!.frame
        return runBlocking { hand.perform(Gesture.Tap(PointPx(frame.width / 2f, frame.height / 2f))) { true } }
    }

    private val expander: PointPx get() = window.let { PointPx(it.left + it.height / 2f, it.center.y) }

    @Test fun theAppWaitsWhileTheUserPressesAButton() {
        val finger = Phone.press(expander)
        val touching = CompletableFuture.supplyAsync { touchTheMiddle() }
        SystemClock.sleep(1_500)
        assertEquals("app không được chạm khi ngón tay người dùng còn đặt", 0, Simulator.journal.touches)
        finger.lift()
        awaitTrue("cú nhấn của người dùng có tác dụng") { !overlay.collapsed }
        assertEquals(GestureResult.DONE, touching.get(20, TimeUnit.SECONDS))
        awaitTrue("cú chạm của app tới được game") { Simulator.journal.touches == 1 }
    }

    @Test fun aPressCutShortByTheAppStillCounts() {
        val finger = Phone.press(expander)
        assertTrue("ngón tay đặt trên cửa sổ nổi", overlay.isInUse)
        touchTheMiddle(polite = false)
        awaitTrue("cú nhấn vẫn mở được cửa sổ nổi") { !overlay.collapsed }
        finger.lift()
    }

    @Test fun whatItCoversIsNotRecognisedUntilItMovesBack() {
        val button = await("nút vào trận được nhận ra", 30) { rig.ui.probe?.observation?.takeIf { it.screen == ScreenKind.MAIN_MENU }?.find(UiElement.BATTLE_BUTTON) }
        moveTo(rig.app.capture.geometry.value!!.toDisplay(button.center))
        assertFalse("người dùng vừa kéo tới đây thì chưa được giật lại", overlay.stepAside() || overlay.isAside)
        await("một lượt nhìn không thấy nút đang bị che", 30) { rig.ui.probe?.observation?.takeIf { it.find(UiElement.BATTLE_BUTTON) == null } }
        awaitTrue("cửa sổ nổi tự về chỗ ban đầu", 30) { overlay.isAside }
        await("nút vào trận được nhận ra trở lại", 30) { rig.ui.probe?.observation?.find(UiElement.BATTLE_BUTTON) }
    }
}
