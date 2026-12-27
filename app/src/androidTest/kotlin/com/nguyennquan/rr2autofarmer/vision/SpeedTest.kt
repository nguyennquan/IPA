package com.nguyennquan.rr2autofarmer.vision

import android.os.Process
import android.os.SystemClock
import com.nguyennquan.rr2autofarmer.automation.FarmCommand
import com.nguyennquan.rr2autofarmer.automation.GameState
import com.nguyennquan.rr2autofarmer.automation.ObservationRequest
import com.nguyennquan.rr2autofarmer.automation.RunMode
import com.nguyennquan.rr2autofarmer.core.GameUiScale
import com.nguyennquan.rr2autofarmer.core.RectPx
import com.nguyennquan.rr2autofarmer.ocr.MlKitTextReader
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
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.opencv.core.Core
import org.opencv.core.Mat
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import java.io.File
import java.util.Locale

/**
 * Từng chặng của một lượt nhìn mất bao lâu trên máy này, để biết chặng nào chậm khi app không theo kịp game.
 * Mỗi số đo gồm thời gian chờ và, trong ngoặc, thời gian CPU mà cả tiến trình đã dùng.
 */
class SpeedTest {
    @get:Rule val rig = FarmRig()
    private val report = ArrayList<String>()

    private class Took(val wall: Long, val cpu: Long) {
        override fun toString() = "$wall ($cpu)"
    }

    @Before fun keepCapturing() {
        rig.start(FarmCommand.PROBE)
        rig.run(FarmCommand.STOP)
        awaitTrue("ngừng nhận diện mà vẫn ghi hình") { rig.ui.mode == RunMode.NONE && rig.app.capture.geometry.value != null }
    }

    @Test fun everyStageOfALook() {
        val assets = runBlocking { rig.app.recognition.assets() }
        val seen = HashMap<Scene, ScreenKind?>()
        try {
            report += machine()
            for (scene in listOf(Scene.CASTLE, Scene.OPPONENT, Scene.BATTLE)) {
                show(scene)
                var words: List<TextLine> = emptyList()
                ImageRecognitionEngine(TextReader { _, _ -> words }, assets.icons, assets.digits).use { engine ->
                    val copy = ArrayList<Took>(); val read = ArrayList<Took>(); val understand = ArrayList<Took>()
                    repeat(LOOKS) {
                        val asked = clock()
                        withFrame { frame ->
                            copy += since(asked)
                            read += took { words = rig.app.text.read(frame.rgb, RectPx(0, 0, frame.size.width, frame.size.height)) }
                            understand += took { seen[scene] = engine.recognize(frame, ObservationRequest(GameState.IDLE, NumberField.entries.toSet())).screen }
                        }
                    }
                    report += "$scene: chép khung hình ${typical(copy)} ms, đọc chữ ${typical(read)} ms, tìm icon và so số ${typical(understand)} ms"
                }
            }
        } finally {
            Evidence.write("toc-do.txt", report.joinToString("\n"))
        }
        assertEquals(seen.keys.associateWith { it.expected }, seen)
    }

    /** Thời gian đọc chữ theo cỡ ảnh, và tốc độ của vài phép xử lý ảnh cơ bản. */
    @Test fun whatThisMachineIsCapableOf() {
        val assets = runBlocking { rig.app.recognition.assets() }
        try {
            // Hộp đối thủ có chữ nhỏ nhất, nên cỡ ảnh nào đọc được nó thì đọc được mọi màn hình khác.
            show(Scene.OPPONENT)
            withFrame { frame ->
                val unit = GameUiScale.pixelsPerUnit(frame.size)
                for (pixelsPerUnit in listOf(1.0, 1.4, 1.8)) {
                    val reader = MlKitTextReader { _, _ -> pixelsPerUnit / unit }
                    var words: List<TextLine> = emptyList()
                    val read = List(LOOKS) { took { words = reader.read(frame.rgb, RectPx(0, 0, frame.size.width, frame.size.height)) } }
                    report += "Đọc chữ ở $pixelsPerUnit pixel cho một đơn vị UI: ${typical(read)} ms, thấy ${words.map { it.text }}"
                }
            }
            show(Scene.CASTLE)
            withFrame { frame ->
                val words = rig.app.text.read(frame.rgb, RectPx(0, 0, frame.size.width, frame.size.height))
                for (threads in listOf(1, 2, 4)) {
                    Core.setNumThreads(threads)
                    val understand = ImageRecognitionEngine(TextReader { _, _ -> words }, assets.icons, assets.digits).use { engine ->
                        List(2 * LOOKS) { took { engine.recognize(frame, ObservationRequest(GameState.IDLE, NumberField.entries.toSet())) } }
                    }
                    report += "$threads luồng: tìm icon và so số ${typical(understand)} ms, chậm nhất ${understand.maxOf { it.wall }} ms"
                }
                report += basics(frame.rgb).entries.joinToString(", ") { (what, cost) -> "$what $cost ms" }
            }
        } finally {
            Evidence.write("toc-do-may.txt", report.joinToString("\n"))
        }
    }

