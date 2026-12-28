package com.nguyennquan.rr2autofarmer.automation.handlers

import com.nguyennquan.rr2autofarmer.automation.FarmSession
import com.nguyennquan.rr2autofarmer.automation.GameState
import com.nguyennquan.rr2autofarmer.automation.Gesture
import com.nguyennquan.rr2autofarmer.automation.HaltCause
import com.nguyennquan.rr2autofarmer.automation.HeroMove
import com.nguyennquan.rr2autofarmer.automation.ObservationRequest
import com.nguyennquan.rr2autofarmer.automation.StateHandler
import com.nguyennquan.rr2autofarmer.automation.Step
import com.nguyennquan.rr2autofarmer.automation.follow
import com.nguyennquan.rr2autofarmer.battle.BattleSignal
import com.nguyennquan.rr2autofarmer.battle.HeroController
import com.nguyennquan.rr2autofarmer.recovery.Problem
import com.nguyennquan.rr2autofarmer.vision.ScreenKind
import com.nguyennquan.rr2autofarmer.vision.ScreenObservation
import com.nguyennquan.rr2autofarmer.vision.UiElement
import kotlin.math.hypot

/**
 * Một nhịp chiến đấu: IN_BATTLE chụp một khung hình, sau đó CHECK_HERO_HEALTH → USE_SPELL → SUMMON_TROOPS chọn việc
 * trên chính khung hình đó, và MOVE_HERO gộp tất cả thành một cử chỉ duy nhất.
 */
internal object BattleHandler : StateHandler {
    override fun waitsForUser(session: FarmSession) = !session.settings.autoBattle

    override fun request(session: FarmSession, state: GameState) = ObservationRequest(state, battleHud = true)

    override fun handle(session: FarmSession, state: GameState): Step {
        val observation = session.observation ?: return Step.Wait()
        val now = session.now()
        if (observation.screen == ScreenKind.BATTLE && !session.battleOpen) open(session, observation, now)
        return when (session.monitor.onScreen(observation.screen, now)) {
            BattleSignal.VICTORY, BattleSignal.DEFEAT -> Step.Go(GameState.BATTLE_FINISHED, "thấy màn hình kết quả")
            BattleSignal.HERO_DOWN -> Step.Go(GameState.CHECK_HERO_HEALTH, "hero đã gục")
            BattleSignal.PAUSED -> observation.find(UiElement.RESUME_BUTTON)?.let { Step.Tap(it) } ?: Step.Retry("chưa thấy nút tiếp tục trận")
            BattleSignal.TIMEOUT ->
                Step.Go(GameState.RECOVERY, "trận quá ${session.settings.maximumBattleSeconds} giây", Problem.BATTLE_TIMEOUT)
            BattleSignal.RUNNING -> running(session, observation, state, now)
        }
    }

    private fun open(session: FarmSession, observation: ScreenObservation, now: Long) {
        session.battleOpen = true
        session.loopOpen = true
        session.searchesForBattle = 0
        session.attacksWithoutBattle = 0
        session.pendingFood?.let { session.statistics.foodSpent(it.amount) }
        session.pendingFood = null
        session.monitor.begin(now)
        session.troops.begin()
        session.spells.begin(now)
        session.hero = HeroController(observation.size)
        session.statistics.battleStarted()
        session.info("Trận ${session.statistics.current.value.battles} bắt đầu")
        // Ô bị che thì không đọc được, mà thiếu ô cũng không có dấu hiệu gì để biết, nên dọn trước.
        session.uncover("các ô quân và ô phép")
    }

    private fun running(session: FarmSession, observation: ScreenObservation, state: GameState, now: Long): Step = when (observation.screen) {
        ScreenKind.BATTLE -> {
            observation.battle?.let { session.monitor.onHud(it, now) }
            when {
                session.monitor.isFrozen(now) -> Step.Halt(HaltCause.GAME_FROZEN)
                session.settings.autoBattle -> Step.Go(GameState.CHECK_HERO_HEALTH, "nhịp chiến đấu")
                else -> Step.Wait()
            }
        }
        // Khung hình đầu tiên của màn hình kết quả/hồi sinh: chờ khung thứ hai xác nhận.
        ScreenKind.RESULT_VICTORY, ScreenKind.RESULT_DEFEAT, ScreenKind.REVIVE, ScreenKind.BATTLE_PAUSED -> Step.Wait()
        ScreenKind.MAIN_MENU, ScreenKind.REWARD, ScreenKind.CHAMBER_OF_FORTUNE, ScreenKind.ITEM_FOUND ->
            Step.Go(GameState.BATTLE_FINISHED, "trận đã qua màn hình kết quả")
        else -> session.follow(state)
    }
}

