package com.nguyennquan.rr2autofarmer.ui.calibration

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nguyennquan.rr2autofarmer.automation.FarmCommand
import com.nguyennquan.rr2autofarmer.automation.label
import com.nguyennquan.rr2autofarmer.calibration.AccuracyReport
import com.nguyennquan.rr2autofarmer.calibration.CalibrationProfile
import com.nguyennquan.rr2autofarmer.calibration.CalibrationRegion
import com.nguyennquan.rr2autofarmer.calibration.CalibrationTemplate
import com.nguyennquan.rr2autofarmer.calibration.ExpectedScreen
import com.nguyennquan.rr2autofarmer.calibration.Tally
import com.nguyennquan.rr2autofarmer.capture.Pictures
import com.nguyennquan.rr2autofarmer.core.FrameSize
import com.nguyennquan.rr2autofarmer.core.RectPx
import com.nguyennquan.rr2autofarmer.core.RelativeRect
import com.nguyennquan.rr2autofarmer.settings.label
import com.nguyennquan.rr2autofarmer.statistics.DisplayText
import com.nguyennquan.rr2autofarmer.ui.components.ActionButton
import com.nguyennquan.rr2autofarmer.ui.components.ChoiceSetting
import com.nguyennquan.rr2autofarmer.ui.components.Hint
import com.nguyennquan.rr2autofarmer.ui.components.Ledger
import com.nguyennquan.rr2autofarmer.ui.components.NoticeBar
import com.nguyennquan.rr2autofarmer.ui.components.Page
import com.nguyennquan.rr2autofarmer.ui.components.Picker
import com.nguyennquan.rr2autofarmer.ui.components.Section
import com.nguyennquan.rr2autofarmer.ui.components.Weight
import com.nguyennquan.rr2autofarmer.ui.label
import com.nguyennquan.rr2autofarmer.ui.listed
import com.nguyennquan.rr2autofarmer.ui.theme.Palette
import com.nguyennquan.rr2autofarmer.vision.ScreenKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun CalibrationScreen(model: CalibrationViewModel, missing: List<String>) {
    val ui by model.ui.collectAsStateWithLifecycle()
    LifecycleResumeEffect(model) {
        model.refresh()
        onPauseOrDispose { }
    }
    Box(Modifier.fillMaxSize()) {
        CalibrationPage(ui, model, missing)
        NoticeBar(ui.busy ?: ui.message)
    }
}

@Composable
private fun CalibrationPage(ui: CalibrationUi, model: CalibrationViewModel, missing: List<String>) {
    Page("Căn chỉnh") {
        Hint("App tự nhận ra nút và con số bằng chính hình ảnh trong game bạn đã cài. Chỉ cần căn chỉnh những chỗ app nhận sai.")
        PictureList(ui, model, missing)
        val picture = ui.picture
        if (picture != null) {
            PictureEditor(picture.image, ui.selection, ui.saved, ui.boxes, model::select)
            Hint("Kéo một ngón để khoanh vùng, dùng hai ngón để phóng to.")
            RegionTools(ui, picture.size, model)
            Accuracy(ui, picture, model)
        }
        Templates(ui, model)
        Profiles(ui, model)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Actions(content: @Composable FlowRowScope.() -> Unit) = FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)

// --- ảnh chụp ---

@Composable
private fun PictureList(ui: CalibrationUi, model: CalibrationViewModel, missing: List<String>) {
    val resolver = LocalContext.current.contentResolver
    val choose = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) model.addPicture(uri, resolver) }
    val free = ui.busy == null
    Section("Ảnh chụp")
    if (ui.pictures.isEmpty()) Hint("Chưa có ảnh nào. Mở game, tới màn hình cần căn chỉnh rồi bấm Chụp ảnh trên cửa sổ nổi. Ảnh chỉ nằm trong máy này.")
    if (missing.isNotEmpty()) Hint("Để chụp từ game, trước hết bạn cần ${listed(missing)}.")
    Actions {
        ActionButton(FarmCommand.OPEN_TO_SNAPSHOT.label, model::openGameToSnapshot, weight = if (ui.pictures.isEmpty()) Weight.MAIN else Weight.QUIET, enabled = free && missing.isEmpty())
        ActionButton("Chọn ảnh từ máy", { choose.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, enabled = free)
        if (ui.picture != null) ActionButton("Xóa ảnh đang mở", { model.deletePicture() }, weight = Weight.DANGER, enabled = free)
    }
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(ui.pictures, key = { it.path }) { file ->
            val here = file == ui.picture?.file
            Thumbnail(file, DpSize(128.dp, 72.dp), "Ảnh ${file.nameWithoutExtension}", here) { model.show(file) }
        }
    }
}

