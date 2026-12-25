package com.nguyennquan.rr2autofarmer.vision

import com.nguyennquan.rr2autofarmer.automation.GameState
import com.nguyennquan.rr2autofarmer.automation.ObservationRequest
import com.nguyennquan.rr2autofarmer.calibration.CalibrationProfile
import com.nguyennquan.rr2autofarmer.calibration.CalibrationRegion
import com.nguyennquan.rr2autofarmer.core.RectPx
import com.nguyennquan.rr2autofarmer.core.RelativeRect
import com.nguyennquan.rr2autofarmer.ocr.DigitGlyphs
import com.nguyennquan.rr2autofarmer.ocr.DigitReader
import com.nguyennquan.rr2autofarmer.ocr.TextLine
import com.nguyennquan.rr2autofarmer.ocr.TextReader
import com.nguyennquan.rr2autofarmer.ocr.line
import com.nguyennquan.rr2autofarmer.testing.Pictures
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Point
import org.opencv.core.Scalar
import org.opencv.imgproc.Imgproc

/**
 * Pipeline chạy trên màn hình TỰ VẼ: icon tự vẽ, chữ OCR do test cung cấp. Dùng để kiểm tra logic ghép nối,
 * không thay cho kiểm thử với màn hình thật của game.
 */
class ImageRecognitionEngineIntegrationTest {
    init { Pictures.load() }

    private val art = mapOf(
        IconId.TROPHY to Pictures.icon(40, Scalar(235.0, 180.0, 60.0), Scalar(110.0, 60.0, 10.0)),
        IconId.PEARL to Pictures.icon(40, Scalar(120.0, 50.0, 200.0), Scalar(50.0, 20.0, 110.0)),
        IconId.GEM to Pictures.icon(40, Scalar(220.0, 40.0, 90.0), Scalar(255.0, 160.0, 190.0)),
        IconId.GOLD to Pictures.icon(40, Scalar(255.0, 205.0, 40.0), Scalar(200.0, 120.0, 20.0)),
        IconId.FOOD to Pictures.icon(40, Scalar(190.0, 140.0, 90.0), Scalar(90.0, 50.0, 20.0)),
        IconId.PAUSE to Pictures.icon(80, Scalar(40.0, 120.0, 230.0), Scalar(230.0, 200.0, 120.0)),
        IconId.BATTLE to Pictures.icon(165, Scalar(170.0, 190.0, 200.0), Scalar(120.0, 70.0, 30.0)),
        IconId.CLOSE to Pictures.icon(48, Scalar(200.0, 40.0, 30.0), Scalar(250.0, 210.0, 120.0)),
    )

    private var lines: List<TextLine> = emptyList()
    private var ocrCalls = 0
    private val reader = TextReader { _, _ -> ocrCalls++; lines }
    private var frameId = 0L

    private fun engine(profile: CalibrationProfile? = null, digits: Boolean = true, twoReaders: Boolean = true, templates: List<UserTemplate> = emptyList()) = ImageRecognitionEngine(
        text = reader,
        icons = IconSet(art.mapValues { (id, p) -> IconTemplate(id.name, p.first, p.second) }),
        digits = if (digits) DigitReader(DigitGlyphs.fromPictures(('0'..'9').associateWith(Pictures::glyph))) else null,
        calibration = profile,
        userTemplates = templates,
        requireTwoReaders = twoReaders,
    )

    private fun scene(seed: Int = 2) = Pictures.noise(1280, 720, seed, blur = 8.0, low = 30.0, high = 110.0)
    private fun ImageRecognitionEngine.see(m: Mat, state: GameState = GameState.READ_OPPONENT_STATS, numbers: Set<NumberField> = emptySet(), hud: Boolean = false, hidden: List<RectPx> = emptyList()) =
        runBlocking { recognize(Frame(++frameId, frameId * 400, m, hidden), ObservationRequest(state, numbers, hud)) }

