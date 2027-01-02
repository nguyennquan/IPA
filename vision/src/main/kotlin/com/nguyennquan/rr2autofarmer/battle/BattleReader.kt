package com.nguyennquan.rr2autofarmer.battle

import com.nguyennquan.rr2autofarmer.calibration.CalibrationProfile
import com.nguyennquan.rr2autofarmer.calibration.CalibrationRegion
import com.nguyennquan.rr2autofarmer.core.RectPx
import com.nguyennquan.rr2autofarmer.ocr.DigitReader
import com.nguyennquan.rr2autofarmer.vision.BattleHud
import com.nguyennquan.rr2autofarmer.vision.Frame
import com.nguyennquan.rr2autofarmer.vision.IconSet
import com.nguyennquan.rr2autofarmer.vision.SlotState

/** Đọc HUD trong trận. Vị trí ô lấy từ calibration nếu có, nếu không thì tự tìm bằng khung nút ở đầu trận. */
internal class BattleReader(
    icons: IconSet,
    private val digits: DigitReader?,
    private val calibration: CalibrationProfile?,
    private val locator: SlotLocator = SlotLocator(icons),
    private val clock: () -> Long = { System.nanoTime() / 1_000_000 },
) : AutoCloseable {
    private val slots = SlotReader()
    private val motion = CameraMotionEstimator()
    private var layout = SlotLayout(emptyList(), emptyList())
    private var startedMs: Long? = null
    private var searches = 0
    private var searchedMs = 0L

    override fun close() = motion.close()

    /** Trận kế tiếp bắt đầu lại từ đầu, dù máy nhanh hay chậm. */
    fun isOver() {
        startedMs = null
    }

    /** Khung hình chụp giữa hai lần nhìn, lúc ngón tay còn đặt. */
    fun glance(frame: Frame) = motion.glance(frame.rgb, frame.timeMs)

    fun read(frame: Frame): BattleHud {
        val startedMs = startedMs ?: frame.timeMs.also(::begin)
        if (mustSearch(frame.timeMs - startedMs)) search(frame)
        fun region(r: CalibrationRegion) = calibration?.pixels(r, frame.size)?.firstOrNull()
        // Con số trên cửa sổ nổi đứng yên, nên đọc nhầm nó thành đồng hồ thì app sẽ tưởng trận bị treo.
        fun visible(r: CalibrationRegion) = region(r)?.takeUnless(frame::covers)
        return BattleHud(
            heroHealth = visible(CalibrationRegion.HERO_HEALTH)?.let { BarReader.fill(frame.rgb, it) },
            heroPosition = region(CalibrationRegion.HERO_POSITION)?.center,
            timerSeconds = visible(CalibrationRegion.BATTLE_TIMER)?.let { seconds(frame, it) },
            troops = states(frame, layout.troops, firstKey = 0),
            spells = states(frame, layout.spells, firstKey = 100),
            motion = motion.update(frame.rgb, frame.timeMs),
        )
    }

    private fun begin(now: Long) {
        startedMs = now
        searches = 0
        searchedMs = 0
        layout = SlotLayout(emptyList(), emptyList())
        slots.reset()
        motion.reset()
    }

    /**
     * Tìm vài lần trong những giây đầu vì thông báo mở màn có thể che ô. Nhưng hero đứng chờ trong lúc tìm, và máy chậm mất nhiều giây
     * cho mỗi lần; đã thấy ô rồi thì tìm thêm chỉ được chiếm một phần nhỏ của trận.
     */
    private fun mustSearch(elapsedMs: Long): Boolean {
        val due = SEARCH_AT_MS.getOrNull(searches) ?: return false
        return elapsedMs >= if (layout.size == 0) due else maxOf(due, searchedMs * SEARCH_RARITY)
    }

    /** Giữ lần thấy nhiều ô nhất. */
    private fun search(frame: Frame) {
        searches++
        val troops = calibrated(frame, CalibrationRegion.troopSlots)
        val spells = calibrated(frame, CalibrationRegion.spellSlots)
        if (troops.isNotEmpty() && spells.isNotEmpty()) {
            layout = SlotLayout(emptyList(), emptyList())
            return
        }
        val lastChance = searches == SEARCH_AT_MS.size && layout.size == 0
        val from = clock()
        val found = locator.locate(frame.rgb, everySize = lastChance)
        searchedMs += clock() - from
        if (found.size > layout.size) layout = SlotLayout(if (troops.isEmpty()) found.troops else emptyList(), if (spells.isEmpty()) found.spells else emptyList())
    }

    private fun calibrated(frame: Frame, regions: List<CalibrationRegion>): List<Pair<Int, RectPx>> =
        regions.mapIndexedNotNull { i, r -> calibration?.pixels(r, frame.size)?.firstOrNull()?.let { i + 1 to it } }

    private fun states(frame: Frame, found: List<FoundSlot>, firstKey: Int): List<SlotState> {
        val manual = calibrated(frame, if (firstKey == 0) CalibrationRegion.troopSlots else CalibrationRegion.spellSlots)
        val areas = manual.map { (index, area) -> Triple(index, area, false) }.ifEmpty { found.mapIndexed { i, s -> Triple(i + 1, s.bounds, s.isHeal) } }
        return areas.filterNot { frame.covers(it.second) }.map { (index, area, heal) ->
            slots.read(frame.rgb, area, firstKey + index).copy(index = index, isHeal = heal)
        }
    }

    /** "1:23" đọc thành 123 vì dấu hai chấm quá nhỏ để tính là chữ số. */
    private fun seconds(frame: Frame, area: RectPx): Int? {
        val text = digits?.read(frame.rgb, area)?.takeIf { it.confidence >= 0.7f }?.text ?: return null
        val seconds = text.takeLast(2).toInt()
        val minutes = text.dropLast(2).ifEmpty { "0" }.toIntOrNull() ?: return null
        return if (minutes > 60) null else minutes * 60 + seconds
    }

    private companion object {
        val SEARCH_AT_MS = longArrayOf(0, 1_500, 4_000, 10_000)
        const val SEARCH_RARITY = 20
    }
}
