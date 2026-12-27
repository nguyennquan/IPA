package com.nguyennquan.rr2autofarmer.battle

import com.nguyennquan.rr2autofarmer.core.FrameSize
import com.nguyennquan.rr2autofarmer.core.GameUiScale
import com.nguyennquan.rr2autofarmer.core.RectPx
import com.nguyennquan.rr2autofarmer.vision.IconMatch
import com.nguyennquan.rr2autofarmer.vision.IconSet
import com.nguyennquan.rr2autofarmer.vision.IconTemplate
import com.nguyennquan.rr2autofarmer.vision.TemplateMatcher
import org.opencv.core.Mat

data class FoundSlot(val bounds: RectPx, val score: Float, val isHeal: Boolean = false)

data class SlotLayout(val troops: List<FoundSlot>, val spells: List<FoundSlot>) {
    val size: Int get() = troops.size + spells.size
}

/**
 * Tìm ô quân và ô phép ở nửa dưới màn hình bằng khung nút của game: khung khiên là quân, khung tròn là phép.
 *
 * Nhờ vậy không cần toạ độ cố định cho từng độ phân giải. Ô được đánh số từ trái sang phải.
 */
class SlotLocator(private val icons: IconSet) {

    fun locate(rgb: Mat): SlotLayout {
        val zone = RectPx(0, (rgb.rows() * 0.5f).toInt(), rgb.cols(), rgb.rows())
        val unit = GameUiScale.pixelsPerUnit(FrameSize(rgb.cols(), rgb.rows()))
        val troops = frames(rgb, icons.troopFrames, zone, unit)
        val spells = frames(rgb, icons.spellFrames, zone, unit)
        // Một chỗ chỉ có thể là một loại nút: giữ loại khớp hơn.
        val onlyTroops = troops.filter { t -> spells.none { it.bounds.intersects(t.bounds) && it.score > t.score } }
        val onlySpells = spells.filter { s -> onlyTroops.none { it.bounds.intersects(s.bounds) } }
        return SlotLayout(
            onlyTroops.map { FoundSlot(it.bounds, it.score) },
            onlySpells.map { FoundSlot(it.bounds, it.score, isHeal = spellIn(rgb, it) == IconSet.HEAL) },
        )
    }

    private fun frames(rgb: Mat, templates: List<IconTemplate>, zone: RectPx, unit: Float): List<IconMatch> {
        val all = templates.flatMap { t -> TemplateMatcher.findAll(rgb, t, zone, SCALES.map { it * t.scaleFor(unit) }, MIN_SCORE, MAX_SLOTS, goodEnough = 1f) }
        val best = ArrayList<IconMatch>()
        for (m in all.sortedByDescending { it.score }) if (best.none { it.bounds.intersects(m.bounds) }) best += m
        return best.take(MAX_SLOTS).sortedBy { it.bounds.left }
    }

    private fun spellIn(rgb: Mat, slot: IconMatch): String? = icons.spells.mapNotNull { (name, icon) ->
        // Icon phép vẽ cùng cỡ với khung nút, nên bề rộng của khung cho biết tỷ lệ.
        val scale = slot.bounds.width.toFloat() / icon.rgb.cols()
        TemplateMatcher.find(rgb, icon, slot.bounds.expand(slot.bounds.width / 10, slot.bounds.height / 10), listOf(scale * 0.94f, scale, scale * 1.06f), MIN_SPELL_SCORE)?.let { name to it.score }
    }.maxByOrNull { it.second }?.first

    private companion object {
        const val MAX_SLOTS = 4
        const val MIN_SCORE = 0.72f
        const val MIN_SPELL_SCORE = 0.65f
        val SCALES = listOf(0.60f, 0.68f, 0.77f, 0.86f, 0.95f, 1.05f, 1.17f)
    }
}
