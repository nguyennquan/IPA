package com.nguyennquan.rr2autofarmer.ui.device

import android.Manifest
import android.app.ActivityManager
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nguyennquan.rr2autofarmer.BuildConfig
import com.nguyennquan.rr2autofarmer.accessibility.AccessibilityGestureService
import com.nguyennquan.rr2autofarmer.app.AppContainer
import com.nguyennquan.rr2autofarmer.core.GameUiScale
import com.nguyennquan.rr2autofarmer.statistics.DisplayText
import com.nguyennquan.rr2autofarmer.ui.FarmViewModel
import com.nguyennquan.rr2autofarmer.ui.SystemScreens
import com.nguyennquan.rr2autofarmer.ui.components.ActionButton
import com.nguyennquan.rr2autofarmer.ui.components.Hint
import com.nguyennquan.rr2autofarmer.ui.components.Ledger
import com.nguyennquan.rr2autofarmer.ui.components.Page
import com.nguyennquan.rr2autofarmer.ui.components.Section
import com.nguyennquan.rr2autofarmer.ui.theme.Palette
import com.nguyennquan.rr2autofarmer.vision.RecognitionManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
fun DeviceScreen(app: AppContainer) {
    val context = LocalContext.current
    val facts by produceState(emptyList<Pair<String, String>>()) {
        while (true) {
            value = withContext(Dispatchers.Default) { facts(context, app) }
            delay(5_000)
        }
    }
    val assets by produceState("đang đọc") {
        value = if (!app.game.isInstalled) "chưa cài game" else runCatching { app.recognition.assets() }.fold(
            { if (it.isComplete) "đọc đủ từ game" else "thiếu ${it.missing.joinToString(", ")}" }, { it.message ?: "không đọc được" },
        )
    }
    Page("Thiết bị") {
        Hint("Gửi kèm thông tin này khi bạn báo lỗi. Ở đây không có dữ liệu tài khoản game.")
        val rows = facts + ("Biểu tượng và chữ số mẫu" to assets)
        Ledger(rows)
        ActionButton("Sao chép thông tin", {
            val text = rows.joinToString("\n") { "${it.first}: ${it.second}" }
            context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("RR2 Auto Farmer", text))
        }, Modifier.padding(top = 8.dp))
    }
}

private fun facts(context: Context, app: AppContainer): List<Pair<String, String>> {
    val metrics = context.resources.displayMetrics
    val memory = ActivityManager.MemoryInfo().also { context.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
    val battery = app.device.battery()
    val geometry = app.capture.geometry.value
    val game = app.game.version()
    val gb = { bytes: Long -> DisplayText.rate(bytes / 1_073_741_824.0) + " GB" }
    return listOf(
        "Phiên bản app" to "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
        "Royal Revolt 2" to (game?.let { "${it.name} (${it.code})" } ?: "chưa cài"),
        "Máy" to "${Build.MANUFACTURER} ${Build.MODEL}",
        "Android" to "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
        "Kiến trúc CPU" to "${Build.SUPPORTED_ABIS.joinToString(", ")}, ${Runtime.getRuntime().availableProcessors()} nhân",
        "RAM" to "còn ${gb(memory.availMem)} trên ${gb(memory.totalMem)}",
        "Màn hình" to "${metrics.widthPixels} x ${metrics.heightPixels}, ${metrics.densityDpi} dpi",
        "Khung hình đang ghi" to (geometry?.let { "${it.frame.width} x ${it.frame.height}, ${DisplayText.rate(GameUiScale.pixelsPerUnit(it.frame).toDouble())} pixel mỗi đơn vị giao diện game" } ?: "không ghi"),
        "Pin" to "${battery.percent}%${if (battery.charging) ", đang sạc" else ""}, ${DisplayText.rate(battery.temperatureC.toDouble())} °C",
        "Mạng" to if (app.device.isOnline()) "có" else "không",
        "Dịch vụ Trợ năng" to if (AccessibilityGestureService.connected.value != null) "đang hoạt động" else "chưa bật",
        "Thư viện nhận diện" to if (RecognitionManager.openCvReady) "OpenCV ${org.opencv.core.Core.VERSION}" else "không nạp được",
    )
}

@Composable
fun PermissionScreen(farm: FarmViewModel) {
    val state by farm.permissions.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var failed by remember { mutableStateOf(false) }
    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { farm.refreshPermissions() }
    fun open(intent: Intent) {
        failed = try { context.startActivity(intent); false } catch (_: ActivityNotFoundException) { true }
    }
    Page("Quyền") {
        Hint("Mỗi quyền chỉ dùng cho đúng việc ghi bên dưới. App không có quyền truy cập mạng nên không thể gửi gì ra ngoài.")
        Permission(
            "Trợ năng", state.accessibility,
            if (state.accessibilityStuck) "Đã bật trong Cài đặt nhưng chưa hoạt động. Hãy tắt rồi bật lại dịch vụ này." else "Để chạm thay bạn và biết khi nào bạn rời game. App không đọc chữ trong ứng dụng khác.",
            "Mở cài đặt Trợ năng",
        ) { open(SystemScreens.accessibility()) }
        if (!state.accessibility && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Hint("Nếu công tắc bị mờ: chạm vào nó một lần, đóng thông báo, mở thông tin ứng dụng, bấm dấu ba chấm ở góc trên và chọn Cho phép cài đặt bị hạn chế. Sau đó quay lại bật dịch vụ.")
            ActionButton("Mở thông tin ứng dụng", { open(SystemScreens.appInfo(context)) })
        }
        Permission("Hiển thị trên ứng dụng khác", state.overlay, "Để có cửa sổ nổi với nút dừng ngay trên game.", "Cho phép cửa sổ nổi") { open(SystemScreens.overlay(context)) }
        Permission("Ghi màn hình", state.capture, "Để nhìn thấy game. Android hỏi lại mỗi lần bắt đầu; ảnh được xử lý trong máy và bỏ đi ngay.", null) { }
        Permission("Thông báo", state.notifications, "Để có nút tạm dừng và dừng trong thanh thông báo. Không bắt buộc.", "Cho phép thông báo") {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        Section("Pin")
        Hint("Một số hãng tắt app chạy nền để tiết kiệm pin. Nếu phiên hay bị ngắt giữa chừng, hãy cho RR2 Auto Farmer chạy không giới hạn.")
        ActionButton("Mở cài đặt pin", { open(SystemScreens.battery()) })
        if (failed) Text("Máy này không có màn hình cài đặt đó. Hãy tìm mục tương ứng trong Cài đặt của máy.", color = Palette.Ember, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun Permission(name: String, granted: Boolean, purpose: String, action: String?, onAction: () -> Unit) = Column(Modifier.padding(top = 12.dp), Arrangement.spacedBy(6.dp)) {
    Text(name, style = MaterialTheme.typography.titleMedium)
    Text(if (granted) "Đã cho phép" else if (action == null) "Sẽ hỏi khi bắt đầu" else "Chưa cho phép", color = if (granted) Palette.Pearl else Palette.Gold, style = MaterialTheme.typography.labelLarge)
    Hint(purpose)
    if (!granted && action != null) ActionButton(action, onAction)
}