@Composable
private fun Thumbnail(file: File, size: DpSize, description: String, selected: Boolean = false, version: Any? = null, onClick: (() -> Unit)? = null) {
    val picture by produceState<ImageBitmap?>(null, file, version) {
        value = withContext(Dispatchers.IO) { runCatching { Pictures.decode(THUMBNAIL_PIXELS) { file.inputStream() } }.getOrNull() }?.asImageBitmap()
    }
    val click = if (onClick == null) Modifier else Modifier.clickable(role = Role.Button, onClick = onClick)
    Box(Modifier.size(size).background(Palette.Stone).border(BorderStroke(if (selected) 2.dp else 1.dp, if (selected) Palette.Gold else Palette.Mortar)).then(click).semantics { contentDescription = description }) {
        picture?.let { Image(it, contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
    }
}

private const val THUMBNAIL_PIXELS = 480

// --- vùng ---

@Composable
private fun RegionTools(ui: CalibrationUi, size: FrameSize, model: CalibrationViewModel) {
    val free = ui.busy == null
    var naming by remember { mutableStateOf(false) }
    Section("Vùng cần căn chỉnh")
    Picker(ui.region.label, CalibrationRegion.entries, { it.label }, model::pick, enabled = free)
    Hint(
        when {
            ui.selection != null -> "Đang khoanh vùng mới (khung vàng)."
            ui.saved.isNotEmpty() -> "Đã có ${ui.saved.size} vùng được lưu (khung tím)."
            else -> "Chưa khoanh. App đang tự nhận ra chỗ này."
        },
    )
    Coordinates(ui.selection?.toPixels(size), size, model::select)
    Actions {
        ActionButton("Lưu vùng", { model.saveRegion() }, weight = Weight.MAIN, enabled = free && ui.selection != null)
        ActionButton("Cắt làm ảnh mẫu", { naming = true }, enabled = free && ui.selection != null)
        ActionButton("Thử đọc số trong vùng", { model.testText() }, enabled = free && (ui.selection != null || ui.saved.isNotEmpty()))
        ActionButton("Thử nhận diện cả ảnh", { model.testRecognition() }, enabled = free)
        if (ui.saved.isNotEmpty()) ActionButton("Xóa vùng đã lưu", { model.clearRegion() }, weight = Weight.DANGER, enabled = free)
    }
    if (ui.findings.isNotEmpty()) Outcome(ui.findings)
    if (naming) NameDialog("Đặt tên cho ảnh mẫu", "Lưu ảnh mẫu", ui.region.label, { naming = false }) { model.cutTemplate(it) }
}

/** Kết quả của nút vừa bấm. Nằm ngay dưới nút và tự cuộn vào màn hình, để cầm ngang máy vẫn thấy có gì xảy ra. */
@Composable
private fun Outcome(rows: List<Pair<String, String>>) {
    val view = remember { BringIntoViewRequester() }
    LaunchedEffect(rows) { view.bringIntoView() }
    Ledger(rows, Modifier.bringIntoViewRequester(view))
}

/** Tọa độ pixel của vùng đang khoanh, sửa được bằng bàn phím cho chính xác. */
@Composable
private fun Coordinates(area: RectPx?, size: FrameSize, onChange: (RelativeRect?) -> Unit) {
    var left by rememberSaveable(area) { mutableStateOf(area?.left?.toString().orEmpty()) }
    var top by rememberSaveable(area) { mutableStateOf(area?.top?.toString().orEmpty()) }
    var right by rememberSaveable(area) { mutableStateOf(area?.right?.toString().orEmpty()) }
    var bottom by rememberSaveable(area) { mutableStateOf(area?.bottom?.toString().orEmpty()) }
    fun typed() {
        val l = left.toIntOrNull() ?: return; val t = top.toIntOrNull() ?: return; val r = right.toIntOrNull() ?: return; val b = bottom.toIntOrNull() ?: return
        if (l < r && t < b && r <= size.width && b <= size.height) onChange(RelativeRect.of(RectPx(l, t, r, b), size))
    }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
        Coordinate("Trái", left, Modifier.weight(1f)) { left = it; typed() }
        Coordinate("Trên", top, Modifier.weight(1f)) { top = it; typed() }
        Coordinate("Phải", right, Modifier.weight(1f)) { right = it; typed() }
        Coordinate("Dưới", bottom, Modifier.weight(1f)) { bottom = it; typed() }
    }
    Hint("Tọa độ tính bằng pixel trên ảnh ${size.width} x ${size.height}.")
}

@Composable
private fun Coordinate(label: String, value: String, modifier: Modifier, onChange: (String) -> Unit) = OutlinedTextField(
    value, { onChange(it.filter(Char::isDigit).take(5)) }, modifier, label = { Text(label, maxLines = 1) }, singleLine = true,
    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), shape = MaterialTheme.shapes.small,
)

