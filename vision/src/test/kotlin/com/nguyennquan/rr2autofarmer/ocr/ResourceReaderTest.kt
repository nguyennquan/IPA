package com.nguyennquan.rr2autofarmer.ocr

import com.nguyennquan.rr2autofarmer.core.FrameSize
import com.nguyennquan.rr2autofarmer.testing.Art
import com.nguyennquan.rr2autofarmer.testing.DrawnArt
import com.nguyennquan.rr2autofarmer.testing.GameArt
import com.nguyennquan.rr2autofarmer.testing.GameScreen
import com.nguyennquan.rr2autofarmer.testing.Pictures
import com.nguyennquan.rr2autofarmer.vision.Frame
import com.nguyennquan.rr2autofarmer.vision.IconFinder
import com.nguyennquan.rr2autofarmer.vision.IconId
import com.nguyennquan.rr2autofarmer.vision.NumberField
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

    private fun GameScreen.balances(art: Art, wanted: Set<NumberField> = all) = runBlocking {
        val finder = IconFinder(art.icons)
        ResourceReader(finder, NumberReader({ _, _ -> emptyList() }, art.digits, requireTwoReaders = true), null).read(Scene(Frame(1, 1, rgb), lines), wanted)
    }

    @Test fun `every balance is read beside its own icon`() = readsAll(DrawnArt)
    @Test fun `every balance is read with the pictures of the game`() = readsAll(GameArt())

    private fun readsAll(art: Art) {
        for ((i, size) in sizes.withIndex()) {
            val screen = GameScreen(size, art, seed = i + 1)
            listOf("50,000", "340", "25", "9000").forEachIndexed { row, amount -> screen.balance(row, GameScreen.BALANCES[row], amount, moment = i * 3 + row) }
            val read = screen.balances(art)
            assertEquals("$size", mapOf(NumberField.GOLD to 50_000, NumberField.GEMS to 340, NumberField.PEARLS to 25, NumberField.FOOD to 9000), read.mapValues { it.value.value })
            assertTrue("$size: ${read.mapValues { it.value.confidence }}", read.values.all { it.confidence > 0.8f })
        }
    }

    @Test fun `a player without pearls yet has no pearl balance`() {
        val screen = GameScreen(sizes.first(), DrawnArt)
        listOf(IconId.GOLD to "1200", IconId.GEM to "50", IconId.FOOD to "300").forEachIndexed { row, (id, amount) -> screen.balance(row, id, amount) }
        assertEquals(mapOf(NumberField.GOLD to 1200, NumberField.GEMS to 50, NumberField.FOOD to 300), screen.balances(DrawnArt).mapValues { it.value.value })
    }

    @Test fun `a balance that OCR misses is still read with the font of the game`() {
        val screen = GameScreen(sizes[2], DrawnArt)
        screen.balance(2, IconId.PEARL, "1875", seenAs = null)
        assertEquals(1875, screen.balances(DrawnArt, setOf(NumberField.PEARLS))[NumberField.PEARLS]?.value)
    }
}
