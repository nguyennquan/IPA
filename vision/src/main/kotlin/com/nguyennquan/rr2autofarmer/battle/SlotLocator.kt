package com.nguyennquan.rr2autofarmer.battle

import com.nguyennquan.rr2autofarmer.core.FrameSize
import com.nguyennquan.rr2autofarmer.core.GameUiScale
import com.nguyennquan.rr2autofarmer.core.RectPx
import com.nguyennquan.rr2autofarmer.vision.IconMatch
import com.nguyennquan.rr2autofarmer.vision.IconSearch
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
 *
 * Viền nút mảnh nên chỉ khớp khi cỡ sai không quá 2 %: phải hỏi đúng cỡ game vẽ chứ không dò cách quãng được.
 */
class SlotLocator(private val icons: IconSet, private val matcher: IconSearch = TemplateMatcher) {
    /** Một loại nút và cỡ đã thấy của nó so với cỡ gốc. Game vẽ các nút cùng loại to bằng nhau và giữ cỡ đó suốt phiên. */
    private class Kind(val frames: List<IconTemplate>) {
        var size: Float? = null
    }

    private val troopKind = Kind(icons.troopFrames)
    private val spellKind = Kind(icons.spellFrames)

    /** [everySize]: dò cả những cỡ game hiện không dùng, tốn gấp nhiều lần; chỉ đáng làm khi các lần dò thường không thấy ô nào. */
    fun locate(rgb: Mat, everySize: Boolean = false): SlotLayout {
        val zone = RectPx(0, (rgb.rows() * 0.5f).toInt(), rgb.cols(), rgb.rows())
        val unit = GameUiScale.pixelsPerUnit(FrameSize(rgb.cols(), rgb.rows()))
        val troops = frames(rgb, troopKind, zone, unit, everySize)
        val spells = frames(rgb, spellKind, zone, unit, everySize)
        // Một chỗ chỉ có thể là một loại nút: giữ loại khớp hơn.
        val onlyTroops = troops.filter { t -> spells.none { it.bounds.intersects(t.bounds) && it.score > t.score } }
        val onlySpells = spells.filter { s -> onlyTroops.none { it.bounds.intersects(s.bounds) } }
        return SlotLayout(
            onlyTroops.map { FoundSlot(it.bounds, it.score) },
            onlySpells.map { FoundSlot(it.bounds, it.score, isHeal = spellIn(rgb, it) == IconSet.HEAL) },
        )
    }

    /** Dò khung nút là phép tính đắt nhất trong trận, nên hỏi cỡ đã thấy trước và chỉ hỏi tiếp khi cỡ đó không thấy gì. */
    private fun frames(rgb: Mat, kind: Kind, zone: RectPx, unit: Float, everySize: Boolean): List<IconMatch> {
        fun at(sizes: List<Float>) = kind.frames.flatMap { t -> matcher.findAll(rgb, t, zone, sizes.map { it * t.scaleFor(unit) }, MIN_SCORE, MAX_SLOTS, goodEnough = 1f).map { t to it } }
        val steps = listOfNotNull(kind.size?.let(::listOf), GAME_SIZES, OTHER_SIZES.takeIf { everySize })
        val found = steps.firstNotNullOfOrNull { sizes -> at(sizes).ifEmpty { null } }.orEmpty()
        found.maxByOrNull { it.second.score }?.takeIf { it.second.score >= SURE }?.let { (template, match) -> kind.size = match.scale / template.scaleFor(unit) }
        val all = found.map { it.second }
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

        /** Khớp từ mức này mới đủ chắc để từ đó chỉ dò đúng một cỡ. */
        const val SURE = 0.85f

        /** `BattleMainFrame` của bản 12.11.0 giới hạn ô ở 128 đơn vị, nhân 0,8 khi chọn kiểu điều khiển hero khác. Ảnh khung rộng đúng 128. */
        val GAME_SIZES = listOf(1f, 0.8f)
        val OTHER_SIZES = generateSequence(0.62f) { it * 1.04f }.takeWhile { it < 1.25f }.toList()
    }
}
