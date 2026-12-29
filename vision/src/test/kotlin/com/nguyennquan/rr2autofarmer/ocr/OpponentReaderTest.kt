package com.nguyennquan.rr2autofarmer.ocr

import com.nguyennquan.rr2autofarmer.core.FrameSize
import com.nguyennquan.rr2autofarmer.core.RectPx
import com.nguyennquan.rr2autofarmer.testing.Art
import com.nguyennquan.rr2autofarmer.testing.DrawnArt
import com.nguyennquan.rr2autofarmer.testing.GameArt
import com.nguyennquan.rr2autofarmer.testing.GameScreen
import com.nguyennquan.rr2autofarmer.testing.Pictures
import com.nguyennquan.rr2autofarmer.vision.Frame
import com.nguyennquan.rr2autofarmer.vision.IconFinder
import com.nguyennquan.rr2autofarmer.vision.IconSearch
import com.nguyennquan.rr2autofarmer.vision.NumberField
import com.nguyennquan.rr2autofarmer.vision.Scene
import com.nguyennquan.rr2autofarmer.vision.TemplateMatcher
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Đọc hộp đối thủ dựng đúng cỡ chữ, cỡ icon và khoảng cách trong mã của game. */
class OpponentReaderTest {
    init { Pictures.load() }

    private val sizes = listOf(1280 to 720, 1600 to 900, 1920 to 1080, 2400 to 1080, 2560 to 1440).map { (w, h) -> FrameSize(w, h) }
    private var frameId = 0L

    private fun reader(art: Art, ocr: TextReader = TextReader { _, _ -> emptyList() }) = OpponentReader(IconFinder(art.icons), NumberReader(ocr, art.digits, requireTwoReaders = true))
    private fun OpponentReader.look(screen: GameScreen, hidden: List<RectPx> = emptyList()): OpponentInfo = runBlocking { read(Scene(Frame(++frameId, frameId, screen.rgb, hidden), screen.lines), LabelFinder.find(screen.lines)) }
    private fun OpponentInfo.values() = numbers.mapValues { it.value.value }
    private fun OpponentInfo.cup() = numbers[NumberField.OPPONENT_TROPHIES]

    @Test fun `the figures of an opponent are read at every resolution`() = readsAll(DrawnArt)
    @Test fun `the figures of an opponent are read with the pictures of the game`() = readsAll(GameArt())

    private fun readsAll(art: Art) {
        val reader = reader(art)
        for ((i, size) in sizes.withIndex()) for ((cup, gain) in listOf("120" to "25", "498" to "8", "1250" to "31", "0" to "12")) {
            val screen = GameScreen(size, art, seed = i + 1).apply { opponent(cup, gain) }
            val info = reader.look(screen)
            assertEquals("$size", mapOf(NumberField.OPPONENT_TROPHIES to cup.toInt(), NumberField.TROPHY_GAIN to gain.toInt()), info.values())
            assertTrue("$size $cup: ${info.cup()}", info.cup()!!.confidence >= 0.8f)
            screen.rgb.release()
        }
    }

    @Test fun `a cup that OCR misses in the whole picture is read from close up`() {
        for (size in sizes) {
            val screen = GameScreen(size, DrawnArt).apply { opponent("498", "25", cupSeenAs = null) }
            var asked: RectPx? = null
            val cup = reader(DrawnArt) { _, area -> asked = area; listOf(line("498", screen.cupBox)) }.look(screen).cup()
            assertEquals("$size", 498, cup?.value)
            assertTrue("$size $cup", cup!!.confidence >= 0.8f)
            assertTrue("$size $asked phải bao trọn ${screen.cupBox}", asked!!.contains(screen.cupBox.center) && asked!!.left < screen.cupBox.left && asked!!.right > screen.cupBox.right)
        }
    }

    @Test fun `a trophy that OCR reads as a digit does not change the cup`() {
        val screen = GameScreen(sizes.first(), DrawnArt)
        screen.opponent("120", "25", cupSeenAs = null)
        val b = screen.cupBox
        screen.read("2120", RectPx(b.left - 42, b.top, b.right, b.bottom))
        val cup = reader(DrawnArt) { _, _ -> listOf(line("120", b)) }.look(screen).cup()
        assertEquals(120, cup?.value)
        assertTrue("$cup", cup!!.confidence >= 0.8f)
    }

