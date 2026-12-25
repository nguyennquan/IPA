package com.nguyennquan.rr2autofarmer.vision

import com.nguyennquan.rr2autofarmer.calibration.CalibrationRegion
import com.nguyennquan.rr2autofarmer.core.GameUiScale
import com.nguyennquan.rr2autofarmer.core.RectPx

/** Mọi ảnh mẫu lấy từ bản game đang cài trên máy. Khung nút dùng để tìm ô quân và ô phép, icon phép để nhận ra phép hồi máu. */
class IconSet(
    val icons: Map<IconId, IconTemplate>,
    val troopFrames: List<IconTemplate> = emptyList(),
    val spellFrames: List<IconTemplate> = emptyList(),
    val spells: Map<String, IconTemplate> = emptyMap(),
) {
    fun release() = (icons.values + troopFrames + spellFrames + spells.values).forEach { it.release() }

    companion object {
        const val HEAL = "heal"
    }
}

/** Ảnh mẫu người dùng tự cắt ở màn hình calibration, kèm chiều cao khung hình lúc cắt. */
class UserTemplate(val region: CalibrationRegion, val icon: IconTemplate, val frameHeight: Int)

/** Tìm icon đúng vùng và đúng cỡ; nhớ tỷ lệ đã khớp để những lần sau nhanh hơn. */
internal class IconFinder(private val icons: IconSet) {
    private val knownScale = HashMap<IconId, Float>()

    /** Icon đang bị phủ tối nghĩa là nằm sau một hộp thoại nên không được tính. */
    fun find(frame: Frame, id: IconId, zone: RectPx, minScore: Float = MIN_SCORE, minBrightness: Float = MIN_BRIGHTNESS): IconMatch? =
        findAll(frame, id, zone, 1, minScore, minBrightness).firstOrNull()

    fun findAll(frame: Frame, id: IconId, zone: RectPx, limit: Int, minScore: Float = MIN_SCORE, minBrightness: Float = MIN_BRIGHTNESS): List<IconMatch> {
        val icon = icons.icons[id] ?: return emptyList()
        val base = icon.scaleFor(GameUiScale.pixelsPerUnit(frame.size))
        val known = knownScale[id]
        val quick = if (known == null) emptyList() else search(frame, icon, zone, listOf(known * 0.95f, known, known * 1.05f), limit, minScore, minBrightness)
        val hits = quick.ifEmpty { search(frame, icon, zone, WIDE.map { it * base }, limit, minScore, minBrightness) }
        hits.firstOrNull()?.let { knownScale[id] = it.scale }
        return hits
    }

    private fun search(frame: Frame, icon: IconTemplate, zone: RectPx, scales: List<Float>, limit: Int, minScore: Float, minBrightness: Float) =
        TemplateMatcher.findAll(frame.rgb, icon, zone, scales, minScore, limit).filter { it.brightness >= minBrightness && !frame.covers(it.bounds) }

    /** Icon tiền tệ khớp nhất trong [zone]; hai loại quá sát điểm nhau thì coi như không biết. */
    fun currencyIn(frame: Frame, zone: RectPx): Pair<IconId, IconMatch>? {
        val ranked = CURRENCIES.mapNotNull { id -> find(frame, id, zone, minBrightness = 0f)?.let { id to it } }.sortedByDescending { it.second.score }
        val best = ranked.firstOrNull() ?: return null
        val rival = ranked.getOrNull(1)
        return best.takeIf { rival == null || best.second.score - rival.second.score >= CURRENCY_MARGIN }
    }

    companion object {
        const val MIN_SCORE = 0.76f
        const val MIN_BRIGHTNESS = 0.70f
        private const val CURRENCY_MARGIN = 0.04f
        private val CURRENCIES = listOf(IconId.GEM, IconId.GOLD, IconId.FOOD, IconId.PEARL)
        private val WIDE = listOf(0.56f, 0.64f, 0.74f, 0.85f, 0.98f, 1.12f, 1.29f, 1.48f)
    }
}
