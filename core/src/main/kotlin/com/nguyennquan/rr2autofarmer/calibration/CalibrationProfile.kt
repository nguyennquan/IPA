package com.nguyennquan.rr2autofarmer.calibration

import com.nguyennquan.rr2autofarmer.core.FrameSize
import com.nguyennquan.rr2autofarmer.core.RectPx
import com.nguyennquan.rr2autofarmer.core.RelativeRect
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

@Serializable
enum class CalibrationRegion(val allowsMany: Boolean = false) {
    DEFENSE_CUP, ATTACK, NEXT_OPPONENT, SEARCH,
    HERO_POSITION, HERO_HEALTH,
    TROOP_SLOT_1, TROOP_SLOT_2, TROOP_SLOT_3,
    SPELL_SLOT_1, SPELL_SLOT_2, SPELL_SLOT_3,
    BATTLE_TIMER, VICTORY, DEFEAT, CONTINUE, COLLECT, CHEST(allowsMany = true),
    GEMS, PEARLS, FOOD, GOLD,
    ;

    companion object {
        val troopSlots = listOf(TROOP_SLOT_1, TROOP_SLOT_2, TROOP_SLOT_3)
        val spellSlots = listOf(SPELL_SLOT_1, SPELL_SLOT_2, SPELL_SLOT_3)
    }
}

/** Ảnh mẫu người dùng tự cắt. [file] là tên file trong thư mục riêng của profile, không bao giờ là đường dẫn. */
@Serializable
data class CalibrationTemplate(
    val id: String,
    val name: String,
    val region: CalibrationRegion,
    val file: String,
    val frameWidth: Int,
    val frameHeight: Int,
)

/** Vị trí người dùng tự vẽ, lưu theo tỷ lệ 0..1 nên dùng lại được ở độ phân giải khác cùng tỷ lệ màn hình. */
@Serializable
data class CalibrationProfile(
    val id: String,
    val name: String,
    val frameWidth: Int,
    val frameHeight: Int,
    val regions: Map<CalibrationRegion, List<RelativeRect>> = emptyMap(),
    val templates: List<CalibrationTemplate> = emptyList(),
) {
    fun withRegion(region: CalibrationRegion, areas: List<RelativeRect>): CalibrationProfile {
        val kept = areas.filter { it.isValid }.let { if (region.allowsMany) it else it.takeLast(1) }
        return copy(regions = if (kept.isEmpty()) regions - region else regions + (region to kept))
    }

    fun pixels(region: CalibrationRegion, frame: FrameSize): List<RectPx> = regions[region].orEmpty().map { it.toPixels(frame) }

    /** Bỏ mọi thứ không hợp lệ thay vì tin file nhập từ bên ngoài. */
    fun sanitized(): CalibrationProfile {
        val clean = regions.entries.fold(copy(regions = emptyMap())) { profile, (region, areas) -> profile.withRegion(region, areas) }
        return clean.copy(templates = templates.filter { SAFE_FILE.matches(it.file) && it.frameWidth > 0 && it.frameHeight > 0 })
    }
}

private val SAFE_FILE = Regex("[A-Za-z0-9_-]{1,64}\\.png")

object CalibrationCodec {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = true }

    fun encode(profile: CalibrationProfile): String = json.encodeToString(CalibrationProfile.serializer(), profile)

    /** @throws IllegalArgumentException khi nội dung không phải profile hợp lệ. */
    fun decode(text: String): CalibrationProfile = try {
        json.decodeFromString(CalibrationProfile.serializer(), text).sanitized()
    } catch (e: SerializationException) {
        throw IllegalArgumentException("File calibration không hợp lệ", e)
    }
}
