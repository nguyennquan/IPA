package com.nguyennquan.rr2autofarmer.app

import android.content.Context
import android.os.SystemClock
import com.nguyennquan.rr2autofarmer.accessibility.GestureDispatcher
import com.nguyennquan.rr2autofarmer.assets.GameAssetLoader
import com.nguyennquan.rr2autofarmer.assets.GameAssets
import com.nguyennquan.rr2autofarmer.automation.SessionManager
import com.nguyennquan.rr2autofarmer.calibration.CalibrationManager
import com.nguyennquan.rr2autofarmer.capture.CaptureConsentActivity
import com.nguyennquan.rr2autofarmer.capture.ScreenCaptureManager
import com.nguyennquan.rr2autofarmer.capture.SnapshotStore
import com.nguyennquan.rr2autofarmer.core.AndroidDeviceMonitor
import com.nguyennquan.rr2autofarmer.core.LogManager
import com.nguyennquan.rr2autofarmer.database.FarmDatabase
import com.nguyennquan.rr2autofarmer.navigation.InstalledGame
import com.nguyennquan.rr2autofarmer.ocr.MlKitTextReader
import com.nguyennquan.rr2autofarmer.overlay.FloatingOverlay
import com.nguyennquan.rr2autofarmer.settings.SettingsRepository
import com.nguyennquan.rr2autofarmer.statistics.SessionHistory
import com.nguyennquan.rr2autofarmer.vision.RecognitionManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.io.File

/** Nối các phần của app với nhau, mỗi phần một thể hiện duy nhất. */
class AppContainer(
    context: Context,
    gamePackage: String = InstalledGame.ROYAL_REVOLT_2,
    loadAssets: (InstalledGame) -> GameAssets = GameAssetLoader::load,
) {
    // Đồng hồ không nhảy khi máy chỉnh giờ trong lúc đang chạy.
    private val bootTimeMs = System.currentTimeMillis() - SystemClock.elapsedRealtime()
    val now: () -> Long = { bootTimeMs + SystemClock.elapsedRealtime() }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val database by lazy { FarmDatabase.open(context) }

    val settings = SettingsRepository(context)
    val log by lazy { LogManager(database.logs(), scope, now) }
    val history by lazy { SessionHistory(database.sessions(), now) }

    val game = InstalledGame(context, gamePackage)
    val capture = ScreenCaptureManager(context)
    val overlay = FloatingOverlay(context)
    val device = AndroidDeviceMonitor(context, capture, game)

    val snapshots = SnapshotStore(File(context.filesDir, "captures"), capture, now)
    /** Ảnh các màn hình app không nhận ra, chỉ có khi người dùng bật lưu ảnh. */
    val diagnostics = SnapshotStore(File(context.filesDir, "diagnostics"), capture, now)
    val calibration = CalibrationManager(File(context.filesDir, "calibration"), settings)
    val text by lazy { MlKitTextReader() }
    val recognition by lazy { RecognitionManager(game, calibration, text, loadAssets) }

    val sessions by lazy {
        SessionManager(
            scope = scope, settings = settings, recognition = recognition, capture = capture, overlay = overlay, device = device, game = game,
            gestures = GestureDispatcher({ capture.geometry.value }, overlay::makeWay),
            snapshots = snapshots, diagnostics = diagnostics, log = log, history = history,
            askForCapture = { CaptureConsentActivity.open(context) }, now = now,
        )
    }
}
