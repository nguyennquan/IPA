package com.nguyennquan.rr2autofarmer.automation

import android.os.SystemClock
import androidx.annotation.MainThread
import com.nguyennquan.rr2autofarmer.capture.ScreenCaptureManager
import com.nguyennquan.rr2autofarmer.capture.SnapshotStore
import com.nguyennquan.rr2autofarmer.core.LogManager
import com.nguyennquan.rr2autofarmer.overlay.FloatingOverlay
import com.nguyennquan.rr2autofarmer.settings.SettingsRepository
import com.nguyennquan.rr2autofarmer.statistics.SessionHistory
import com.nguyennquan.rr2autofarmer.statistics.SessionStats
import com.nguyennquan.rr2autofarmer.vision.DetectedElement
import com.nguyennquan.rr2autofarmer.vision.NumberField
import com.nguyennquan.rr2autofarmer.vision.RecognitionManager
import com.nguyennquan.rr2autofarmer.vision.Recognizer
import com.nguyennquan.rr2autofarmer.vision.ScreenKind
import com.nguyennquan.rr2autofarmer.vision.ScreenObservation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class RunMode { NONE, PREPARING, FARM, PROBE }

/** Các lệnh giống nhau ở app, cửa sổ nổi và thông báo. */
enum class FarmCommand(val label: String) {
    START("Bắt đầu"), PAUSE("Tạm dừng"), RESUME("Tiếp tục"), STOP("Dừng"), EMERGENCY_STOP("Dừng khẩn cấp"),
    PROBE("Kiểm tra nhận diện"), OPEN_TO_SNAPSHOT("Mở game để chụp"), SNAPSHOT("Chụp ảnh"), CLOSE("Đóng"),
}

/** Một lần nhận diện trong lúc kiểm tra, không kèm thao tác nào. */
data class ProbeReading(val observation: ScreenObservation, val tookMs: Long)

data class SessionUi(
    val mode: RunMode = RunMode.NONE,
    val engine: EngineSnapshot = EngineSnapshot(),
    val stats: SessionStats = SessionStats(),
    val probe: ProbeReading? = null,
    /** Thông báo ngắn cho người dùng, ví dụ vì sao phiên không bắt đầu được. */
    val notice: String? = null,
) {
    val isPaused: Boolean get() = mode == RunMode.FARM && engine.state == GameState.PAUSED
    val isWorking: Boolean get() = mode != RunMode.NONE && !isPaused
}

