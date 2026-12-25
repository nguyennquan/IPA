package com.nguyennquan.rr2autofarmer.assets

import com.nguyennquan.rr2autofarmer.testing.Pictures
import com.nguyennquan.rr2autofarmer.testing.krof
import com.nguyennquan.rr2autofarmer.testing.u16
import com.nguyennquan.rr2autofarmer.vision.IconId
import com.nguyennquan.rr2autofarmer.vision.IconSet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GameAssetLoaderTest {
    init { Pictures.load() }

    /** Texture 20x20 tự tạo, hình đặc ở giữa. */
    private val picture = krof(
        Triple(0, 4, ByteArray(20 * 20 * 4) { i -> val x = i / 4 % 20; val y = i / 80; if (i % 4 == 3) (if (x in 2..17 && y in 2..17) -1 else 0) else (x * 9 + y * 3).toByte() }),
        Triple(0, 0, u16(44, 20 to 20, 21 to 20)),
    )

    @Test fun `every icon is loaded and scaled to its size in the game`() {
        val assets = GameAssetLoader.load { name -> if (name.endsWith(".ntx")) picture else null }
        assertEquals(IconId.entries.toSet(), assets.icons.icons.keys)
        // Biểu tượng cúp rộng 40 đơn vị trong game, ảnh rộng 20 pixel nên phải phóng gấp đôi.
        assertEquals(2f, assets.icons.icons.getValue(IconId.TROPHY).scaleFor(1f), 1e-4f)
        assertTrue(assets.icons.troopFrames.isNotEmpty() && assets.icons.spellFrames.isNotEmpty() && IconSet.HEAL in assets.icons.spells)
        assets.release()
    }

    @Test fun `a missing or damaged file is reported and does not stop the others`() {
        val assets = GameAssetLoader.load { name ->
            when {
                name.startsWith("menu_button_close") -> null
                name.startsWith("bar_food") -> ByteArray(40)
                name.startsWith("icon_achievements") -> throw java.io.IOException("hỏng")
                name.endsWith(".ntx") -> picture
                else -> null
            }
        }
        assertEquals(IconId.entries.toSet() - setOf(IconId.CLOSE, IconId.FOOD, IconId.TROPHY), assets.icons.icons.keys)
        assertTrue(assets.missing.containsAll(listOf("menu_button_close.ntx", "bar_food.ntx", "icon_achievements.ntx", "font_medium.font")))
        assertNull("không có font thì không có bộ đọc số thứ hai", assets.digits)
        assertFalse(assets.isComplete)
        assets.release()
    }

    @Test fun `the installed game gives a complete set`() {
        val assets = GameAssetLoader.load { Pictures.realAsset(it) }
        assertEquals(emptyList<String>(), assets.missing)
        assertNotNull(assets.digits)
        assertTrue(assets.isComplete)
        assets.release()
    }
}