    /** Hộp thông tin đối thủ: hàng tên có cup, hàng thưởng có số cup sẽ được cộng. */
    private fun opponent(name: String = "Arthur", cup: String = "432", ocrCup: String? = cup, gain: String = "27", seed: Int = 2): Mat {
        val m = scene(seed)
        Pictures.numberOn(m, name, 420, 150, 26)
        Pictures.paste(m, art.getValue(IconId.TROPHY), 640, 118, 1.0); Pictures.numberOn(m, cup, 690, 150, 26)
        Pictures.paste(m, art.getValue(IconId.TROPHY), 640, 318, 0.8); Pictures.numberOn(m, gain, 690, 344, 24)
        Pictures.paste(m, art.getValue(IconId.GOLD), 560, 600, 0.8); Pictures.numberOn(m, "250", 600, 626, 22)
        Pictures.paste(m, art.getValue(IconId.FOOD), 860, 600, 0.8); Pictures.numberOn(m, "38", 900, 626, 22)
        lines = listOfNotNull(
            line(name, 420, 124), ocrCup?.let { line(it, 688, 122, charWidth = 20, height = 32) },
            line("MAXIMUM REWARD:", 420, 260), line(gain, 688, 318, charWidth = 19, height = 30),
            line("NEW ENEMY", 520, 560), line("250", 598, 602, charWidth = 17, height = 28),
            line("ATTACK!", 840, 560), line("38", 898, 602, charWidth = 17, height = 28),
        )
        return m
    }

    private val wanted = setOf(NumberField.OPPONENT_TROPHIES, NumberField.TROPHY_GAIN, NumberField.SEARCH_COST, NumberField.ATTACK_COST)

    @Test fun `opponent popup gives trophies, gain and prices from the right places`() {
        val seen = engine().see(opponent(), numbers = wanted)
        assertEquals(ScreenKind.OPPONENT, seen.screen)
        assertEquals(432, seen.number(NumberField.OPPONENT_TROPHIES)?.value)
        assertTrue(seen.number(NumberField.OPPONENT_TROPHIES)!!.confidence >= 0.8f)
        assertEquals(27, seen.number(NumberField.TROPHY_GAIN)?.value)
        assertEquals(Cost.Gold(250), seen.find(UiElement.NEXT_OPPONENT_BUTTON)!!.cost)
        assertEquals(Cost.Food(38), seen.find(UiElement.ATTACK_BUTTON)!!.cost)
    }

    @Test fun `two readers that disagree never give a confident number`() {
        val seen = engine().see(opponent(cup = "832", ocrCup = "432"), numbers = wanted)
        assertTrue("${seen.number(NumberField.OPPONENT_TROPHIES)}", seen.number(NumberField.OPPONENT_TROPHIES).let { it?.value == null || it.confidence < 0.8f })
    }

    @Test fun `a number seen by only one of two readers is not confident`() {
        val seen = engine().see(opponent(ocrCup = null), numbers = wanted)
        assertTrue(seen.number(NumberField.OPPONENT_TROPHIES).let { it?.value == null || it.confidence < 0.8f })
    }

    @Test fun `the user may accept a single reader but never a contradiction`() {
        val alone = opponent().also { m -> Pictures.noise(140, 60, 5).copyTo(m.submat(110, 170, 685, 825)) }
        assertTrue(engine(twoReaders = false).see(alone, numbers = wanted).number(NumberField.OPPONENT_TROPHIES)!!.confidence >= 0.8f)
        assertTrue(engine().see(alone, numbers = wanted).number(NumberField.OPPONENT_TROPHIES)!!.confidence < 0.5f)
        val conflict = engine(twoReaders = false).see(opponent(cup = "832", ocrCup = "432"), numbers = wanted).number(NumberField.OPPONENT_TROPHIES)
        assertTrue("$conflict", conflict == null || conflict.confidence < 0.5f)
    }

    @Test fun `a template cropped by the user stands in for text that OCR misses`() {
        val button = Pictures.icon(90, Scalar(40.0, 170.0, 60.0), Scalar(240.0, 240.0, 80.0))
        val m = scene(); lines = listOf(line("MAXIMUM REWARD:", 420, 260), line("NEW ENEMY", 520, 560))
        Pictures.paste(m, button, 850, 540, 1.0)
        val template = UserTemplate(CalibrationRegion.ATTACK, IconTemplate("attack", button.first, button.second), frameHeight = 720)
        val profile = CalibrationProfile("p", "p", 1280, 720).withRegion(CalibrationRegion.ATTACK, listOf(RelativeRect(0.6f, 0.65f, 0.85f, 0.95f)))
        val seen = engine(profile, templates = listOf(template)).see(m)
        assertEquals(ScreenKind.OPPONENT, seen.screen)
        assertTrue(seen.find(UiElement.ATTACK_BUTTON)!!.bounds.contains(com.nguyennquan.rr2autofarmer.core.PointPx(895f, 585f)))
    }

    @Test fun `without the game font OCR alone is used with its own confidence`() {
        val seen = engine(digits = false).see(opponent(), numbers = wanted)
        assertEquals(432, seen.number(NumberField.OPPONENT_TROPHIES)?.value)
        assertEquals(0.95f, seen.number(NumberField.OPPONENT_TROPHIES)!!.confidence, 0.01f)
    }