    @Test fun `two readers that disagree leave the cup in doubt`() {
        val screen = GameScreen(sizes.first(), DrawnArt).apply { opponent("498", "25", cupSeenAs = "48") }
        val cup = reader(DrawnArt) { _, _ -> listOf(line("48", screen.cupBox)) }.look(screen).cup()
        assertTrue("$cup", cup == null || cup.confidence < 0.5f)
    }

    @Test fun `a cup that only one reader sees stays in doubt`() {
        val screen = GameScreen(sizes.first(), DrawnArt).apply { opponent("498", "25", cupSeenAs = null) }
        val cup = reader(DrawnArt).look(screen).cup()
        assertTrue("$cup", cup == null || cup.confidence < 0.8f)
    }

    @Test fun `the user may let the font reader alone read the small figure`() {
        for (art in listOf(DrawnArt, GameArt())) for (size in sizes) {
            val screen = GameScreen(size, art).apply { opponent("498", "25", cupSeenAs = null) }
            val cup = OpponentReader(IconFinder(art.icons), NumberReader({ _, _ -> emptyList() }, art.digits, requireTwoReaders = false)).look(screen).cup()
            assertEquals("$size", 498, cup?.value)
            screen.rgb.release()
        }
    }

    @Test fun `a number in the row above or below is not taken for the cup`() {
        for (offset in listOf(-34f, 34f)) {
            val screen = GameScreen(sizes.first(), DrawnArt).apply { opponent("498", "25", cupSeenAs = null) }
            val b = screen.cupBox
            screen.text("77", b.left.toFloat(), b.center.y + offset, 16f)
            val cup = reader(DrawnArt) { _, area -> screen.lines.filter { area.contains(it.bounds.center) } + line("498", b) }.look(screen).cup()
            assertEquals("lệch $offset", 498, cup?.value)
            assertTrue("lệch $offset: $cup", cup!!.confidence >= 0.8f)
        }
    }

    @Test fun `another opponent gets another key and the same one keeps it`() {
        val reader = reader(DrawnArt)
        fun key(name: String, cup: String) = reader.look(GameScreen(sizes.first(), DrawnArt).apply { opponent(cup, "25", name = name) }).key
        val first = key("ROLAND", "498")
        assertEquals(first, key("ROLAND", "498"))
        assertNotEquals(first, key("BERTA", "77"))
    }

    /** Mỗi lượt nhìn, bộ tìm icon báo vị trí lệch đi [shifts]; `null` là lượt đó không tìm ra icon nào. */
    private fun keysWhenTrophyMoves(size: FrameSize, shifts: List<Pair<Int, Int>?>): List<String?> {
        var look = 0
        val unsteady = IconSearch { frame, icon, area, scales, minScore, limit, goodEnough ->
            val (dx, dy) = shifts[look] ?: return@IconSearch emptyList()
            TemplateMatcher.findAll(frame, icon, area, scales, minScore, limit, goodEnough).map { hit ->
                hit.copy(bounds = hit.bounds.run { RectPx(left + dx, top + dy, right + dx, bottom + dy) })
            }
        }
        val reader = OpponentReader(IconFinder(DrawnArt.icons, unsteady), NumberReader({ _, _ -> emptyList() }, DrawnArt.digits, requireTwoReaders = true))
        val screen = GameScreen(size, DrawnArt).apply { opponent("498", "25", name = "ALDRIC 8") }
        return shifts.indices.map { look = it; reader.look(screen).key }.also { screen.rgb.release() }
    }

    @Test fun `an opponent keeps its key while the trophy is measured a pixel or two aside`() {
        for (size in sizes) {
            val keys = keysWhenTrophyMoves(size, listOf(0 to 0, 0 to 1, 1 to 2, -1 to 0, 2 to -2, 0 to 0))
            assertEquals("$size $keys", 1, keys.distinct().size)
        }
    }

    @Test fun `one look that misses the trophy does not make the opponent a new one`() {
        for (size in sizes) {
            val keys = keysWhenTrophyMoves(size, listOf(0 to 0, null, 0 to 0))
            assertEquals("$size $keys", keys.first(), keys.last())
        }
    }

    @Test fun `opponents whose names differ in one letter are told apart`() {
        for (size in sizes) {
            val reader = reader(DrawnArt)
            val keys = listOf("ALDRIC 1", "ALDRIC 7", "ALDRIC 8", "ALDRID 8").map { name ->
                val screen = GameScreen(size, DrawnArt).apply { opponent("120", "25", name = name) }
                reader.look(screen).key.also { screen.rgb.release() }
            }
            assertEquals("$size $keys", 4, keys.distinct().size)
        }
    }

