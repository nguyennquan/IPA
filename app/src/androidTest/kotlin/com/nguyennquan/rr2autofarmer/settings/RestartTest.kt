package com.nguyennquan.rr2autofarmer.settings

import android.os.Process
import com.nguyennquan.rr2autofarmer.app.container
import com.nguyennquan.rr2autofarmer.automation.FarmCommand
import com.nguyennquan.rr2autofarmer.automation.GameState
import com.nguyennquan.rr2autofarmer.automation.RunMode
import com.nguyennquan.rr2autofarmer.calibration.CalibrationCodec
import com.nguyennquan.rr2autofarmer.calibration.CalibrationRegion
import com.nguyennquan.rr2autofarmer.core.FrameSize
import com.nguyennquan.rr2autofarmer.core.RelativeRect
import com.nguyennquan.rr2autofarmer.testing.Phone
import com.nguyennquan.rr2autofarmer.testing.Simulator
import com.nguyennquan.rr2autofarmer.testing.await
import com.nguyennquan.rr2autofarmer.testing.awaitTrue
import com.nguyennquan.rr2autofarmer.testing.situation
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Cài đặt, bộ căn chỉnh, lịch sử phiên và nhật ký còn nguyên sau khi app bị tắt hẳn.
 *
 * Chạy hai lần trong hai tiến trình: `-e restart write` rồi `-e restart read`. Không có tham số thì bỏ qua.
 */
class RestartTest {
    private val app get() = Phone.context.container
    private val note = File(Phone.context.filesDir, "restart-test.txt")

    private fun stored(): List<String> = runBlocking {
        val session = app.history.latest(1).first().single()
        val profile = checkNotNull(app.calibration.active()) { "Không còn bộ căn chỉnh đang dùng" }
        listOf(SettingsCodec.encode(app.settings.current()), "$session", CalibrationCodec.encode(profile), "${app.log.latest(1_000).first().count { it.message == MARK }}")
    }

    @Test fun writes() {
        assumeTrue(Phone.argument("restart") == "write")
        Phone.wake()
        Phone.allowAccessibility()
        Simulator.start()
        runBlocking {
            app.settings.update { FarmSettings(maximumDefenseCup = 321, chestOrder = ChestOrder.entries.last(), captureIntervalMs = 700, overlayOpacityPercent = 60) }
            app.calibration.save(app.calibration.create("Trước khi tắt", FrameSize(1920, 1080)).withRegion(CalibrationRegion.GOLD, listOf(RelativeRect(0.1f, 0.2f, 0.3f, 0.4f))))
        }
        app.log.info(MARK)
        Phone.open(Phone.context.packageName)
        Phone.onMain { app.sessions.run(FarmCommand.START) }
        Phone.answerCapture(allow = true)
        try {
            awaitTrue("phiên chạy thử tới lâu đài", 60) { app.sessions.ui.value.engine.state == GameState.CHECK_RESOURCES || app.sessions.ui.value.stats.initialPearls != null }
        } catch (e: AssertionError) {
            throw AssertionError("${e.message}\n${app.situation()}", e)
        }
        Phone.onMain { app.sessions.run(FarmCommand.CLOSE) }
        awaitTrue("phiên kết thúc", 20) { app.sessions.ui.value.mode == RunMode.NONE }
        val lines = await("phiên và nhật ký được lưu", 15) { stored().takeIf { "Đang chạy" !in it[1] && it[3] != "0" } }
        note.writeText((listOf("${Process.myPid()}") + lines).joinToString(SEPARATOR))
    }

    @Test fun readsBack() {
        assumeTrue(Phone.argument("restart") == "read")
        val (pid, settings, session, profile, marks) = note.readText().split(SEPARATOR)
        val now = stored()
        assertNotEquals("phải là tiến trình khác", pid, "${Process.myPid()}")
        assertEquals("cài đặt", settings, now[0]); assertEquals("phiên cuối", session, now[1])
        assertEquals("bộ căn chỉnh", profile, now[2]); assertEquals("nhật ký", marks, now[3])
        runBlocking {
            app.calibration.delete(checkNotNull(app.calibration.active()))
            app.settings.update { FarmSettings() }
        }
        note.delete()
    }

    private companion object {
        const val MARK = "Dòng đánh dấu của RestartTest"
        const val SEPARATOR = "\n---\n"
    }
}
