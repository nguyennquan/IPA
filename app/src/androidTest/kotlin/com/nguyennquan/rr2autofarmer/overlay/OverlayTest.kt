package com.nguyennquan.rr2autofarmer.overlay

import android.os.Build
import android.os.SystemClock
import com.nguyennquan.rr2autofarmer.accessibility.AccessibilityGestureService
import com.nguyennquan.rr2autofarmer.accessibility.GestureDispatcher
import com.nguyennquan.rr2autofarmer.accessibility.OwnWindow
import com.nguyennquan.rr2autofarmer.automation.FarmCommand
import com.nguyennquan.rr2autofarmer.automation.Gesture
import com.nguyennquan.rr2autofarmer.automation.GestureResult
import com.nguyennquan.rr2autofarmer.automation.HeroMove
import com.nguyennquan.rr2autofarmer.automation.RunMode
import com.nguyennquan.rr2autofarmer.automation.label
import com.nguyennquan.rr2autofarmer.core.PointPx
import com.nguyennquan.rr2autofarmer.core.RectPx
import com.nguyennquan.rr2autofarmer.testing.Evidence
import com.nguyennquan.rr2autofarmer.testing.FarmRig
import com.nguyennquan.rr2autofarmer.testing.Phone
import com.nguyennquan.rr2autofarmer.testing.Phone.area
import com.nguyennquan.rr2autofarmer.testing.Scene
import com.nguyennquan.rr2autofarmer.testing.Simulator
import com.nguyennquan.rr2autofarmer.testing.TouchPanel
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
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/** Cửa sổ nổi hiện trên game nhưng không cản nhận diện và không cản cú chạm của app. */
class OverlayTest {
    @get:Rule val rig = FarmRig()

    private val overlay get() = rig.app.overlay
    private val window: RectPx get() = try {
        await("cửa sổ nổi hiện") { overlay.hiddenAreas().firstOrNull()?.takeIf(Phone::showsOverlayAt) }
    } catch (e: AssertionError) {
        throw AssertionError("${e.message}\nApp nói cửa sổ ở ${overlay.hiddenAreas()}, hệ thống thấy: ${Phone.topWindows()}", e)
    }

    @Before fun look() {
        rig.start(FarmCommand.PROBE)
        awaitTrue("cửa sổ nổi hiện") { overlay.isShown }
        // Cửa sổ giữ chỗ cũ giữa các phiên, nên test trước có thể đã để nó ở nơi khác hoặc đang mở rộng.
        awaitTrue("cửa sổ nổi thu nhỏ ở chỗ ban đầu", 20) { overlay.stepAside(); overlay.isAside && isOneLine }
    }

    /** Lệnh thu nhỏ có hiệu lực ngay, còn cửa sổ chỉ co lại ở lượt vẽ sau, nên phải hỏi chính kích thước của nó. */
    private val isOneLine: Boolean get() = window.height < 80 * Phone.context.resources.displayMetrics.density

    @After fun restore() = Phone.restoreDisplay()

    /** Gần mép màn hình thì cửa sổ dừng ở mép, nên chỉ đòi nó che [point] chứ không đòi nằm giữa chỗ đó. */
    private fun cover(point: PointPx) {
        Phone.drag(window.center, point, steps = 30)
        awaitTrue("cửa sổ nổi che $point") { window.contains(point) }
    }

    @Test fun expandsCollapsesAndDrags() {
        val small = window
        Phone.tap(expander)
        awaitTrue("mở rộng") { !overlay.collapsed && window.height > small.height * 2 }
        assertTrue("có đủ nút", Phone.find(FarmCommand.STOP.label) != null && Phone.find(FarmCommand.EMERGENCY_STOP.label) != null)
        Evidence.picture("cua-so-noi-mo-rong")
        Phone.press("Thu nhỏ")
        awaitTrue("thu nhỏ") { overlay.collapsed && window == small }

        val screen = Phone.size
        Phone.drag(window.center, PointPx(screen.width - 5f, screen.height - 5f), steps = 30)
        awaitTrue("vẫn nằm trọn trong màn hình") { window.let { it.left >= 0 && it.top >= 0 && it.right <= screen.width && it.bottom <= screen.height && it.left > screen.width / 2 } }
        assertEquals("kéo cửa sổ nổi không chạm vào game", 0, Simulator.journal.touches)
    }

