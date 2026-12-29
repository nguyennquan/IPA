package com.nguyennquan.rr2autofarmer.vision

import android.os.Bundle
import android.os.SystemClock
import com.nguyennquan.rr2autofarmer.automation.FarmCommand
import com.nguyennquan.rr2autofarmer.automation.ProbeReading
import com.nguyennquan.rr2autofarmer.capture.CaptureGeometry
import com.nguyennquan.rr2autofarmer.core.FrameSize
import com.nguyennquan.rr2autofarmer.core.RectPx
import com.nguyennquan.rr2autofarmer.settings.FarmSettings
import com.nguyennquan.rr2autofarmer.testing.Evidence
import com.nguyennquan.rr2autofarmer.testing.FarmRig
import com.nguyennquan.rr2autofarmer.testing.Phone
import com.nguyennquan.rr2autofarmer.testing.Scene
import com.nguyennquan.rr2autofarmer.testing.Simulator
import com.nguyennquan.rr2autofarmer.testing.await
import com.nguyennquan.rr2autofarmer.testing.awaitTrue
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * Đo cả chuỗi ghi màn hình, ML Kit, template matching và bộ đọc chữ số trên màn hình thật của máy, qua chế độ
 * "Kiểm tra nhận diện". Hình do trình mô phỏng vẽ nên đây không phải độ chính xác trên Royal Revolt 2.
 */
class RecognitionTest {
    @get:Rule val rig = FarmRig()

    private val sure = FarmSettings().confidenceThreshold
    private var newerThan = 0L

    /** Đúng, đúng mà chưa chắc hoặc không đọc được, và sai mà lại chắc. */
    private class Score(private val name: String) {
        var correct = 0; var unsure = 0; var wrong = 0
        private val mistakes = ArrayList<String>()

        fun add(expected: Any, seen: Any?, isSure: Boolean, where: String) {
            when {
                seen == expected && isSure -> correct++
                seen != null && seen != expected && isSure -> { wrong++; mistakes += "$where: cần $expected, thấy $seen" }
                else -> { unsure++; mistakes += "$where: cần $expected, chưa chắc $seen" }
            }
        }

        val total get() = correct + unsure + wrong
        val misses get() = unsure + wrong
        val percent get() = 100.0 * correct / total
        override fun toString() = "$name: $total lượt, đúng $correct (${"%.1f".format(percent)}%), chưa chắc $unsure, sai mà chắc $wrong" + mistakes.groupingBy { it }.eachCount().entries.joinToString("") { (what, times) -> "\n  $what (x$times)" }
    }

    @After fun restore() = Phone.restoreDisplay()

    @Test fun knowsEveryScreenAtEverySize() {
        val screens = Score("Màn hình"); val balances = Score("Số dư ở lâu đài"); val slots = Score("Số ô quân và ô phép"); val chests = Score("Số rương miễn phí"); val times = ArrayList<String>(); val byScene = LinkedHashMap<Scene, ArrayList<Long>>()
        val raw = ArrayList<String>()
        for ((long, short) in SIZES) {
            lookAt(long, short)
            val took = ArrayList<Long>()
            for (scene in Scene.entries - Scene.TOUCHPAD) {
                show(scene)
                val words = "${long}x$short $scene" + rawText()
                val missesBefore = screens.misses + balances.misses
                repeat(READINGS) {
                    val reading = next(long, short)
                    val seen = reading.observation
                    took += reading.tookMs
                    byScene.getOrPut(scene, ::ArrayList) += reading.tookMs
                    val where = "${long}x$short $scene"
                    // UNKNOWN nghĩa là bộ nhận diện không nhận bừa: với màn hình lạ đó là câu trả lời đúng.
                    val kind = seen.screen.takeUnless { it == ScreenKind.UNKNOWN && scene.expected != ScreenKind.UNKNOWN }
                    screens.add(scene.expected, kind, kind == ScreenKind.UNKNOWN || seen.screenConfidence >= sure, where)
                    if (scene == Scene.CHAMBER) chests.add(CHESTS, seen.elements.count { it.element == UiElement.CHEST && it.cost == Cost.Free }, true, where)
                    if (scene == Scene.BATTLE) slots.add(SLOTS, seen.battle?.let { it.troops.size + it.spells.size }, true, where)
                    if (scene == Scene.CASTLE) for ((field, value) in BALANCES) seen.numbers[field].let { balances.add(value, it?.value, (it?.confidence ?: 0f) >= sure, "$where $field") }
                }
                if (screens.misses + balances.misses > missesBefore) raw += words
            }
            times += "${long}x$short: ${took.summary()}"
        }
        times += byScene.map { (scene, took) -> "$scene: ${took.summary()}" }
        Evidence.write("chu-tren-man-hinh.txt", raw.joinToString("\n"))
        Evidence.write("nhan-dien-man-hinh.txt", listOf(screens, balances, slots, chests).joinToString("\n") + "\nThời gian một lượt:\n" + times.joinToString("\n"))
        assertEquals("$screens", 0, screens.wrong); assertEquals("$balances", 0, balances.wrong)
        assertTrue("$screens", screens.percent >= 95); assertTrue("$balances", balances.percent >= 95)
        assertTrue("$slots", slots.percent >= 95); assertTrue("$chests", chests.percent >= 95)
    }

