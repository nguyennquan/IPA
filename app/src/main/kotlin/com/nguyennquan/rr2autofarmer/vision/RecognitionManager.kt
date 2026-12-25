package com.nguyennquan.rr2autofarmer.vision

import com.nguyennquan.rr2autofarmer.assets.GameAssetLoader
import com.nguyennquan.rr2autofarmer.assets.GameAssets
import com.nguyennquan.rr2autofarmer.automation.ObservationRequest
import com.nguyennquan.rr2autofarmer.calibration.CalibrationManager
import com.nguyennquan.rr2autofarmer.navigation.InstalledGame
import com.nguyennquan.rr2autofarmer.ocr.TextReader
import com.nguyennquan.rr2autofarmer.settings.FarmSettings
import com.nguyennquan.rr2autofarmer.settings.PerformanceMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.opencv.android.OpenCVLoader
import org.opencv.core.Core

/** Bộ nhận diện của một phiên, cùng các ảnh mẫu riêng mà nó phải trả lại khi xong. */
class Recognizer(private val engine: ImageRecognitionEngine, private val templates: List<UserTemplate>) : AutoCloseable {
    suspend fun recognize(frame: Frame, request: ObservationRequest): ScreenObservation = engine.recognize(frame, request)

    override fun close() {
        engine.close()
        templates.forEach { it.icon.release() }
    }
}

/** Dựng bộ nhận diện từ icon của bản game đang cài và profile căn chỉnh đang chọn. */
class RecognitionManager(
    private val game: InstalledGame,
    private val calibration: CalibrationManager,
    private val text: TextReader,
    private val loadAssets: (InstalledGame) -> GameAssets = GameAssetLoader::load,
) {
    private val lock = Mutex()
    private var loaded: Pair<InstalledGame.Version?, GameAssets>? = null

    /** Icon và font của game; đọc lại khi game được cập nhật. */
    suspend fun assets(): GameAssets = lock.withLock {
        withContext(Dispatchers.IO) {
            check(openCvReady) { "Không nạp được thư viện nhận diện hình ảnh (OpenCV) trên máy này" }
            val version = game.version()
            loaded?.takeIf { it.first == version }?.second ?: loadAssets(game).also { fresh ->
                loaded?.second?.release()
                loaded = version to fresh
            }
        }
    }

    suspend fun create(settings: FarmSettings): Recognizer {
        val assets = assets()
        Core.setNumThreads(threadsFor(settings.performanceMode))
        val profile = calibration.active()
        val templates = profile?.let { calibration.templates(it) }.orEmpty()
        return Recognizer(ImageRecognitionEngine(text, assets.icons, assets.digits, profile, templates, settings.requireTwoReaders), templates)
    }

    /** Chừa nhân CPU cho game, nhất là khi ưu tiên pin. */
    private fun threadsFor(mode: PerformanceMode): Int = when (mode) {
        PerformanceMode.BATTERY_SAVER -> 1
        PerformanceMode.BALANCED -> 2
        PerformanceMode.HIGH_PERFORMANCE -> Runtime.getRuntime().availableProcessors().coerceIn(2, 4)
    }

    companion object {
        /** Thư viện native được nạp đúng một lần, ở lần dùng đầu tiên. */
        val openCvReady: Boolean by lazy { OpenCVLoader.initLocal() }
    }
}