    /** Gần mép dưới, bảng mở rộng phải dịch lên cho vừa màn hình. Nếu thu nhỏ rồi mà vẫn nằm lại đó thì nó che thứ người dùng không định che. */
    @Test fun goesBackToItsPlaceWhenCollapsed() {
        val bottom = Phone.size.height
        Phone.drag(window.center, PointPx(window.center.x, bottom - 5f), steps = 30)
        awaitTrue("nằm sát mép dưới") { window.bottom == bottom }
        val place = window
        Phone.tap(expander)
        awaitTrue("bảng mở rộng dịch lên cho vừa") { !isOneLine && window.let { it.top < place.top && it.bottom <= bottom } }
        Phone.press("Thu nhỏ")
        awaitTrue("về lại $place") { window == place }
    }

    @Test fun aSlowDragFollowsTheFinger() {
        cover(PointPx(Phone.size.width / 2f, Phone.size.height / 2f))
        val from = window; val finger = from.center
        // Mỗi lần nhích chưa tới một pixel, như khi người dùng chỉnh vị trí từng chút.
        Phone.drag(finger, PointPx(finger.x + 120, finger.y + 60), steps = 200)
        val moved = window
        assertEquals("quãng đường ngang", 120f, (moved.left - from.left).toFloat(), 8f)
        assertEquals("quãng đường dọc", 60f, (moved.top - from.top).toFloat(), 8f)
    }

    /** Ảnh chụp có thể còn hiện cửa sổ ở chỗ cũ, hay còn to như cũ, thêm vài khung hình. Mọi chỗ vừa rời đi trong lúc đó vẫn phải được báo. */
    private fun reportsWhatItJustLeftDuring(action: () -> Unit) {
        val said = ArrayList<Pair<Long, List<RectPx>>>()
        val done = AtomicBoolean()
        val watcher = thread { while (!done.get()) { said += SystemClock.elapsedRealtime() to overlay.hiddenAreas(); SystemClock.sleep(10) } }
        action()
        done.set(true)
        watcher.join()
        for ((at, areas) in said) {
            val lately = said.filter { it.first in at - 100..at }.mapNotNull { it.second.firstOrNull() }.toSet()
            assertTrue("chỉ báo $areas, thiếu ${lately - areas.toSet()}", areas.containsAll(lately))
        }
    }

    @Test fun reportsEveryPlaceItWasJustDraggedFrom() = reportsWhatItJustLeftDuring { Phone.drag(window.center, middle, steps = 30) }

    @Test fun reportsTheOpenPanelForAMomentAfterItCollapsed() {
        Phone.tap(expander)
        awaitTrue("mở rộng") { !isOneLine }
        reportsWhatItJustLeftDuring {
            Phone.press("Thu nhỏ")
            awaitTrue("thu nhỏ") { isOneLine }
        }
    }

    /**
     * Khi cửa sổ vừa hiện trên màn hình khác cỡ rồi được dời ngay, Android có lúc gửi muộn vị trí trước khi dời. Tin vị trí đó thì
     * app bỏ qua chữ không hề bị che, và không biết chỗ nào đang bị che thật.
     */
    @Test fun knowsWhereItIsAfterTheScreenChangedSize() {
        for ((long, short) in listOf(1280 to 720, 2400 to 1080, 1920 to 1080, 1280 to 720)) {
            rig.probeAt(long, short)
            awaitTrue("cửa sổ nổi hiện") { overlay.isShown }
            // Vị trí cũ tới sau khi dời khoảng một phần mười giây.
            SystemClock.sleep(2_000)
            val said = overlay.hiddenAreas()
            assertTrue("Ở $long x $short app nói cửa sổ ở $said, hệ thống thấy: ${Phone.topWindows()}", said.size == 1 && Phone.showsOverlayAt(said[0]))
        }
    }

