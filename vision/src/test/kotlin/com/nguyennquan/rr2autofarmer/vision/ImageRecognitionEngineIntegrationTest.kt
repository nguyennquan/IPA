package com.nguyennquan.rr2autofarmer.vision

import com.nguyennquan.rr2autofarmer.automation.GameState
import com.nguyennquan.rr2autofarmer.automation.ObservationRequest
import com.nguyennquan.rr2autofarmer.calibration.CalibrationProfile
import com.nguyennquan.rr2autofarmer.calibration.CalibrationRegion
import com.nguyennquan.rr2autofarmer.core.FrameSize
import com.nguyennquan.rr2autofarmer.core.RectPx
import com.nguyennquan.rr2autofarmer.core.RelativeRect
import com.nguyennquan.rr2autofarmer.ocr.TextLine
import com.nguyennquan.rr2autofarmer.ocr.TextReader
import com.nguyennquan.rr2autofarmer.ocr.line
import com.nguyennquan.rr2autofarmer.testing.DrawnArt
import com.nguyennquan.rr2autofarmer.testing.GameScreen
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

    private var lines: List<TextLine> = emptyList()
    private var ocrCalls = 0
    private val reader = TextReader { _, _ -> ocrCalls++; lines }
    private var frameId = 0L

    private fun engine(profile: CalibrationProfile? = null, digits: Boolean = true, twoReaders: Boolean = true, templates: List<UserTemplate> = emptyList()) = ImageRecognitionEngine(
        text = reader,
        icons = DrawnArt.icons,
        digits = if (digits) DrawnArt.digits else null,
        calibration = profile,
        userTemplates = templates,
        requireTwoReaders = twoReaders,
    )

    private fun scene(seed: Int = 2) = Pictures.noise(1280, 720, seed, blur = 8.0, low = 30.0, high = 110.0)
    private fun ImageRecognitionEngine.see(m: Mat, state: GameState = GameState.READ_OPPONENT_STATS, numbers: Set<NumberField> = emptySet(), hud: Boolean = false, hidden: List<RectPx> = emptyList()) =
        runBlocking { recognize(Frame(++frameId, frameId * 400, m, hidden), ObservationRequest(state, numbers, hud)) }

    private val size = FrameSize(1280, 720)
    private lateinit var screen: GameScreen

    /** Màn hình dựng theo bố cục của game; chữ trên đó cũng là chữ mà OCR đọc được. */
    private fun game(draw: GameScreen.() -> Unit): Mat {
        screen = GameScreen(size, DrawnArt).apply(draw)
        lines = screen.lines
        return screen.rgb
    }

    private fun opponent(name: String = "ARTHUR", cup: String = "432", ocrCup: String? = cup, gain: String = "27") = game { opponent(cup, gain, cupSeenAs = ocrCup, name = name) }

    private val wanted = setOf(NumberField.OPPONENT_TROPHIES, NumberField.TROPHY_GAIN, NumberField.SEARCH_COST, NumberField.ATTACK_COST)

    @Test fun `opponent popup gives trophies, gain and prices from the right places`() {
        val seen = engine().see(opponent(), numbers = wanted)
        assertEquals(ScreenKind.OPPONENT, seen.screen)
        assertEquals(432, seen.number(NumberField.OPPONENT_TROPHIES)?.value)
        assertTrue(seen.number(NumberField.OPPONENT_TROPHIES)!!.confidence >= 0.8f)
        assertEquals(27, seen.number(NumberField.TROPHY_GAIN)?.value)
        assertEquals(Cost.Gold(75), seen.find(UiElement.NEXT_OPPONENT_BUTTON)!!.cost)
        assertEquals(Cost.Food(120), seen.find(UiElement.ATTACK_BUTTON)!!.cost)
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
        // Che con số đi: bộ đọc theo font không thấy gì, còn OCR vẫn báo là có.
        val alone = opponent().also { m -> screen.cupBox.expand(6, 6).let { m.submat(it.top, it.bottom, it.left, it.right).setTo(Scalar(58.0, 46.0, 40.0)) } }
        fun cup(e: ImageRecognitionEngine) = e.see(alone, numbers = wanted).number(NumberField.OPPONENT_TROPHIES)
        cup(engine(twoReaders = false)).let { assertTrue("$it", it!!.confidence >= 0.8f) }
        cup(engine()).let { assertTrue("$it", it!!.confidence < 0.5f) }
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
        assertEquals(0.9f, seen.number(NumberField.OPPONENT_TROPHIES)!!.confidence, 0.01f)
    }

    @Test fun `no trophy icon means no trophies instead of a guess`() {
        val m = game { text("ARTHUR", 420f, 110f, 36f); text("432", 690f, 110f, 16f); button("NEW ENEMY", 500f, 440f); button("ATTACK!", 760f, 440f) }
        val seen = engine().see(m, numbers = wanted)
        assertEquals(ScreenKind.OPPONENT, seen.screen); assertNull(seen.number(NumberField.OPPONENT_TROPHIES)?.value)
    }

    @Test fun `the opponent key stays for the same opponent and changes for another`() {
        val e = engine()
        val first = e.see(opponent()).opponentKey
        val noisy = opponent().also { m -> val n = Pictures.noise(1280, 720, 77, blur = 0.5, low = 0.0, high = 14.0); Core.add(m, n, m) }
        assertEquals(first, e.see(noisy).opponentKey)
        assertNotEquals(first, e.see(opponent(name = "BERTA", cup = "431")).opponentKey)
    }

    /** Hai nút của hộp đối thủ, nút tấn công ghi giá bằng loại tiền [money]. */
    private fun attackPaidWith(money: IconId) = game { priced("NEW ENEMY", IconId.GOLD, "75", 480f, 440f); priced("ATTACK!", money, "38", 800f, 440f) }

    @Test fun `a gem price on a button is recognised`() =
        assertEquals(Cost.Gems(38), engine().see(attackPaidWith(IconId.GEM)).find(UiElement.ATTACK_BUTTON)!!.cost)

    @Test fun `a price without a known currency is unknown, not free`() =
        assertEquals(Cost.Unknown, engine().see(attackPaidWith(IconId.PAUSE)).find(UiElement.ATTACK_BUTTON)!!.cost)

    @Test fun `castle resources are matched to their icons`() {
        val m = game {
            listOf("15230", "75", "1204", "860").forEachIndexed { row, amount -> balance(row, GameScreen.BALANCES[row], amount) }
            icon(IconId.BATTLE, 1090f, 620f, 165f)
        }
        val seen = engine().see(m, GameState.CHECK_RESOURCES, setOf(NumberField.PEARLS, NumberField.GEMS, NumberField.GOLD, NumberField.FOOD))
        assertEquals(ScreenKind.MAIN_MENU, seen.screen)
        assertEquals(listOf(1204, 75, 15230, 860), listOf(NumberField.PEARLS, NumberField.GEMS, NumberField.GOLD, NumberField.FOOD).map { seen.number(it)?.value })
        assertTrue(seen.find(UiElement.BATTLE_BUTTON)!!.confidence >= 0.8f)
    }

    @Test fun `a dimmed castle is not the main menu`() {
        val m = scene(); lines = emptyList()
        Pictures.paste(m, DrawnArt.picture(IconId.BATTLE), 1090, 540, 1.0, brightness = 0.4)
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
        val m = scene().also { Pictures.paste(it, DrawnArt.picture(IconId.PAUSE), 24, 16, 1.0) }
        lines = emptyList()
        repeat(8) { assertEquals(ScreenKind.BATTLE, e.see(m, GameState.IN_BATTLE, hud = true).screen) }
        assertTrue("OCR chạy $ocrCalls lần cho 8 khung hình", ocrCalls in 1..3)
        lines = listOf(line("RESURRECT", 400, 400), line("RETREAT", 700, 400))
        val popup = scene()
        assertEquals("không còn nút tạm dừng thì phải đọc chữ ngay", ScreenKind.REVIVE, e.see(popup, GameState.IN_BATTLE, hud = true).screen)
    }

    /** Trong lúc đọc chữ, hero đứng chờ. Máy chậm thì nhịp nào cũng cách nhịp trước hơn hai giây, nên nhịp nào cũng đọc lại. */
    @Test fun `on a slow phone reading text takes only a small part of a battle`() {
        var now = 0L; var reading = 0L
        val slow = TextReader { _, _ -> now += 3_000; reading += 3_000; emptyList() }
        val m = scene().also { Pictures.paste(it, DrawnArt.picture(IconId.PAUSE), 24, 16, 1.0) }
        ImageRecognitionEngine(slow, DrawnArt.icons, DrawnArt.digits, clock = { now }).use { e ->
            while (now < 80_000) {
                val frame = Frame(++frameId, now, m, emptyList())
                assertEquals(ScreenKind.BATTLE, runBlocking { e.recognize(frame, ObservationRequest(GameState.IN_BATTLE, battleHud = true)) }.screen)
                now += 1_000
            }
        }
        assertTrue("đọc chữ hết ${reading / 1_000} trong 80 giây", reading in 3_000..80_000 / 6)
    }

    private val calibrated = CalibrationProfile("p", "p", 1280, 720).let { p ->
        fun area(l: Int, t: Int, r: Int, b: Int) = listOf(RelativeRect(l / 1280f, t / 720f, r / 1280f, b / 720f))
        p.withRegion(CalibrationRegion.TROOP_SLOT_1, area(400, 580, 520, 700)).withRegion(CalibrationRegion.SPELL_SLOT_2, area(900, 580, 1000, 680))
            .withRegion(CalibrationRegion.CHEST, area(200, 300, 360, 460) + area(560, 300, 720, 460) + area(920, 300, 1080, 460))
    }

    @Test fun `calibrated battle slots are reported`() {
        val m = Pictures.noise(1280, 720, 3, blur = 4.0, low = 90.0, high = 220.0).also { Pictures.paste(it, DrawnArt.picture(IconId.PAUSE), 24, 16, 1.0) }
        lines = emptyList()
        val hud = engine(calibrated).see(m, GameState.IN_BATTLE, hud = true).battle!!
        assertEquals(listOf(1), hud.troops.map { it.index }); assertEquals(listOf(2), hud.spells.map { it.index })
        assertEquals(RectPx(400, 580, 520, 700), hud.troops.single().bounds); assertTrue(hud.troops.single().ready)
    }

    @Test fun `the calibrated defense region gives its own number`() {
        val m = opponent()
        val around = screen.cupBox.expand(12, 8).let { RelativeRect(it.left / 1280f, it.top / 720f, it.right / 1280f, it.bottom / 720f) }
        val seen = engine(calibrated.withRegion(CalibrationRegion.DEFENSE_CUP, listOf(around))).see(m, numbers = setOf(NumberField.CUSTOM_DEFENSE))
        assertEquals(432, seen.number(NumberField.CUSTOM_DEFENSE)?.value)
        assertTrue(seen.number(NumberField.CUSTOM_DEFENSE)!!.confidence >= 0.8f)
    }

    @Test fun `chests are free only when no price is shown on them`() {
        val m = scene()
        lines = listOf(line("Chamber of Fortune", 500, 40))
        assertEquals(List(3) { Cost.Free }, engine(calibrated).see(m, GameState.OPEN_CHEST).elements.filter { it.element == UiElement.CHEST }.map { it.cost })
        Pictures.paste(m, DrawnArt.picture(IconId.GEM), 600, 420, 0.5); lines = lines + line("10", 650, 424)
        val costs = engine(calibrated).see(m, GameState.OPEN_CHEST).elements.filter { it.element == UiElement.CHEST }.map { it.cost }
        assertEquals(1, costs.count { it is Cost.Gems }); assertEquals(2, costs.count { it == Cost.Free })
    }

    @Test fun `a chest under the floating overlay is not seen and all chests are named so that it can make room`() {
        lines = listOf(line("Chamber of Fortune", 500, 40))
        val m = scene()
        val all = calibrated.pixels(CalibrationRegion.CHEST, FrameSize(1280, 720))
        val covered = engine(calibrated).see(m, GameState.OPEN_CHEST, hidden = listOf(RectPx(0, 320, 220, 400)))
        assertEquals(all.drop(1), covered.elements.filter { it.element == UiElement.CHEST }.map { it.bounds })
        assertEquals("mọi rương và cả tiêu đề của phòng", (all + lines.single().bounds).toSet(), covered.mustSee.toSet())
        assertEquals("không che rương nào", emptyList<RectPx>(), engine(calibrated).see(m, GameState.OPEN_CHEST, hidden = listOf(RectPx(0, 320, 190, 400))).mustSee)
    }

    @Test fun `figures under the floating overlay are named so that it can make room`() {
        val numbers = setOf(NumberField.PEARLS, NumberField.GEMS, NumberField.GOLD, NumberField.FOOD)
        lateinit var pearls: RectPx
        val castle = game {
            pearls = listOf("50,000", "340", "1875", "9000").mapIndexed { row, amount -> balance(row, GameScreen.BALANCES[row], amount) }[2]
            icon(IconId.BATTLE, width - 190, height - 110, 165f)
        }
        val clear = engine().see(castle, GameState.CHECK_RESOURCES, numbers)
        assertEquals(ScreenKind.MAIN_MENU, clear.screen); assertEquals(1875, clear.number(NumberField.PEARLS)?.value); assertEquals(emptyList<RectPx>(), clear.mustSee)

        val window = screen.cover(RectPx(pearls.left - 2, pearls.top - 28, pearls.left + 336, pearls.bottom + 28))
        val covered = engine().see(castle, GameState.CHECK_RESOURCES, numbers, hidden = listOf(window))
        assertEquals(ScreenKind.MAIN_MENU, covered.screen); assertNull(covered.number(NumberField.PEARLS)?.value)
        assertTrue("${covered.mustSee}", covered.mustSee.any { it.contains(pearls.center) })
    }

    @Test fun `a round golden lock is part of the chest and not a price`() {
        lines = listOf(line("Chamber of Fortune", 500, 40))
        val m = scene()
        val gold = Scalar(222.0, 178.0, 78.0)
        for ((i, left) in listOf(200.0, 560.0, 920.0).withIndex()) {
            Imgproc.rectangle(m, Point(left, 300.0), Point(left + 160, 460.0), Scalar(150.0, 92.0, 44.0), -1)
            Imgproc.rectangle(m, Point(left, 360.0), Point(left + 160, 380.0), gold, -1)
            Imgproc.circle(m, Point(left + 80, 382.0), 10 + 4 * i, Scalar(250.0, 226.0, 140.0), -1, Imgproc.LINE_AA)
        }
        // Tệ nhất có thể: ổ khóa giống hệt đồng vàng của game.
        Pictures.paste(m, DrawnArt.picture(IconId.GOLD), 1_000, 400, 0.5)
        assertEquals(List(3) { Cost.Free }, engine(calibrated).see(m, GameState.OPEN_CHEST).elements.filter { it.element == UiElement.CHEST }.map { it.cost })
    }

    @Test fun `a gem on a chest keeps it closed even when no number can be read`() {
        lines = listOf(line("Chamber of Fortune", 500, 40))
        val m = scene().also { Pictures.paste(it, DrawnArt.picture(IconId.GEM), 600, 420, 0.5) }
        assertEquals(listOf(Cost.Free, Cost.Unknown, Cost.Free), engine(calibrated).see(m, GameState.OPEN_CHEST).elements.filter { it.element == UiElement.CHEST }.map { it.cost })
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
        // Heap của nhóm test này cố định (build.gradle.kts), nên phần còn lại của RSS là bộ nhớ native.
        fun native(): Long { System.gc(); return java.io.File("/proc/self/statm").readText().split(' ')[1].toLong() * 4096 / 1048576 - Runtime.getRuntime().totalMemory() / 1048576 }
        repeat(12) { e.see(m, numbers = wanted) }
        val samples = List(10) { repeat(10) { e.see(m, numbers = wanted) }; native() }
        // Quên trả lại một ảnh xám cỡ cả màn hình mỗi lượt nhìn đã là 45 MB. Trình biên dịch JIT mượn thêm hơn 20 MB, nhưng chỉ trong vài lần đo.
        assertTrue("bộ nhớ native sau mỗi 10 khung hình (MB): $samples", samples.takeLast(5).min() - samples.take(5).min() < 20)
    }
}
