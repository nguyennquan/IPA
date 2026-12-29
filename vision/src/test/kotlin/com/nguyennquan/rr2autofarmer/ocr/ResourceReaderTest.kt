package com.nguyennquan.rr2autofarmer.ocr

import com.nguyennquan.rr2autofarmer.core.FrameSize
import com.nguyennquan.rr2autofarmer.core.GameUiScale
import com.nguyennquan.rr2autofarmer.core.RectPx
import com.nguyennquan.rr2autofarmer.testing.Art
import com.nguyennquan.rr2autofarmer.testing.DrawnArt
import com.nguyennquan.rr2autofarmer.testing.GameArt
import com.nguyennquan.rr2autofarmer.testing.GameScreen
import com.nguyennquan.rr2autofarmer.testing.Pictures
import com.nguyennquan.rr2autofarmer.vision.Frame
import com.nguyennquan.rr2autofarmer.vision.IconFinder
import com.nguyennquan.rr2autofarmer.vision.IconId
import com.nguyennquan.rr2autofarmer.vision.NumberField
import com.nguyennquan.rr2autofarmer.vision.NumberReading
import com.nguyennquan.rr2autofarmer.vision.Scene
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Đọc số dư ở lâu đài, với cột thanh tài nguyên dựng đúng cỡ và thứ tự trong mã của game. */
class ResourceReaderTest {
    init { Pictures.load() }

    private val sizes = listOf(1280 to 720, 1600 to 900, 1920 to 1080, 2340 to 1080, 2560 to 1440).map { (w, h) -> FrameSize(w, h) }
    private val all = setOf(NumberField.GOLD, NumberField.GEMS, NumberField.PEARLS, NumberField.FOOD)

    /** Nhìn lại gần thì OCR vẫn thấy mọi chữ trong ảnh, kể cả chữ trên cửa sổ nổi. */
    private fun GameScreen.balances(art: Art, wanted: Set<NumberField> = all, hidden: List<RectPx> = emptyList(), closer: TextReader = TextReader { _, _ -> emptyList() }) = runBlocking {
        val finder = IconFinder(art.icons)
        val scene = Scene(Frame(1, 1, rgb, hidden), lines)
        ResourceReader(finder, NumberReader(closer, art.digits, requireTwoReaders = true), null).read(scene, wanted) to scene.mustSee
    }

    @Test fun `every balance is read beside its own icon`() = readsAll(DrawnArt)
    @Test fun `every balance is read with the pictures of the game`() = readsAll(GameArt())

    private fun readsAll(art: Art) {
        for ((i, size) in sizes.withIndex()) {
            val screen = GameScreen(size, art, seed = i + 1)
            listOf("50,000", "340", "25", "9000").forEachIndexed { row, amount -> screen.balance(row, GameScreen.BALANCES[row], amount, moment = i * 3 + row) }
            val (read, mustSee) = screen.balances(art)
            assertEquals(emptyList<RectPx>(), mustSee)
            assertEquals("$size", mapOf(NumberField.GOLD to 50_000, NumberField.GEMS to 340, NumberField.PEARLS to 25, NumberField.FOOD to 9000), read.mapValues { it.value.value })
            assertTrue("$size: ${read.mapValues { it.value.confidence }}", read.values.all { it.confidence > 0.8f })
        }
    }

    @Test fun `a player without pearls yet has no pearl balance`() {
        val screen = GameScreen(sizes.first(), DrawnArt)
        listOf(IconId.GOLD to "1200", IconId.GEM to "50", IconId.FOOD to "300").forEachIndexed { row, (id, amount) -> screen.balance(row, id, amount) }
        assertEquals(mapOf(NumberField.GOLD to 1200, NumberField.GEMS to 50, NumberField.FOOD to 300), screen.balances(DrawnArt).first.mapValues { it.value.value })
    }

    @Test fun `a balance that OCR misses is still read with the font of the game`() {
        val screen = GameScreen(sizes[2], DrawnArt)
        screen.balance(2, IconId.PEARL, "1875", seenAs = null)
        assertEquals(1875, screen.balances(DrawnArt, setOf(NumberField.PEARLS)).first[NumberField.PEARLS]?.value)
    }

    /** Cửa sổ nổi thu nhỏ cao 69 đơn vị, nằm ngang hàng với thanh ngọc tím và bắt đầu ở [left]. */
    private fun GameScreen.coverPearls(number: RectPx, left: Int, leftOver: String? = null): RectPx {
        val unit = GameUiScale.pixelsPerUnit(size)
        val middle = number.center.y.toInt(); val half = (34 * unit).toInt()
        return cover(RectPx(left, middle - half, left + (299 * unit).toInt(), middle + half), leftOver = leftOver?.let { line(it, RectPx(number.left, number.top, left - 1, number.bottom)) })
    }

    @Test fun `a balance under the app's own window is not replaced by the figures on that window`() {
        for (art in listOf(DrawnArt, GameArt())) for (size in sizes) {
            val screen = GameScreen(size, art)
            val number = listOf("50,000", "340", "1875", "9000").mapIndexed { row, amount -> screen.balance(row, GameScreen.BALANCES[row], amount) }[2]
            val window = screen.coverPearls(number, left = number.left - 2)
            val seen = screen.lines.toList()
            val (read, mustSee) = screen.balances(art, hidden = listOf(window)) { _, area -> seen.filter { area.contains(it.bounds.center) } }
            assertEquals("$size", mapOf(NumberField.GOLD to 50_000, NumberField.GEMS to 340, NumberField.FOOD to 9000), read.mapValues { it.value.value })
            assertTrue("$size: chỗ ghi ngọc tím phải được nêu tên để cửa sổ tránh ra, đang có $mustSee", mustSee.any { it.contains(number.center) })
            assertTrue("$size: các con số khác cũng phải còn thấy được sau khi cửa sổ dời đi, đang có $mustSee", mustSee.size >= 4)
        }
    }

    @Test fun `a balance that is cut off by the app's own window is not read as a smaller one`() {
        for (art in listOf(DrawnArt, GameArt())) for (size in sizes) {
            val screen = GameScreen(size, art)
            val number = screen.balance(2, IconId.PEARL, "1875", seenAs = null)
            val window = screen.coverPearls(number, left = number.left + art.width("187", number.height) + 2, leftOver = "187")
            val seen = screen.lines.toList()
            val (read, mustSee) = screen.balances(art, setOf(NumberField.PEARLS), listOf(window)) { _, area -> seen.filter { area.contains(it.bounds.center) } }
            assertEquals("$size", emptyMap<NumberField, NumberReading>(), read)
            assertTrue("$size: $mustSee", mustSee.any(window::intersects))
        }
    }

    @Test fun `a balance beside the app's own window is read as usual`() {
        for (size in sizes) {
            val screen = GameScreen(size, DrawnArt)
            val number = screen.balance(2, IconId.PEARL, "340")
            val window = screen.coverPearls(number, left = number.right + number.height * 3 / 2, leftOver = "340")
            val (read, mustSee) = screen.balances(DrawnArt, setOf(NumberField.PEARLS), listOf(window))
            assertEquals("$size", 340, read[NumberField.PEARLS]?.value); assertEquals("$size", emptyList<RectPx>(), mustSee)
        }
    }

    private fun line(text: String, box: RectPx) = TextLine(listOf(TextWord(text, box, 0.9f)))
}
