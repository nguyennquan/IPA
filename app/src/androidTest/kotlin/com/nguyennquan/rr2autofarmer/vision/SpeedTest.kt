package com.nguyennquan.rr2autofarmer.vision

import android.os.SystemClock
import com.nguyennquan.rr2autofarmer.automation.FarmCommand
import com.nguyennquan.rr2autofarmer.automation.GameState
import com.nguyennquan.rr2autofarmer.automation.ObservationRequest
import com.nguyennquan.rr2autofarmer.automation.RunMode
import com.nguyennquan.rr2autofarmer.core.RectPx
import com.nguyennquan.rr2autofarmer.ocr.TextLine
import com.nguyennquan.rr2autofarmer.ocr.TextReader
import com.nguyennquan.rr2autofarmer.testing.Evidence
import com.nguyennquan.rr2autofarmer.testing.FarmRig
import com.nguyennquan.rr2autofarmer.testing.Phone
import com.nguyennquan.rr2autofarmer.testing.Scene
import com.nguyennquan.rr2autofarmer.testing.Simulator
import com.nguyennquan.rr2autofarmer.testing.awaitTrue
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** Từng chặng của một lượt nhìn mất bao lâu trên máy này, để biết chặng nào chậm khi app không theo kịp game. */
class SpeedTest {
    @get:Rule val rig = FarmRig()

    private class Look(val copy: Long, val read: Long, val understand: Long, val device: Long, val main: Long) {
        val total get() = copy + read + understand
    }

    @Test fun everyStageOfALook() {
        rig.start(FarmCommand.PROBE)
        rig.run(FarmCommand.STOP)
        awaitTrue("ngừng nhận diện mà vẫn ghi hình") { rig.ui.mode == RunMode.NONE && rig.app.capture.geometry.value != null }
        val assets = runBlocking { rig.app.recognition.assets() }
        val report = ArrayList<String>()
        for ((scene, frameMs) in listOf(Scene.CASTLE to 0L, Scene.CASTLE to 50L, Scene.OPPONENT to 50L, Scene.BATTLE to 50L)) {
            Simulator.start(scene) { putLong("frameMs", frameMs); putLong("battleMs", 600_000); putFloat("damagePerSecond", 0f) }
            SystemClock.sleep(2_000)
            var words: List<TextLine> = emptyList()
            ImageRecognitionEngine(TextReader { _, _ -> words }, assets.icons, assets.digits).use { engine ->
                var seen = ScreenKind.UNKNOWN
                val looks = List(LOOKS) {
                    val start = SystemClock.elapsedRealtime(); var copied = 0L; var read = 0L; var understood = 0L
                    runBlocking {
                        rig.app.capture.withFrame(rig.app.now()) { frame ->
                            copied = SystemClock.elapsedRealtime()
                            words = rig.app.text.read(frame.rgb, RectPx(0, 0, frame.size.width, frame.size.height))
                            read = SystemClock.elapsedRealtime()
                            seen = engine.recognize(frame, ObservationRequest(GameState.IDLE, NumberField.entries.toSet())).screen
                            understood = SystemClock.elapsedRealtime()
                        }
                    }
                    Look(copied - start, read - copied, understood - read, took { rig.app.device.status() }, took { Phone.onMain { } })
                }
                assertEquals(scene.expected, seen)
                fun typical(stage: (Look) -> Long) = looks.map(stage).sorted()[LOOKS / 2]
                report += "$scene, nghỉ $frameMs ms giữa hai lần vẽ: cả lượt ${typical { it.total }} ms, chậm nhất ${looks.maxOf { it.total }} ms " +
                    "(chép khung hình ${typical { it.copy }}, đọc chữ ${typical { it.read }}, tìm icon và so số ${typical { it.understand }}); " +
                    "hỏi tình trạng máy ${typical { it.device }} ms, main thread trả lời sau ${typical { it.main }} ms"
            }
        }
        Evidence.write("toc-do.txt", report.joinToString("\n"))
    }

    private fun took(work: () -> Unit): Long {
        val start = SystemClock.elapsedRealtime()
        work()
        return SystemClock.elapsedRealtime() - start
    }

    private companion object {
        const val LOOKS = 15
    }
}