/** Nơi duy nhất bắt đầu, tạm dừng và kết thúc phiên. Mỗi lúc chỉ có một phiên. */
class SessionManager(
    private val scope: CoroutineScope,
    private val settings: SettingsRepository,
    private val recognition: RecognitionManager,
    private val capture: ScreenCaptureManager,
    private val overlay: FloatingOverlay,
    private val device: DeviceMonitor,
    private val game: GameLauncher,
    private val gestures: GestureExecutor,
    private val snapshots: SnapshotStore,
    private val diagnostics: DiagnosticSink,
    private val log: LogManager,
    private val history: SessionHistory,
    private val askForCapture: () -> Unit,
    private val now: () -> Long,
) {
    private val state = MutableStateFlow(SessionUi())
    val ui: StateFlow<SessionUi> = state.asStateFlow()

    private var job: Job? = null
    private var waitingForCapture: FarmCommand? = null
    @Volatile private var engine: AutomationEngine? = null

    @MainThread
    fun run(command: FarmCommand) {
        when (command) {
            FarmCommand.START, FarmCommand.PROBE, FarmCommand.RESUME, FarmCommand.OPEN_TO_SNAPSHOT -> withCapture(command)
            FarmCommand.PAUSE -> engine?.pause()
            FarmCommand.STOP -> stop()
            FarmCommand.EMERGENCY_STOP -> emergencyStop()
            FarmCommand.SNAPSHOT -> snapshot()
            FarmCommand.CLOSE -> { stop(); capture.stop() }
        }
    }

    /** Hệ thống chỉ cho ghi màn hình sau khi người dùng đồng ý, nên lệnh được giữ lại tới lúc đó. */
    private fun withCapture(command: FarmCommand) {
        if (capture.geometry.value == null) {
            waitingForCapture = command
            askForCapture()
        } else {
            begin(command)
        }
    }

    @MainThread
    fun onCaptureReady() {
        waitingForCapture?.let(::begin)
        waitingForCapture = null
    }

    @MainThread
    fun onCaptureRefused(reason: String) {
        waitingForCapture = null
        log.warn(reason)
        tell(reason)
    }

    private fun begin(command: FarmCommand) {
        when (command) {
            FarmCommand.PROBE -> start(::probe)
            FarmCommand.RESUME -> engine?.resume() ?: start(::farm)
            FarmCommand.OPEN_TO_SNAPSHOT -> {
                game.launch()
                overlay.collapsed = false
                tell("Tới màn hình cần lấy mẫu rồi bấm Chụp ảnh")
            }
            else -> start(::farm)
        }
    }

    private fun start(session: suspend () -> Unit) {
        val previous = job
        if (previous?.isActive == true && state.value.mode == RunMode.FARM) return
        job = scope.launch {
            previous?.cancelAndJoin()
            state.value = SessionUi(mode = RunMode.PREPARING)
            try {
                session()
            } catch (e: CancellationException) {
                throw e
            } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
                val reason = e.message ?: e::class.java.simpleName
                log.write(LogEntry(now(), LogLevel.ERROR, GameState.ERROR, "Không chạy được phiên: $reason"))
                tell(reason)
            } finally {
                engine = null
                state.update { it.copy(mode = RunMode.NONE, probe = null) }
            }
        }
    }

    private fun stop() {
        engine?.stop() ?: abandon()
    }

    /** Lượt nhận diện đang dở không ngắt giữa chừng được, nên báo đã dừng ngay và bỏ kết quả của lượt đó. */
    private fun abandon() {
        job?.cancel()
        state.update { it.copy(mode = RunMode.NONE, probe = null) }
    }

    /** Không gửi thêm cử chỉ nào, ngừng ghi màn hình và kết thúc phiên. Gọi được từ mọi luồng. */
    fun emergencyStop() {
        engine?.emergencyStop() ?: abandon()
        capture.stop()
        log.warn("Đã dừng khẩn cấp")
    }

    private suspend fun farm() = coroutineScope {
        val farm = settings.current()
        recognition.create(farm).use { recognizer ->
            val fresh = AutomationEngine(farm, observer(recognizer), gestures, device, game, log, diagnostics, now)
            engine = fresh
            val mirror = launch {
                combine(fresh.snapshot, fresh.statistics.current, ::Pair).collect { (snapshot, stats) ->
                    state.update { it.copy(mode = RunMode.FARM, engine = snapshot, stats = stats) }
                }
            }
            val saving = launch { history.follow(fresh) }
            fresh.run()
            mirror.cancelAndJoin()
            state.update { it.copy(engine = fresh.snapshot.value, stats = fresh.statistics.current.value) }
            saving.cancelAndJoin()
        }
    }

    private fun observer(recognizer: Recognizer) = object : ScreenObserver {
        override suspend fun observe(request: ObservationRequest): ScreenObservation? =
            capture.withFrame(now(), overlay::hiddenAreas) { recognizer.recognize(it, request) }

        override suspend fun stillThere(anchor: DetectedElement, pressed: Boolean): Boolean {
            capture.awaitNewPicture(NEW_PICTURE_MS)
            return capture.withFrame(now(), overlay::hiddenAreas) { recognizer.stillThere(anchor, pressed, it) } ?: false
        }

        override fun clearView(): Boolean = overlay.stepAside()
    }

    /** Chỉ nhìn và báo lại, không bao giờ chạm vào màn hình. */
    private suspend fun probe() {
        val farm = settings.current()
        recognition.create(farm).use { recognizer ->
            state.update { it.copy(mode = RunMode.PROBE) }
            game.launch()
            val everything = ObservationRequest(GameState.IDLE, NumberField.entries.toSet(), battleHud = true)
            var last: ScreenKind? = null
            var unknowns = 0
            while (true) {
                val started = SystemClock.elapsedRealtime()
                val seen = capture.withFrame(now(), overlay::hiddenAreas) { recognizer.recognize(it, everything) }
                if (seen != null) {
                    state.update { it.copy(probe = ProbeReading(seen, SystemClock.elapsedRealtime() - started)) }
                    if (seen.screen != last) log.info("Kiểm tra nhận diện: màn hình ${seen.screen.label}, độ tin cậy ${(seen.screenConfidence * 100).toInt()}%")
                    last = seen.screen
                    unknowns = if (seen.screen == ScreenKind.UNKNOWN) unknowns + 1 else 0
                    if (unknowns >= UNKNOWNS_BEFORE_MOVING && overlay.stepAside()) log.info("Đưa cửa sổ nổi về mép trái, vì có thể nó đang che màn hình game")
                }
                delay(farm.effectiveCaptureIntervalMs)
            }
        }
    }

    private fun snapshot() {
        scope.launch {
            val file = try {
                withContext(Dispatchers.Main) { overlay.veil(FloatingOverlay.Veil.TAKING_PICTURE, true) }
                delay(VEIL_MS)
                snapshots.save("mau")
            } finally {
                withContext(NonCancellable + Dispatchers.Main) { overlay.veil(FloatingOverlay.Veil.TAKING_PICTURE, false) }
            }
            tell(if (file == null) "Chưa chụp được ảnh" else "Đã chụp. Mở app, mục Căn chỉnh, để dùng ảnh này")
        }
    }

    private fun tell(notice: String) {
        state.update { it.copy(notice = notice) }
        scope.launch {
            delay(NOTICE_MS)
            state.update { if (it.notice == notice) it.copy(notice = null) else it }
        }
    }

    private companion object {
        const val VEIL_MS = 400L

        /** Máy vẽ chậm tới mấy khung hình mỗi giây vẫn kịp có ảnh mới trong khoảng này. */
        const val NEW_PICTURE_MS = 250L
        const val UNKNOWNS_BEFORE_MOVING = 3
        const val NOTICE_MS = 6_000L
    }
}