    @Test fun neverMisreadsAnOpponent() {
        val cups = Score("Cup đối thủ"); val prices = Score("Giá tìm và giá đánh"); val raw = ArrayList<String>()
        for ((long, short) in SIZES) {
            lookAt(long, short)
            for (cup in CUPS) {
                show(Scene.OPPONENT) { putIntArray("cups", intArrayOf(cup)) }
                val words = "${long}x$short OPPONENT $cup" + rawText()
                val missesBefore = cups.misses + prices.misses
                repeat(READINGS) {
                    val seen = next(long, short).observation.numbers
                    fun Score.check(field: NumberField, expected: Int) = add(expected, seen[field]?.value, (seen[field]?.confidence ?: 0f) >= sure, "${long}x$short cup $cup $field")
                    cups.check(NumberField.OPPONENT_TROPHIES, cup)
                    prices.check(NumberField.SEARCH_COST, Simulator.SEARCH_PRICE)
                    prices.check(NumberField.ATTACK_COST, Simulator.ATTACK_PRICE)
                }
                if (cups.misses + prices.misses > missesBefore) raw += words
            }
        }
        Evidence.write("chu-tren-doi-thu.txt", raw.joinToString("\n"))
        Evidence.write("nhan-dien-doi-thu.txt", listOf(cups, prices).joinToString("\n"))
        assertEquals("$cups", 0, cups.wrong); assertEquals("$prices", 0, prices.wrong)
        assertTrue("$cups", cups.percent >= 95); assertTrue("$prices", prices.percent >= 95)
    }

    /** Mỗi cỡ màn hình là một phiên mới, vì nơi ghi hình được chọn cỡ lúc bắt đầu phiên. */
    private fun lookAt(long: Int, short: Int) {
        rig.run(FarmCommand.CLOSE)
        awaitTrue("phiên trước kết thúc", 20) { rig.app.capture.geometry.value == null }
        Phone.resize(long, short)
        awaitTrue("cửa sổ trò chơi phủ kín $long x $short", 20) { Phone.frontCovers(long, short) }
        rig.markChests()
        rig.start(FarmCommand.PROBE)
    }

    /** Màn hình đứng yên đủ lâu để đo; mọi thứ tự chuyển đều được giãn ra. */
    private fun show(scene: Scene, more: Bundle.() -> Unit = {}) {
        Simulator.start(scene) { putLong("loadingMs", 600_000); putLong("battleMs", 600_000); putFloat("damagePerSecond", 0f); more() }
        newerThan = rig.app.now() + SETTLE_MS
    }

    /**
     * Nguyên văn kết quả ML Kit: mỗi từ kèm điểm tin cậy và khung chữ, để tái hiện được một lần đọc hỏng trên JVM.
     * Chỉ được ghi lại cho những màn hình có lượt chưa đạt.
     */
    private fun rawText(): String {
        SystemClock.sleep(SETTLE_MS)
        val lines = runBlocking { rig.app.capture.withFrame(rig.app.now()) { rig.app.text.read(it.rgb, RectPx(0, 0, it.size.width, it.size.height)) } }.orEmpty()
        return lines.joinToString("") { line -> " |" + line.words.joinToString("") { w -> " ${w.text}~${(w.confidence * 100).toInt()}~${w.bounds.left},${w.bounds.top},${w.bounds.right},${w.bounds.bottom}" } }
    }

    /** Lượt nhìn kế tiếp. Khi cửa sổ nổi che mất thứ cần thấy, app dời nó đi rồi nhìn lại; lượt bị che không được tính. */
    private fun next(long: Int, short: Int): ProbeReading = await("một lượt nhận diện ở $long x $short", 30) {
        rig.ui.probe?.takeIf { it.observation.timeMs > newerThan && it.observation.size == FrameSize(long, short).captured() && it.observation.mustSee.isEmpty() }
    }.also { newerThan = it.observation.timeMs }

    /** Màn hình lớn hơn 1080 được thu nhỏ khi ghi. */
    private fun FrameSize.captured() = CaptureGeometry.picture(this)

    private fun List<Long>.summary() = "nửa số lượt dưới ${percentile(50)} ms, 9 trên 10 lượt dưới ${percentile(90)} ms, chậm nhất ${max()} ms ($size lượt)"

    private fun List<Long>.percentile(p: Int) = sorted()[(size * p / 100).coerceAtMost(size - 1)]

    private companion object {
        const val READINGS = 3

        /** Trình mô phỏng luôn vẽ ba ô quân và ba ô phép. */
        const val SLOTS = 6
        const val CHESTS = 6
        const val SETTLE_MS = 600L
        val SIZES = listOf(1280 to 720, 1600 to 900, 1920 to 1080, 2340 to 1080, 2400 to 1080, 2560 to 1440)
        val CUPS = listOf(0, 7, 77, 120, 430, 499, 500, 501, 980, 1250, 2875, 3961, 10450)
        val BALANCES = mapOf(
            NumberField.GOLD to Simulator.START_GOLD, NumberField.FOOD to Simulator.START_FOOD,
            NumberField.PEARLS to Simulator.START_PEARLS, NumberField.GEMS to Simulator.START_GEMS,
        )
    }
}