    @Test fun `no trophy icon means no trophies instead of a guess`() {
        val m = scene().also { Pictures.numberOn(it, "432", 690, 150, 26) }
        lines = listOf(line("Arthur", 420, 124), line("432", 688, 122), line("NEW ENEMY", 520, 560), line("ATTACK!", 840, 560))
        val seen = engine().see(m, numbers = wanted)
        assertEquals(ScreenKind.OPPONENT, seen.screen); assertNull(seen.number(NumberField.OPPONENT_TROPHIES)?.value)
    }

    @Test fun `the opponent key stays for the same opponent and changes for another`() {
        val e = engine()
        val first = e.see(opponent()).opponentKey
        val noisy = opponent().also { m -> val n = Pictures.noise(1280, 720, 77, blur = 0.5, low = 0.0, high = 14.0); Core.add(m, n, m) }
        assertEquals(first, e.see(noisy).opponentKey)
        assertNotEquals(first, e.see(opponent(name = "Beowulf", cup = "431")).opponentKey)
    }

    @Test fun `a gem price on a button is recognised`() {
        val m = opponent()
        Pictures.paste(m, art.getValue(IconId.GEM), 860, 600, 0.8)
        assertEquals(Cost.Gems(38), engine().see(m).find(UiElement.ATTACK_BUTTON)!!.cost)
    }

    @Test fun `a price without a known currency is unknown, not free`() {
        val m = opponent()
        Pictures.noise(40, 40, 5).copyTo(m.submat(596, 636, 856, 896))
        assertEquals(Cost.Unknown, engine().see(m).find(UiElement.ATTACK_BUTTON)!!.cost)
    }

    @Test fun `castle resources are matched to their icons`() {
        val m = scene()
        lines = listOf(IconId.GOLD to "15230", IconId.FOOD to "860", IconId.GEM to "75", IconId.PEARL to "1204").mapIndexed { i, (icon, value) ->
            Pictures.paste(m, art.getValue(icon), 60 + 280 * i, 20, 1.0); Pictures.numberOn(m, value, 110 + 280 * i, 52, 26)
            line(value, 108 + 280 * i, 24, charWidth = 20, height = 32)
        }
        Pictures.paste(m, art.getValue(IconId.BATTLE), 1090, 540, 1.0)
        val seen = engine().see(m, GameState.CHECK_RESOURCES, setOf(NumberField.PEARLS, NumberField.GEMS, NumberField.GOLD, NumberField.FOOD))
        assertEquals(ScreenKind.MAIN_MENU, seen.screen)
        assertEquals(listOf(1204, 75, 15230, 860), listOf(NumberField.PEARLS, NumberField.GEMS, NumberField.GOLD, NumberField.FOOD).map { seen.number(it)?.value })
        assertTrue(seen.find(UiElement.BATTLE_BUTTON)!!.confidence >= 0.8f)
    }

    @Test fun `a dimmed castle is not the main menu`() {
        val m = scene(); lines = emptyList()
        Pictures.paste(m, art.getValue(IconId.BATTLE), 1090, 540, 1.0, brightness = 0.4)
        assertNotEquals(ScreenKind.MAIN_MENU, engine().see(m, GameState.MAIN_MENU).screen)
    }

    @Test fun `a black frame is black`() {
        lines = emptyList()
        assertEquals(ScreenKind.BLACK, engine().see(Mat.zeros(720, 1280, CvType.CV_8UC3)).screen)
    }

    @Test fun `text under the floating overlay is ignored`() {
        val m = scene()
        lines = listOf(line("Connection lost", 20, 20), line("RETRY", 20, 60))
        assertEquals(ScreenKind.UNKNOWN, engine().see(m, hidden = listOf(RectPx(0, 0, 400, 120))).screen)
    }

    @Test fun `an ongoing battle is confirmed by the pause button without reading text every frame`() {
        val e = engine()
        val m = scene().also { Pictures.paste(it, art.getValue(IconId.PAUSE), 24, 16, 1.0) }
        lines = emptyList()
        repeat(8) { assertEquals(ScreenKind.BATTLE, e.see(m, GameState.IN_BATTLE, hud = true).screen) }
        assertTrue("OCR chạy $ocrCalls lần cho 8 khung hình", ocrCalls in 1..3)
        lines = listOf(line("RESURRECT", 400, 400), line("RETREAT", 700, 400))
        val popup = scene()
        assertEquals("không còn nút tạm dừng thì phải đọc chữ ngay", ScreenKind.REVIVE, e.see(popup, GameState.IN_BATTLE, hud = true).screen)
    }

