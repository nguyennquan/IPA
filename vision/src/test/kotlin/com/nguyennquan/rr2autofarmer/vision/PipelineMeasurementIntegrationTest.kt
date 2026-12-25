package com.nguyennquan.rr2autofarmer.vision

import com.nguyennquan.rr2autofarmer.assets.GameAssetLoader
import com.nguyennquan.rr2autofarmer.automation.GameState
import com.nguyennquan.rr2autofarmer.automation.ObservationRequest
import com.nguyennquan.rr2autofarmer.core.FrameSize
import com.nguyennquan.rr2autofarmer.core.GameUiScale
import com.nguyennquan.rr2autofarmer.core.RectPx
import com.nguyennquan.rr2autofarmer.ocr.TextLine
import com.nguyennquan.rr2autofarmer.ocr.TextReader
import com.nguyennquan.rr2autofarmer.ocr.TextWord
import com.nguyennquan.rr2autofarmer.testing.GameInk
import com.nguyennquan.rr2autofarmer.testing.Pictures
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.opencv.core.Mat
import java.io.File

/**
 * Đo cả pipeline trên màn hình GHÉP từ icon và font thật của game ở nhiều độ phân giải. Chữ OCR do test cung cấp,
 * trong đó một phần cố ý đọc sai một chữ số. Đây không phải ảnh chụp game nên không thay cho kiểm thử thật.
 */
class PipelineMeasurementIntegrationTest {
    init { Pictures.load() }

    private val sizes = listOf(1280 to 720, 1600 to 900, 1920 to 1080, 2340 to 1080, 2400 to 1080, 2560 to 1440, 1280 to 800)

    private class Canvas(val size: FrameSize, seed: Int, private val icons: IconSet, private val ink: GameInk) {
        val unit = GameUiScale.pixelsPerUnit(size)
        val rgb: Mat = Pictures.noise(size.width, size.height, seed, blur = 6.0, low = 20.0, high = 120.0)
        val lines = ArrayList<TextLine>()

        fun px(units: Int) = (units * unit).toInt()

        fun icon(template: IconTemplate, x: Int, y: Int): Int {
            val scale = template.scaleFor(unit)
            Pictures.paste(rgb, template.rgb to template.mask, x, y, scale.toDouble())
            return x + (template.rgb.cols() * scale).toInt()
        }

        fun icon(id: IconId, x: Int, y: Int) = icon(icons.icons.getValue(id), x, y)

        fun number(text: String, x: Int, baseline: Int, units: Int = 20, seenAs: String? = text) {
            val h = px(units)
            val end = ink.draw(rgb, text, x, baseline, h)
            seenAs?.let { lines += TextLine(listOf(TextWord(it, RectPx(x, baseline - h, end, baseline), 0.93f))) }
        }

        fun label(text: String, x: Int, y: Int) {
            var left = x
            lines += TextLine(text.split(' ').map { w -> TextWord(w, RectPx(left, y, left + w.length * px(12), y + px(22)), 0.95f).also { left = it.bounds.right + px(8) } })
        }
    }

    private class Tally(var frames: Int = 0, var nanos: Long = 0, var rightScreen: Int = 0)

