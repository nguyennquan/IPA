package com.nguyennquan.rr2autofarmer.automation.handlers

import com.nguyennquan.rr2autofarmer.automation.FarmSession
import com.nguyennquan.rr2autofarmer.automation.GameState
import com.nguyennquan.rr2autofarmer.automation.HaltCause
import com.nguyennquan.rr2autofarmer.automation.ObservationRequest
import com.nguyennquan.rr2autofarmer.automation.StateHandler
import com.nguyennquan.rr2autofarmer.automation.Step
import com.nguyennquan.rr2autofarmer.automation.follow
import com.nguyennquan.rr2autofarmer.reward.ChestChoice
import com.nguyennquan.rr2autofarmer.settings.ItemAction
import com.nguyennquan.rr2autofarmer.vision.NumberField
import com.nguyennquan.rr2autofarmer.vision.ScreenKind
import com.nguyennquan.rr2autofarmer.vision.ScreenObservation
import com.nguyennquan.rr2autofarmer.vision.UiElement

private val collectButtons = listOf(UiElement.COLLECT_BUTTON, UiElement.CLAIM_BUTTON, UiElement.CONTINUE_BUTTON, UiElement.TAP_TO_CONTINUE)

private fun ScreenObservation.firstOf(wanted: List<UiElement>) = wanted.firstNotNullOfOrNull(::find)

/** BATTLE_FINISHED, VICTORY, DEFEAT: ghi đúng một kết quả cho mỗi trận. */
internal object ResultHandler : StateHandler {
    override fun request(session: FarmSession, state: GameState) = if (state == GameState.BATTLE_FINISHED) ObservationRequest(state) else null

    override fun handle(session: FarmSession, state: GameState): Step {
        if (state != GameState.BATTLE_FINISHED) return record(session, won = state == GameState.VICTORY)
        return when (session.observation?.screen) {
            ScreenKind.RESULT_VICTORY -> Step.Go(GameState.VICTORY, "chiến thắng")
            ScreenKind.RESULT_DEFEAT -> Step.Go(GameState.DEFEAT, "thất bại")
            ScreenKind.REWARD, ScreenKind.ITEM_FOUND, ScreenKind.CHAMBER_OF_FORTUNE, ScreenKind.CHAMBER_TRAP, ScreenKind.MAIN_MENU ->
                Step.Go(GameState.CLAIM_REWARD, "không thấy tiêu đề kết quả")
            else -> session.follow(state)
        }
    }

    private fun record(session: FarmSession, won: Boolean): Step {
        // Bước khôi phục có thể đi thẳng tới đây mà chưa qua màn hình trận lần nào.
        if (session.pendingFood != null) session.observation?.let(session::openBattle)
        if (session.battleOpen) {
            session.statistics.battleFinished(won)
            session.battleOpen = false
            session.chests.beginVisit()
        }
        return Step.Go(GameState.CLAIM_REWARD, if (won) "đã ghi trận thắng" else "đã ghi trận thua")
    }
}

internal object ClaimRewardHandler : StateHandler {
    override fun waitsForUser(session: FarmSession) = !session.settings.autoCollectRewards

    override fun handle(session: FarmSession, state: GameState): Step {
        val observation = session.observation ?: return Step.Wait()
        return when (observation.screen) {
            ScreenKind.RESULT_VICTORY, ScreenKind.RESULT_DEFEAT, ScreenKind.REWARD ->
                if (!session.settings.autoCollectRewards) Step.Wait() else observation.firstOf(collectButtons)?.let { Step.Tap(it) } ?: Step.Wait()
            ScreenKind.CHAMBER_OF_FORTUNE, ScreenKind.CHAMBER_TRAP -> Step.Go(GameState.OPEN_CHEST, "vào Phòng Vận may")
            ScreenKind.ITEM_FOUND -> Step.Go(GameState.COLLECT_ITEMS, "có vật phẩm")
            ScreenKind.MAIN_MENU -> Step.Go(GameState.UPDATE_STATISTICS, "đã về lâu đài")
            else -> session.follow(state)
        }
    }
}

internal object ChestHandler : StateHandler {
    override fun waitsForUser(session: FarmSession) = !session.settings.autoOpenFreeChests

    override fun request(session: FarmSession, state: GameState) = ObservationRequest(state, setOf(NumberField.FREE_OPENS))

