package com.nguyennquan.rr2autofarmer.capture

import com.nguyennquan.rr2autofarmer.automation.FarmCommand
import com.nguyennquan.rr2autofarmer.automation.RunMode
import com.nguyennquan.rr2autofarmer.testing.FarmRig
import com.nguyennquan.rr2autofarmer.testing.Phone
import com.nguyennquan.rr2autofarmer.testing.Simulator
import com.nguyennquan.rr2autofarmer.testing.awaitTrue
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** Xin quyền ghi màn hình, theo kịp khi máy xoay hoặc đổi độ phân giải, và trả quyền khi xong. */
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

    @Test fun followsRotationAndResolution() {
        rig.start(FarmCommand.PROBE)
        // App tự đưa game ra trước ngay trước lượt nhận diện đầu tiên, nên phải đợi xong việc đó rồi mới mở màn hình khác.
        awaitTrue("lượt nhận diện đầu tiên", 30) { rig.ui.probe != null }
        // App này xoay tự do nên dùng nó để xoay; game luôn nằm ngang.
        Phone.open(Phone.context.packageName)
        repeat(3) {
            for (upright in listOf(true, false)) {
                Phone.hold(upright)
                awaitFrames(landscape = !upright)
            }
        }
        Phone.open(Simulator.PACKAGE)
        for ((long, short) in listOf(1280 to 720, 2400 to 1080)) {
            Phone.resize(long, short)
            awaitFrames(landscape = true)
        }
        assertEquals(RunMode.PROBE, rig.ui.mode)
    }

    /** Khung hình mới, đúng hướng và đúng cỡ của màn hình lúc này. */
    private fun awaitFrames(landscape: Boolean) {
        val since = rig.app.now()
        awaitTrue("khung hình mới ${if (landscape) "ngang" else "dọc"} đúng cỡ ${Phone.size}", 30) {
            val seen = rig.ui.probe?.observation ?: return@awaitTrue false
            seen.timeMs > since && (Phone.size.width > Phone.size.height) == landscape && seen.size == CaptureGeometry.fit(Phone.size).frame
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
