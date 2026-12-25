package com.nguyennquan.rr2autofarmer.battle

import com.nguyennquan.rr2autofarmer.core.FrameSize
import com.nguyennquan.rr2autofarmer.core.RectPx
import com.nguyennquan.rr2autofarmer.settings.FarmSettings
import com.nguyennquan.rr2autofarmer.vision.BattleHud
import com.nguyennquan.rr2autofarmer.vision.CameraMotion
import com.nguyennquan.rr2autofarmer.vision.ScreenKind
import com.nguyennquan.rr2autofarmer.vision.SlotState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BattleControllersTest {
    private val frame = FrameSize(1280, 720)

    private fun slot(i: Int, ready: Boolean, confidence: Float = 0.95f) =
        SlotState(i, RectPx(100 * i, 600, 100 * i + 80, 680), ready, confidence)

    private fun hud(vararg ready: Boolean) = BattleHud(
        troops = ready.mapIndexed { i, r -> slot(i + 1, r) }, spells = ready.mapIndexed { i, r -> slot(i + 1, r) }, heroHealth = 1f,
    )

    // --- quân ---

    @Test fun `a troop is summoned when its button is ready`() =
        assertEquals(1, TroopController(FarmSettings()).choose(hud(true, true, true), 0)?.index)

    @Test fun `no troop is summoned without enough energy`() =
        assertNull(TroopController(FarmSettings()).choose(hud(false, false, false), 0))

    @Test fun `the configured priority decides between ready troops`() {
        val c = TroopController(FarmSettings(troopPriority = listOf(3, 2, 1)))
        assertEquals(3, c.choose(hud(true, true, true), 0)?.index)
        assertEquals(2, c.choose(hud(true, true, false), 0)?.index)
    }

    @Test fun `an uncertain slot is left alone`() =
        assertNull(TroopController(FarmSettings()).choose(BattleHud(troops = listOf(slot(1, true, confidence = 0.3f))), 0))

    @Test fun `a slot that does not react is tapped less and less often`() {
        val c = TroopController(FarmSettings(troopPriority = listOf(1)))
        val stuck = BattleHud(troops = listOf(slot(1, true)))
        var taps = 0
        for (t in 0L until 10_000L step 100L) if (c.choose(stuck, t) != null) { c.onTapped(1, t); taps++ }
        assertTrue("taps=$taps", taps in 2..7)
    }

    // --- phép ---

    private fun spells(settings: FarmSettings = FarmSettings()) = SpellController(settings).also { it.begin(0) }

    @Test fun `a ready spell is cast during a fight`() =
        assertEquals(1, spells().choose(hud(true, true, true), fighting = true, now = 5_000)?.index)

    @Test fun `a heal spell recognised by its icon is used first without any setting`() {
        val hud = BattleHud(spells = listOf(slot(1, true), slot(2, true).copy(isHeal = true)), heroHealth = 0.2f)
        assertEquals(2, spells().choose(hud, fighting = false, now = 5_000)?.index)
        assertEquals("máu đầy thì không phí phép hồi máu", 1, spells().choose(hud.copy(heroHealth = 1f), fighting = true, now = 5_000)?.index)
        val onlyHeal = BattleHud(spells = listOf(slot(2, true).copy(isHeal = true)), heroHealth = 1f)
        assertNull(spells().choose(onlyHeal, fighting = true, now = 5_000))
    }

    @Test fun `the heal slot chosen by the user wins over the recognised one`() {
        val hud = BattleHud(spells = listOf(slot(1, true), slot(2, true).copy(isHeal = true)), heroHealth = 0.2f)
        assertEquals(1, spells(FarmSettings(healSpellSlot = 1)).choose(hud, fighting = false, now = 5_000)?.index)
    }

    @Test fun `a spell on cooldown is not touched`() =
        assertNull(spells().choose(hud(false, false, false), fighting = true, now = 5_000))

    @Test fun `spells are saved while nothing happens but not forever`() {
        val c = spells()
        assertNull(c.choose(hud(true, true, true), fighting = false, now = 5_000))
        assertEquals(1, c.choose(hud(true, true, true), fighting = false, now = 30_000)?.index)
    }

    @Test fun `healing comes first when health is low`() {
        val c = spells(FarmSettings(healSpellSlot = 2))
        assertEquals(2, c.choose(hud(true, true, true).copy(heroHealth = 0.30f), fighting = true, now = 5_000)?.index)
    }

    @Test fun `the heal is kept for later while the hero is healthy`() {
        val c = spells(FarmSettings(healSpellSlot = 1, spellOrder = listOf(1, 2, 3)))
        assertEquals(2, c.choose(hud(true, true, true).copy(heroHealth = 0.9f), fighting = true, now = 5_000)?.index)
    }

    @Test fun `two spells are not cast at the same moment`() {
        val c = spells()
        c.onTapped(1, 5_000)
        assertNull(c.choose(hud(false, true, true), fighting = true, now = 5_300))
        assertEquals(2, c.choose(hud(false, true, true), fighting = true, now = 7_000)?.index)
    }

    // --- hero ---

    @Test fun `the hero target stays inside the playfield`() {
        for (size in listOf(FrameSize(1280, 720), FrameSize(2400, 1080), FrameSize(1920, 1080))) {
            val c = HeroController(size)
            repeat(40) {
                val p = c.target(BattleHud(progress = 0.1f), it * 1_000L)
                assertTrue("$size $p", p.x >= size.width * 0.12f && p.x <= size.width * 0.88f && p.y >= size.height * 0.12f && p.y <= size.height * 0.80f)
            }
        }
    }

    @Test fun `the heading is kept while the hero advances`() {
        val c = HeroController(frame)
        val first = c.target(BattleHud(progress = 0.00f), 0)
        for (i in 1..20) assertEquals(first, c.target(BattleHud(progress = 0.01f * i), i * 1_000L))
        assertFalse(c.isStuck)
    }

    @Test fun `a hero that no longer advances tries other directions`() {
        val c = HeroController(frame)
        val first = c.target(BattleHud(progress = 0.2f), 0)
        val later = (1..12).map { c.target(BattleHud(progress = 0.2f), it * 1_000L) }
        assertTrue(c.isStuck)
        assertNotEquals(first, later.last())
        assertTrue("đã thử ${later.distinct().size} hướng", later.distinct().size >= 3)
    }

    @Test fun `the direction that worked is kept after being stuck`() {
        val c = HeroController(frame)
        var t = 0L
        while (!c.isStuck) { c.target(BattleHud(progress = 0.2f), t); t += 500 }
        repeat(4) { c.target(BattleHud(progress = 0.2f), t); t += 500 }
        val good = c.target(BattleHud(progress = 0.2f), t)
        var progress = 0.2f
        repeat(10) { t += 500; progress += 0.02f; assertEquals(good, c.target(BattleHud(progress = progress), t)) }
        assertFalse(c.isStuck)
    }

    @Test fun `camera motion replaces a missing progress bar`() {
        val c = HeroController(frame)
        val first = c.target(BattleHud(motion = CameraMotion(-9f, 0f, 0.9f)), 0)
        for (i in 1..20) assertEquals(first, c.target(BattleHud(motion = CameraMotion(-9f, 0f, 0.9f)), i * 1_000L))
        for (i in 21..34) c.target(BattleHud(motion = CameraMotion(0f, 0f, 0.9f)), i * 1_000L)
        assertTrue(c.isStuck)
    }

    // --- theo dõi trận ---

    private fun monitor() = BattleMonitor(FarmSettings(maximumBattleSeconds = 60)).also { it.begin(1_000) }

    @Test fun `victory and defeat need two frames`() {
        val m = monitor()
        assertEquals(BattleSignal.RUNNING, m.onScreen(ScreenKind.BATTLE, 2_000))
        assertEquals(BattleSignal.RUNNING, m.onScreen(ScreenKind.RESULT_VICTORY, 3_000))
        assertEquals(BattleSignal.VICTORY, m.onScreen(ScreenKind.RESULT_VICTORY, 3_400))
        val d = monitor()
        d.onScreen(ScreenKind.RESULT_DEFEAT, 3_000)
        assertEquals(BattleSignal.DEFEAT, d.onScreen(ScreenKind.RESULT_DEFEAT, 3_400))
    }

    @Test fun `a fallen hero is reported from the revive screen`() {
        val m = monitor()
        m.onScreen(ScreenKind.REVIVE, 3_000)
        assertEquals(BattleSignal.HERO_DOWN, m.onScreen(ScreenKind.REVIVE, 3_400))
    }

    @Test fun `a battle that never ends times out`() {
        val m = monitor()
        assertEquals(BattleSignal.RUNNING, m.onScreen(ScreenKind.BATTLE, 60_900))
        assertEquals(BattleSignal.TIMEOUT, m.onScreen(ScreenKind.BATTLE, 61_001))
    }

    @Test fun `falling health means a fight and full health at speed does not`() {
        val m = monitor()
        m.onHud(BattleHud(heroHealth = 1f, motion = CameraMotion(8f, 0f, 0.9f)), 2_000)
        assertFalse(m.isFighting(2_000))
        m.onHud(BattleHud(heroHealth = 0.9f, motion = CameraMotion(0f, 0f, 0.9f)), 2_500)
        assertTrue(m.isFighting(2_600))
        assertFalse(m.isFighting(9_000))
    }
}