    override fun handle(session: FarmSession, state: GameState): Step {
        val observation = session.observation ?: return Step.Wait()
        val auto = session.settings.autoOpenFreeChests
        return when (observation.screen) {
            ScreenKind.CHAMBER_OF_FORTUNE -> if (auto) openNext(session, observation) else Step.Wait()
            ScreenKind.CHAMBER_TRAP -> {
                session.chests.onOpened()
                if (!auto) Step.Wait() else observation.find(UiElement.GIVE_UP_BUTTON)?.let { Step.Tap(it) } ?: Step.Retry("chưa thấy nút Bỏ cuộc")
            }
            ScreenKind.ITEM_FOUND, ScreenKind.REWARD -> {
                session.chests.onOpened()
                Step.Go(GameState.COLLECT_ITEMS, "rương đã mở")
            }
            ScreenKind.RESULT_VICTORY, ScreenKind.RESULT_DEFEAT -> Step.Go(GameState.CLAIM_REWARD, "quay lại màn hình kết quả")
            ScreenKind.MAIN_MENU -> Step.Go(GameState.UPDATE_STATISTICS, "đã về lâu đài")
            else -> session.follow(state)
        }
    }

    private fun openNext(session: FarmSession, observation: ScreenObservation): Step = when (val choice = session.chests.next(observation, session.now())) {
        is ChestChoice.Open -> Step.Tap(choice.chest) { session.chests.onTapped(choice.chest, session.now()) }
        ChestChoice.Wait -> Step.Wait()
        ChestChoice.NotFound -> Step.Halt(HaltCause.CHESTS_NOT_FOUND)
        ChestChoice.UnknownCost -> Step.Halt(HaltCause.UNSAFE_BUTTON, "Không rõ rương miễn phí hay trả phí")
        ChestChoice.Done, ChestChoice.Stuck -> observation.firstOf(collectButtons)?.let { Step.Tap(it) } ?: when {
            choice == ChestChoice.Done -> Step.Wait()
            session.settings.dryRunMode -> Step.WouldHalt(HaltCause.CHAMBER_STUCK)
            else -> Step.Halt(HaltCause.CHAMBER_STUCK)
        }
    }
}

internal object CollectItemsHandler : StateHandler {
    override fun waitsForUser(session: FarmSession) = !session.settings.autoCollectRewards

    override fun handle(session: FarmSession, state: GameState): Step {
        val observation = session.observation ?: return Step.Wait()
        return when (observation.screen) {
            ScreenKind.ITEM_FOUND, ScreenKind.REWARD -> {
                val wanted = if (session.settings.itemAction == ItemAction.SELL) UiElement.SELL_BUTTON else UiElement.KEEP_BUTTON
                if (!session.settings.autoCollectRewards) Step.Wait() else observation.firstOf(listOf(wanted) + collectButtons)?.let { Step.Tap(it) } ?: Step.Wait()
            }
            ScreenKind.CHAMBER_OF_FORTUNE, ScreenKind.CHAMBER_TRAP -> Step.Go(GameState.OPEN_CHEST, "còn rương để xét")
            ScreenKind.RESULT_VICTORY, ScreenKind.RESULT_DEFEAT -> Step.Go(GameState.CLAIM_REWARD, "quay lại màn hình kết quả")
            ScreenKind.MAIN_MENU -> Step.Go(GameState.UPDATE_STATISTICS, "đã về lâu đài")
            else -> session.follow(state)
        }
    }
}

/**
 * App đã về lâu đài nên vòng đang chạy khép lại, và lần sau vào Phòng Vận may là một lần mới. Bước UPDATE_STATISTICS gọi khi về
 * theo đường thường; khi một hộp thoại che lâu đài thì bước khôi phục đi thẳng tới MAIN_MENU, và chính bước đó gọi.
 */
internal fun FarmSession.closeLoop() {
    chests.beginVisit()
    if (loopOpen) statistics.loopCompleted()
    loopOpen = false
}

internal object StatisticsHandler : StateHandler {
    override fun request(session: FarmSession, state: GameState): ObservationRequest? = null

    override fun handle(session: FarmSession, state: GameState): Step {
        session.closeLoop()
        return Step.Go(GameState.RETURN_TO_MENU, "hết một vòng")
    }
}
