package com.nguyennquan.rr2autofarmer.accessibility

import android.os.SystemClock
import com.nguyennquan.rr2autofarmer.automation.FarmCommand
import com.nguyennquan.rr2autofarmer.automation.Gesture
import com.nguyennquan.rr2autofarmer.automation.GestureResult
import com.nguyennquan.rr2autofarmer.automation.HeroMove
import com.nguyennquan.rr2autofarmer.core.PointPx
import com.nguyennquan.rr2autofarmer.testing.Evidence
import com.nguyennquan.rr2autofarmer.testing.FarmRig
import com.nguyennquan.rr2autofarmer.testing.Phone
import com.nguyennquan.rr2autofarmer.testing.Scene
import com.nguyennquan.rr2autofarmer.testing.Simulator
import com.nguyennquan.rr2autofarmer.testing.await
import com.nguyennquan.rr2autofarmer.testing.awaitTrue
import com.nguyennquan.rr2autofarmer.vision.UiElement
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import kotlin.math.hypot

/** Cú chạm phải rơi đúng chỗ bộ nhận diện chỉ, kể cả khi khung hình nhỏ hơn màn hình thật. */
class GestureTest {
    @get:Rule val rig = FarmRig()

    private val hand by lazy { GestureDispatcher({ rig.app.capture.geometry.value }, rig.app.overlay) }

    @After fun restore() = Phone.restoreDisplay()

    /** Lần đầu có thể chỉ mới dời cửa sổ nổi; khi đó chưa ngón tay nào được phép chạm xuống. */
    private fun send(gesture: Gesture, fingers: Int, stillRight: Boolean = true) {
        val before = Simulator.journal.touches
        val expected = if (stillRight) GestureResult.DONE else GestureResult.WITHDRAWN
        awaitTrue("cử chỉ $gesture được gửi", 15) {
            val result = runBlocking { hand.perform(gesture) { stillRight } }
            if (result == GestureResult.REFUSED) {
                SystemClock.sleep(500)
                assertEquals("cử chỉ bị báo là chưa gửi mà màn hình đã nhận chạm", before, Simulator.journal.touches)
            } else {
                assertEquals(expected, result)
            }
            result == expected
        }
        // Game nhận sự kiện chạm sau khi hệ thống báo gửi xong, máy càng chậm thì càng lâu.
        awaitTouch("trình mô phỏng nhận đủ $fingers ngón của $gesture trên màn hình ${Phone.size}, trước đó đã nhận $before") { Simulator.journal.touches >= before + fingers }
        SystemClock.sleep(300)
        assertEquals("số ngón tay chạm xuống", before + fingers, Simulator.journal.touches)
    }

    /** Cú chạm không tới thì ghi lại tình trạng máy ngay lúc đó, vì chờ hết giờ thì mọi thứ đã đổi. */
    private fun awaitTouch(what: String, check: () -> Boolean) {
        val soon = SystemClock.elapsedRealtime() + 1_500L * Phone.patience
        while (SystemClock.elapsedRealtime() < soon) if (check()) return else SystemClock.sleep(50)
        val then = "Lúc đó: ${Phone.describe()}\n${Phone.touchSystem()}"
        try {
            awaitTrue(what, check = check)
        } catch (e: AssertionError) {
            throw AssertionError("${e.message}\nTrình mô phỏng đã nhận: ${Simulator.journal.points}\n$then", e)
        }
    }

    /**
     * Trò chơi phủ kín màn hình và đã nhận được cú chạm. Sau khi đổi cỡ màn hình, hệ thống còn đổi cấu hình thêm vài lần, mỗi lần
     * lại phủ một lớp chuyển cảnh và bỏ mọi cú chạm rơi vào đó; ngón tay của chính test cho biết lúc nào được. Khi chạm sát mép
     * ([barsMatter]) thì phải chờ cả các thanh của hệ thống ẩn đi.
     */
    private fun openTouchpad(barsMatter: Boolean = true) {
        Phone.awaitSteadyDisplay()
        Simulator.start(Scene.TOUCHPAD)
        val (long, short) = Phone.size.let { maxOf(it.width, it.height) to minOf(it.width, it.height) }
        awaitTrue("cửa sổ trò chơi phủ kín $long x $short") { Phone.frontCovers(long, short) && !Phone.isChangingScenes() }
        if (barsMatter) awaitTrue("các thanh của hệ thống ẩn đi") { !Phone.showsSystemBars() }
        awaitTouch("cú chạm của test tới được trình mô phỏng ở $long x $short") {
            Phone.touch(PointPx(long / 2f, short / 2f))
            SystemClock.sleep(200)
            Simulator.journal.touches > 0
        }
        Simulator.start(Scene.TOUCHPAD)
    }

