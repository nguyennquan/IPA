package com.nguyennquan.rr2autofarmer.automation.handlers

import com.nguyennquan.rr2autofarmer.automation.FarmSession
import com.nguyennquan.rr2autofarmer.automation.GameState
import com.nguyennquan.rr2autofarmer.automation.HaltCause
import com.nguyennquan.rr2autofarmer.automation.ObservationRequest
import com.nguyennquan.rr2autofarmer.automation.ScreenRouter
import com.nguyennquan.rr2autofarmer.automation.StateHandler
import com.nguyennquan.rr2autofarmer.automation.Step
import com.nguyennquan.rr2autofarmer.automation.follow
import com.nguyennquan.rr2autofarmer.settings.DefenseMetric
import com.nguyennquan.rr2autofarmer.vision.NumberField
import com.nguyennquan.rr2autofarmer.vision.ScreenKind
import com.nguyennquan.rr2autofarmer.vision.UiElement

/** INITIALIZING, CHECK_PERMISSIONS và LAUNCH_GAME: chưa cần nhìn màn hình. */
internal object StartupHandler : StateHandler {
    override fun request(session: FarmSession, state: GameState): ObservationRequest? = null

    override fun handle(session: FarmSession, state: GameState): Step = when (state) {
        GameState.INITIALIZING ->
            if (!session.settings.dryRunMode && session.settings.defenseMetric == DefenseMetric.UNCONFIRMED) {
                Step.Halt(HaltCause.METRIC_NOT_CONFIRMED)
            } else {
                Step.Go(GameState.CHECK_PERMISSIONS, "cấu hình hợp lệ")
            }
        // Quyền đã được SafetyManager kiểm tra ngay trước khi vào đây.
        GameState.CHECK_PERMISSIONS -> Step.Go(GameState.LAUNCH_GAME, "đủ quyền")
        else -> if (session.device.gameInForeground) Step.Go(GameState.WAIT_LOADING, "game đang ở trước") else Step.Launch
    }
}

/** WAIT_LOADING, WAIT_SERVER_CONNECTION, WAIT_RESOURCE_DOWNLOAD, WAIT_BATTLE_LOADING: chờ và đi theo màn hình thấy được. */
internal object LoadingHandler : StateHandler {
    override fun handle(session: FarmSession, state: GameState): Step {
        val screen = session.observation?.screen
        return when {
            state != GameState.WAIT_BATTLE_LOADING -> session.follow(state)
            // Màn hình tải của trận trông như màn hình tải lúc mở game; chỉ trạng thái cho biết đang tải cái gì.
            screen == ScreenKind.LOADING -> Step.Wait()
            screen in ScreenRouter.duringBattle -> Step.Go(GameState.IN_BATTLE, "trận đã mở")
            else -> session.follow(state)
        }
    }
}

internal object MainMenuHandler : StateHandler {
    override fun waitsForUser(session: FarmSession) = !session.settings.autoSearchOpponent

    override fun handle(session: FarmSession, state: GameState): Step {
        if (session.observation?.screen != ScreenKind.MAIN_MENU) return session.follow(state)
        if (session.battleOpen) {
            session.warn("Trận trước không thấy màn hình kết quả nên không tính thắng hay thua")
            session.battleOpen = false
        }
        session.closeLoop()
        session.menuFrames = 0
        return if (session.settings.autoSearchOpponent) Step.Go(GameState.CHECK_RESOURCES, "đang ở lâu đài") else Step.Wait()
    }
}

/** Đọc số dư qua nhiều khung hình, cập nhật ngọc tím rồi xét các giới hạn dừng. */
internal object ResourceHandler : StateHandler {
    private val fields = setOf(NumberField.PEARLS, NumberField.GEMS, NumberField.GOLD, NumberField.FOOD)
    private const val FRAMES = 5

    /** Con số không bị che thì chừng này khung hình là đọc xong. */
    private const val CLEAR_FRAMES = 2

    override fun request(session: FarmSession, state: GameState) = ObservationRequest(state, fields)

    override fun handle(session: FarmSession, state: GameState): Step {
        val observation = session.observation ?: return Step.Wait()
        if (observation.screen != ScreenKind.MAIN_MENU) return session.follow(state)
        val resources = session.resources
        if (session.menuFrames == 0) resources.beginVisit()
        resources.offer(observation.numbers)
        session.menuFrames++
        // Số của lần trước vẫn còn được nhớ nên phải hỏi lần này có đọc lại được không: cửa sổ nổi vừa nhường chỗ cho một chiếc
        // rương có thể đang nằm ngay trên con số.
        val unread = needed(session).filterKeys { !resources.isFresh(it) }
        if (session.menuFrames >= CLEAR_FRAMES && unread.isNotEmpty() && session.uncover(unread.values.joinToString(" và "))) {
            session.menuFrames = 0
            return Step.Wait()
        }
        if (session.menuFrames < FRAMES) return Step.Wait()

        val pearls = resources.current(NumberField.PEARLS)
        session.statistics.pearls(resources.initial(NumberField.PEARLS), pearls, resources.earnedPearls)
        for ((field, name) in unread) {
            val old = resources.current(field)
            session.warn(if (old == null) "Chưa đọc được $name trên màn hình chính" else "Lần này không đọc lại được $name, tạm dùng số cũ là $old")
        }
        return reachedLimit(session) ?: Step.Go(GameState.OPEN_BATTLE_MENU, "ngọc tím: ${pearls ?: "chưa rõ"}")
    }

    private fun needed(session: FarmSession): Map<NumberField, String> = buildMap {
        put(NumberField.PEARLS, "số ngọc tím")
        if (session.settings.minimumFood > 0) put(NumberField.FOOD, "số thức ăn")
    }

    private fun reachedLimit(session: FarmSession): Step.Halt? {
        val settings = session.settings
        val stats = session.statistics.current.value
        val food = session.resources.current(NumberField.FOOD)
        val cause = when {
            stats.consecutiveLosses >= settings.maximumConsecutiveLosses -> HaltCause.TOO_MANY_LOSSES
            settings.maximumBattles > 0 && stats.battles >= settings.maximumBattles -> HaltCause.BATTLE_LIMIT
            settings.pearlGoal > 0 && stats.earnedPearls >= settings.pearlGoal -> HaltCause.PEARL_GOAL
            session.timeIsUp -> HaltCause.TIME_LIMIT
            settings.minimumFood > 0 && food != null && food < settings.minimumFood -> HaltCause.OUT_OF_FOOD
            else -> return null
        }
        return Step.Halt(cause, resumable = false)
    }
}

internal object ReturnToMenuHandler : StateHandler {
    private val exits = listOf(UiElement.CLOSE_BUTTON, UiElement.BACK_BUTTON)

    override fun handle(session: FarmSession, state: GameState): Step {
        val observation = session.observation ?: return Step.Wait()
        if (observation.screen == ScreenKind.OPPONENT) {
            val exit = exits.firstNotNullOfOrNull(observation::find) ?: return Step.Retry("chưa thấy nút đóng")
            return Step.Tap(exit)
        }
        return session.follow(state)
    }
}
