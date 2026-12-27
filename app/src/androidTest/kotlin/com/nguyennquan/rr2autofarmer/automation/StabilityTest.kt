package com.nguyennquan.rr2autofarmer.automation

import android.os.Debug
import android.os.Process
import android.os.SystemClock
import com.nguyennquan.rr2autofarmer.testing.Evidence
import com.nguyennquan.rr2autofarmer.testing.FarmRig
import com.nguyennquan.rr2autofarmer.testing.Phone
import com.nguyennquan.rr2autofarmer.testing.Scene
import com.nguyennquan.rr2autofarmer.testing.Simulator
import com.nguyennquan.rr2autofarmer.testing.awaitTrue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import java.io.File

/** Farm liên tục trong `-e minutes 30` phút với sự cố xen kẽ, đo bộ nhớ, CPU và xem vòng lặp có bị kẹt không. */
class StabilityTest {
    @get:Rule val rig = FarmRig()

    private class Sample(val second: Long, val totalMb: Double, val javaMb: Double, val nativeMb: Double, val threads: Int, val files: Int, val cpuPercent: Double, val battles: Int)

    private val samples = ArrayList<Sample>()
    /** Thời gian của các lượt nhận diện, lấy cách nhau nửa giây. */
    private val looks = ArrayList<Long>()
    private var cpuAt = 0L
    private var clockAt = 0L

    private fun measure(started: Long) {
        Runtime.getRuntime().gc()
        val memory = Debug.MemoryInfo().also(Debug::getMemoryInfo)
        val runtime = Runtime.getRuntime(); val now = SystemClock.elapsedRealtime(); val cpu = Process.getElapsedCpuTime()
        samples += Sample(
            (now - started) / 1_000, memory.totalPss / 1024.0, (runtime.totalMemory() - runtime.freeMemory()) / 1048576.0, Debug.getNativeHeapAllocatedSize() / 1048576.0,
            File("/proc/self/task").list().orEmpty().size, File("/proc/self/fd").list().orEmpty().size,
            if (clockAt == 0L) 0.0 else 100.0 * (cpu - cpuAt) / (now - clockAt), Simulator.journal.battles,
        )
        cpuAt = cpu; clockAt = now
    }

    /** Số luồng theo tên, bỏ số thứ tự ở cuối tên, để biết luồng nào sinh thêm. */
    private fun threadNames(): Map<String, Int> = File("/proc/self/task").list().orEmpty()
        .mapNotNull { id -> runCatching { File("/proc/self/task/$id/comm").readText().trim() }.getOrNull() }
        .groupingBy { it.replace(Regex("[-:_ ]?[0-9A-F]+(_[0-9A-F]+)?$"), "") }.eachCount()

    /** Mỗi hai phút một sự cố, lần lượt từng loại; app phải tự vượt qua hết. */
    private fun disturb(turn: Int) {
        when (turn % 4) {
            0 -> Simulator.interrupt(Scene.CONNECTION_LOST)
            1 -> Phone.home()
            2 -> Phone.shell("am force-stop ${Simulator.PACKAGE}")
            else -> Simulator.interrupt(Scene.OFFER)
        }
    }

