package com.nguyennquan.rr2autofarmer.ui.calibration

import android.content.ContentResolver
import android.net.Uri
import android.os.SystemClock
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nguyennquan.rr2autofarmer.app.AppContainer
import com.nguyennquan.rr2autofarmer.automation.FarmCommand
import com.nguyennquan.rr2autofarmer.automation.GameState
import com.nguyennquan.rr2autofarmer.automation.ObservationRequest
import com.nguyennquan.rr2autofarmer.automation.label
import com.nguyennquan.rr2autofarmer.calibration.AccuracyReport
import com.nguyennquan.rr2autofarmer.calibration.CalibrationProfile
import com.nguyennquan.rr2autofarmer.calibration.CalibrationRegion
import com.nguyennquan.rr2autofarmer.calibration.CalibrationTemplate
import com.nguyennquan.rr2autofarmer.calibration.ExpectedScreen
import com.nguyennquan.rr2autofarmer.capture.Pictures
import com.nguyennquan.rr2autofarmer.core.FrameSize
import com.nguyennquan.rr2autofarmer.core.RectPx
import com.nguyennquan.rr2autofarmer.core.RelativeRect
import com.nguyennquan.rr2autofarmer.navigation.field
import com.nguyennquan.rr2autofarmer.settings.label
import com.nguyennquan.rr2autofarmer.ui.label
import com.nguyennquan.rr2autofarmer.ui.numberLines
import com.nguyennquan.rr2autofarmer.ui.percent
import com.nguyennquan.rr2autofarmer.vision.Frame
import com.nguyennquan.rr2autofarmer.vision.NumberField
import com.nguyennquan.rr2autofarmer.vision.Recognizer
import com.nguyennquan.rr2autofarmer.vision.ScreenObservation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.opencv.core.Mat
import java.io.File
import java.io.IOException

/** Khung vẽ đè lên ảnh để thấy app nhận ra gì, ở đâu. */
data class Box(val area: RelativeRect, val label: String)

class OpenPicture(val file: File, val image: ImageBitmap) {
    val size = FrameSize(image.width, image.height)
}

data class CalibrationUi(
    val profiles: List<CalibrationProfile> = emptyList(),
    val active: CalibrationProfile? = null,
    val pictures: List<File> = emptyList(),
    val picture: OpenPicture? = null,
    val region: CalibrationRegion = CalibrationRegion.DEFENSE_CUP,
    val selection: RelativeRect? = null,
    val boxes: List<Box> = emptyList(),
    val findings: List<Pair<String, String>> = emptyList(),
    val answers: Map<String, ExpectedScreen> = emptyMap(),
    /** Con số mà cài đặt hiện tại dùng làm chỉ số phòng thủ; đáp án về số được so với đúng con số này. */
    val comparedNumber: NumberField = NumberField.OPPONENT_TROPHIES,
    val report: AccuracyReport? = null,
    /** Việc đang chạy, ví dụ "Đang nhận diện". */
    val busy: String? = null,
    val message: String? = null,
) {
    val saved: List<RelativeRect> get() = active?.regions?.get(region).orEmpty()
}

class CalibrationViewModel(private val app: AppContainer) : ViewModel() {
    private val state = MutableStateFlow(CalibrationUi())
    val ui: StateFlow<CalibrationUi> = state.asStateFlow()

    /** Đọc lại mọi thứ trên đĩa; ảnh mới có thể vừa được chụp từ cửa sổ nổi. */
    fun refresh() {
        viewModelScope.launch { reload() }
    }

    private suspend fun reload() {
        val pictures = withContext(Dispatchers.IO) { (app.snapshots.files() + app.diagnostics.files()).sortedByDescending { it.name } }
        val profiles = app.calibration.all()
        val active = app.calibration.active()
        val answers = app.calibration.answers()
        val compared = app.settings.current().defenseMetric.field
        state.update { it.copy(pictures = pictures, profiles = profiles, active = active, answers = answers, comparedNumber = compared) }
        if (state.value.picture == null) pictures.firstOrNull()?.let { open(it) }
    }

