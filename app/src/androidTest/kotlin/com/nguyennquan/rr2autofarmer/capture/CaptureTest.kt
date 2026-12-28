package com.nguyennquan.rr2autofarmer.capture

import com.nguyennquan.rr2autofarmer.automation.FarmCommand
import com.nguyennquan.rr2autofarmer.automation.RunMode
import com.nguyennquan.rr2autofarmer.testing.FarmRig
import com.nguyennquan.rr2autofarmer.testing.Phone
import com.nguyennquan.rr2autofarmer.testing.Simulator
import com.nguyennquan.rr2autofarmer.testing.awaitTrue
import com.nguyennquan.rr2autofarmer.vision.ScreenKind
import com.nguyennquan.rr2autofarmer.vision.ScreenObservation
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import kotlin.math.abs

/** Xin quyền ghi màn hình, vẫn thấy đúng game khi máy xoay hoặc đổi độ phân giải, và trả quyền khi xong. */
class CaptureTest {
    @get:Rule val rig = FarmRig()

    @After fun restore() = Phone.restoreDisplay()

    @Test fun refusingTheCaptureStartsNothing() {
        rig.run(FarmCommand.START)
        Phone.answerCapture(allow = false)
        awaitTrue("app giải thích vì sao không chạy") { rig.ui.notice != null }
        assertEquals(RunMode.NONE, rig.ui.mode); assertNull(rig.app.capture.geometry.value)
        assertEquals(0, rig.touchesDuring(3))
    }

    /** Như người dùng thật: bấm Bắt đầu lúc cầm máy dọc, rồi game mở ra và tự xoay ngang. */
    @Test fun seesTheGameThatTurnsThePhone() {
        Phone.open(Phone.context.packageName)
        Phone.hold(upright = true)
        rig.start(FarmCommand.PROBE)
        awaitCastle()
    }

    @Test fun followsRotationAndResolution() {
        rig.start(FarmCommand.PROBE)
        // App tự đưa game ra trước ngay trước lượt nhận diện đầu tiên, nên phải đợi xong việc đó rồi mới mở màn hình khác.
        awaitCastle()
        // App này xoay tự do nên dùng nó để xoay; game luôn nằm ngang.
        Phone.open(Phone.context.packageName)
        repeat(3) {
            for (upright in listOf(true, false)) {
                Phone.hold(upright)
                awaitLook("khung hình ${if (upright) "dọc" else "ngang"}")
            }
        }
        Phone.open(Simulator.PACKAGE)
        for ((long, short) in listOf(1280 to 720, 2400 to 1080)) {
            Phone.resize(long, short)
            awaitCastle()
        }
        assertEquals(RunMode.PROBE, rig.ui.mode)
    }

    /** Thấy khung hình thôi chưa đủ: hình trong đó phải đúng chỗ và đúng tỷ lệ thì mới nhận ra được game. */
    private fun awaitCastle() = awaitLook("lâu đài") { it.screen == ScreenKind.MAIN_MENU }

    /** Một lượt nhìn mới, cùng hình dạng với màn hình lúc này. */
    private fun awaitLook(what: String, check: (ScreenObservation) -> Boolean = { true }) {
        val since = rig.app.now()
        awaitTrue("$what trên màn hình ${Phone.size}", 30) {
            val seen = rig.ui.probe?.observation ?: return@awaitTrue false
            val screen = Phone.size
            seen.timeMs > since && abs(seen.size.width.toFloat() / seen.size.height - screen.width.toFloat() / screen.height) < 0.01f && check(seen)
        }
    }

    @Test fun closingGivesTheCaptureBack() {
        rig.start(FarmCommand.PROBE)
        assertNotNull(rig.app.capture.geometry.value)
        assertTrue("hệ thống đang ghi cho app", Phone.context.packageName in Phone.shell("dumpsys media_projection"))
        rig.run(FarmCommand.CLOSE)
        awaitTrue("hệ thống không còn ghi cho app") { Phone.context.packageName !in Phone.shell("dumpsys media_projection") }
        awaitTrue("dịch vụ chạy nền đã tắt") { "FarmForegroundService" !in Phone.shell("dumpsys activity services ${Phone.context.packageName}") }
    }
}
