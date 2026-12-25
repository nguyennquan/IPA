package com.nguyennquan.rr2autofarmer.battle

import com.nguyennquan.rr2autofarmer.settings.FarmSettings
import com.nguyennquan.rr2autofarmer.vision.BattleHud
import com.nguyennquan.rr2autofarmer.vision.ScreenKind

enum class BattleSignal { RUNNING, PAUSED, HERO_DOWN, VICTORY, DEFEAT, TIMEOUT }

/** Theo dõi một trận: thời gian, giao tranh, hero gục, kết quả. Kết quả phải thấy ở hai khung hình liên tiếp. */
class BattleMonitor(private val settings: FarmSettings) {
    private var startedAt = 0L
    private var lastScreen: ScreenKind? = null
    private var lastHealth: Float? = null
    private var lastCastleHealth: Float? = null
    private var lastCombatMs = Long.MIN_VALUE / 2

    fun begin(now: Long) {
        startedAt = now
        lastScreen = null
        lastHealth = null
        lastCastleHealth = null
        lastCombatMs = Long.MIN_VALUE / 2
    }

    fun elapsedMs(now: Long): Long = now - startedAt

    fun onScreen(screen: ScreenKind, now: Long): BattleSignal {
        val confirmed = screen == lastScreen
        lastScreen = screen
        val signal = when (screen) {
            ScreenKind.RESULT_VICTORY -> BattleSignal.VICTORY
            ScreenKind.RESULT_DEFEAT -> BattleSignal.DEFEAT
            ScreenKind.REVIVE -> BattleSignal.HERO_DOWN
            ScreenKind.BATTLE_PAUSED -> BattleSignal.PAUSED
            else -> null
        }
        return when {
            signal != null -> if (confirmed) signal else BattleSignal.RUNNING
            elapsedMs(now) > settings.maximumBattleSeconds * 1_000L -> BattleSignal.TIMEOUT
            else -> BattleSignal.RUNNING
        }
    }

    fun onHud(hud: BattleHud, now: Long) {
        if (dropped(lastHealth, hud.heroHealth) || dropped(lastCastleHealth, hud.enemyCastleHealth)) lastCombatMs = now
        hud.heroHealth?.let { lastHealth = it }
        hud.enemyCastleHealth?.let { lastCastleHealth = it }
    }

    fun isFighting(now: Long): Boolean = now - lastCombatMs <= COMBAT_MEMORY_MS

    private fun dropped(before: Float?, after: Float?): Boolean = before != null && after != null && before - after >= HEALTH_STEP

    private companion object {
        const val COMBAT_MEMORY_MS = 4_000L
        const val HEALTH_STEP = 0.015f
    }
}