    @Test fun farmsForALongTimeWithoutLeaking() {
        val minutes = Phone.argument("minutes")?.toInt() ?: 0
        assumeTrue("chỉ chạy khi có -e minutes", minutes > 0)
        // Mở lại game tối đa 3 lần mỗi giờ là giới hạn an toàn của app, nên số lần game bị đóng cũng giữ trong mức đó.
        rig.playForReal { copy(maximumRuntimeMinutes = minutes, maximumConsecutiveLosses = 100) }
        Simulator.start(Scene.LOADING) { putInt("food", 900_000) }
        rig.markChests()
        val started = SystemClock.elapsedRealtime()
        rig.start()

        var turn = 0; var nextTrouble = started + 120_000; var nextSample = started + 60_000
        var threadsBefore = emptyMap<String, Int>()
        while (rig.ui.engine.state !in GameState.RESTING) {
            val now = SystemClock.elapsedRealtime()
            assertTrue("phiên phải tự dừng đúng giờ", now - started < (minutes + 3) * 60_000L)
            if (now >= nextSample) { measure(started); nextSample += 30_000; if (samples.size == 1) threadsBefore = threadNames() }
            rig.ui.engine.recognitionMs?.let(looks::add)
            if (now >= nextTrouble && turn < 7) { disturb(turn++); nextTrouble += 120_000 }
            SystemClock.sleep(500)
        }
        val told = rig.ui.stats
        val ending = "Chạy ${(SystemClock.elapsedRealtime() - started) / 60_000} phút, kết thúc vì ${rig.ui.engine.cause} ${rig.ui.engine.message}\n" +
            "${told.battles} trận, ${told.loops} vòng, ${told.recoveries} lần khôi phục, ${told.recognitionErrors} lỗi nhận diện, $turn sự cố được chen vào"
        assertTrue("dừng quá sớm nên chưa đủ mẫu đo. $ending", samples.size >= 8)
        val quarter = samples.size / 4; val early = samples.take(quarter); val late = samples.takeLast(quarter)
        fun growth(value: (Sample) -> Double) = late.map(value).sorted()[quarter / 2] - early.map(value).sorted()[quarter / 2]
        Evidence.write(
            "do-on-dinh.csv",
            "giay,tong_mb,java_mb,native_mb,luong,file_mo,cpu_phan_tram,tran\n" +
                samples.joinToString("\n") { "${it.second},${"%.1f,%.1f,%.1f".format(java.util.Locale.ROOT, it.totalMb, it.javaMb, it.nativeMb)},${it.threads},${it.files},${"%.0f".format(java.util.Locale.ROOT, it.cpuPercent)},${it.battles}" },
        )
        fun change(what: String, unit: String = " MB", value: (Sample) -> Double) = "$what ${"%+.1f".format(growth(value))}$unit"
        val changes = listOf(
            change("tổng") { it.totalMb }, change("Java") { it.javaMb }, change("native") { it.nativeMb },
            change("luồng", "") { it.threads.toDouble() }, change("file mở", "") { it.files.toDouble() },
        )
        val newThreads = threadNames().mapNotNull { (name, count) -> (count - (threadsBefore[name] ?: 0)).takeIf { it > 0 }?.let { "$name +$it" } }
        val sorted = looks.sorted()
        Evidence.write(
            "do-on-dinh.txt",
            "$ending\nNhóm mẫu cuối so với nhóm mẫu đầu: ${changes.joinToString()}\n" +
                "CPU trung bình ${"%.0f".format(samples.drop(1).map { it.cpuPercent }.average())}% của một nhân; bộ nhớ cao nhất ${"%.0f".format(samples.maxOf { it.totalMb })} MB\n" +
                "Một lượt nhận diện: trung vị ${sorted.getOrNull(sorted.size / 2)} ms, 90% dưới ${sorted.getOrNull(sorted.size * 9 / 10)} ms, lâu nhất ${sorted.lastOrNull()} ms\n" +
                "Luồng có thêm so với phút đầu: ${newThreads.joinToString().ifEmpty { "không" }}",
        )
        assertEquals("${rig.ui.engine.message}", HaltCause.TIME_LIMIT, rig.ui.engine.cause)
        assertEquals(emptyList<String>(), Simulator.journal.forbidden)
        val stuck = samples.zipWithNext().runningFold(0L) { idle, (a, b) -> if (b.battles == a.battles) idle + b.second - a.second else 0 }.max()
        assertTrue("có lúc $stuck giây không xong trận nào", stuck < 300)
        assertTrue("bộ nhớ native tăng ${growth { it.nativeMb }} MB", growth { it.nativeMb } < 25); assertTrue("bộ nhớ Java tăng ${growth { it.javaMb }} MB", growth { it.javaMb } < 25)
        assertTrue("số luồng tăng", growth { it.threads.toDouble() } < 8); assertTrue("số file mở tăng", growth { it.files.toDouble() } < 20)
    }
}
