package com.nguyennquan.rr2autofarmer.automation

import android.os.Debug
import android.os.Process
import android.os.SystemClock
import com.nguyennquan.rr2autofarmer.settings.FarmSettings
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

    /** [kinds] là bộ nhớ theo loại, như mục App Summary của `dumpsys meminfo`. */
    private class Sample(val second: Long, val totalMb: Double, val javaMb: Double, val nativeMb: Double, val kinds: Map<String, Double>, val threads: Int, val files: Int, val cpuPercent: Double, val battles: Int)

    private val samples = ArrayList<Sample>()
    /** Lúc xem và thời gian của lượt nhận diện gần nhất lúc đó, cách nhau nửa giây. */
    private val looks = ArrayList<Pair<Long, Long>>()
    private var cpuAt = 0L
    private var clockAt = 0L

    private fun measure(started: Long) {
        Runtime.getRuntime().gc()
        val memory = Debug.MemoryInfo().also(Debug::getMemoryInfo)
        val runtime = Runtime.getRuntime(); val now = SystemClock.elapsedRealtime(); val cpu = Process.getElapsedCpuTime()
        samples += Sample(
            (now - started) / 1_000, memory.totalPss / 1024.0, (runtime.totalMemory() - runtime.freeMemory()) / 1048576.0, Debug.getNativeHeapAllocatedSize() / 1048576.0,
            memory.memoryStats.filterKeys { it.startsWith("summary.") && "total" !in it }.entries.associate { (kind, kb) -> kind.removePrefix("summary.") to kb.toLong() / 1024.0 },
            File("/proc/self/task").list().orEmpty().size, File("/proc/self/fd").list().orEmpty().size,
            if (clockAt == 0L) 0.0 else 100.0 * (cpu - cpuAt) / (now - clockAt), Simulator.journal.battles,
        )
        cpuAt = cpu; clockAt = now
    }

    /** Số luồng theo tên, bỏ số thứ tự ở cuối tên, để biết luồng nào sinh thêm. */
    private fun threadNames(): Map<String, Int> = File("/proc/self/task").list().orEmpty()
        .mapNotNull { id -> runCatching { File("/proc/self/task/$id/comm").readText().trim() }.getOrNull() }
        .groupingBy { it.replace(Regex("[-:_ ]?[0-9A-F]+(_[0-9A-F]+)?$"), "") }.eachCount()

    /** Luồng không được đặt tên thì chỉ dòng lệnh nó đang chạy mới cho biết nó của ai. */
    private fun unnamedThreads(): Map<String, Int> = Thread.getAllStackTraces().filterKeys { it.name.matches(Regex("Thread-\\d+")) }
        .map { (thread, stack) -> "${thread.state} " + stack.takeLast(4).reversed().joinToString(" < ") { "${it.className}.${it.methodName}" }.ifEmpty { "không có mã Java" } }
        .groupingBy { it }.eachCount()

    /** Lần lượt từng loại sự cố; app phải tự vượt qua hết. */
    private fun disturb(turn: Int): String = when (turn % 4) {
        0 -> "mất kết nối".also { Simulator.interrupt(Scene.CONNECTION_LOST) }
        1 -> "về màn hình chính".also { Phone.home() }
        2 -> "game bị đóng".also { Phone.shell("am force-stop ${Simulator.PACKAGE}") }
        else -> "hộp quảng cáo".also { Simulator.interrupt(Scene.OFFER) }
    }

    @Test fun farmsForALongTimeWithoutLeaking() {
        val minutes = Phone.argument("minutes")?.toInt() ?: 0
        assumeTrue("chỉ chạy khi có -e minutes", minutes > 0)
        rig.playForReal { copy(maximumRuntimeMinutes = minutes, maximumConsecutiveLosses = 100) }
        Simulator.start(Scene.LOADING) { putInt("food", 900_000) }
        rig.markChests()
        val started = SystemClock.elapsedRealtime()
        rig.start()

        // App chỉ mở lại game tối đa 3 lần mỗi giờ, nên 6 sự cố dưới đây chỉ có 3 lần khiến game rời màn hình.
        val spacing = minutes * 60_000L / (TROUBLES + 1)
        // Hết giờ thì app không mở trận mới nữa, nhưng trận đang đánh vẫn được đánh xong và nhận thưởng.
        val limit = (minutes * 60 + FarmSettings().maximumBattleSeconds + AFTER_BATTLE_SECONDS) * 1_000L
        var attacksInTime: Int? = null
        val troubles = ArrayList<String>(); var nextTrouble = started + spacing; var nextSample = started + 60_000
        var threadsBefore = emptyMap<String, Int>()
        while (rig.ui.engine.state !in GameState.RESTING && SystemClock.elapsedRealtime() - started < limit) {
            val now = SystemClock.elapsedRealtime()
            if (now >= nextSample) { measure(started); nextSample += 30_000; if (samples.size == 1) threadsBefore = threadNames() }
            rig.ui.engine.recognitionMs?.let { looks += now to it }
            if (attacksInTime == null && rig.ui.stats.runtimeMs(rig.app.now()) >= minutes * 60_000L) attacksInTime = Simulator.journal.attackedCups.size
            if (now >= nextTrouble && troubles.size < TROUBLES) { troubles += "phút ${(now - started) / 60_000} ${disturb(troubles.size)}"; nextTrouble += spacing }
            SystemClock.sleep(500)
        }
        // Phiên hỏng giữa chừng thì số đo tới lúc đó càng cần, nên ghi lại trước rồi mới xét.
        val told = rig.ui.stats
        val ending = "Chạy ${(SystemClock.elapsedRealtime() - started) / 60_000} phút, kết thúc ở ${rig.ui.engine.state} vì ${rig.ui.engine.cause} ${rig.ui.engine.message}\n" +
            "${told.battles} trận, ${told.wins} thắng, ${told.chestsOpened} rương, ${told.loops} vòng, ${told.recoveries} lần khôi phục, ${told.recognitionErrors} lỗi nhận diện\n" +
            "Ngọc tím: app đếm được ${told.earnedPearls}, đọc lần cuối ${told.currentPearls}, trong game đang có ${Simulator.journal.pearls}\n" +
            "Sự cố được chen vào: ${troubles.joinToString()}"
        Evidence.write(
            "do-on-dinh.csv",
            "giay,tong_mb,java_mb,native_mb,luong,file_mo,cpu_phan_tram,tran\n" +
                samples.joinToString("\n") { "${it.second},${"%.1f,%.1f,%.1f".format(java.util.Locale.ROOT, it.totalMb, it.javaMb, it.nativeMb)},${it.threads},${it.files},${"%.0f".format(java.util.Locale.ROOT, it.cpuPercent)},${it.battles}" },
        )
        Evidence.write("do-on-dinh.txt", "$ending\n${report(threadsBefore)}")

        assertEquals("${rig.ui.engine.message}", HaltCause.TIME_LIMIT, rig.ui.engine.cause)
        assertTrue("dừng quá sớm nên chưa đủ mẫu đo. $ending", samples.size >= 8)
        assertEquals(emptyList<String>(), Simulator.journal.forbidden)
        // Một đối thủ có thể đã được duyệt ngay trước khi hết giờ.
        attacksInTime?.let { assertTrue("hết giờ mà còn mở thêm ${Simulator.journal.attackedCups.size - it} trận", Simulator.journal.attackedCups.size <= it + 1) }
        // Trình mô phỏng bắt đầu lại từ số ngọc ban đầu khi bị đóng, nên tổng cả phiên chỉ tính được theo số trận thắng. Mỗi sự cố có
        // thể làm mất phần thưởng của trận đang dở.
        assertEquals("ngọc tím app đọc được ở lâu đài", Simulator.journal.pearls, told.currentPearls)
        val most = told.wins * Simulator.CHEST_PEARLS
        assertTrue("đếm được ${told.earnedPearls} ngọc tím sau ${told.wins} trận thắng", told.earnedPearls in most - troubles.size * Simulator.CHEST_PEARLS..most)
        val stuck = samples.zipWithNext().runningFold(0L) { idle, (a, b) -> if (b.battles == a.battles) idle + b.second - a.second else 0 }.max()
        assertTrue("có lúc $stuck giây không xong trận nào", stuck < 300)
        assertTrue("bộ nhớ native tăng ${growth { it.nativeMb }} MB", growth { it.nativeMb } < 25); assertTrue("bộ nhớ Java tăng ${growth { it.javaMb }} MB", growth { it.javaMb } < 25)
        assertTrue("số luồng tăng", growth { it.threads.toDouble() } < 8); assertTrue("số file mở tăng", growth { it.files.toDouble() } < 20)
    }

    /** Phần tư đầu là lúc các nhóm luồng và bộ nhớ đệm còn đang đầy dần; sau đó mà vẫn tăng đều mới là rò rỉ. */
    private val early get() = samples.drop(samples.size / 4).take(samples.size / 4)
    private val late get() = samples.takeLast(samples.size / 4)

    private fun List<Sample>.middle(value: (Sample) -> Double) = map(value).sorted().getOrElse(size / 2) { Double.NaN }

    private fun growth(value: (Sample) -> Double) = late.middle(value) - early.middle(value)

    private fun report(threadsBefore: Map<String, Int>): String {
        fun change(what: String, unit: String = " MB", value: (Sample) -> Double) = "$what ${"%+.1f".format(growth(value))}$unit"
        val changes = listOf(
            change("tổng") { it.totalMb }, change("Java") { it.javaMb }, change("native") { it.nativeMb },
            change("luồng", "") { it.threads.toDouble() }, change("file mở", "") { it.files.toDouble() },
        )
        val kinds = samples.firstOrNull()?.kinds.orEmpty().keys.joinToString { kind -> "$kind ${"%.0f → %.0f".format(early.middle { it.kinds[kind] ?: 0.0 }, late.middle { it.kinds[kind] ?: 0.0 })}" }
        val course = samples.filterIndexed { i, _ -> i % 4 == 0 }.joinToString { "phút ${it.second / 60}: ${it.threads} luồng, ${"%.0f".format(it.totalMb)} MB, ${it.battles} trận" }
        val newThreads = threadNames().mapNotNull { (name, count) -> (count - (threadsBefore[name] ?: 0)).takeIf { it > 0 }?.let { "$name +$it" } }
        val sorted = looks.map { it.second }.sorted()
        // App chậm dần theo thời gian thì các con số này tăng dần.
        val quarters = if (looks.isEmpty()) emptyList() else looks.groupBy { (at, _) -> (at - looks.first().first) * 4 / (looks.last().first - looks.first().first + 1) }.values.map { part -> part.map { it.second }.sorted()[part.size / 2] }
        return "Phần tư cuối so với phần tư thứ hai: ${changes.joinToString()}\n" +
            "CPU trung bình ${"%.0f".format(samples.drop(1).map { it.cpuPercent }.average())}% của một nhân; bộ nhớ cao nhất ${"%.0f".format(samples.maxOfOrNull { it.totalMb } ?: Double.NaN)} MB\n" +
            "Một lượt nhận diện: trung vị ${sorted.getOrNull(sorted.size / 2)} ms, 90% dưới ${sorted.getOrNull(sorted.size * 9 / 10)} ms, lâu nhất ${sorted.lastOrNull()} ms; trung vị của từng phần tư: ${quarters.joinToString()} ms\n" +
            "Bộ nhớ theo loại, phần tư thứ hai → cuối (MB): $kinds\n" +
            "Diễn biến: $course\n" +
            "Luồng có thêm so với phút đầu: ${newThreads.joinToString().ifEmpty { "không" }}\n" +
            "Luồng không tên: ${unnamedThreads().entries.joinToString { (what, count) -> "$count x $what" }.ifEmpty { "không" }}"
    }

    private companion object {
        const val TROUBLES = 6

        /** Từ lúc trận kết thúc tới khi nhận xong thưởng và về lâu đài, tính cả máy ảo chậm. */
        const val AFTER_BATTLE_SECONDS = 180
    }
}
