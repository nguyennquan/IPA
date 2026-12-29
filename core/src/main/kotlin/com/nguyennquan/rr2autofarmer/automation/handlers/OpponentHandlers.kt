package com.nguyennquan.rr2autofarmer.automation.handlers

import com.nguyennquan.rr2autofarmer.automation.FarmSession
import com.nguyennquan.rr2autofarmer.automation.GameState
import com.nguyennquan.rr2autofarmer.automation.HaltCause
import com.nguyennquan.rr2autofarmer.automation.ObservationRequest
import com.nguyennquan.rr2autofarmer.automation.ScreenRouter
import com.nguyennquan.rr2autofarmer.automation.StateHandler
import com.nguyennquan.rr2autofarmer.automation.Step
import com.nguyennquan.rr2autofarmer.automation.follow
import com.nguyennquan.rr2autofarmer.automation.label
import com.nguyennquan.rr2autofarmer.navigation.OpponentVerdict
import com.nguyennquan.rr2autofarmer.vision.Cost
import com.nguyennquan.rr2autofarmer.vision.DetectedElement
import com.nguyennquan.rr2autofarmer.vision.NumberField
import com.nguyennquan.rr2autofarmer.vision.ScreenKind
import com.nguyennquan.rr2autofarmer.vision.ScreenObservation
import com.nguyennquan.rr2autofarmer.vision.UiElement

internal object OpenBattleHandler : StateHandler {
    override fun handle(session: FarmSession, state: GameState): Step {
        val observation = session.observation ?: return Step.Wait()
        return when (observation.screen) {
            ScreenKind.MAIN_MENU -> observation.find(UiElement.BATTLE_BUTTON)?.let { Step.Tap(it) } ?: Step.Retry("chưa thấy nút Trận chiến")
            ScreenKind.OPPONENT, ScreenKind.POPUP, ScreenKind.UNKNOWN -> {
                session.pendingSkip = null
                session.countedOpponent = null
                Step.Go(GameState.SEARCH_OPPONENT, "đã mở màn hình đối thủ")
            }
            else -> session.follow(state)
        }
    }
}

/** Chờ một đối thủ MỚI hiện ra, để không đọc nhầm số của đối thủ vừa bỏ qua. */
internal object SearchHandler : StateHandler {
    private const val UNNAMED_SETTLE_MS = 3_000L
    private const val TAP_LOST_MS = 6_000L

    override fun handle(session: FarmSession, state: GameState): Step {
        val observation = session.observation ?: return Step.Wait()
        val skip = session.pendingSkip
        when (observation.screen) {
            ScreenKind.POPUP, ScreenKind.UNKNOWN -> {
                skip?.sawSearching = true
                return session.follow(state)
            }
            ScreenKind.OPPONENT -> Unit
            else -> return session.follow(state)
        }
        if (skip != null) {
            val waited = session.now() - skip.atMs
            val isNew = skip.sawSearching || observation.opponentKey != skip.key || skip.key == null && waited >= UNNAMED_SETTLE_MS
            if (!isNew) {
                if (waited < TAP_LOST_MS) return Step.Wait()
                session.pendingSkip = null
                return Step.Go(GameState.READ_OPPONENT_STATS, "đối thủ không đổi, cú nhấn trước có thể không ăn")
            }
            session.statistics.opponentSkipped(skip.goldCost)
            session.pendingSkip = null
            session.countedOpponent = null
        }
        session.scanner.reset()
        return Step.Go(GameState.READ_OPPONENT_STATS, "đối thủ mới đã hiện")
    }
}

internal object ReadOpponentHandler : StateHandler {
    override fun request(session: FarmSession, state: GameState) =
        ObservationRequest(state, setOf(session.scanner.field, NumberField.OPPONENT_TROPHIES, NumberField.TROPHY_GAIN, NumberField.SEARCH_COST, NumberField.ATTACK_COST))

    override fun handle(session: FarmSession, state: GameState): Step {
        val observation = session.observation ?: return Step.Wait()
        if (observation.screen != ScreenKind.OPPONENT) return session.follow(state)
        session.scanner.offer(observation)
        return if (session.scanner.readingCount >= session.settings.framesRequired) Step.Go(GameState.VALIDATE_OPPONENT, "đủ khung hình") else Step.Wait()
    }
}

/** Nơi duy nhất được phép cho đánh. */
internal object ValidateHandler : StateHandler {
    private const val MAX_UNREADABLE_OPPONENTS = 3

    override fun request(session: FarmSession, state: GameState): ObservationRequest? = null

    override fun handle(session: FarmSession, state: GameState): Step {
        val settings = session.settings
        // Đếm ở đây chứ không phải lúc vừa thấy: tới đây mọi lượt đọc đều đã nói về cùng một người.
        val key = session.scanner.opponentKey ?: "?"
        if (session.countedOpponent != key) {
            session.countedOpponent = key
            session.rereads = 0
            session.searchesForBattle++
            session.statistics.opponentSeen()
        }
        // Tìm một nhà vừa sức có thể mất rất lâu, nên không chờ về lâu đài mới xét giờ.
        if (session.timeIsUp) return Step.Halt(HaltCause.TIME_LIMIT, resumable = false)
        return when (val verdict = session.scanner.verdict()) {
            is OpponentVerdict.Accept -> {
                session.unreadableStreak = 0
                session.acceptedKey = session.countedOpponent
                session.pendingFood = null
                val note = if (session.scanner.isMetricConfirmed) "" else " (cup đối thủ, chưa xác nhận là chỉ số phòng thủ)"
                Step.Go(GameState.START_BATTLE, "chỉ số ${verdict.value} nằm trong ${settings.minimumDefenseCup}-${settings.maximumDefenseCup}$note")
            }
            is OpponentVerdict.Skip -> {
                session.unreadableStreak = 0
                Step.Go(GameState.SKIP_OPPONENT, "chỉ số ${verdict.value} ngoài ${settings.minimumDefenseCup}-${settings.maximumDefenseCup}")
            }
            is OpponentVerdict.Reread -> reread(session, verdict.reason.label)
        }
    }

