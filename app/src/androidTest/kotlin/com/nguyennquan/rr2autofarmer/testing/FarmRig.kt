package com.nguyennquan.rr2autofarmer.testing

import android.os.SystemClock
import com.nguyennquan.rr2autofarmer.app.AppContainer
import com.nguyennquan.rr2autofarmer.app.container
import com.nguyennquan.rr2autofarmer.automation.FarmCommand
import com.nguyennquan.rr2autofarmer.automation.GameState
import com.nguyennquan.rr2autofarmer.automation.HaltCause
import com.nguyennquan.rr2autofarmer.automation.RunMode
import com.nguyennquan.rr2autofarmer.automation.SessionUi
import com.nguyennquan.rr2autofarmer.calibration.CalibrationRegion
import com.nguyennquan.rr2autofarmer.core.FrameSize
import com.nguyennquan.rr2autofarmer.core.RealDisplay
import com.nguyennquan.rr2autofarmer.settings.DefenseMetric
import com.nguyennquan.rr2autofarmer.settings.FarmSettings
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.internal.AssumptionViolatedException
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement

/** Những gì app và trình mô phỏng đang nghĩ, để hiểu một test hỏng mà không cần xem lại logcat. */
fun AppContainer.situation(): String = runCatching {
    val ui = sessions.ui.value; val engine = ui.engine; val game = Simulator.journal; val now = now()
    val lines = runBlocking { log.latest(15).first() }.reversed().joinToString("\n") { "  ${(it.timeMs - now) / 1_000} giây [${it.state}] ${it.message}" }
    "App: ${ui.mode}, ${engine.state}, ${engine.cause}, ${engine.message}, thấy ${ui.probe?.observation?.screen ?: engine.screen}, một lượt nhận diện ${engine.recognitionMs ?: ui.probe?.tookMs} ms\n" +
        "Cửa sổ nổi: app nói ở ${overlay.hiddenAreas()}, hệ thống thấy ${Phone.topWindows()}; phải thấy ${ui.probe?.observation?.mustSee}; màn hình dùng được ${RealDisplay(Phone.context).clearArea}\n" +
        "Trình mô phỏng: ${game.scene}, ${game.touches} chạm, ${game.missed} trượt, ${game.opponents} đối thủ, ${game.battles} trận\nNhật ký:\n$lines"
}.getOrElse { "Không hỏi được tình trạng: $it" }

/** Chuẩn bị app thật với quyền thật trên trình mô phỏng, và trả máy về như cũ sau mỗi test. */
class FarmRig : TestRule {
    val app: AppContainer get() = Phone.context.container
    val ui: SessionUi get() = app.sessions.ui.value

    private var test = ""
    private var settings = FarmSettings()
    private var profile: String? = null
    private var profiles = emptySet<String>()

    override fun apply(base: Statement, description: Description) = object : Statement() {
        override fun evaluate() {
            test = "${description.testClass.simpleName}-${description.methodName}"
            try {
                prepare()
                base.evaluate()
            } catch (skipped: AssumptionViolatedException) {
                throw skipped
            } catch (@Suppress("TooGenericExceptionCaught") e: Throwable) {
                val situation = app.situation()
                Evidence.picture("loi-$test")
                throw AssertionError("${e.message}\n$situation", e)
            } finally {
                finish()
            }
        }
    }

    private fun prepare() {
        Phone.wake()
        Phone.allowAccessibility()
        runBlocking {
            settings = app.settings.current()
            profile = app.settings.activeProfile.first()
            profiles = app.calibration.all().map { it.id }.toSet()
            app.settings.selectProfile(null)
        }
        configure { this }
        Simulator.start(Scene.CASTLE)
        Phone.open(Simulator.PACKAGE)
    }

    private fun finish() {
        run(FarmCommand.CLOSE)
        awaitTrue("phiên và ghi màn hình kết thúc", 20) { ui.mode == RunMode.NONE && app.capture.geometry.value == null }
        runBlocking {
            app.calibration.all().filterNot { it.id in profiles }.forEach { app.calibration.delete(it) }
            app.settings.selectProfile(profile)
            app.settings.update { settings }
        }
    }