    /** Mỗi lúc một việc; lỗi được nói rõ thay vì làm app dừng. */
    private fun work(name: String, block: suspend () -> Unit) {
        if (state.value.busy != null) return
        state.update { it.copy(busy = name, message = null) }
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
                say(e.message ?: "Có lỗi khi xử lý: ${e::class.java.simpleName}")
            } finally {
                state.update { it.copy(busy = null) }
            }
        }
    }

    private fun say(message: String) {
        state.update { it.copy(message = message) }
        viewModelScope.launch {
            delay(MESSAGE_MS)
            state.update { if (it.message == message) it.copy(message = null) else it }
        }
    }

    // --- ảnh ---

    fun openGameToSnapshot() = app.sessions.run(FarmCommand.OPEN_TO_SNAPSHOT)

    fun show(file: File) = work("Đang mở ảnh") { open(file) }

    private suspend fun open(file: File) {
        val bitmap = withContext(Dispatchers.IO) { Pictures.decode(Int.MAX_VALUE) { file.inputStream() } } ?: throw IOException("Không mở được ảnh này")
        state.update { it.copy(picture = OpenPicture(file, bitmap.asImageBitmap()), selection = null, boxes = emptyList(), findings = emptyList()) }
    }

    fun addPicture(from: Uri, resolver: ContentResolver) = work("Đang chép ảnh") {
        val file = app.snapshots.add { resolver.openInputStream(from) }
        reload()
        open(file)
    }

    fun deletePicture() = work("Đang xóa ảnh") {
        val file = state.value.picture?.file ?: return@work
        withContext(Dispatchers.IO) { file.delete() }
        app.calibration.answer(file.name, null)
        state.update { it.copy(picture = null, selection = null, boxes = emptyList(), findings = emptyList()) }
        reload()
    }

    // --- vùng ---

    fun pick(region: CalibrationRegion) = state.update { it.copy(region = region, selection = null) }

    fun select(area: RelativeRect?) = state.update { it.copy(selection = area) }

    fun saveRegion() = work("Đang lưu vùng") {
        val now = state.value
        val area = now.selection ?: return@work
        val profile = profileFor(now)
        val areas = if (now.region.allowsMany) profile.regions[now.region].orEmpty() + area else listOf(area)
        store(profile.withRegion(now.region, areas))
        state.update { it.copy(selection = null) }
        say("Đã lưu vùng ${now.region.label}")
    }

    fun clearRegion() = work("Đang xóa vùng") {
        val now = state.value
        store((now.active ?: return@work).withRegion(now.region, emptyList()))
        say("Đã xóa vùng ${now.region.label}. App trở lại tự nhận ra chỗ này.")
    }

    private suspend fun store(profile: CalibrationProfile) {
        app.calibration.save(profile)
        reload()
    }

    /** Lần lưu đầu tiên tự tạo profile, để người dùng không phải biết trước profile là gì. */
    private suspend fun profileFor(now: CalibrationUi): CalibrationProfile {
        val size = now.picture?.size ?: throw IOException("Hãy mở một ảnh trước")
        return now.active ?: app.calibration.create("Màn hình ${size.width} x ${size.height}", size)
    }

    // --- ảnh mẫu ---

    fun cutTemplate(name: String, replacing: CalibrationTemplate? = null) = work("Đang cắt ảnh mẫu") {
        val now = state.value
        val area = now.selection ?: return@work
        val profile = profileFor(now)
        withPicture(now) { rgb, size ->
            app.calibration.addTemplate(profile, replacing?.region ?: now.region, replacing?.name ?: name.trim().ifEmpty { now.region.label }, rgb, area.toPixels(size).clampTo(size), replacing)
        }
        reload()
        state.update { it.copy(selection = null) }
        say(if (replacing == null) "Đã lưu ảnh mẫu" else "Đã thay ảnh mẫu ${replacing.name}")
    }

    fun deleteTemplate(template: CalibrationTemplate) = work("Đang xóa ảnh mẫu") {
        app.calibration.removeTemplate(state.value.active ?: return@work, template)
        reload()
    }

    fun pictureOf(template: CalibrationTemplate): File? = state.value.active?.let { app.calibration.picture(it, template) }

    // --- thử nhận diện ---

    /** Đọc riêng vùng đang khoanh bằng cả hai cách đọc số. */
    fun testText() = work("Đang đọc") {
        val now = state.value
        val area = now.selection ?: now.saved.firstOrNull() ?: return@work say("Hãy khoanh một vùng trên ảnh trước")
        withPicture(now) { rgb, size ->
            val pixels = area.toPixels(size).clampTo(size)
            val digits = app.recognition.assets().digits
            val started = SystemClock.elapsedRealtime()
            val text = app.text.read(rgb, pixels).joinToString(" ") { it.text }
            val middle = SystemClock.elapsedRealtime()
            val number = digits?.read(rgb, pixels)
            val ended = SystemClock.elapsedRealtime()
            state.update {
                it.copy(
                    findings = listOf(
                        "Đọc chữ (ML Kit), ${middle - started} ms" to text.ifEmpty { "không thấy chữ" },
                        "Đọc số bằng font của game, ${ended - middle} ms" to when {
                            digits == null -> "không đọc được font của game"
                            number == null -> "không thấy số"
                            else -> "${number.text}, chắc ${percent(number.confidence)}"
                        },
                    ),
                )
            }
        }
    }

    /** Chạy nguyên bộ nhận diện trên ảnh đang mở và vẽ khung mọi thứ nó thấy. */
    fun testRecognition() = work("Đang nhận diện") {
        val now = state.value
        app.recognition.create(app.settings.current()).use { recognizer ->
            withPicture(now) { rgb, size ->
                val (seen, ms) = recognize(recognizer, rgb)
                state.update {
                    it.copy(
                        boxes = boxes(seen, size),
                        findings = listOf("Màn hình" to "${seen.screen.label}, chắc ${percent(seen.screenConfidence)}", "Thời gian" to "$ms ms", "Nút nhận ra" to "${seen.elements.size}") + seen.numberLines(),
                    )
                }
            }
        }
    }

    private suspend fun recognize(recognizer: Recognizer, rgb: Mat): Pair<ScreenObservation, Long> {
        val started = SystemClock.elapsedRealtime()
        val seen = recognizer.recognize(Frame(1, 0, rgb), ObservationRequest(GameState.IDLE, NumberField.entries.toSet(), battleHud = true))
        return seen to SystemClock.elapsedRealtime() - started
    }

    private fun boxes(seen: ScreenObservation, size: FrameSize): List<Box> {
        fun box(area: RectPx, label: String) = Box(RelativeRect.of(area.clampTo(size), size), label)
        val slots = seen.battle?.let { hud -> hud.troops.map { box(it.bounds, "Quân ${it.index}${if (it.ready) ", sẵn sàng" else ""}") } + hud.spells.map { box(it.bounds, "Phép ${it.index}${if (it.ready) ", sẵn sàng" else ""}") } }
        return seen.elements.map { box(it.bounds, listOfNotNull(it.element.label, it.cost.label()).joinToString(", ")) } + slots.orEmpty()
    }

    fun answer(expected: ExpectedScreen) = work("Đang lưu đáp án") {
        val file = state.value.picture?.file ?: return@work
        app.calibration.answer(file.name, expected.takeIf { it != ExpectedScreen() })
        reload()
        say(if (expected == ExpectedScreen()) "Đã bỏ đáp án của ảnh này" else "Đã lưu đáp án")
    }

    /** Chạy trên mọi ảnh đã có đáp án rồi đếm số lần đúng, sai và không nhận ra. */
    fun measure() = work("Đang đo") {
        val settings = app.settings.current()
        val field = settings.defenseMetric.field
        var report = AccuracyReport()
        app.recognition.create(settings).use { recognizer ->
            for (file in state.value.pictures) {
                val expected = state.value.answers[file.name] ?: continue
                val rgb = withContext(Dispatchers.IO) { Pictures.load(file) } ?: continue
                try {
                    val (seen, ms) = withContext(Dispatchers.Default) { recognize(recognizer, rgb) }
                    report = report.plus(expected, seen, field, settings.confidenceThreshold, ms)
                } finally {
                    rgb.release()
                }
            }
        }
        state.update { it.copy(report = report) }
    }

    private suspend fun withPicture(now: CalibrationUi, block: suspend (Mat, FrameSize) -> Unit) = withContext(Dispatchers.Default) {
        val rgb = now.picture?.file?.let { Pictures.load(it) } ?: throw IOException("Hãy mở một ảnh trước")
        try {
            block(rgb, FrameSize(rgb.cols(), rgb.rows()))
        } finally {
            rgb.release()
        }
    }

    // --- profile ---

    fun activate(profile: CalibrationProfile?) = work("Đang đổi profile") {
        app.settings.selectProfile(profile?.id)
        reload()
    }

    fun create(name: String) = work("Đang tạo profile") {
        app.calibration.create(name, state.value.picture?.size ?: throw IOException("Hãy mở một ảnh trước để app biết kích thước màn hình"))
        reload()
    }

    fun deleteProfile(profile: CalibrationProfile) = work("Đang xóa profile") {
        app.calibration.delete(profile)
        reload()
    }

    fun export(to: Uri, resolver: ContentResolver) = work("Đang xuất") {
        val profile = state.value.active ?: return@work
        withContext(Dispatchers.IO) { resolver.openOutputStream(to)?.use { app.calibration.export(profile, it) } ?: throw IOException("Không ghi được vào nơi bạn chọn") }
        say("Đã xuất profile ${profile.name}")
    }

    fun import(from: Uri, resolver: ContentResolver) = work("Đang nhập") {
        val profile = withContext(Dispatchers.IO) { resolver.openInputStream(from)?.use { app.calibration.import(it) } ?: throw IOException("Không đọc được file bạn chọn") }
        reload()
        say("Đã nhập profile ${profile.name}")
    }

    private companion object {
        const val MESSAGE_MS = 6_000L
    }
}