    /** Tên trạng thái dài ngắn khác nhau. Nếu nút dừng khẩn cấp xê dịch theo nó thì người dùng sẽ bấm trượt xuống game. */
    @Test fun theStopButtonStaysPutWhileTheTextChanges() {
        val places = listOf(Scene.CASTLE, Scene.BATTLE, Scene.STRANGE).associateWith { scene ->
            Simulator.start(scene) { putLong("battleMs", 600_000) }
            await("cửa sổ nổi nói thấy ${scene.expected}", 30) { Phone.find("Thấy: ${scene.expected.label}") }
            await("nút dừng khẩn cấp") { Phone.find(FarmCommand.EMERGENCY_STOP.label) }.area
        }
        assertEquals("$places", 1, places.values.toSet().size)
    }

    /** Lúc cần dừng khẩn cấp thì không chờ ngón tay nhấc lên. */
    @Test fun emergencyStopActsAsSoonAsItIsTouched() {
        val finger = Phone.press(await("nút dừng khẩn cấp") { Phone.find(FarmCommand.EMERGENCY_STOP.label) }.area.center)
        try {
            awaitTrue("dừng khi ngón tay còn đặt", 3) { rig.ui.mode == RunMode.NONE && rig.app.capture.geometry.value == null }
        } finally {
            finger.lift()
        }
    }

    /** Bàn tay còn lại đang tì lên game thì vẫn phải bấm được nút trong cửa sổ nổi. */
    @Test fun aSecondFingerReachesItWhileAnotherRestsOnTheGame() {
        val screen = Phone.size
        val fingers = Phone.pressWhileResting(PointPx(screen.width * 0.7f, screen.height * 0.8f), expander)
        SystemClock.sleep(100)
        fingers.lift()
        awaitTrue("ngón thứ hai mở được cửa sổ nổi") { !overlay.collapsed }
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
        cover(middle)
        assertEquals("phải dời trước rồi mới chạm", GestureResult.REFUSED, touchTheMiddle())
        awaitTrue("cửa sổ nổi tránh ra") { !window.contains(middle) }
        assertEquals(GestureResult.DONE, touchTheMiddle())
        awaitTrue("cú chạm tới được game") { Simulator.journal.touches == 1 }
    }

    private val middle: PointPx get() = rig.app.capture.geometry.value!!.frame.let { PointPx(it.width / 2f, it.height / 2f) }

    /** App chạm vào giữa màn hình game. [polite] là chờ người dùng bấm xong trong cửa sổ nổi, như app thật vẫn làm. */
    private fun touchTheMiddle(polite: Boolean = true): GestureResult = perform(Gesture.Tap(middle), if (polite) overlay else unaware) { true }

    /** Như cửa sổ nổi thật, nhưng app không biết là người dùng đang bấm trong đó. */
    private val unaware: OwnWindow get() = object : OwnWindow by overlay { override val isInUse get() = false }

    private fun perform(gesture: Gesture, window: OwnWindow, stillRight: suspend () -> Boolean): GestureResult =
        runBlocking { GestureDispatcher({ rig.app.capture.geometry.value }, window).perform(gesture, stillRight) }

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

    /** Từ Android 15, cú chạm của app không phải lúc nào cũng cắt ngang cú nhấn của người dùng; khi đó nó chỉ xong lúc họ nhấc tay. */
    @Test fun aPressCutShortByTheAppStillCounts() {
        val finger = Phone.press(expander)
        assertTrue("ngón tay đặt trên cửa sổ nổi", overlay.isInUse)
        touchTheMiddle(polite = false)
        finger.lift()
        awaitTrue("cú nhấn vẫn mở được cửa sổ nổi") { !overlay.collapsed }
    }

