package com.nguyennquan.rr2autofarmer.assets

import com.nguyennquan.rr2autofarmer.ocr.DigitGlyphs
import com.nguyennquan.rr2autofarmer.ocr.DigitReader
import com.nguyennquan.rr2autofarmer.vision.IconId
import com.nguyennquan.rr2autofarmer.vision.IconSet
import com.nguyennquan.rr2autofarmer.vision.IconTemplate
import java.io.IOException
import java.util.Locale

/** Nơi đọc asset của bản game đang cài. `null` nếu không có file. */
fun interface GameAssetSource {
    @Throws(IOException::class)
    fun open(name: String): ByteArray?
}

/** Ảnh mẫu và bộ đọc số lấy từ game. [missing] liệt kê file không có hoặc không giải mã được. */
class GameAssets(val icons: IconSet, private val glyphs: DigitGlyphs?, val missing: List<String>) {
    val digits: DigitReader? = glyphs?.let(::DigitReader)
    val isComplete: Boolean get() = missing.isEmpty()

    fun release() {
        icons.release()
        glyphs?.release()
    }
}

/** Đọc các icon cần dùng từ bản game đã cài. Thiếu file nào thì bỏ icon đó và báo lại, không dừng cả quá trình. */
object GameAssetLoader {
    private class Icon(val file: String, val unitsWide: Float? = null)

    // Bề rộng tính theo đơn vị UI; icon không ghi bề rộng được vẽ đúng cỡ ảnh gốc.
    private val icons = mapOf(
        IconId.BATTLE to Icon("button_icon_battle.ntx", 165f),
        IconId.BACK to Icon("button_icon_back.ntx", 80f),
        IconId.PAUSE to Icon("pause_button.ntx", 80f),
        IconId.CLOSE to Icon("menu_button_close.ntx"),
        IconId.CROWN to Icon("crowns_01.ntx"),
        IconId.TROPHY to Icon("icon_achievements.ntx", 40f),
    )

    // Icon tiền xoay hoặc lấp lánh liên tục nên phải nạp mọi khung hình của nó.
    private val money = mapOf(
        IconId.PEARL to List(33) { "gui_pearl_128_anim%03d.ntx".format(Locale.US, it) },
        IconId.GEM to List(16) { "gui_gem_x2_anim%04d.ntx".format(Locale.US, it) },
        IconId.GOLD to List(16) { "gui_gold_anim%04d.ntx".format(Locale.US, it) },
        IconId.FOOD to listOf("bar_food.ntx"),
    )

    /** Trên nút có giá, icon của loại tiền nào cũng rộng chừng này. */
    private const val MONEY_WIDTH = 32f

    private val troopFrames = listOf("troop_icon_bg_blue.ntx", "troop_icon_bg_purple.ntx")
    private val spellFrames = listOf("spell_icon_bg_blue.ntx", "spell_icon_bg_purple.ntx")

    // Nạp mọi phép để phép hồi máu phải khớp hơn các phép còn lại mới được nhận ra.
    private val spells = listOf(
        "balllightning", "blackmagic", "bladestorm", "bloodpact", "earthquake", "fire", "flute", "hammerstrike", IconSet.HEAL,
        "heatray", "shield", "snowstorm", "sonicblast", "stun", "toxiccloud",
    )

    private const val FONT = "font_medium.font"
    private const val FONT_PAGE = "font_mediumdefaultfont_p00_00.ntx"

    fun load(source: GameAssetSource): GameAssets {
        val missing = ArrayList<String>()

        fun bytes(name: String): ByteArray? = try { source.open(name) } catch (_: IOException) { null }

        fun texture(name: String): NtxTexture? = bytes(name)?.let(NtxTexture::decode).also { if (it == null) missing += name }

        fun template(name: String, unitsWide: Float? = null): IconTemplate? =
            texture(name)?.let { IconTemplate(name.removeSuffix(".ntx"), it.rgb, it.alpha, unitsWide ?: it.width.toFloat()) }

        fun animated(names: List<String>): IconTemplate? {
            val frames = names.mapNotNull(::texture).ifEmpty { return null }
            return IconTemplate.averageOf(names.first().removeSuffix(".ntx"), frames.map { it.rgb to it.alpha }, MONEY_WIDTH).also { frames.forEach(NtxTexture::release) }
        }

        fun frame(name: String): IconTemplate? = template(name)?.let { whole -> whole.rimOnly().also { whole.mask.release() } }

        val set = IconSet(
            icons = icons.mapNotNull { (id, icon) -> template(icon.file, icon.unitsWide)?.let { id to it } }.toMap() +
                money.mapNotNull { (id, names) -> animated(names)?.let { id to it } },
            troopFrames = troopFrames.mapNotNull(::frame),
            spellFrames = spellFrames.mapNotNull(::frame),
            spells = spells.mapNotNull { name -> template("spell_icon_$name.ntx")?.let { name to it } }.toMap(),
        )
        val font = bytes(FONT)?.let(GameFont::parse)
        if (font == null) missing += FONT
        val page = texture(FONT_PAGE)
        val glyphs = if (font == null || page == null) null else DigitGlyphs.fromGame(font, mapOf(0 to page))
        page?.release()
        return GameAssets(set, glyphs, missing)
    }
}