    @Test fun `screens and opponent numbers at every resolution`() {
        val assets = GameAssetLoader.load { Pictures.realAsset(it) }
        val ink = GameInk()
        val random = Pictures.random(3)
        val report = StringBuilder()
        val confusions = ArrayList<String>()
        var cups = 0; var sure = 0; var unsure = 0; var garbled = 0
        val wrong = ArrayList<String>()
        var frameId = 0L

        for ((w, h) in sizes) {
            val size = FrameSize(w, h)
            var lines: List<TextLine> = emptyList()
            val engine = ImageRecognitionEngine(TextReader { _, _ -> lines }, assets.icons, assets.digits)
            val tallies = LinkedHashMap<ScreenKind, Tally>()

            fun see(canvas: Canvas, expected: ScreenKind, request: ObservationRequest): ScreenObservation {
                lines = canvas.lines
                val t = System.nanoTime()
                val seen = runBlocking { engine.recognize(Frame(++frameId, frameId * 3_000, canvas.rgb), request) }
                tallies.getOrPut(expected) { Tally() }.let { it.frames++; it.nanos += System.nanoTime() - t; if (seen.screen == expected) it.rightScreen++ else confusions += "$w x $h: $expected -> ${seen.screen}" }
                canvas.rgb.release()
                return seen
            }

            repeat(8) { i ->
                val cup = when (i % 4) { 0 -> random.nextInt(10); 1 -> 10 + random.nextInt(90); 2 -> 100 + random.nextInt(401); else -> 501 + random.nextInt(4_000) }
                val ocrWrong = i == 3 || i == 6
                val seenCup = if (ocrWrong) cup.toString().let { it.dropLast(1) + (it.last().digitToInt() + 1 + random.nextInt(8)) % 10 } else cup.toString()
                val c = Canvas(size, 50 + i, assets.icons, ink)
                val cx = w / 2
                val nameEnd = c.icon(IconId.TROPHY, cx + c.px(40), c.px(110)); c.number("$cup", nameEnd + c.px(8), c.px(141), seenAs = seenCup)
                c.label("MAXIMUM REWARD:", cx - c.px(120), c.px(230))
                val gainEnd = c.icon(IconId.TROPHY, cx + c.px(40), c.px(290)); c.number("${10 + random.nextInt(30)}", gainEnd + c.px(8), c.px(321))
                c.label("NEW ENEMY", cx - c.px(230), c.px(500)); c.label("ATTACK!", cx + c.px(90), c.px(500))
                val gold = c.icon(IconId.GOLD, cx - c.px(230), c.px(530)); c.number("250", gold + c.px(4), c.px(572))
                val food = c.icon(IconId.FOOD, cx + c.px(90), c.px(530)); c.number("38", food + c.px(4), c.px(572))
                val seen = see(c, ScreenKind.OPPONENT, ObservationRequest(GameState.READ_OPPONENT_STATS))
                val reading = seen.number(NumberField.OPPONENT_TROPHIES)
                cups++
                if (ocrWrong) garbled++
                when {
                    reading?.value == null || reading.confidence < 0.8f -> unsure++
                    reading.value == cup -> sure++
                    else -> wrong += "$w x $h: $cup -> ${reading.value} (${reading.confidence})"
                }
            }
            repeat(2) { i ->
                val c = Canvas(size, 80 + i, assets.icons, ink)
                c.icon(IconId.BATTLE, w - c.px(190), h - c.px(190))
                listOf(IconId.GOLD to "125000", IconId.FOOD to "340", IconId.PEARL to "77", IconId.GEM to "515").forEachIndexed { n, (id, text) ->
                    val end = c.icon(id, c.px(30 + 230 * n), c.px(12)); c.number(text, end + c.px(4), c.px(54))
                }
                see(c, ScreenKind.MAIN_MENU, ObservationRequest(GameState.CHECK_RESOURCES, setOf(NumberField.GOLD, NumberField.FOOD, NumberField.PEARLS, NumberField.GEMS)))
            }
            repeat(2) { i ->
                val c = Canvas(size, 90 + i, assets.icons, ink)
                c.icon(IconId.PAUSE, w - c.px(100), c.px(10))
                see(c, ScreenKind.BATTLE, ObservationRequest(GameState.IN_BATTLE, battleHud = true))
            }
            engine.close()
            report.appendLine("$w x $h: " + tallies.entries.joinToString("; ") { (screen, t) -> "$screen ${t.rightScreen}/${t.frames} đúng, ${"%.0f".format(java.util.Locale.US, t.nanos / 1e6 / t.frames)} ms/khung" })
        }
        report.appendLine("Cup đối thủ: $cups lần đọc, trong đó $garbled lần OCR cố ý đọc sai; đúng và chắc chắn $sure, bị từ chối $unsure, SAI mà chắc chắn ${wrong.size}")
        report.appendLine("Nhầm màn hình: $confusions; đọc sai: $wrong")
        File("build/reports/vision").apply { mkdirs() }.resolve("pipeline.txt").writeText(report.toString())
        println(report)
        assertEquals(report.toString(), 0, wrong.size)
        assertEquals(report.toString(), 0, confusions.size)
        assertTrue(report.toString(), sure >= (cups - garbled) * 0.9)
        assets.release()
    }
}