    /**
     * Ngón tay do phần mềm đặt, như khi điều khiển điện thoại từ máy tính, không làm Android hủy cử chỉ đang chạy của app, nên app phải
     * tự rút tay. Nếu nó đặt xuống sau lần app nhìn lại thì app không kịp biết và nhấc tay tại chỗ. Cách nào thì Android cũng có lúc
     * chuyển phần sau của cử chỉ đó cho cửa sổ nổi.
     */
    private fun pressWhileTheAppTouches(gesture: Gesture) {
        for (noticed in listOf(true, false)) {
            val pressed = expander
            var finger: Phone.Finger? = null
            val result = perform(gesture, if (noticed) overlay else unaware) { finger = Phone.pressIfAccepted(pressed); true }
            val during = finger
            // Android 16 từ chối hẳn ngón tay này trong lúc app đang chạm, nên phải nhấn lại khi app đã nhấc tay.
            if (during == null) assertTrue("Android ${Build.VERSION.SDK_INT} phải nhận ngón tay này", Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA)
            assertEquals("app ${if (noticed) "thấy" else "không thấy"} người dùng đang bấm", if (noticed && during != null) GestureResult.REFUSED else GestureResult.DONE, result)
            (during ?: Phone.press(pressed)).lift()
            awaitTrue("cú nhấn ở $pressed vẫn mở được cửa sổ nổi khi app ${if (noticed) "rút tay về" else "nhấc tay tại chỗ"}") { !overlay.collapsed }
            assertTrue("cửa sổ nổi bị kéo tới $window", window.contains(pressed))
            Phone.press("Thu nhỏ")
            awaitTrue("thu nhỏ lại") { overlay.isAside && isOneLine }
        }
    }

    @Test fun theAppsOwnFingerNeitherDragsItNorSpoilsThePress() = pressWhileTheAppTouches(Gesture.Tap(middle))

    /** Dẫn hero bằng một ngón, gọi quân bằng ngón kia. Android tách riêng một ngón cho cửa sổ nổi và sửa cả thời điểm đặt xuống của nó. */
    @Test fun twoFingersOfTheAppNeitherDragItNorSpoilThePress() =
        pressWhileTheAppTouches(Gesture.Combat(HeroMove(middle, PointPx(middle.x * 1.2f, middle.y * 0.8f), 1_000), PointPx(middle.x * 1.5f, middle.y * 1.8f)))

    /**
     * Ngón tay thật chạm xuống giữa lúc app đang đặt tay lên một nút của game: nút đó không được bấm, còn cú nhấn của người dùng thì có.
     * Tới Android 15, hệ thống tự hủy cử chỉ của app; từ Android 16, app phải tự rút tay.
     */
    @Test fun aRealFingerTakesOverFromTheApp() {
        val button = await("nút vào trận được nhận ra", 30) { rig.ui.probe?.observation?.takeIf { it.screen == ScreenKind.MAIN_MENU }?.find(UiElement.BATTLE_BUTTON) }
        val pressed = expander
        TouchPanel().use { panel ->
            val result = perform(Gesture.Tap(button.center), overlay) {
                panel.press(pressed)
                awaitTrue("ngón tay thật đặt trên cửa sổ nổi", 2) { overlay.isInUse }
                true
            }
            panel.lift()
            assertEquals(GestureResult.REFUSED, result)
        }
        awaitTrue("cú nhấn của người dùng mở cửa sổ nổi") { !overlay.collapsed }
        assertEquals("nút của game không được bấm", Scene.CASTLE, Simulator.journal.scene)
    }

    @Test fun whatItCoversIsNotRecognisedUntilItMovesBack() {
        val button = await("nút vào trận được nhận ra", 30) { rig.ui.probe?.observation?.takeIf { it.screen == ScreenKind.MAIN_MENU }?.find(UiElement.BATTLE_BUTTON) }
        cover(rig.app.capture.geometry.value!!.toDisplay(button.center))
        assertFalse("người dùng vừa kéo tới đây thì chưa được giật lại", overlay.stepAside() || overlay.isAside)
        await("một lượt nhìn không thấy nút đang bị che", 30) { rig.ui.probe?.observation?.takeIf { it.find(UiElement.BATTLE_BUTTON) == null } }
        awaitTrue("cửa sổ nổi tự về chỗ ban đầu", 30) { overlay.isAside }
        await("nút vào trận được nhận ra trở lại", 30) { rig.ui.probe?.observation?.find(UiElement.BATTLE_BUTTON) }
    }
}