/** Các bước con không chụp lại màn hình, dùng khung hình của nhịp hiện tại. */
internal object BattleActionHandler : StateHandler {
    private const val MOVE_MS = 550L

    override fun request(session: FarmSession, state: GameState): ObservationRequest? = null

    override fun handle(session: FarmSession, state: GameState): Step {
        val observation = session.observation ?: return Step.Go(GameState.IN_BATTLE, "chưa có khung hình")
        return when (state) {
            GameState.CHECK_HERO_HEALTH -> checkHealth(session, observation)
            GameState.USE_SPELL -> chooseSpell(session, observation)
            GameState.SUMMON_TROOPS -> chooseTroop(session, observation)
            else -> act(session, observation)
        }
    }

    private fun checkHealth(session: FarmSession, observation: ScreenObservation): Step {
        session.fightSlots.clear()
        if (observation.screen == ScreenKind.REVIVE) {
            val retreat = observation.find(UiElement.RETREAT_BUTTON) ?: return Step.Go(GameState.IN_BATTLE, "chờ nút Rút lui")
            return Step.Tap(retreat, next = GameState.IN_BATTLE)
        }
        val health = observation.battle?.heroHealth
        val low = health != null && health * 100 < session.settings.healBelowPercent
        return Step.Go(GameState.USE_SPELL, if (low) "máu hero thấp ${(health!! * 100).toInt()}%" else "máu hero ổn")
    }

    private fun chooseSpell(session: FarmSession, observation: ScreenObservation): Step {
        val now = session.now()
        val hud = observation.battle ?: return Step.Go(GameState.SUMMON_TROOPS, "chưa thấy HUD")
        session.spells.choose(hud, session.monitor.isFighting(now), now)?.let { slot -> session.fightSlots += slot to { at -> session.spells.onTapped(slot.index, at) } }
        return Step.Go(GameState.SUMMON_TROOPS, "đã xét phép")
    }

    private fun chooseTroop(session: FarmSession, observation: ScreenObservation): Step {
        val hud = observation.battle ?: return Step.Go(GameState.MOVE_HERO, "chưa thấy HUD")
        session.troops.choose(hud, session.now())?.let { slot -> session.fightSlots += slot to { at -> session.troops.onTapped(slot.index, at) } }
        return Step.Go(GameState.MOVE_HERO, "đã xét quân")
    }

    private fun act(session: FarmSession, observation: ScreenObservation): Step {
        val hero = session.hero ?: return Step.Go(GameState.IN_BATTLE, "chưa mở trận")
        val hud = observation.battle
        if (observation.screen != ScreenKind.BATTLE || hud == null) return Step.Go(GameState.IN_BATTLE, "không còn trong trận")
        val now = session.now()
        val wasStuck = hero.isStuck
        val target = hero.target(hud, now, session.monitor.isFighting(now))
        if (hero.isStuck && !wasStuck) session.info("Hero đứng yên, thử hướng khác")
        val slots = session.fightSlots.toList()
        session.fightSlots.clear()
        val drift = hud.motion?.let { ", nền trôi ${hypot(it.dx, it.dy).toInt()} px, tin ${(it.confidence * 100).toInt()}%" }.orEmpty()
        val summary = "đi hướng ${hero.headingDegrees.toInt()}°$drift" + if (slots.isEmpty()) "" else ", chạm ${slots.size} ô quân/phép"
        return Step.Fight(Gesture.Combat(HeroMove(target, MOVE_MS), slots.map { it.first.bounds.center }), summary) {
            slots.forEach { (_, onTapped) -> onTapped(session.now()) }
        }
    }
}