// --- độ chính xác ---

@Composable
private fun Accuracy(ui: CalibrationUi, picture: OpenPicture, model: CalibrationViewModel) {
    val free = ui.busy == null
    val saved = ui.answers[picture.file.name] ?: ExpectedScreen()
    var screen by remember(picture.file, saved) { mutableStateOf(saved.screen) }
    var number by rememberSaveable(picture.file.name, saved) { mutableStateOf(saved.number?.toString().orEmpty()) }
    val typed = ExpectedScreen(screen, number.toIntOrNull())
    Section("Đo độ chính xác")
    Hint("Ghi đáp án đúng cho từng ảnh, rồi để app nhận diện lại tất cả và đếm số lần đúng, sai.")
    Picker("Màn hình: ${screen?.label ?: "chưa ghi"}", listOf(null) + ScreenKind.entries.filter { it != ScreenKind.UNKNOWN }, { it?.label ?: "không ghi" }, { screen = it }, enabled = free)
    OutlinedTextField(
        number, { number = it.filter(Char::isDigit).take(6) }, Modifier.width(240.dp), label = { Text(ui.comparedNumber.label) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), shape = MaterialTheme.shapes.small,
    )
    val answered = ui.pictures.count { it.name in ui.answers }
    Actions {
        ActionButton("Lưu đáp án", { model.answer(typed) }, enabled = free && typed != saved)
        ActionButton("Đo trên $answered ảnh có đáp án", { model.measure() }, enabled = free && answered > 0)
    }
    ui.report?.let { Report(it, ui.comparedNumber.label) }
}

@Composable
private fun Report(report: AccuracyReport, number: String) {
    fun line(t: Tally) = if (t.total == 0) "chưa có đáp án" else "đúng ${t.correct}, sai ${t.wrong}, không nhận ra ${t.missed} (${DisplayText.percent(t.correctPercent)})"
    Outcome(listOf("Loại màn hình" to line(report.screens), number to line(report.numbers), "Thời gian trung bình" to "${report.averageMs} ms mỗi ảnh"))
}