    private fun reread(session: FarmSession, why: String): Step {
        if (session.uncover("chỉ số của đối thủ")) {
            session.scanner.reset()
            return Step.Go(GameState.READ_OPPONENT_STATS, "đọc lại sau khi dời cửa sổ nổi")
        }
        session.statistics.recognitionError()
        session.scanner.reset()
        if (++session.rereads < session.settings.maximumRecognitionRetries) {
            return Step.Go(GameState.READ_OPPONENT_STATS, "đọc lại lần ${session.rereads}: $why")
        }
        if (++session.unreadableStreak >= MAX_UNREADABLE_OPPONENTS) return Step.Halt(HaltCause.RECOGNITION_FAILED, "${HaltCause.RECOGNITION_FAILED.label}: $why")
        return Step.Go(GameState.SKIP_OPPONENT, "không đọc được chỉ số ($why), không tấn công")
    }
}

internal object SkipHandler : StateHandler {
    override fun waitsForUser(session: FarmSession) = !session.settings.autoSearchOpponent

    override fun request(session: FarmSession, state: GameState) = ObservationRequest(state, setOf(NumberField.SEARCH_COST))

    override fun handle(session: FarmSession, state: GameState): Step {
        val observation = session.observation ?: return Step.Wait()
        when (observation.screen) {
            ScreenKind.OPPONENT -> if ((observation.opponentKey ?: "?") != session.countedOpponent) return Step.Go(GameState.SEARCH_OPPONENT, "đối thủ đã đổi")
            ScreenKind.POPUP, ScreenKind.UNKNOWN -> return Step.Go(GameState.SEARCH_OPPONENT, "đối thủ đang đổi")
            else -> return session.follow(state)
        }
        val settings = session.settings
        if (!settings.autoSearchOpponent) return Step.Wait()
        if (session.searchesForBattle >= settings.maximumSearchesPerBattle) {
            session.searchesForBattle = 0
            return Step.Halt(HaltCause.SEARCH_LIMIT)
        }
        val button = observation.find(UiElement.NEXT_OPPONENT_BUTTON) ?: return Step.Retry("chưa thấy nút Kẻ thù mới")
        val cost = goldCost(button, observation)
        if (settings.searchGoldLimit > 0) {
            if (cost == null) return Step.Halt(HaltCause.GOLD_LIMIT, "Không đọc được giá tìm đối thủ nên không thể giữ giới hạn vàng")
            if (session.statistics.current.value.goldSpent + cost > settings.searchGoldLimit) return Step.Halt(HaltCause.GOLD_LIMIT)
        }
        return Step.Tap(button, next = GameState.SEARCH_OPPONENT) {
            session.pendingSkip = FarmSession.PendingSkip(observation.opponentKey, cost, session.now())
        }
    }

    private fun goldCost(button: DetectedElement, observation: ScreenObservation): Int? = when (val cost = button.cost) {
        Cost.Free -> 0
        is Cost.Gold -> cost.amount ?: observation.number(NumberField.SEARCH_COST)?.value
        else -> observation.number(NumberField.SEARCH_COST)?.value
    }
}

internal object StartBattleHandler : StateHandler {
    private const val MAX_ATTACKS_WITHOUT_BATTLE = 3

    override fun waitsForUser(session: FarmSession) = !session.settings.autoBattle

    override fun request(session: FarmSession, state: GameState) = ObservationRequest(state, setOf(NumberField.ATTACK_COST))

    override fun handle(session: FarmSession, state: GameState): Step {
        val observation = session.observation ?: return Step.Wait()
        return when (observation.screen) {
            ScreenKind.OPPONENT -> attack(session, observation)
            ScreenKind.LOADING -> Step.Go(GameState.WAIT_BATTLE_LOADING, "trận đang tải")
            in ScreenRouter.duringBattle -> Step.Go(GameState.IN_BATTLE, "trận đã mở")
            ScreenKind.UNKNOWN, ScreenKind.BLACK ->
                if (session.pendingFood != null) Step.Go(GameState.WAIT_BATTLE_LOADING, "đã nhấn Tấn công, chờ vào trận") else session.follow(state)
            else -> session.follow(state)
        }
    }

    private fun attack(session: FarmSession, observation: ScreenObservation): Step {
        // Popup có thể đã đổi sang đối thủ khác kể từ lúc duyệt: khi đó phải đọc lại từ đầu.
        if ((observation.opponentKey ?: "?") != session.acceptedKey) return Step.Go(GameState.SEARCH_OPPONENT, "đối thủ đã đổi, phải xét lại")
        if (!session.settings.autoBattle) return Step.Wait()
        if (session.pendingFood == null && session.attacksWithoutBattle >= MAX_ATTACKS_WITHOUT_BATTLE) {
            session.attacksWithoutBattle = 0
            return Step.Halt(HaltCause.BATTLE_NOT_STARTED)
        }
        val button = observation.find(UiElement.ATTACK_BUTTON) ?: return Step.Retry("chưa thấy nút Tấn công")
        return Step.Tap(button) {
            val price = (button.cost as? Cost.Food)?.amount ?: observation.number(NumberField.ATTACK_COST)?.value
            if (session.pendingFood == null) session.attacksWithoutBattle++
            session.pendingFood = FarmSession.PendingFood(price)
            session.battleOpen = false
        }
    }
}