    private val calibrated = CalibrationProfile("p", "p", 1280, 720).let { p ->
        fun area(l: Int, t: Int, r: Int, b: Int) = listOf(RelativeRect(l / 1280f, t / 720f, r / 1280f, b / 720f))
        p.withRegion(CalibrationRegion.TROOP_SLOT_1, area(400, 580, 520, 700)).withRegion(CalibrationRegion.SPELL_SLOT_2, area(900, 580, 1000, 680))
            .withRegion(CalibrationRegion.DEFENSE_CUP, area(680, 114, 780, 160))
            .withRegion(CalibrationRegion.CHEST, area(200, 300, 360, 460) + area(560, 300, 720, 460) + area(920, 300, 1080, 460))
    }

    @Test fun `calibrated battle slots are reported`() {
        val m = Pictures.noise(1280, 720, 3, blur = 4.0, low = 90.0, high = 220.0).also { Pictures.paste(it, art.getValue(IconId.PAUSE), 24, 16, 1.0) }
        lines = emptyList()
        val hud = engine(calibrated).see(m, GameState.IN_BATTLE, hud = true).battle!!
        assertEquals(listOf(1), hud.troops.map { it.index }); assertEquals(listOf(2), hud.spells.map { it.index })
        assertEquals(RectPx(400, 580, 520, 700), hud.troops.single().bounds); assertTrue(hud.troops.single().ready)
    }

    @Test fun `the calibrated defense region gives its own number`() {
        val seen = engine(calibrated).see(opponent(), numbers = setOf(NumberField.CUSTOM_DEFENSE))
        assertEquals(432, seen.number(NumberField.CUSTOM_DEFENSE)?.value)
        assertTrue(seen.number(NumberField.CUSTOM_DEFENSE)!!.confidence >= 0.8f)
    }

    @Test fun `chests are free only when no price is shown on them`() {
        val m = scene()
        lines = listOf(line("Chamber of Fortune", 500, 40))
        assertEquals(List(3) { Cost.Free }, engine(calibrated).see(m, GameState.OPEN_CHEST).elements.filter { it.element == UiElement.CHEST }.map { it.cost })
        Pictures.paste(m, art.getValue(IconId.GEM), 600, 420, 0.8); lines = lines + line("10", 650, 424)
        val costs = engine(calibrated).see(m, GameState.OPEN_CHEST).elements.filter { it.element == UiElement.CHEST }.map { it.cost }
        assertEquals(1, costs.count { it is Cost.Gems }); assertEquals(2, costs.count { it == Cost.Free })
    }

    @Test fun `a chest changes its look when it opens and not because of image noise`() {
        fun chests(shade: Double) = scene().also { Imgproc.rectangle(it, Point(200.0, 300.0), Point(360.0, 460.0), Scalar(shade, shade * 0.6, shade * 0.3), -1) }
        lines = listOf(line("Chamber of Fortune", 500, 40))
        fun looks(m: Mat) = engine(calibrated).see(m, GameState.OPEN_CHEST).elements.filter { it.element == UiElement.CHEST }.map { it.look!! }
        val closed = looks(chests(160.0))
        val flicker = looks(chests(160.0).also { Core.add(it, Scalar.all(6.0), it) })
        val open = looks(chests(70.0))
        assertTrue("nhiễu: ${closed[0].distanceTo(flicker[0])}", closed[0].distanceTo(flicker[0]) < 0.04f)
        assertTrue("mở rương: ${closed[0].distanceTo(open[0])}", closed[0].distanceTo(open[0]) > 0.12f)
        assertEquals("rương bên cạnh không đổi", 0f, closed[1].distanceTo(open[1]), 0.01f)
    }

    @Test fun `recognition does not leak native memory`() {
        val e = engine(calibrated)
        val m = opponent()
        // Bộ nhớ native = RSS của tiến trình trừ phần heap Java đang giữ.
        fun native(): Long { System.gc(); return java.io.File("/proc/self/statm").readText().split(' ')[1].toLong() * 4096 / 1048576 - Runtime.getRuntime().totalMemory() / 1048576 }
        repeat(12) { e.see(m, numbers = wanted) }
        val samples = List(4) { repeat(10) { e.see(m, numbers = wanted) }; native() }
        assertTrue("bộ nhớ native sau mỗi 10 khung hình (MB): $samples", samples.last() - samples.first() < 25)
    }
}
