package com.nguyennquan.rr2autofarmer.automation.handlers

import com.nguyennquan.rr2autofarmer.automation.FarmSession
import com.nguyennquan.rr2autofarmer.automation.GameState
import com.nguyennquan.rr2autofarmer.automation.Gesture
import com.nguyennquan.rr2autofarmer.automation.HaltCause
import com.nguyennquan.rr2autofarmer.automation.ObservationRequest
import com.nguyennquan.rr2autofarmer.automation.ScreenRouter
import com.nguyennquan.rr2autofarmer.automation.StateHandler
import com.nguyennquan.rr2autofarmer.automation.Step
import com.nguyennquan.rr2autofarmer.automation.follow
import com.nguyennquan.rr2autofarmer.battle.BattleSignal
import com.nguyennquan.rr2autofarmer.battle.HeroController
import com.nguyennquan.rr2autofarmer.recovery.Problem
import com.nguyennquan.rr2autofarmer.vision.ScreenKind
import com.nguyennquan.rr2autofarmer.vision.ScreenObservation
import com.nguyennquan.rr2autofarmer.vision.UiElement

/**
 * Ghi nhận trận vừa mở, đúng một lần cho mỗi trận. Trên máy nhìn chậm, hero có thể gục hoặc trận đã xong trước khi app thấy
 * màn hình trận; đã nhấn Tấn công mà thấy các màn hình đó thì trận vẫn là có thật.
 */
internal fun FarmSession.openBattle(observation: ScreenObservation) {
    if (battleOpen) return
    battleOpen = true
    loopOpen = true
    searchesForBattle = 0
    attacksWithoutBattle = 0
    pendingFood?.let { statistics.foodSpent(it.amount) }
    pendingFood = null
    monitor.begin(now())
    troops.begin()
    spells.begin(now())
    hero = HeroController(observation.size)
    statistics.battleStarted()
    info("Trận ${statistics.current.value.battles} bắt đầu")
    // Ô bị che thì không đọc được, mà thiếu ô cũng không có dấu hiệu gì để biết, nên dọn trước.
    uncover("các ô quân và ô phép")
}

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
        if (observation.screen == ScreenKind.BATTLE || observation.screen in ScreenRouter.duringBattle && session.pendingFood != null) session.openBattle(observation)
        return when (session.monitor.onScreen(observation.screen, now)) {
            BattleSignal.VICTORY, BattleSignal.DEFEAT -> Step.Go(GameState.BATTLE_FINISHED, "thấy màn hình kết quả")
            BattleSignal.HERO_DOWN -> Step.Go(GameState.CHECK_HERO_HEALTH, "hero đã gục")
            BattleSignal.PAUSED -> observation.find(UiElement.RESUME_BUTTON)?.let { Step.Tap(it) } ?: Step.Retry("chưa thấy nút tiếp tục trận")
            BattleSignal.TIMEOUT ->
                Step.Go(GameState.RECOVERY, "trận quá ${session.settings.maximumBattleSeconds} giây", Problem.BATTLE_TIMEOUT)
            BattleSignal.RUNNING -> running(session, observation, state, now)
        }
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
        session.fightSlot = null
        if (observation.screen == ScreenKind.REVIVE) {
            val retreat = observation.find(UiElement.RETREAT_BUTTON) ?: return Step.Go(GameState.IN_BATTLE, "chờ nút Rút lui")
            return Step.Tap(retreat, next = GameState.IN_BATTLE)
        }
        val health = observation.battle?.heroHealth
        val seen = when {
            health == null -> "không thấy thanh máu hero"
            health * 100 < session.settings.healBelowPercent -> "máu hero thấp ${(health * 100).toInt()}%"
            else -> "máu hero ổn"
        }
        return Step.Go(GameState.USE_SPELL, seen)
    }

    private fun chooseSpell(session: FarmSession, observation: ScreenObservation): Step {
        val now = session.now()
        val hud = observation.battle ?: return Step.Go(GameState.SUMMON_TROOPS, "chưa thấy HUD")
        val fighting = session.monitor.isFighting(now) || session.hero?.isHeldUp(now) == true
        session.spells.choose(hud, fighting, now)?.let { slot -> session.fightSlot = slot to { at -> session.spells.onTapped(slot.index, at) } }
        return Step.Go(GameState.SUMMON_TROOPS, "đã xét phép")
    }

    private fun chooseTroop(session: FarmSession, observation: ScreenObservation): Step {
        if (session.fightSlot != null) return Step.Go(GameState.MOVE_HERO, "nhịp này đã dùng cho phép")
        val hud = observation.battle ?: return Step.Go(GameState.MOVE_HERO, "chưa thấy HUD")
        session.troops.choose(hud, session.now())?.let { slot -> session.fightSlot = slot to { at -> session.troops.onTapped(slot.index, at) } }
        return Step.Go(GameState.MOVE_HERO, "đã xét quân")
    }

    private fun act(session: FarmSession, observation: ScreenObservation): Step {
        val hero = session.hero ?: return Step.Go(GameState.IN_BATTLE, "chưa mở trận")
        val hud = observation.battle
        if (observation.screen != ScreenKind.BATTLE || hud == null) return Step.Go(GameState.IN_BATTLE, "không còn trong trận")
        val now = session.now()
        val wasStuck = hero.isStuck
        val wasLost = hero.isLost
        val oldWay = hero.main
        val move = hero.move(hud, now, session.monitor.isFighting(now), lookMs = now - observation.timeMs)
        if (hero.isStuck && !wasStuck) session.info("Hero đứng yên, thử đi vòng")
        if (hero.main != oldWay) session.info("Hướng ${oldWay.toInt()} độ không dẫn hero đi được, chuyển sang hướng ${hero.main.toInt()} độ")
        if (hero.isLost && !wasLost) session.info("Hero không đi theo hướng nào cả. Nếu trận nào cũng vậy, hãy khoanh lại vùng Vị trí hero ở mục Căn chỉnh")
        val slot = session.fightSlot
        session.fightSlot = null
        val drift = hud.motion?.let { ", $it" }.orEmpty()
        val summary = "đi hướng ${hero.headingDegrees.toInt()}°$drift" + if (slot == null) "" else ", chạm một ô quân/phép"
        return Step.Fight(Gesture.Combat(move, slot?.first?.bounds?.center), summary) { slot?.second?.invoke(session.now()) }
    }
}
