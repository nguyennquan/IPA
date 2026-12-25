package com.nguyennquan.rr2autofarmer.battle

import com.nguyennquan.rr2autofarmer.settings.FarmSettings
import com.nguyennquan.rr2autofarmer.vision.BattleHud
import com.nguyennquan.rr2autofarmer.vision.SlotState

/** Giãn dần khoảng cách giữa các lần nhấn vào một ô không có phản ứng, để không nhấn liên tục vô ích. */
internal class TapBackoff(private val baseMs: Long, private val maxMs: Long) {
    private class Entry(var lastTapMs: Long, var fruitless: Int)

    private val entries = HashMap<Int, Entry>()

    fun mayTap(slot: Int, now: Long): Boolean {
        val e = entries[slot] ?: return true
        val wait = (baseMs shl (e.fruitless - 1).coerceAtMost(10)).coerceAtMost(maxMs)
        return now - e.lastTapMs >= wait
    }

    fun onTapped(slot: Int, now: Long) {
        val e = entries.getOrPut(slot) { Entry(now, 0) }
        e.lastTapMs = now
        e.fruitless++
    }

    /** Ô đã tối đi, nghĩa là cú nhấn trước có tác dụng. */
    fun onReacted(slot: Int) {
        entries.remove(slot)
    }

    fun clear() = entries.clear()
}

/** Chọn ô quân để triệu hồi: chỉ ô sáng, theo thứ tự ưu tiên. */
class TroopController(private val settings: FarmSettings) {
    private val backoff = TapBackoff(baseMs = 800, maxMs = 3_000)

    fun begin() = backoff.clear()

    fun choose(hud: BattleHud, now: Long): SlotState? {
        if (!settings.autoSummonTroops) return null
        hud.troops.filterNot { it.ready }.forEach { backoff.onReacted(it.index) }
        val usable = hud.troops.filter { it.ready && it.confidence >= settings.confidenceThreshold && backoff.mayTap(it.index, now) }
        return settings.troopPriority.firstNotNullOfOrNull { wanted -> usable.firstOrNull { it.index == wanted } }
    }

    fun onTapped(slot: Int, now: Long) = backoff.onTapped(slot, now)
}

/** Chọn phép: hồi máu trước khi máu thấp; phép khác chỉ dùng khi đang giao tranh hoặc đã chờ quá lâu. */
class SpellController(private val settings: FarmSettings) {
    private val backoff = TapBackoff(baseMs = 1_500, maxMs = 8_000)
    private var lastCastMs = 0L
    private var hasCast = false

    fun begin(now: Long) {
        backoff.clear()
        lastCastMs = now
        hasCast = false
    }

    fun choose(hud: BattleHud, fighting: Boolean, now: Long): SlotState? {
        if (!settings.autoUseSpells) return null
        hud.spells.filterNot { it.ready }.forEach { backoff.onReacted(it.index) }
        val usable = hud.spells.filter { it.ready && it.confidence >= settings.confidenceThreshold && backoff.mayTap(it.index, now) }
        if (hasCast && now - lastCastMs < GAP_MS) return null

        val health = hud.heroHealth
        val healSlot = settings.healSpellSlot.takeIf { it > 0 } ?: hud.spells.firstOrNull { it.isHeal }?.index ?: 0
        if (healSlot > 0 && health != null && health * 100 < settings.healBelowPercent) {
            usable.firstOrNull { it.index == healSlot }?.let { return it }
        }
        if (!fighting && now - lastCastMs < IDLE_CAST_MS) return null
        val order = when {
            healSlot == 0 -> settings.spellOrder
            health != null -> settings.spellOrder - healSlot
            else -> settings.spellOrder - healSlot + healSlot // không đo được máu thì để phép hồi máu dùng sau cùng
        }
        return order.firstNotNullOfOrNull { wanted -> usable.firstOrNull { it.index == wanted } }
    }

    fun onTapped(slot: Int, now: Long) {
        backoff.onTapped(slot, now)
        lastCastMs = now
        hasCast = true
    }

    private companion object {
        const val GAP_MS = 1_500L
        const val IDLE_CAST_MS = 20_000L
    }
}
