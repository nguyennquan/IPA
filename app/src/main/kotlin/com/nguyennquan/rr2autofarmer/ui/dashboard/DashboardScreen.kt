package com.nguyennquan.rr2autofarmer.ui.dashboard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nguyennquan.rr2autofarmer.automation.FarmCommand
import com.nguyennquan.rr2autofarmer.automation.GameState
import com.nguyennquan.rr2autofarmer.automation.RunMode
import com.nguyennquan.rr2autofarmer.automation.SessionUi
import com.nguyennquan.rr2autofarmer.automation.label
import com.nguyennquan.rr2autofarmer.automation.stage
import com.nguyennquan.rr2autofarmer.settings.DefenseMetric
import com.nguyennquan.rr2autofarmer.settings.FarmSettings
import com.nguyennquan.rr2autofarmer.statistics.DisplayText
import com.nguyennquan.rr2autofarmer.statistics.SessionStats
import com.nguyennquan.rr2autofarmer.ui.FarmViewModel
import com.nguyennquan.rr2autofarmer.ui.PermissionState
import com.nguyennquan.rr2autofarmer.ui.Place
import com.nguyennquan.rr2autofarmer.ui.components.ActionButton
import com.nguyennquan.rr2autofarmer.ui.components.Hint
import com.nguyennquan.rr2autofarmer.ui.components.Ledger
import com.nguyennquan.rr2autofarmer.ui.components.LoopShield
import com.nguyennquan.rr2autofarmer.ui.components.Notice
import com.nguyennquan.rr2autofarmer.ui.components.Section
import com.nguyennquan.rr2autofarmer.ui.components.Weight
import com.nguyennquan.rr2autofarmer.ui.components.rememberNow
import com.nguyennquan.rr2autofarmer.ui.listed
import com.nguyennquan.rr2autofarmer.ui.theme.Palette

@Composable
fun DashboardScreen(farm: FarmViewModel, open: (Place) -> Unit) {
    val ui by farm.session.collectAsStateWithLifecycle()
    val settings by farm.settings.collectAsStateWithLifecycle()
    val permissions by farm.permissions.collectAsStateWithLifecycle()
    val now by rememberNow(farm.clock, ui.isWorking)

    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (maxWidth >= 560.dp) Row(Modifier.fillMaxSize(), Arrangement.spacedBy(20.dp)) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
                Progress(farm, ui, settings, permissions, now, open)
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp)) { Figures(ui.stats, now) }
        } else Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally,
        ) {
            Progress(farm, ui, settings, permissions, now, open)
            Column(Modifier.fillMaxWidth()) { Figures(ui.stats, now) }
        }
    }
}

@Composable
private fun ColumnScope.Progress(farm: FarmViewModel, ui: SessionUi, settings: FarmSettings, permissions: PermissionState, now: Long, open: (Place) -> Unit) {
    val rate = ui.stats.pearlsPerHour(now)
    LoopShield(
        stage = if (ui.mode == RunMode.FARM) ui.engine.state.stage else null,
        pearls = DisplayText.number(ui.stats.earnedPearls),
        caption = if (rate == null) "ngọc tím kiếm được" else "ngọc tím, ${DisplayText.rate(rate)} mỗi giờ",
        modifier = Modifier.widthIn(max = 380.dp).fillMaxWidth(),
    )
    Text(
        when (ui.mode) {
            RunMode.NONE -> if (ui.engine.state == GameState.IDLE) "Chưa chạy" else ui.engine.state.label
            RunMode.PREPARING -> "Đang chuẩn bị nhận diện"
            RunMode.PROBE -> "Đang kiểm tra nhận diện"
            RunMode.FARM -> ui.engine.state.label
        },
        style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center,
    )
    if (ui.engine.message.isNotEmpty()) Text(ui.engine.message, color = Palette.Ember, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
    MainActions(ui, permissions, farm::run, open)
    if (permissions.missing.isNotEmpty()) {
        Notice("Trước khi bắt đầu, bạn cần ${listed(permissions.missing)}.", "Mở mục Quyền", { open(Place.PERMISSIONS) }, important = true, centered = true)
    } else if (settings.dryRunMode) {
        Notice("Đang ở chế độ chạy thử: app nhìn màn hình và ghi lại việc sẽ làm, nhưng không chạm vào game.", "Đổi trong Cài đặt", { open(Place.SETTINGS) }, centered = true)
    } else if (settings.defenseMetric == DefenseMetric.UNCONFIRMED) {
        Notice("Hãy chọn con số nào trên màn hình đối thủ là chỉ số phòng thủ. Chưa chọn thì app không tấn công.", "Mở Cài đặt", { open(Place.SETTINGS) }, important = true, centered = true)
    }
}

/** Những nút hợp với lúc này; nút chính luôn ở đầu. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MainActions(ui: SessionUi, permissions: PermissionState, run: (FarmCommand) -> Unit, open: (Place) -> Unit) = FlowRow(
    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(8.dp),
) {
    @Composable
    fun Command(command: FarmCommand, weight: Weight = Weight.QUIET) = ActionButton(command.label, { run(command) }, weight = weight)
    when {
        ui.isPaused -> { Command(FarmCommand.RESUME, Weight.MAIN); Command(FarmCommand.STOP) }
        ui.mode == RunMode.NONE -> ActionButton(FarmCommand.START.label, { if (permissions.missing.isEmpty()) run(FarmCommand.START) else open(Place.PERMISSIONS) }, weight = Weight.MAIN)
        else -> {
            if (ui.mode == RunMode.FARM) Command(FarmCommand.PAUSE)
            Command(FarmCommand.STOP)
            Command(FarmCommand.EMERGENCY_STOP, Weight.DANGER)
        }
    }
}

@Composable
private fun Figures(s: SessionStats, now: Long) {
    Section("Phiên này")
    if (s.startedAtMs == null) return Hint("Số liệu xuất hiện ở đây khi phiên đầu tiên bắt đầu.", Modifier.padding(top = 8.dp))
    val n = DisplayText::number
    Ledger(
        listOfNotNull(
            "Thời gian chạy" to DisplayText.duration(s.runtimeMs(now)),
            "Đối thủ đã xem" to n(s.searched),
            "Đối thủ đã bỏ qua" to n(s.skipped),
            "Trận đã đánh" to n(s.battles),
            "Thắng" to n(s.wins),
            "Thua" to n(s.losses),
            "Tỷ lệ thắng" to DisplayText.percent(s.winRatePercent),
            "Rương đã mở" to n(s.chestsOpened),
            "Ngọc tím lúc đầu" to n(s.initialPearls),
            "Ngọc tím hiện tại" to n(s.currentPearls),
            "Ngọc tím kiếm được" to n(s.earnedPearls),
            "Ngọc tím mỗi giờ" to (s.pearlsPerHour(now)?.let(DisplayText::rate) ?: "chưa đủ dữ liệu"),
            "Vàng đã dùng" to DisplayText.number(s.goldSpent),
            "Thức ăn đã dùng" to DisplayText.number(s.foodSpent),
            ("Lần không đọc được giá" to n(s.unknownCosts)).takeIf { s.unknownCosts > 0 },
            "Lỗi gần nhất" to (s.lastError ?: "không có"),
        ),
        Modifier.padding(top = 4.dp),
    )
}

private operator fun ((Int?) -> String).invoke(value: Int): String = this(value as Int?)
