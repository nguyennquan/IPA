package com.nguyennquan.rr2autofarmer.ui.overlay

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nguyennquan.rr2autofarmer.app.AppContainer
import com.nguyennquan.rr2autofarmer.automation.FarmCommand
import com.nguyennquan.rr2autofarmer.automation.RunMode
import com.nguyennquan.rr2autofarmer.automation.SessionUi
import com.nguyennquan.rr2autofarmer.automation.label
import com.nguyennquan.rr2autofarmer.statistics.DisplayText
import com.nguyennquan.rr2autofarmer.ui.components.ActionButton
import com.nguyennquan.rr2autofarmer.ui.components.Weight
import com.nguyennquan.rr2autofarmer.ui.components.rememberNow
import com.nguyennquan.rr2autofarmer.ui.describe
import com.nguyennquan.rr2autofarmer.ui.theme.FarmTheme
import com.nguyennquan.rr2autofarmer.ui.theme.Palette

/** Nội dung cửa sổ nổi: trạng thái và nút dừng khi thu nhỏ, đủ số liệu và nút khi mở rộng. */
@Composable
fun OverlayPanel(app: AppContainer) = FarmTheme {
    val ui by app.sessions.ui.collectAsStateWithLifecycle()
    Surface(color = Palette.Night.copy(alpha = 0.9f), contentColor = Palette.Paper, shape = MaterialTheme.shapes.medium, border = BorderStroke(1.dp, Palette.Gold)) {
        if (app.overlay.collapsed) Pill(ui, app.sessions::run) { app.overlay.collapsed = false }
        else Panel(ui, app.now, app.sessions::run) { app.overlay.collapsed = true }
    }
}

private fun title(ui: SessionUi): String = when (ui.mode) {
    RunMode.NONE -> "Sẵn sàng"
    RunMode.PREPARING -> "Đang chuẩn bị"
    RunMode.PROBE -> ui.probe?.let { "Thấy: ${it.observation.screen.label}" } ?: "Đang nhìn màn hình"
    RunMode.FARM -> ui.engine.state.label
}

/** Điều app cần người dùng biết: sắp mở lại game, không hiểu màn hình lúc chạy thử, hay vì sao nó tự dừng. */
private fun news(ui: SessionUi): String? {
    val message = ui.engine.message
    return when {
        message.isEmpty() || ui.mode == RunMode.PREPARING || ui.mode == RunMode.PROBE -> null
        ui.isWorking -> message
        else -> "${ui.engine.state.label}: $message"
    }
}

/**
 * Rộng cố định, vừa đủ tên trạng thái dài nhất: nếu co giãn theo chữ thì nút dừng khẩn cấp chạy khỏi ngón tay đang bấm tới.
 * Có điều cần báo thì câu đó chiếm cả hai dòng: app tự thu nhỏ cửa sổ khi không hiểu màn hình, nên không thể chỉ báo ở bảng mở rộng.
 */
@Composable
private fun Pill(ui: SessionUi, run: (FarmCommand) -> Unit, expand: () -> Unit) = Row(verticalAlignment = Alignment.CenterVertically) {
    val news = news(ui)
    val counting = ui.mode == RunMode.FARM && news == null
    Column(
        Modifier.clickable(onClickLabel = "Mở rộng", role = Role.Button, onClick = expand).width(148.dp).heightIn(min = 44.dp).padding(start = 12.dp, end = 4.dp),
        Arrangement.Center,
    ) {
        Text(
            news ?: title(ui), color = if (news == null) Palette.Paper else Palette.Ember,
            maxLines = if (counting) 1 else 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelMedium,
        )
        if (counting) Text("+${DisplayText.number(ui.stats.earnedPearls)}", color = Palette.Pearl, style = MaterialTheme.typography.labelLarge)
    }
    if (ui.isWorking) Box(
        Modifier.size(44.dp).emergencyStop(run)
            .drawBehind { drawRect(Palette.Ember, center - Offset(8.dp.toPx(), 8.dp.toPx()), Size(16.dp.toPx(), 16.dp.toPx())) },
    )
}

