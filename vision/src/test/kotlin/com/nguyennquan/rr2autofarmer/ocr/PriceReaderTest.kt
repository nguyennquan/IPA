package com.nguyennquan.rr2autofarmer.ocr

import com.nguyennquan.rr2autofarmer.core.FrameSize
import com.nguyennquan.rr2autofarmer.core.RectPx
import com.nguyennquan.rr2autofarmer.testing.Art
import com.nguyennquan.rr2autofarmer.testing.DrawnArt
import com.nguyennquan.rr2autofarmer.testing.GameArt
import com.nguyennquan.rr2autofarmer.testing.GameScreen
import com.nguyennquan.rr2autofarmer.testing.Pictures
import com.nguyennquan.rr2autofarmer.vision.Cost
import com.nguyennquan.rr2autofarmer.vision.Frame
import com.nguyennquan.rr2autofarmer.vision.IconFinder
import com.nguyennquan.rr2autofarmer.vision.IconId
import com.nguyennquan.rr2autofarmer.vision.Scene
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Giá trên nút, với nút dựng đúng cỡ và khoảng cách trong mã của game. */
class PriceReaderTest {
    init { Pictures.load() }

    private val sizes = listOf(1280 to 720, 1600 to 900, 1920 to 1080, 2400 to 1080, 2560 to 1440).map { (w, h) -> FrameSize(w, h) }
    private var frameId = 0L

    /** [closer] là những gì OCR đọc được khi chỉ nhìn riêng một vùng nhỏ. */
    private fun GameScreen.price(label: RectPx, art: Art = DrawnArt, closer: List<TextLine> = emptyList(), hidden: List<RectPx> = emptyList()): Cost = runBlocking {
        val numbers = NumberReader({ _, _ -> closer }, art.digits, requireTwoReaders = true)
        val scene = Scene(Frame(++frameId, frameId, rgb, hidden), lines)
        PriceReader(IconFinder(art.icons), numbers).onButton(scene, label).cost.also { mustSee = scene.mustSee }
    }

    private var mustSee = emptyList<RectPx>()

    @Test fun `prices are read at every resolution`() {
        for (size in sizes) {
            val screen = GameScreen(size, DrawnArt)
            val search = screen.priced("NEW ENEMY", IconId.GOLD, "75", 300f, 400f)
            val attack = screen.priced("ATTACK!", IconId.FOOD, "120", 620f, 400f)
            val revive = screen.priced("RESURRECT", IconId.GEM, "20", 460f, 520f, width = 220f)
            assertEquals("$size", listOf(Cost.Gold(75), Cost.Food(120), Cost.Gems(20)), listOf(search, attack, revive).map { screen.price(it) })
        }
    }

    @Test fun `money is recognised at any moment of its animation`() {
        val art = GameArt()
        for (size in listOf(sizes.first(), sizes[3])) for ((id, moments) in listOf(IconId.GOLD to 16, IconId.GEM to 16, IconId.PEARL to 33)) for (moment in 0 until moments) {
            val screen = GameScreen(size, art, seed = moment + 1)
            val label = screen.priced("NEW ENEMY", id, "1250", 480f, 300f, moment = moment)
            val expected = when (id) { IconId.GOLD -> Cost.Gold(1250); IconId.GEM -> Cost.Gems(1250); else -> Cost.Unknown }
            assertEquals("$size $id khung hình $moment", expected, screen.price(label, art))
            screen.rgb.release()
        }
    }

    @Test fun `an icon that OCR glues to the number does not hide the price`() {
        val screen = GameScreen(sizes.first(), DrawnArt)
        val label = screen.priced("NEW ENEMY", IconId.GOLD, "75", 480f, 300f, glued = "O75")
        assertEquals(Cost.Gold(75), screen.price(label))
    }

    @Test fun `digits without a known currency are never free`() {
        val screen = GameScreen(sizes.first(), DrawnArt)
        // Icon không thuộc loại tiền nào app biết, OCR lại dính nó vào số.
        val label = screen.priced("GET IT", IconId.PAUSE, "75", 480f, 300f, glued = "O75")
        assertEquals(Cost.Unknown, screen.price(label))
    }

    @Test fun `digits that OCR misses entirely are still not free`() {
        val screen = GameScreen(sizes.first(), DrawnArt)
        val label = screen.priced("GET IT", IconId.PAUSE, "75", 480f, 300f, seenAs = null)
        assertEquals(Cost.Unknown, screen.price(label))
    }

    @Test fun `a price under the app's own window is unknown and not nothing`() {
        for (size in sizes) {
            val screen = GameScreen(size, DrawnArt)
            val label = screen.priced("CONTINUE", IconId.GEM, "5", 480f, 300f)
            val window = screen.cover(RectPx(label.left - 200, label.bottom + 4, label.right + 200, label.bottom + label.height * 6), own = "")
            assertEquals("$size", Cost.Unknown, screen.price(label, hidden = listOf(window)))
            assertTrue("$size: $mustSee", mustSee.any(window::intersects))
        }
    }

    @Test fun `a button away from the app's own window keeps its price`() {
        for (size in sizes) {
            val screen = GameScreen(size, DrawnArt)
            val label = screen.priced("NEW ENEMY", IconId.GOLD, "75", 480f, 300f)
            val window = screen.cover(RectPx(0, label.top, label.left - label.height * 12, label.bottom + label.height))
            assertEquals("$size", Cost.Gold(75), screen.price(label, hidden = listOf(window)))
            assertEquals("$size", emptyList<RectPx>(), mustSee)
        }
    }

    @Test fun `a plain button has no price even next to one that has`() {
        for (size in sizes) {
            val screen = GameScreen(size, DrawnArt)
            val leave = screen.button("GIVE UP", 360f, 400f)
            screen.priced("TRY AGAIN!", IconId.GEM, "5", 600f, 400f, width = 220f)
            assertEquals("$size", Cost.None, screen.price(leave))
        }
    }

    /** Bộ đọc theo font không được thấy "chữ số" trong nhãn, viền nút hay cảnh vật quanh nút. */
    @Test fun `plain buttons of the game have no price on any background`() {
        val art = GameArt()
        for (size in listOf(sizes.first(), sizes[2])) for (seed in 1..12) {
            val screen = GameScreen(size, art, seed)
            for ((i, name) in listOf("GIVE UP", "CONTINUE", "RETREAT", "GET IT", "SELL", "Take me back!").withIndex()) {
                val label = screen.button(name, 170f + i % 3 * 300f, 120f + i / 3 * 220f)
                assertEquals("$size nền $seed, nút $name", Cost.None, screen.price(label, art))
            }
            screen.rgb.release()
        }
    }

    @Test fun `a price written beside the label counts too`() {
        val screen = GameScreen(sizes.first(), DrawnArt)
        val label = screen.text("CLAIM", 300f, 300f, 36f)
        screen.icon(IconId.GEM, 440f, 299f, 32f)
        screen.text("50", 480f, 300f, 36f)
        assertEquals(Cost.Gems(50), screen.price(label))
    }
}