// --- ảnh mẫu ---

@Composable
private fun Templates(ui: CalibrationUi, model: CalibrationViewModel) {
    val templates = ui.active?.templates.orEmpty()
    val free = ui.busy == null
    Section("Ảnh mẫu của bạn")
    if (templates.isEmpty()) return Hint("Chưa có. Khoanh một nút trên ảnh chụp rồi bấm Cắt làm ảnh mẫu; app sẽ tìm nút đó bằng ảnh bạn cắt.")
    templates.forEach { template ->
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            model.pictureOf(template)?.let { Thumbnail(it, DpSize(72.dp, 72.dp), "Ảnh mẫu ${template.name}", version = template) }
            Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
                Text(template.name, style = MaterialTheme.typography.titleSmall)
                Text("${template.region.label}, cắt từ ảnh ${template.frameWidth} x ${template.frameHeight}", color = Palette.Mist, style = MaterialTheme.typography.bodySmall)
                TemplateActions(ui, template, free, model)
            }
        }
    }
}

@Composable
private fun TemplateActions(ui: CalibrationUi, template: CalibrationTemplate, free: Boolean, model: CalibrationViewModel) = Actions {
    if (ui.selection != null) ActionButton("Thay bằng vùng đang khoanh", { model.cutTemplate(template.name, template) }, enabled = free)
    ActionButton("Xóa", { model.deleteTemplate(template) }, weight = Weight.DANGER, enabled = free)
}

// --- profile ---

@Composable
private fun Profiles(ui: CalibrationUi, model: CalibrationViewModel) {
    val resolver = LocalContext.current.contentResolver
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri -> if (uri != null) model.export(uri, resolver) }
    val load = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) model.import(uri, resolver) }
    val free = ui.busy == null
    var naming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<CalibrationProfile?>(null) }
    Section("Bộ căn chỉnh")
    ChoiceSetting<CalibrationProfile?>(
        "Đang dùng", listOf(null) + ui.profiles, ui.active?.let { a -> ui.profiles.find { it.id == a.id } },
        { it?.name ?: "Không dùng, app tự nhận ra" },
        { p -> p?.let { "${it.regions.size} vùng, ${it.templates.size} ảnh mẫu, màn hình ${it.frameWidth} x ${it.frameHeight}" } },
    ) { model.activate(it) }
    Actions {
        ActionButton("Tạo mới", { naming = true }, enabled = free && ui.picture != null)
        ActionButton("Nhập từ file", { load.launch(arrayOf("application/zip", "application/octet-stream")) }, enabled = free)
        ui.active?.let { active ->
            ActionButton("Xuất ra file", { save.launch("rr2-can-chinh.zip") }, enabled = free)
            ActionButton("Xóa bộ này", { deleting = active }, weight = Weight.DANGER, enabled = free)
        }
    }
    if (naming) NameDialog("Đặt tên cho bộ căn chỉnh", "Tạo mới", "", { naming = false }) { model.create(it) }
    deleting?.let { profile ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Xóa ${profile.name}?") },
            text = { Text("Các vùng và ${profile.templates.size} ảnh mẫu của bộ này sẽ mất. Ảnh chụp không bị xóa.") },
            confirmButton = { ActionButton("Xóa bộ này", { deleting = null; model.deleteProfile(profile) }, weight = Weight.DANGER) },
            dismissButton = { ActionButton("Giữ lại", { deleting = null }) },
        )
    }
}

@Composable
private fun NameDialog(title: String, action: String, suggestion: String, onClose: () -> Unit, onName: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf(suggestion) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(title) },
        text = { OutlinedTextField(name, { name = it.take(40) }, singleLine = true, shape = MaterialTheme.shapes.small) },
        confirmButton = { ActionButton(action, { onClose(); onName(name) }, weight = Weight.MAIN) },
        dismissButton = { ActionButton("Hủy", onClose) },
    )
}
