package com.nguyennquan.rr2autofarmer.accessibility

import android.os.SystemClock
import com.nguyennquan.rr2autofarmer.automation.FarmCommand
import com.nguyennquan.rr2autofarmer.automation.Gesture
import com.nguyennquan.rr2autofarmer.automation.HeroMove
import com.nguyennquan.rr2autofarmer.core.PointPx
import com.nguyennquan.rr2autofarmer.testing.Evidence
import com.nguyennquan.rr2autofarmer.testing.FarmRig
import com.nguyennquan.rr2autofarmer.testing.Phone
import com.nguyennquan.rr2autofarmer.testing.Scene
import com.nguyennquan.rr2autofarmer.testing.Simulator
import com.nguyennquan.rr2autofarmer.testing.awaitTrue
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import kotlin.math.hypot

/** Cú chạm phải rơi đúng chỗ bộ nhận diện chỉ, kể cả khi khung hình nhỏ hơn màn hình thật. */
class GestureTest {
    @get:Rule val rig = FarmRig()

    private val hand by lazy { GestureDispatcher({ rig.app.capture.geometry.value }, rig.app.overlay::makeWay) }

    @After fun restore() = Phone.restoreDisplay()

    /** Lần đầu có thể chỉ mới dời cửa sổ nổi; khi đó chưa ngón tay nào được phép chạm xuống. */
    private fun send(gesture: Gesture, fingers: Int) {
        val before = Simulator.journal.touches
        awaitTrue("cử chỉ $gesture được gửi", 15) {
            runBlocking { hand.perform(gesture) }.also { sent ->
                if (!sent) {
                    SystemClock.sleep(500)
                    assertEquals("cử chỉ bị báo là chưa gửi mà màn hình đã nhận chạm", before, Simulator.journal.touches)
                }
            }
        }
        // Game nhận sự kiện chạm sau khi hệ thống báo gửi xong, máy càng chậm thì càng lâu.
        awaitTouch("trình mô phỏng nhận đủ $fingers ngón của $gesture trên màn hình ${Phone.size}") { Simulator.journal.touches >= before + fingers }
        SystemClock.sleep(300)
        assertEquals("số ngón tay chạm xuống", before + fingers, Simulator.journal.touches)
    }

    private fun awaitTouch(what: String, check: () -> Boolean) {
        try {
            awaitTrue(what, check = check)
        } catch (e: AssertionError) {
            throw AssertionError("${e.message}\nHệ thống chạm của máy:\n${Phone.touchSystem()}", e)
        }
    }

    /** Sau khi đổi cỡ màn hình, hệ thống có thể chưa đưa cú chạm nào tới cửa sổ. Ngón tay của chính test cho biết lúc nào được. */
    private fun openTouchpad(long: Int, short: Int) {
        Simulator.start(Scene.TOUCHPAD)
        awaitTrue("cửa sổ trò chơi phủ kín $long x $short") { Phone.frontWindow()?.let { it.width() == long && it.height() == short } == true }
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
            openTouchpad(long, short)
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

    @Test fun aCombatGestureHoldsOneFingerWhileOthersTap() {
        rig.start(FarmCommand.PROBE)
        Simulator.start(Scene.TOUCHPAD)
        val frame = rig.app.capture.geometry.value!!.frame
        fun at(x: Float, y: Float) = PointPx(frame.width * x, frame.height * y)
        send(Gesture.Combat(HeroMove(at(0.7f, 0.3f), 900), listOf(at(0.3f, 0.8f), at(0.6f, 0.8f), at(0.9f, 0.8f))), fingers = 4)
    }

    @Test fun nothingIsSentWithoutTheService() {
        rig.start(FarmCommand.PROBE)
        Simulator.start(Scene.TOUCHPAD)
        Phone.forbidAccessibility()
        assertFalse(runBlocking { hand.perform(Gesture.Tap(PointPx(200f, 200f))) })
        assertEquals(0, Simulator.journal.touches)
    }
}
