package com.nguyennquan.rr2autofarmer.vision

import com.nguyennquan.rr2autofarmer.automation.GameState
import com.nguyennquan.rr2autofarmer.automation.ObservationRequest
import com.nguyennquan.rr2autofarmer.core.FrameSize
import com.nguyennquan.rr2autofarmer.ocr.TextLine
import com.nguyennquan.rr2autofarmer.ocr.TextReader
import com.nguyennquan.rr2autofarmer.testing.GameArt
import com.nguyennquan.rr2autofarmer.testing.GameScreen
import com.nguyennquan.rr2autofarmer.testing.Pictures
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Đo cả pipeline trên màn hình GHÉP từ icon và font thật của game, đúng bố cục đọc được trong mã của game, ở nhiều độ phân giải. Chữ OCR do test cung cấp,
 * trong đó một phần cố ý đọc sai một chữ số. Đây không phải ảnh chụp game nên không thay cho kiểm thử thật.
 */
class PipelineMeasurementIntegrationTest {
    init { Pictures.load() }

    private val sizes = listOf(1280 to 720, 1600 to 900, 1920 to 1080, 2340 to 1080, 2400 to 1080, 2560 to 1440, 1280 to 800)

    private class Tally(var frames: Int = 0, var nanos: Long = 0, var rightScreen: Int = 0)

    private class Score(val name: String) {
        var looks = 0; var sure = 0; var unsure = 0
        val wrong = ArrayList<String>()

        fun add(where: String, expected: Int, reading: NumberReading?, needed: Float = 0.8f) {
            looks++
            when {
                reading?.value == null || reading.confidence < needed -> unsure++
                reading.value == expected -> sure++
                else -> wrong += "$where: $expected -> ${reading.value} (${reading.confidence})"
            }
        }

        override fun toString() = "$name: $looks lần đọc, đúng và chắc chắn $sure, bị từ chối $unsure, SAI mà chắc chắn ${wrong.size} $wrong"
    }

    @Test fun `screens and numbers at every resolution`() {
        val art = GameArt()
        val random = Pictures.random(3)
        val report = StringBuilder()
        val confusions = ArrayList<String>()
        val clean = Score("Cup đối thủ khi OCR đọc đúng"); val garbled = Score("Cup đối thủ khi OCR cố ý đọc sai một chữ số")
        val prices = Score("Giá trên nút"); val balances = Score("Số dư ở lâu đài")
        var frameId = 0L

        for ((w, h) in sizes) {
            val size = FrameSize(w, h)
            var lines: List<TextLine> = emptyList()
            val engine = ImageRecognitionEngine(TextReader { _, _ -> lines }, art.icons, art.digits)
            val tallies = LinkedHashMap<ScreenKind, Tally>()

            fun see(screen: GameScreen, expected: ScreenKind, request: ObservationRequest): ScreenObservation {
                lines = screen.lines
                val t = System.nanoTime()
                val seen = runBlocking { engine.recognize(Frame(++frameId, frameId * 3_000, screen.rgb), request) }
                tallies.getOrPut(expected) { Tally() }.let { it.frames++; it.nanos += System.nanoTime() - t; if (seen.screen == expected) it.rightScreen++ else confusions += "$w x $h: $expected -> ${seen.screen}" }
                screen.rgb.release()
                return seen
            }

            repeat(8) { i ->
                val cup = when (i % 4) { 0 -> random.nextInt(10); 1 -> 10 + random.nextInt(90); 2 -> 100 + random.nextInt(401); else -> 501 + random.nextInt(4_000) }
                val ocrWrong = i == 3 || i == 6
                val seenCup = if (ocrWrong) cup.toString().let { it.dropLast(1) + (it.last().digitToInt() + 1 + random.nextInt(8)) % 10 } else cup.toString()
                val screen = GameScreen(size, art, seed = 50 + i, moment = i * 5).apply { opponent("$cup", "${10 + random.nextInt(30)}", cupSeenAs = seenCup) }
                val seen = see(screen, ScreenKind.OPPONENT, ObservationRequest(GameState.READ_OPPONENT_STATS))
                (if (ocrWrong) garbled else clean).add("$w x $h", cup, seen.number(NumberField.OPPONENT_TROPHIES))
                prices.add("$w x $h tìm đối thủ", 75, seen.number(NumberField.SEARCH_COST).takeIf { seen.find(UiElement.NEXT_OPPONENT_BUTTON)?.cost is Cost.Gold })
                prices.add("$w x $h tấn công", 120, seen.number(NumberField.ATTACK_COST).takeIf { seen.find(UiElement.ATTACK_BUTTON)?.cost is Cost.Food })
            }
            repeat(4) { i ->
                val amounts = listOf(random.nextInt(900_000), random.nextInt(2_000), random.nextInt(9_000), random.nextInt(20_000))
                val screen = GameScreen(size, art, seed = 80 + i, moment = i * 7)
                screen.icon(IconId.BATTLE, screen.width - 190, screen.height - 110, 165f)
                amounts.forEachIndexed { row, amount -> screen.balance(row, GameScreen.BALANCES[row], "%,d".format(java.util.Locale.US, amount)) }
                val seen = see(screen, ScreenKind.MAIN_MENU, ObservationRequest(GameState.CHECK_RESOURCES, setOf(NumberField.GOLD, NumberField.FOOD, NumberField.PEARLS, NumberField.GEMS)))
                listOf(NumberField.GOLD, NumberField.GEMS, NumberField.PEARLS, NumberField.FOOD).forEachIndexed { row, field -> balances.add("$w x $h $field", amounts[row], seen.number(field)) }
            }
            repeat(2) { i ->
                val screen = GameScreen(size, art, seed = 90 + i)
                screen.icon(IconId.PAUSE, screen.width - 100, 50f, 80f)
                see(screen, ScreenKind.BATTLE, ObservationRequest(GameState.IN_BATTLE, battleHud = true))
            }
            engine.close()
            report.appendLine("$w x $h: " + tallies.entries.joinToString("; ") { (screen, t) -> "$screen ${t.rightScreen}/${t.frames} đúng, ${"%.0f".format(java.util.Locale.US, t.nanos / 1e6 / t.frames)} ms/khung" })
        }
        val scores = listOf(clean, garbled, prices, balances)
        scores.forEach { report.appendLine(it) }
        report.appendLine("Nhầm màn hình: $confusions")
        File("build/reports/vision").apply { mkdirs() }.resolve("pipeline.txt").writeText(report.toString())
        println(report)
        assertEquals(report.toString(), 0, scores.sumOf { it.wrong.size })
        assertEquals(report.toString(), 0, confusions.size)
        assertEquals(report.toString(), 0, garbled.sure)
        for (score in listOf(clean, prices, balances)) assertTrue(report.toString(), score.sure >= score.looks * 0.95)
    }
}
