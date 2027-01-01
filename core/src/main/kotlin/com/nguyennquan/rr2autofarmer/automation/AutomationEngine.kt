package com.nguyennquan.rr2autofarmer.automation

import com.nguyennquan.rr2autofarmer.automation.handlers.BattleActionHandler
import com.nguyennquan.rr2autofarmer.automation.handlers.BattleHandler
import com.nguyennquan.rr2autofarmer.automation.handlers.ChestHandler
import com.nguyennquan.rr2autofarmer.automation.handlers.ClaimRewardHandler
import com.nguyennquan.rr2autofarmer.automation.handlers.CollectItemsHandler
import com.nguyennquan.rr2autofarmer.automation.handlers.LoadingHandler
import com.nguyennquan.rr2autofarmer.automation.handlers.MainMenuHandler
import com.nguyennquan.rr2autofarmer.automation.handlers.OpenBattleHandler
import com.nguyennquan.rr2autofarmer.automation.handlers.ReadOpponentHandler
import com.nguyennquan.rr2autofarmer.automation.handlers.RecoveryHandler
import com.nguyennquan.rr2autofarmer.automation.handlers.ResourceHandler
import com.nguyennquan.rr2autofarmer.automation.handlers.ResultHandler
import com.nguyennquan.rr2autofarmer.automation.handlers.ReturnToMenuHandler
import com.nguyennquan.rr2autofarmer.automation.handlers.SearchHandler
import com.nguyennquan.rr2autofarmer.automation.handlers.SkipHandler
import com.nguyennquan.rr2autofarmer.automation.handlers.StartBattleHandler
import com.nguyennquan.rr2autofarmer.automation.handlers.StartupHandler
import com.nguyennquan.rr2autofarmer.automation.handlers.StatisticsHandler
import com.nguyennquan.rr2autofarmer.automation.handlers.ValidateHandler
import com.nguyennquan.rr2autofarmer.recovery.Problem
import com.nguyennquan.rr2autofarmer.settings.FarmSettings
import com.nguyennquan.rr2autofarmer.statistics.DisplayText
import com.nguyennquan.rr2autofarmer.statistics.StatisticsManager
import com.nguyennquan.rr2autofarmer.vision.DetectedElement
import com.nguyennquan.rr2autofarmer.vision.ScreenKind
import com.nguyennquan.rr2autofarmer.vision.ScreenObservation
import com.nguyennquan.rr2autofarmer.vision.UiElement
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select

data class EngineSnapshot(
    val state: GameState = GameState.IDLE,
    val cause: HaltCause? = null,
    val message: String = "",
    val dryRun: Boolean = true,
    val screen: ScreenKind = ScreenKind.UNKNOWN,
    val opponentCup: Int? = null,
    val opponentConfidence: Float? = null,
    /** Từ lúc lấy khung hình gần nhất tới lúc hiểu xong nó. */
    val recognitionMs: Long? = null,
)

/**
 * Vòng lặp chính. Mỗi bước: kiểm tra thiết bị → chụp và nhận diện → handler quyết định → SafetyManager duyệt → thực hiện.
 *
 * Mọi thứ chạy tuần tự trong một coroutine nên không bao giờ có hai cử chỉ chồng nhau. Lệnh tạm dừng/dừng cắt ngang
 * bước đang chạy ngay lập tức. Mỗi phiên farm dùng một engine mới.
 */
