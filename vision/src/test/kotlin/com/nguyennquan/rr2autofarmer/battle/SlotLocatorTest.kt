package com.nguyennquan.rr2autofarmer.battle

import com.nguyennquan.rr2autofarmer.assets.NtxTexture
import com.nguyennquan.rr2autofarmer.core.FrameSize
import com.nguyennquan.rr2autofarmer.core.GameUiScale
import com.nguyennquan.rr2autofarmer.core.RectPx
import com.nguyennquan.rr2autofarmer.testing.Pictures
import com.nguyennquan.rr2autofarmer.vision.IconSet
import com.nguyennquan.rr2autofarmer.vision.IconTemplate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.opencv.core.Mat
import kotlin.math.abs

/** HUD ghép từ khung nút và icon thật của game (chỉ chạy trên máy có asset). Đây là ảnh ghép, không phải ảnh chụp trận thật. */
class SlotLocatorTest {
    init { Pictures.load() }

    private fun texture(name: String): Pair<Mat, Mat> = NtxTexture.decode(Pictures.realAsset("$name.ntx"))!!.let { it.rgb to it.alpha }
    private fun template(name: String) = texture(name).let { (rgb, alpha) -> IconTemplate(name, rgb, alpha) }

    private val icons by lazy {
        IconSet(
            icons = emptyMap(),
            troopFrames = listOf(template("troop_icon_bg_blue"), template("troop_icon_bg_purple")).map { it.rimOnly() },
            spellFrames = listOf(template("spell_icon_bg_blue"), template("spell_icon_bg_purple")).map { it.rimOnly() },
            spells = listOf("heal", "fire", "stun", "shield", "bladestorm", "snowstorm").associateWith { template("spell_icon_$it") },
        )
    }

    private fun button(frame: Mat, background: String, icon: String, left: Int, top: Int, scale: Double, between: Boolean, light: Double = 1.0) {
        for (name in listOf(background, icon)) Pictures.paste(frame, texture(name).let { if (between) Pictures.betweenPixels(it, scale) else it }, left, top, scale, light)
    }

    /** Game vẽ nút rộng 128 đơn vị UI, hoặc 0,8 lần thế khi người chơi chọn kiểu điều khiển hero khác. */
    private fun check(size: Double) {
        for ((width, height) in listOf(1280 to 720, 1600 to 900, 1920 to 1080, 2340 to 1080, 2400 to 1080, 2560 to 1440)) for (between in listOf(false, true)) {
            val unit = GameUiScale.pixelsPerUnit(FrameSize(width, height)).toDouble()
            val scale = unit * size
            val frame = Pictures.noise(width, height, 11, blur = 5.0, low = 20.0, high = 170.0)
            val top = height - (150 * unit).toInt()
            fun x(units: Int) = width / 2 + (units * unit).toInt()
            button(frame, "spell_icon_bg_blue", "spell_icon_fire", x(-460), top, scale, between)
            button(frame, "spell_icon_bg_purple", "spell_icon_heal", x(-320), top, scale, between)
            button(frame, "spell_icon_bg_blue", "spell_icon_stun", x(-180), top, scale, between, light = 0.5)
            button(frame, "troop_icon_bg_blue", "troop_icon_archer", x(0), top, scale, between)
            button(frame, "troop_icon_bg_blue", "troop_icon_paladin", x(140), top, scale, between, light = 0.45)
            button(frame, "troop_icon_bg_purple", "troop_icon_ogre", x(280), top, scale, between)
            val found = SlotLocator(icons).locate(frame)
            val where = "ở $width x $height, cỡ $size, ${if (between) "giữa hai" else "đúng"} điểm ảnh"
            assertEquals("quân $where", 3, found.troops.size)
            assertEquals("phép $where", 3, found.spells.size)
            // Ngưỡng nhận là 0,77: ô bị tối cũng phải cách ngưỡng đủ xa để nền trận không quyết định thay.
            assertTrue("điểm thấp nhất $where: $found", (found.troops + found.spells).minOf { it.score } >= 0.80f)
            found.troops.zip(listOf(0, 140, 280)).forEach { (slot, at) -> near(slot.bounds, x(at), top, unit) }
            found.spells.zip(listOf(-460, -320, -180)).forEach { (slot, at) -> near(slot.bounds, x(at), top, unit) }
            assertEquals(listOf(false, true, false), found.spells.map { it.isHeal })
            frame.release()
        }
    }

    private fun near(r: RectPx, left: Int, top: Int, unit: Double) =
        assertTrue("$r, cần gần ($left,$top)", abs(r.left - left) <= 4 * unit && abs(r.top - top) <= 4 * unit)

    @Test fun `slots are found at the size the game draws them by default`() = check(1.0)
    @Test fun `slots are found at the size of the other hero controls`() = check(0.8)

    /** Cuộn phép tốn đá quý nên không bao giờ được lấy làm ô phép. Huy hiệu tròn nhỏ của game cũng viền vàng nhưng không phải nút. */
    @Test fun `battle scrolls and small badges are not slots`() {
        val scrolls = listOf("smartbomb", "health", "time_warp", "reinforcement", "portal", "troops", "armageddon").map { "scroll_icon_$it" }
        val badges = listOf("perk_icon_pearl_large", "perk_icon_gold_large", "stat_icon_attack_speed_large", "icon_morale_stun")
        val mistaken = ArrayList<String>()
        for (name in scrolls + badges) for (width in listOf(102.4, 128.0)) {
            val frame = Pictures.noise(1280, 720, 11, blur = 5.0, low = 20.0, high = 170.0)
            val picture = texture(name)
            Pictures.paste(frame, picture, 600, 540, width / picture.first.cols())
            val found = SlotLocator(icons).locate(frame)
            if (found.size > 0) mistaken += "$name rộng $width: $found"
        }
        assertEquals(emptyList<String>(), mistaken)
    }

    @Test fun `a battlefield without buttons has no slots`() {
        val found = SlotLocator(icons).locate(Pictures.noise(1280, 720, 21, blur = 4.0))
        assertTrue(found.troops.isEmpty() && found.spells.isEmpty())
    }
}