/** Dừng ngay khi ngón tay đặt xuống, không chờ nhấc lên: lúc cần dừng khẩn cấp thì ngón tay có thể đang trượt hoặc bị hệ thống hủy. */
private fun Modifier.emergencyStop(run: (FarmCommand) -> Unit): Modifier = pointerInput(run) {
    awaitEachGesture {
        awaitFirstDown()
        run(FarmCommand.EMERGENCY_STOP)
    }
}.semantics(mergeDescendants = true) {
    role = Role.Button
    contentDescription = FarmCommand.EMERGENCY_STOP.label
    onClick { run(FarmCommand.EMERGENCY_STOP); true }
}

@Composable
private fun Panel(ui: SessionUi, clock: () -> Long, run: (FarmCommand) -> Unit, collapse: () -> Unit) = Column(
    Modifier.width(IntrinsicSize.Max).widthIn(min = 236.dp, max = 300.dp).padding(12.dp), Arrangement.spacedBy(6.dp),
) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Text(title(ui), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
        Box(Modifier.clickable(role = Role.Button, onClick = collapse).heightIn(min = 40.dp).padding(horizontal = 8.dp), Alignment.Center) {
            Text("Thu nhỏ", color = Palette.Mist, style = MaterialTheme.typography.labelMedium)
        }
    }
    ui.notice?.let { Text(it, color = Palette.Gold, style = MaterialTheme.typography.bodySmall) }
    ui.probe?.let { Text(it.describe(), color = Palette.Mist, style = MaterialTheme.typography.bodySmall) }
    if (ui.stats.startedAtMs != null && ui.mode != RunMode.PROBE) Numbers(ui, clock)
    Buttons {
        when {
            ui.isPaused -> { Command(FarmCommand.RESUME, run, Weight.MAIN); Command(FarmCommand.STOP, run) }
            ui.mode == RunMode.FARM -> { Command(FarmCommand.PAUSE, run); Command(FarmCommand.STOP, run) }
            ui.mode == RunMode.PROBE -> Command(FarmCommand.STOP, run)
            ui.mode == RunMode.NONE -> { Command(FarmCommand.START, run, Weight.MAIN); Command(FarmCommand.CLOSE, run) }
        }
    }
    if (ui.isWorking) Box(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).emergencyStop(run).border(1.dp, Palette.Ember, MaterialTheme.shapes.medium), Alignment.Center,
    ) { Text(FarmCommand.EMERGENCY_STOP.label, color = Palette.Ember, style = MaterialTheme.typography.labelLarge) }
    else Buttons { Command(FarmCommand.SNAPSHOT, run) }
}

@Composable
private fun ColumnScope.Numbers(ui: SessionUi, clock: () -> Long) {
    val now by rememberNow(clock, ui.isWorking)
    val s = ui.stats
    if (ui.engine.dryRun) Text("Chạy thử, không chạm vào game", color = Palette.Gold, style = MaterialTheme.typography.bodySmall)
    if (ui.engine.message.isNotEmpty()) Text(ui.engine.message, color = Palette.Ember, style = MaterialTheme.typography.bodySmall)
    Line("Thời gian", DisplayText.duration(s.runtimeMs(now)))
    Line("Thắng, thua", "${s.wins}, ${s.losses}")
    Line("Ngọc tím", "+${DisplayText.number(s.earnedPearls)}")
    Line("Cup đối thủ", ui.engine.opponentCup?.let { "$it (chắc ${((ui.engine.opponentConfidence ?: 0f) * 100).toInt()}%)" } ?: "chưa đọc")
}

@Composable
private fun Line(name: String, value: String) = Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
    Text(name, color = Palette.Mist, style = MaterialTheme.typography.bodySmall)
    Text(value, Modifier.padding(start = 16.dp), style = MaterialTheme.typography.labelMedium)
}

@Composable
private fun Buttons(content: @Composable RowScope.() -> Unit) = Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), content = content)

@Composable
private fun RowScope.Command(command: FarmCommand, run: (FarmCommand) -> Unit, weight: Weight = Weight.QUIET) =
    ActionButton(command.label, { run(command) }, Modifier.weight(1f), weight)