    @Test fun tapsLandWhereTheyAreAimed() {
        rig.start(FarmCommand.PROBE)
        val lines = ArrayList<String>(); var worst = 0.0
        for ((long, short) in listOf(1280 to 720, 2400 to 1080, 2560 to 1440)) {
            Phone.resize(long, short)
            openTouchpad()
            awaitTrue("ghi hình theo cỡ mới") { rig.app.capture.geometry.value?.display?.width == long }
            val geometry = rig.app.capture.geometry.value!!
            val aims = listOf(0.06f, 0.5f, 0.94f).flatMap { x -> listOf(0.08f, 0.5f, 0.92f).map { y -> PointPx(geometry.frame.width * x, geometry.frame.height * y) } }
            for (aim in aims) send(Gesture.Tap(aim), fingers = 1)
            val landed = Simulator.journal.points
            assertEquals(aims.size, landed.size)
            val off = aims.map(geometry::toDisplay).zip(landed) { a, b -> hypot((a.x - b.x).toDouble(), (a.y - b.y).toDouble()) }.max()
            worst = maxOf(worst, off)
            lines += "${long}x$short, khung hình ${geometry.frame.width}x${geometry.frame.height}: lệch nhiều nhất ${"%.2f".format(off)} pixel"
        }
        Evidence.write("do-chinh-xac-cham.txt", lines.joinToString("\n"))
        assertTrue("lệch $worst pixel", worst < 2.0)
    }

    /** Ngón dẫn hero kéo từ cạnh hero ra rồi giữ ở đó, trong lúc ngón kia chạm một ô quân và nhấc lên trước. */
    @Test fun aCombatGestureDragsOneFingerWhileAnotherTaps() {
        rig.start(FarmCommand.PROBE)
        openTouchpad(barsMatter = false)
        val geometry = rig.app.capture.geometry.value!!
        fun at(x: Float, y: Float) = PointPx(geometry.frame.width * x, geometry.frame.height * y)
        val start = at(0.55f, 0.42f); val end = at(0.65f, 0.3f); val slot = at(0.3f, 0.8f)
        send(Gesture.Combat(HeroMove(start, end, 900), slot), fingers = 2)
        awaitTrue("cả hai ngón đã nhấc") { Simulator.journal.lifts.size == 2 }
        val seen = Simulator.journal
        fun off(aims: List<PointPx>, landed: List<PointPx>) = aims.map(geometry::toDisplay).zip(landed) { a, b -> hypot(a.x - b.x, a.y - b.y) }.max()
        assertTrue("đặt xuống ở ${seen.points}", off(listOf(start, slot), seen.points) < 2)
        assertTrue("nhấc lên ở ${seen.lifts}", off(listOf(slot, end), seen.lifts) < 2)
    }

    /** Màn hình đổi sau khi ngón tay đã đặt xuống: nút dưới ngón tay không được kích hoạt. */
    @Test fun aWithdrawnTapPressesNothing() {
        rig.start(FarmCommand.PROBE)
        val button = await("nút vào trận được nhận ra", 30) { rig.ui.probe?.observation?.find(UiElement.BATTLE_BUTTON) }.center
        send(Gesture.Tap(button), fingers = 1, stillRight = false)
        assertEquals("nút đã bị nhấn", Scene.CASTLE, Simulator.journal.scene)
        send(Gesture.Tap(button), fingers = 1)
        awaitTrue("nhấc tay tại chỗ thì nút được nhấn") { Simulator.journal.scene != Scene.CASTLE }
    }

    /**
     * Người dùng tắt Trợ năng đúng lúc app gửi cử chỉ: hệ thống đã gỡ dịch vụ mà app chưa được báo. Android 11 khi đó không trả lời
     * mà ném lỗi của chính nó sang app. Giữ main thread bận thì app đứng yên trong khoảnh khắc ấy.
     */
    @Test fun aGestureSentWhileTheServiceIsBeingRemovedIsRefused() {
        Simulator.start(Scene.TOUCHPAD)
        val service = AccessibilityGestureService.connected.value!!
        val result = Phone.whileTheAppHearsNothing {
            Phone.shell("settings delete secure enabled_accessibility_services")
            awaitTrue("hệ thống gỡ dịch vụ") { "Service[label=" !in Phone.shell("dumpsys accessibility") }
            assertEquals("app chưa được báo", service, AccessibilityGestureService.connected.value)
            runBlocking { service.touch(GesturePlan.of(Gesture.Tap(PointPx(200f, 200f))), Phone.size) { true } }
        }
        assertEquals(GestureResult.REFUSED, result)
        awaitTrue("app được báo là dịch vụ đã tắt") { AccessibilityGestureService.connected.value == null }
        assertEquals(0, Simulator.journal.touches)
    }

    @Test fun nothingIsSentWithoutTheService() {
        rig.start(FarmCommand.PROBE)
        Simulator.start(Scene.TOUCHPAD)
        Phone.forbidAccessibility()
        assertEquals(GestureResult.REFUSED, runBlocking { hand.perform(Gesture.Tap(PointPx(200f, 200f))) { true } })
        assertEquals(0, Simulator.journal.touches)
    }
}