    /** Vài phép tính nhỏ mà bộ nhận diện dùng, để thấy phép nào đắt bất thường trên máy này. */
    private fun basics(rgb: Mat): Map<String, String> {
        val out = Mat(); val pixels = ShortArray(1_000_000) { (it % 251).toShort() }; val weights = ShortArray(1_000_000) { (it % 13 - 6).toShort() }; var sum = 0
        val costs = linkedMapOf<String, () -> Unit>(
            "chuyển cả khung hình sang xám" to { Imgproc.cvtColor(rgb, out, Imgproc.COLOR_RGB2GRAY) },
            "thu nhỏ còn 640x360" to { Imgproc.resize(rgb, out, Size(640.0, 360.0), 0.0, 0.0, Imgproc.INTER_AREA) },
            "một triệu phép nhân cộng bằng Kotlin" to { for (i in pixels.indices) sum += pixels[i] * weights[i] },
        ).mapValues { (_, work) -> String.format(Locale.US, "%.2f", List(LOOKS) { val from = System.nanoTime(); work(); (System.nanoTime() - from) / 1e6 }.sorted()[LOOKS / 2]) }
        out.release()
        check(sum != Int.MIN_VALUE)
        return costs
    }

    private fun show(scene: Scene) {
        Simulator.start(scene) { putLong("battleMs", 600_000); putFloat("damagePerSecond", 0f) }
        SystemClock.sleep(2_000)
    }

    /** App tự ngừng ghi hình sau 10 phút để không, nên thiếu khung hình phải thành lỗi chứ không được bỏ qua. */
    private fun withFrame(work: suspend (Frame) -> Unit) = runBlocking {
        checkNotNull(rig.app.capture.withFrame(rig.app.now()) { work(it) }) { "Không còn khung hình nào, ghi màn hình đã dừng" }
    }

    private fun machine(): String {
        val cpu = File("/proc/cpuinfo").readLines()
        fun value(vararg names: String) = cpu.firstOrNull { line -> names.any(line::startsWith) }?.substringAfter(':')?.trim().orEmpty()
        val features = value("flags", "Features").split(' ').filter { it in INTERESTING }
        val built = Core.getBuildInformation().lines().filter { "Baseline:" in it || "Dispatched" in it }.joinToString(", ") { it.trim().replace(Regex(" +"), " ") }
        return "CPU ${value("model name", "Hardware")}, ${Runtime.getRuntime().availableProcessors()} nhân, có $features; OpenCV ${Core.VERSION}, ${Core.getNumThreads()} luồng, $built"
    }

    private fun clock() = Took(SystemClock.elapsedRealtime(), Process.getElapsedCpuTime())

    private fun since(start: Took) = clock().let { Took(it.wall - start.wall, it.cpu - start.cpu) }

    private inline fun took(work: () -> Unit): Took {
        val start = clock()
        work()
        return since(start)
    }

    private fun typical(times: List<Took>) = times.sortedBy { it.wall }[times.size / 2]

    private companion object {
        const val LOOKS = 5
        val INTERESTING = setOf("ssse3", "sse4_1", "sse4_2", "popcnt", "avx", "f16c", "fma", "avx2", "avx512f", "avx512_vnni", "asimd", "asimdhp", "asimddp", "i8mm")
    }
}