class AutomationEngine(
    settings: FarmSettings,
    private val observer: ScreenObserver,
    private val gestures: GestureExecutor,
    private val device: DeviceMonitor,
    private val launcher: GameLauncher,
    private val log: AutomationLog,
    private val diagnostics: DiagnosticSink,
    private val now: () -> Long,
) {
    private enum class Command { PAUSE, RESUME, STOP }

    private val settings = settings.sanitized()
    private val machine = GameStateMachine(::onTransition, now)
    private val session = FarmSession(this.settings, now, ::write, observer::clearView)
    private val safety = SafetyManager(this.settings)
    private val gate = TapGate()
    private val commands = Channel<Command>(Channel.UNLIMITED)
    private val state = MutableStateFlow(EngineSnapshot(dryRun = this.settings.dryRunMode))

    @Volatile private var handsOff = false
    private var recoveryStreak = 0
    private var noFrameSinceMs: Long? = null
    private var homeSinceMs: Long? = null
    private var awaySinceMs: Long? = null
    private var hidingSinceMs: Long? = null
    private var battleFrameMs = 0L
    private var lastDryRun = "" to Long.MIN_VALUE / 2
    private var wouldHalt: Step.WouldHalt? = null

    val snapshot: StateFlow<EngineSnapshot> = state.asStateFlow()
    val statistics: StatisticsManager get() = session.statistics

    fun pause() = send(Command.PAUSE)

    fun resume() = send(Command.RESUME)

    fun stop() = send(Command.STOP)

    /** Nhả tay ngay lập tức từ bất kỳ luồng nào rồi mới dừng vòng lặp; sau lệnh này không cử chỉ nào được gửi nữa. */
    fun emergencyStop() {
        handsOff = true
        gestures.cancel()
        send(Command.STOP)
    }

    private fun send(command: Command) {
        commands.trySend(command)
    }

    /** Chạy tới khi dừng hẳn. Gọi đúng một lần. */
    suspend fun run() = coroutineScope {
        statistics.start()
        machine.transition(GameState.INITIALIZING, if (settings.dryRunMode) "bắt đầu ở chế độ DRY RUN" else "bắt đầu")
        while (machine.current != GameState.STOPPED && machine.current != GameState.ERROR) {
            if (machine.current == GameState.PAUSED) onCommand(commands.receive()) else interruptible(::guardedStep)
        }
    }

    private suspend fun CoroutineScope.interruptible(block: suspend () -> Unit) {
        val work = launch { block() }
        val command = select<Command?> {
            work.onJoin { null }
            commands.onReceive { it }
        }
        if (command != null) {
            work.cancelAndJoin()
            onCommand(command)
        }
    }

    private suspend fun onCommand(command: Command) {
        val current = machine.current
        when {
            current == GameState.STOPPED || current == GameState.ERROR -> Unit
            command == Command.STOP && current == GameState.PAUSED -> {
                state.update { it.copy(message = "") }
                machine.transition(GameState.STOPPED, "người dùng dừng")
            }
            command == Command.STOP -> halt(HaltCause.USER, "Người dùng dừng", resumable = false)
            command == Command.PAUSE && current != GameState.PAUSED -> halt(HaltCause.USER, "Người dùng tạm dừng", resumable = true)
            command == Command.RESUME && current == GameState.PAUSED -> {
                settled()
                noFrameSinceMs = null
                homeSinceMs = null
                awaySinceMs = null
                session.unknownSinceMs = null
                statistics.resume()
                state.update { it.copy(cause = null, message = "") }
                machine.transition(GameState.INITIALIZING, "tiếp tục")
            }
        }
    }

    private suspend fun guardedStep() {
        try {
            step()
        } catch (e: CancellationException) {
            throw e
        } catch (@Suppress("TooGenericExceptionCaught") e: Throwable) {
            fail(e)
        }
    }

    private fun fail(e: Throwable) {
        gestures.cancel()
        val message = "${HaltCause.INTERNAL_ERROR.label}: ${e.message ?: e::class.simpleName}"
        statistics.pause()
        statistics.error(message)
        write(LogLevel.ERROR, message + "\n" + e.stackTraceToString().lineSequence().take(8).joinToString("\n"))
        state.update { it.copy(cause = HaltCause.INTERNAL_ERROR, message = message) }
        machine.transition(GameState.ERROR, message)
    }

    private suspend fun step() {
        val current = machine.current
        session.device = device.status()
        val verdict = safety.checkDevice(session.device, current)
        if (verdict != DeviceVerdict.Relaunch && homeSinceMs != null) cancelReopening()
        if (verdict == DeviceVerdict.Pause(HaltCause.GAME_NOT_FOREGROUND) && mayComeBack()) return delay(AWAY_CHECK_MS)
        awaySinceMs = null
        when (verdict) {
            DeviceVerdict.Ok -> Unit
            DeviceVerdict.Relaunch -> return reopenGame()
            is DeviceVerdict.Pause -> {
                val covering = session.device.inFront.takeIf { verdict.cause == HaltCause.GAME_NOT_FOREGROUND }
                return halt(verdict.cause, listOfNotNull(verdict.cause.label, covering).joinToString(": "), resumable = true)
            }
            is DeviceVerdict.Stop -> return halt(verdict.cause, verdict.cause.label, resumable = false)
        }
        val handler = handlers.getValue(current)
        handler.request(session, current)?.let { request ->
            val seen = unlessStopped { observer.observe(request) } ?: return waitForFrame()
            remember(seen)
            if (isHiding(seen)) return delay(tickMs(current))
            uncoverScreen(seen.screen, current)
        }
        val limitMs = StatePolicies.of(current).timeoutMs
        val expired = !settings.dryRunMode && !handler.waitsForUser(session) && machine.timeInStateMs() > limitMs
        val step = when {
            !expired -> handler.handle(session, current)
            current == GameState.RECOVERY -> Step.Halt(HaltCause.RECOVERY_FAILED)
            else -> Step.Go(GameState.RECOVERY, "quá ${limitMs / 1000} giây ở bước ${current.label}${slowness()}", Problem.TIMEOUT)
        }
        publish()
        execute(current, step)
    }

    private suspend fun execute(current: GameState, step: Step) {
        if (step !is Step.WouldHalt) forgetWouldHalt()
        when (step) {
            is Step.Wait -> delay(step.ms ?: tickMs(current))
            is Step.Go -> go(step.to, step.reason, step.problem)
            is Step.Tap -> tap(current, step)
            is Step.Fight -> fight(step)
            Step.Launch -> launchGame()
            is Step.Retry -> retry(current, step.reason)
            is Step.Halt -> halt(step.cause, step.message, step.resumable)
            is Step.WouldHalt -> tellWouldHalt(current, step)
        }
    }

    private suspend fun go(to: GameState, reason: String, problem: Problem = Problem.SCREEN) {
        when (to) {
            GameState.RECOVERY -> {
                if (++recoveryStreak > MAX_RECOVERY_STREAK) return giveUp(reason)
                session.recovery.begin(problem, now())
                machine.transition(to, reason)
                delay(tickMs(to))
            }
            GameState.START_BATTLE, GameState.SKIP_OPPONENT, GameState.BATTLE_FINISHED -> {
                settled()
                machine.transition(to, reason)
            }
            else -> machine.transition(to, reason)
        }
    }

    /** Vòng farm lại đi tới được, hoặc người dùng bảo thử lại: mọi lần khôi phục trước đó không còn được tính. */
    private fun settled() {
        recoveryStreak = 0
        session.recovery.settled()
    }

    private suspend fun giveUp(reason: String) {
        val cause = if (session.observation?.screen == ScreenKind.CONNECTION_LOST) HaltCause.SERVER_UNREACHABLE else HaltCause.RECOVERY_FAILED
        halt(cause, if (cause == HaltCause.RECOVERY_FAILED) "${cause.label}: $reason" else cause.label, resumable = true)
    }

    // --- hành động ---

    private suspend fun tap(current: GameState, step: Step.Tap) {
        val screen = session.observation?.screen ?: return
        val element = step.target.element
        val decision = safety.authorizeTap(current, screen, step.target)
        if (decision is TapDecision.Denied) return refuse(current, element, decision.reason)

        val at = step.target.center
        val place = "\"${element.label}\" tại (${at.x.toInt()}, ${at.y.toInt()})"
        if (settings.dryRunMode) {
            explain("nhấn $place", 15_000)
            return delay(tickMs(current))
        }
        val managedElsewhere = element == UiElement.CHEST // ChestManager tự theo dõi từng rương
        if (!managedElsewhere && !gate.mayTap(element, now())) return delay(tickMs(current))
        if (!managedElsewhere && gate.fruitless >= StatePolicies.of(current).maxRetries) {
            return go(GameState.RECOVERY, "nhấn ${element.label} nhiều lần nhưng màn hình không đổi", Problem.TIMEOUT)
        }
        if (!mayTouch()) return
        write(LogLevel.INFO, "Nhấn $place, độ tin cậy ${(step.target.confidence * 100).toInt()}%")
        when (touch(Gesture.Tap(at), step.target, pressed = true)) {
            GestureResult.DONE -> Unit
            GestureResult.WITHDRAWN -> return retry(current, "\"${element.label}\" đổi khác ngay lúc sắp nhấn nên đã rút tay")
            GestureResult.REFUSED -> return retry(current, "hệ thống không thực hiện được cử chỉ")
        }
        gate.onTapped(element, now())
        step.onDone()
        step.next?.let { machine.transition(it, "đã nhấn ${element.label}") }
        delay(SETTLE_MS)
    }

    private suspend fun refuse(current: GameState, element: UiElement, reason: DenyReason) {
        if (reason == DenyReason.UNKNOWN_COST && session.uncover("giá trên nút")) return delay(RETRY_MS)
        val message = "Không nhấn \"${element.label}\": ${reason.label}"
        if (settings.dryRunMode) {
            explain("từ chối nhấn \"${element.label}\" vì ${reason.label}", 15_000)
            return delay(tickMs(current))
        }
        statistics.actionBlocked()
        write(LogLevel.WARNING, message)
        when (reason) {
            DenyReason.PREMIUM_COST, DenyReason.COST_NOT_ALLOWED, DenyReason.FORBIDDEN_ELEMENT -> halt(HaltCause.UNSAFE_BUTTON, message, resumable = true)
            // Một khung hình mờ hoặc đang chuyển cảnh cũng làm giá không rõ, nên đọc lại vài lần rồi mới dừng.
            DenyReason.UNKNOWN_COST -> if (machine.countRetry() > settings.maximumRecognitionRetries) halt(HaltCause.UNSAFE_BUTTON, message, resumable = true) else delay(RETRY_MS)
            else -> retry(current, reason.label)
        }
    }

    private suspend fun fight(step: Step.Fight) {
        val pause = session.observation?.find(UiElement.PAUSE_BUTTON)
        when {
            settings.dryRunMode -> explain(step.summary, 5_000)
            pause == null || !mayTouch() -> Unit
            else -> when (touch(step.gesture, pause, pressed = false)) {
                GestureResult.DONE -> {
                    write(LogLevel.DEBUG, "Chiến đấu: ${step.summary}")
                    step.onDone()
                }
                GestureResult.WITHDRAWN -> write(LogLevel.DEBUG, "Không còn trong trận nên đã rút tay")
                GestureResult.REFUSED -> write(LogLevel.DEBUG, "Cử chỉ chiến đấu bị hủy")
            }
        }
        machine.transition(GameState.IN_BATTLE, "hết nhịp")
        delay((tickMs(GameState.IN_BATTLE) - (now() - battleFrameMs)).coerceAtLeast(MIN_BATTLE_GAP_MS))
    }

    /** Từ lúc nhận diện tới lúc chạm có thể đã có hộp thoại mở ra, nên chỉ nhấc tay tại chỗ khi [anchor] còn nguyên. */
    private suspend fun touch(gesture: Gesture, anchor: DetectedElement, pressed: Boolean): GestureResult =
        gestures.perform(gesture) { !handsOff && unlessStopped { observer.stillThere(anchor, pressed) } }

    /** Kiểm tra lần cuối sát lúc chạm: game vẫn ở trước và chưa có lệnh dừng khẩn cấp. */
    private fun mayTouch(): Boolean = !handsOff && device.status().let { it.gameInForeground && it.accessibilityReady && !it.locked }

    private suspend fun launchGame() {
        if (machine.countRetry() > StatePolicies.of(GameState.LAUNCH_GAME).maxRetries) {
            return halt(HaltCause.RECOVERY_FAILED, "Không đưa được game ra trước màn hình", resumable = true)
        }
        write(LogLevel.INFO, "Mở Royal Revolt 2")
        if (!launcher.launch()) return halt(HaltCause.GAME_NOT_INSTALLED, HaltCause.GAME_NOT_INSTALLED.label, resumable = false)
        delay(LAUNCH_WAIT_MS)
    }

    /**
     * Game vừa rời khỏi phía trước. Lúc chuyển sang màn hình khác, hệ thống có một khoảng không báo cửa sổ nào ở trước; người
     * dùng cũng có thể chỉ liếc qua thông báo. Trong lúc chờ, app không nhìn và không chạm gì.
     */
    private fun mayComeBack(): Boolean {
        val since = awaySinceMs ?: now().also { awaySinceMs = it }
        return now() - since < AWAY_LIMIT_MS
    }

    /**
     * Về Home có thể là game tự đóng, cũng có thể là người dùng muốn rời game. Không phân biệt được hai trường hợp nên
     * app báo trước và chờ [REOPEN_AFTER_MS]; bấm Dừng hoặc mở ứng dụng khác trong lúc đó thì game không bị mở lại.
     */
    private suspend fun reopenGame() {
        if (settings.dryRunMode) return halt(HaltCause.GAME_NOT_FOREGROUND, "Game đã đóng hoặc bị thu xuống nền", resumable = true)
        val since = homeSinceMs ?: now().also {
            homeSinceMs = it
            write(LogLevel.WARNING, "Game không còn ở trước, sẽ mở lại sau ${REOPEN_AFTER_MS / 1000} giây nếu bạn không dừng")
        }
        val left = REOPEN_AFTER_MS - (now() - since)
        if (left > 0) {
            state.update { it.copy(message = "Game đã đóng hoặc bị thu xuống nền, mở lại sau ${(left + 999) / 1000} giây") }
            return delay(minOf(left, 500))
        }
        cancelReopening()
        if (!session.recovery.mayRelaunch(now())) return halt(HaltCause.GAME_NOT_FOREGROUND, "Game đã đóng hoặc bị thu xuống nền", resumable = true)
        if (machine.current != GameState.RECOVERY) machine.transition(GameState.RECOVERY, "game đã tự đóng")
        statistics.recovered()
        machine.transition(GameState.LAUNCH_GAME, "mở lại game")
    }

    private fun cancelReopening() {
        homeSinceMs = null
        state.update { it.copy(message = "") }
    }

    private suspend fun retry(current: GameState, reason: String) {
        if (!settings.dryRunMode && machine.countRetry() > StatePolicies.of(current).maxRetries) {
            return go(GameState.RECOVERY, "thử lại quá nhiều lần: $reason", Problem.TIMEOUT)
        }
        write(LogLevel.DEBUG, "Thử lại: $reason")
        delay(RETRY_MS)
    }

    private suspend fun waitForFrame() {
        val since = noFrameSinceMs ?: now().also { noFrameSinceMs = it }
        if (now() - since > NO_FRAME_LIMIT_MS) halt(HaltCause.CAPTURE_LOST, "Không nhận được khung hình", resumable = true) else delay(200)
    }

    private suspend fun halt(cause: HaltCause, message: String, resumable: Boolean) {
        gestures.cancel()
        keepPicture(cause)
        statistics.pause()
        if (cause !in expectedEndings) statistics.error(message)
        // Người dùng biết vì sao họ bấm dừng; dòng lý do chỉ dành cho những lần app tự dừng.
        state.update { it.copy(cause = cause, message = if (cause == HaltCause.USER) "" else message) }
        machine.transition(if (resumable) GameState.PAUSED else GameState.STOPPED, message)
    }

    private suspend fun keepPicture(cause: HaltCause) {
        if (cause != HaltCause.UNKNOWN_SCREEN || !settings.saveDiagnosticScreenshots) return
        diagnostics.save("man-hinh-la")?.let { write(LogLevel.INFO, "Đã lưu ảnh chẩn đoán trong máy: $it") }
    }

    private suspend fun tellWouldHalt(current: GameState, step: Step.WouldHalt) {
        if (wouldHalt != step) {
            wouldHalt = step
            write(LogLevel.INFO, "[DRY RUN] Sẽ tạm dừng: ${step.message}")
            state.update { it.copy(message = step.message) }
            keepPicture(step.cause)
        }
        delay(tickMs(current))
    }

    private fun forgetWouldHalt() {
        if (wouldHalt == null) return
        wouldHalt = null
        state.update { it.copy(message = "") }
    }

    // --- ghi nhận ---

    private fun remember(seen: ScreenObservation) {
        noFrameSinceMs = null
        session.observation = seen
        state.update { it.copy(recognitionMs = now() - seen.timeMs) }
        gate.onScreen(seen.screen)
        if (seen.screen == ScreenKind.BATTLE) battleFrameMs = now()
        session.unknownSinceMs = if (seen.screen in unclear) session.unknownSinceMs ?: now() else null
    }

    /**
     * Cửa sổ nổi đang che một chỗ phải thấy: dời nó đi, hoặc chờ nếu người dùng đang cầm nó. Quá lâu mà vẫn che thì làm tiếp với
     * những gì thấy được, và con số bị che là con số không đọc được.
     */
    private fun isHiding(seen: ScreenObservation): Boolean {
        if (seen.mustSee.isEmpty()) {
            hidingSinceMs = null
            return false
        }
        session.uncover("những chỗ phải thấy", seen.mustSee)
        val since = hidingSinceMs ?: now().also { hidingSinceMs = it }
        return now() - since < HIDING_LIMIT_MS
    }

    /** Lúc game đang tải hoặc đang tìm đối thủ thì màn hình lạ là bình thường, nên chờ lâu hơn rồi mới nghi cửa sổ nổi. */
    private fun uncoverScreen(screen: ScreenKind, state: GameState) {
        val since = session.unknownSinceMs ?: return
        val patience = if (state in busyStates) COVERED_WHILE_BUSY_MS else COVERED_MS
        if (screen != ScreenKind.BLACK && now() - since >= patience && session.uncover("màn hình game")) session.unknownSinceMs = now()
    }

    /** Máy đọc màn hình quá chậm thì bước nào cũng quá hạn, nên phải nói ra nguyên nhân thật. */
    private fun slowness(): String {
        val look = state.value.recognitionMs ?: 0
        return if (look < SLOW_LOOK_MS) "" else ", mỗi lượt nhận diện mất ${DisplayText.rate(look / 1_000.0)} giây"
    }

    private fun publish() = state.update { previous ->
        val reading = session.scanner.latest
        previous.copy(
            screen = session.observation?.screen ?: previous.screen,
            opponentCup = reading?.value ?: previous.opponentCup,
            opponentConfidence = if (reading?.value != null) reading.confidence else previous.opponentConfidence,
        )
    }

    private fun explain(action: String, repeatAfterMs: Long) {
        val (last, at) = lastDryRun
        if (action == last && now() - at < repeatAfterMs || repeatAfterMs < 10_000 && now() - at < repeatAfterMs) return
        lastDryRun = action to now()
        write(LogLevel.INFO, "[DRY RUN] Sẽ $action")
    }

    private fun onTransition(record: TransitionRecord) {
        state.update { it.copy(state = record.to) }
        val level = if (record.from in GameState.BATTLE && record.to in GameState.BATTLE) LogLevel.DEBUG else LogLevel.INFO
        write(level, "${record.from.label} → ${record.to.label}: ${record.reason}")
    }

    private fun write(level: LogLevel, message: String) = log.write(LogEntry(now(), level, machine.current, message))

    private fun tickMs(current: GameState): Long = when (current) {
        GameState.WAIT_LOADING, GameState.WAIT_SERVER_CONNECTION, GameState.WAIT_RESOURCE_DOWNLOAD, GameState.WAIT_BATTLE_LOADING ->
            maxOf(settings.effectiveCaptureIntervalMs, 1_000)
        else -> settings.effectiveCaptureIntervalMs
    }

    private companion object {
        const val SETTLE_MS = 700L
        const val RETRY_MS = 1_000L
        const val LAUNCH_WAIT_MS = 4_000L
        const val AWAY_LIMIT_MS = 2_000L
        const val AWAY_CHECK_MS = 250L
        const val REOPEN_AFTER_MS = 10_000L
        const val NO_FRAME_LIMIT_MS = 8_000L
        const val SLOW_LOOK_MS = 2_000L
        const val MIN_BATTLE_GAP_MS = 20L
        const val MAX_RECOVERY_STREAK = 6
        const val COVERED_MS = 2_000L
        const val COVERED_WHILE_BUSY_MS = 8_000L

        /** Dài hơn quãng nghỉ của cửa sổ nổi sau lần cuối người dùng chạm vào nó, vì trước đó nó không tự dời. */
        const val HIDING_LIMIT_MS = 12_000L
        val busyStates = setOf(
            GameState.WAIT_LOADING, GameState.WAIT_SERVER_CONNECTION, GameState.WAIT_RESOURCE_DOWNLOAD, GameState.SEARCH_OPPONENT, GameState.WAIT_BATTLE_LOADING,
        )
        val unclear = setOf(ScreenKind.UNKNOWN, ScreenKind.BLACK, ScreenKind.POPUP)
        val expectedEndings = setOf(HaltCause.USER, HaltCause.BATTLE_LIMIT, HaltCause.TIME_LIMIT, HaltCause.PEARL_GOAL)

        val handlers: Map<GameState, StateHandler> = GameState.entries.filter { it !in GameState.RESTING }.associateWith { state ->
            when (state) {
                GameState.INITIALIZING, GameState.CHECK_PERMISSIONS, GameState.LAUNCH_GAME -> StartupHandler
                GameState.WAIT_LOADING, GameState.WAIT_SERVER_CONNECTION, GameState.WAIT_RESOURCE_DOWNLOAD, GameState.WAIT_BATTLE_LOADING -> LoadingHandler
                GameState.MAIN_MENU -> MainMenuHandler
                GameState.CHECK_RESOURCES -> ResourceHandler
                GameState.OPEN_BATTLE_MENU -> OpenBattleHandler
                GameState.SEARCH_OPPONENT -> SearchHandler
                GameState.READ_OPPONENT_STATS -> ReadOpponentHandler
                GameState.VALIDATE_OPPONENT -> ValidateHandler
                GameState.SKIP_OPPONENT -> SkipHandler
                GameState.START_BATTLE -> StartBattleHandler
                GameState.IN_BATTLE -> BattleHandler
                GameState.CHECK_HERO_HEALTH, GameState.USE_SPELL, GameState.SUMMON_TROOPS, GameState.MOVE_HERO -> BattleActionHandler
                GameState.BATTLE_FINISHED, GameState.VICTORY, GameState.DEFEAT -> ResultHandler
                GameState.CLAIM_REWARD -> ClaimRewardHandler
                GameState.OPEN_CHEST -> ChestHandler
                GameState.COLLECT_ITEMS -> CollectItemsHandler
                GameState.UPDATE_STATISTICS -> StatisticsHandler
                GameState.RETURN_TO_MENU -> ReturnToMenuHandler
                GameState.RECOVERY -> RecoveryHandler
                GameState.IDLE, GameState.PAUSED, GameState.STOPPED, GameState.ERROR -> error("Trạng thái nghỉ không có handler")
            }
        }
    }
}
