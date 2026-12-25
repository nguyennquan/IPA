package com.nguyennquan.rr2autofarmer.battle

import com.nguyennquan.rr2autofarmer.assets.NtxTexture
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

    private fun button(frame: Mat, background: String, icon: String, left: Int, top: Int, scale: Double, light: Double = 1.0) {
        Pictures.paste(frame, texture(background), left, top, scale, light)
        Pictures.paste(frame, texture(icon), left, top, scale, light)
    }

    private fun check(width: Int, height: Int, unit: Double) {
        val frame = Pictures.noise(width, height, 11, blur = 5.0, low = 20.0, high = 170.0)
        val top = height - (150 * unit).toInt()
        fun x(units: Int) = width / 2 + (units * unit).toInt()
        button(frame, "spell_icon_bg_blue", "spell_icon_fire", x(-460), top, unit * 0.95)
        button(frame, "spell_icon_bg_purple", "spell_icon_heal", x(-330), top, unit * 0.95)
        button(frame, "spell_icon_bg_blue", "spell_icon_stun", x(-200), top, unit * 0.95, light = 0.5)
        button(frame, "troop_icon_bg_blue", "troop_icon_archer", x(0), top, unit * 0.95)
        button(frame, "troop_icon_bg_blue", "troop_icon_paladin", x(130), top, unit * 0.95, light = 0.45)
        button(frame, "troop_icon_bg_purple", "troop_icon_ogre", x(260), top, unit * 0.95)
        val found = SlotLocator(icons).locate(frame)
        assertEquals("quân ở $width x $height", 3, found.troops.size)
        assertEquals("phép ở $width x $height", 3, found.spells.size)
        found.troops.zip(listOf(0, 130, 260)).forEach { (slot, at) -> near(slot.bounds, x(at), top, unit) }
        found.spells.zip(listOf(-460, -330, -200)).forEach { (slot, at) -> near(slot.bounds, x(at), top, unit) }
        assertEquals(listOf(false, true, false), found.spells.map { it.isHeal })
    }

    private fun near(r: RectPx, left: Int, top: Int, unit: Double) =
        assertTrue("$r, cần gần ($left,$top)", abs(r.left - left) <= 8 * unit && abs(r.top - top) <= 8 * unit)

    @Test fun `slots are found from the button frames at 720p`() = check(1280, 720, 1.0)
    @Test fun `slots are found from the button frames at 2400x1080`() = check(2400, 1080, 1.6875)

    @Test fun `a battlefield without buttons has no slots`() {
        val found = SlotLocator(icons).locate(Pictures.noise(1280, 720, 21, blur = 4.0))
        assertTrue(found.troops.isEmpty() && found.spells.isEmpty())
    }
}
