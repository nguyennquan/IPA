package com.nguyennquan.rr2autofarmer.overlay

import com.nguyennquan.rr2autofarmer.accessibility.AccessibilityGestureService
import com.nguyennquan.rr2autofarmer.accessibility.GestureDispatcher
import com.nguyennquan.rr2autofarmer.automation.FarmCommand
import com.nguyennquan.rr2autofarmer.automation.Gesture
import com.nguyennquan.rr2autofarmer.core.PointPx
import com.nguyennquan.rr2autofarmer.core.RectPx
import com.nguyennquan.rr2autofarmer.testing.Evidence
import com.nguyennquan.rr2autofarmer.testing.FarmRig
import com.nguyennquan.rr2autofarmer.testing.Phone
import com.nguyennquan.rr2autofarmer.testing.Scene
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
import kotlin.math.abs

/** Cửa sổ nổi hiện trên game nhưng không cản nhận diện và không cản cú chạm của app. */
class OverlayTest {
    @get:Rule val rig = FarmRig()

    private val overlay get() = rig.app.overlay
    private val window: RectPx get() = await("cửa sổ nổi hiện") { overlay.hiddenAreas().firstOrNull() }

    @Before fun look() {
        Phone.onMain { overlay.collapsed = true }
        rig.start(FarmCommand.PROBE)
        awaitTrue("cửa sổ nổi hiện") { overlay.isShown }
    }

    @After fun restore() = Phone.restoreDisplay()

    private fun moveTo(center: PointPx) {
        Phone.drag(window.center, center, steps = 30)
        awaitTrue("cửa sổ nổi tới chỗ mới") { window.center.let { abs(it.x - center.x) < 60 && abs(it.y - center.y) < 60 } }
    }

    @Test fun expandsCollapsesAndDrags() {
        val small = window
        Phone.tap(PointPx(small.left + small.height / 2f, small.center.y))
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
        Simulator.start(Scene.TOUCHPAD)
        val screen = Phone.size; val middle = PointPx(screen.width / 2f, screen.height / 2f)
        moveTo(middle)
        val hand = GestureDispatcher({ rig.app.capture.geometry.value }, overlay::makeWay)
        val frame = rig.app.capture.geometry.value!!.frame
        val aim = Gesture.Tap(PointPx(frame.width / 2f, frame.height / 2f))
        assertFalse("phải dời trước rồi mới chạm", runBlocking { hand.perform(aim) })
        awaitTrue("cửa sổ nổi tránh ra") { !window.contains(middle) }
        assertTrue(runBlocking { hand.perform(aim) })
        assertEquals("cú chạm tới được game", 1, Simulator.journal.points.size)
    }

    @Test fun whatItCoversIsNotRecognised() {
        val button = await("nút vào trận được nhận ra", 30) { rig.ui.probe?.observation?.takeIf { it.screen == ScreenKind.MAIN_MENU }?.find(UiElement.BATTLE_BUTTON) }
        val geometry = rig.app.capture.geometry.value!!
        moveTo(geometry.toDisplay(button.center))
        val since = rig.app.now() + 1_000
        val seen = await("một lượt nhận diện mới", 30) { rig.ui.probe?.observation?.takeIf { it.timeMs > since } }
        assertTrue("nút bị che không được báo là thấy", seen.find(UiElement.BATTLE_BUTTON) == null)
    }
}