    /** Thay toàn bộ cài đặt, bắt đầu từ mặc định. */
    fun configure(change: FarmSettings.() -> FarmSettings) = runBlocking { app.settings.update { FarmSettings().change() } }

    /** Cài đặt để chơi thật trên trình mô phỏng, nơi cup cạnh tên đối thủ là chỉ số phòng thủ. */
    fun playForReal(change: FarmSettings.() -> FarmSettings = { this }) =
        configure { copy(dryRunMode = false, defenseMetric = DefenseMetric.OPPONENT_TROPHIES).change() }

    /** Khai báo vị trí rương như người dùng vẽ ở màn hình Căn chỉnh. */
    fun markChests() = runBlocking {
        val screen = Phone.size
        val frame = FrameSize(maxOf(screen.width, screen.height), minOf(screen.width, screen.height))
        val profile = app.calibration.create("Mô phỏng", frame)
        app.calibration.save(profile.withRegion(CalibrationRegion.CHEST, Simulator.chests(frame.width, frame.height)))
    }

    fun run(command: FarmCommand) = Phone.onMain { app.sessions.run(command) }

    /** Ra lệnh và đồng ý cho ghi màn hình như người dùng. */
    fun start(command: FarmCommand = FarmCommand.START) {
        val mustAsk = app.capture.geometry.value == null
        if (mustAsk) Phone.awaitSteadyDisplay()
        run(command)
        if (mustAsk) {
            // Android có lúc tự đóng hộp thoại ngay khi vừa hiện, và app báo đúng là chưa được phép. Người dùng sẽ bấm Bắt đầu lần
            // nữa. Việc này được ghi lại cùng nguyên nhân chứ không bỏ qua trong im lặng.
            awaitTrue("hộp thoại xin ghi màn hình", 20) { Phone.asksForCapture() || ui.notice?.startsWith("Bạn chưa cho phép ghi màn hình") == true }
            if (!Phone.asksForCapture()) {
                Evidence.write("hop-thoai-ghi-hinh-bi-dong-$test.txt", "Android tự đóng hộp thoại xin ghi màn hình, phải bấm lại một lần\n${Phone.systemStory("MediaProjectionPermission", "CaptureConsent")}")
                run(command)
            }
            Phone.answerCapture(allow = true)
        }
        val mode = if (command == FarmCommand.PROBE) RunMode.PROBE else RunMode.FARM
        awaitTrue("phiên bắt đầu", 30) { ui.mode == mode && (mode == RunMode.PROBE || ui.engine.state != GameState.IDLE) }
    }

    /** Kiểm tra nhận diện ở cỡ màn hình khác. Phải là phiên mới, vì nơi ghi hình được chọn cỡ lúc bắt đầu phiên. */
    fun probeAt(long: Int, short: Int, beforeStart: () -> Unit = {}) {
        run(FarmCommand.CLOSE)
        awaitTrue("phiên trước kết thúc", 20) { app.capture.geometry.value == null }
        Phone.resize(long, short)
        awaitTrue("cửa sổ trò chơi phủ kín $long x $short", 20) { Phone.frontCovers(long, short) }
        beforeStart()
        start(FarmCommand.PROBE)
    }

    fun awaitPause(cause: HaltCause, seconds: Int = 30) {
        awaitTrue("tạm dừng vì ${cause.name}, đang ${ui.engine.state} ${ui.engine.cause}", seconds) { ui.engine.state == GameState.PAUSED }
        assertEquals("${ui.engine.message}", cause, ui.engine.cause)
    }

    fun awaitScene(scene: Scene, seconds: Int = 60) = awaitTrue("trình mô phỏng ở $scene", seconds) { Simulator.journal.scene == scene }

    /** Số lần màn hình bị chạm trong [seconds] giây tới. */
    fun touchesDuring(seconds: Int): Int {
        val before = Simulator.journal.touches
        SystemClock.sleep(seconds * 1_000L)
        return Simulator.journal.touches - before
    }
}