    @Test fun `an opponent does not become a new one because the app's own window lies on the name`() {
        for (size in sizes) {
            val reader = reader(DrawnArt)
            fun look(covered: Boolean): String? {
                val screen = GameScreen(size, DrawnArt).apply { opponent("498", "25", name = "ALDRIC") }
                val name = screen.lines.first().bounds
                val hidden = if (covered) listOf(screen.cover(RectPx(name.left - name.height, name.top - name.height, name.center.x.toInt(), name.bottom + name.height))) else emptyList()
                return reader.look(screen, hidden).key.also { screen.rgb.release() }
            }
            val first = look(covered = false)
            assertNotNull(first)
            assertNull("$size: một nửa cái tên thì chưa nói được là ai", look(covered = true))
            assertEquals("$size", first, look(covered = false))
        }
    }

    /** Nguy hiểm nhất: "1250" mất chữ số cuối thì cả hai bộ đọc cùng thấy 125, và 125 thì được phép đánh. */
    @Test fun `a cup that is cut off by the app's own window is not taken for a smaller one`() {
        for (art in listOf(DrawnArt, GameArt())) for (size in sizes) {
            val screen = GameScreen(size, art).apply { opponent("1250", "25", cupSeenAs = null) }
            val cup = screen.cupBox
            val left = cup.left + art.width("125", cup.height) + 1
            val window = screen.cover(RectPx(left, cup.top - cup.height * 2, left + cup.width * 6, cup.bottom + cup.height * 2), leftOver = line("125", RectPx(cup.left, cup.top, left - 1, cup.bottom)))
            val seen = screen.lines.toList()
            val read = reader(art) { _, area -> seen.filter { area.contains(it.bounds.center) } }.look(screen, listOf(window)).cup()
            assertTrue("$size: $read", read == null || read.value == null || read.confidence < 0.5f)
            screen.rgb.release()
        }
    }

    /** Chiếc cúp của chính người chơi ở lâu đài phía sau cùng một hình, nhưng lớn hơn cúp trong hộp đối thủ. */
    @Test fun `the player's own trophies are never taken for the opponent's`() {
        for (size in sizes) for (labelSeen in listOf(true, false)) {
            val screen = GameScreen(size, DrawnArt).apply { ownTrophies("350"); opponent("1250", "25") }
            val blind = IconSearch { frame, icon, area, scales, minScore, limit, goodEnough ->
                TemplateMatcher.findAll(frame, icon, area, scales, minScore, limit, goodEnough).filterNot { it.bounds.right in screen.cupBox.left - screen.cupBox.height * 3..screen.cupBox.left }
            }
            val lines = screen.lines.filter { labelSeen || "MAXIMUM" !in it.text }
            val reader = OpponentReader(IconFinder(DrawnArt.icons, blind), NumberReader({ _, _ -> emptyList() }, DrawnArt.digits, requireTwoReaders = true))
            val read = runBlocking { reader.read(Scene(Frame(++frameId, frameId, screen.rgb), lines), LabelFinder.find(lines)) }
            assertNull("$size, nhãn ${if (labelSeen) "thấy" else "không thấy"}: ${read.cup()}", read.cup())
            screen.rgb.release()
        }
    }

    @Test fun `the app's own window is asked away from the row with the opponent's trophies`() {
        for (size in sizes) for (hidesTheLabelToo in listOf(false, true)) {
            val screen = GameScreen(size, DrawnArt).apply { opponent("1250", "25") }
            val cup = screen.cupBox; val label = screen.lines.first { "MAXIMUM" in it.text }.bounds
            val window = screen.cover(RectPx(cup.left - cup.height * 7, cup.top - cup.height * 2, cup.right + cup.height * 7, if (hidesTheLabelToo) label.bottom + 2 else label.top - 4))
            val scene = Scene(Frame(++frameId, frameId, screen.rgb, listOf(window)), screen.lines)
            val read = runBlocking { reader(DrawnArt).read(scene, LabelFinder.find(scene.lines)) }
            val case = "$size, ${if (hidesTheLabelToo) "che cả nhãn" else "nhãn còn thấy"}"
            assertNull("$case: ${read.cup()}", read.cup())
            assertTrue("$case: phải xin dời cửa sổ", scene.mustSee.any(window::intersects))
            screen.rgb.release()
        }
    }

    private fun line(text: String, box: RectPx) = TextLine(listOf(TextWord(text, box, 0.9f)))
}
