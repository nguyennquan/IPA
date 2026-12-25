package com.nguyennquan.rr2autofarmer.ui.records

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nguyennquan.rr2autofarmer.automation.LogLevel
import com.nguyennquan.rr2autofarmer.database.LogRecord
import com.nguyennquan.rr2autofarmer.database.SessionRecord
import com.nguyennquan.rr2autofarmer.statistics.DisplayText
import com.nguyennquan.rr2autofarmer.ui.components.ActionButton
import com.nguyennquan.rr2autofarmer.ui.components.Hint
import com.nguyennquan.rr2autofarmer.ui.components.Ledger
import com.nguyennquan.rr2autofarmer.ui.components.PagePadding
import com.nguyennquan.rr2autofarmer.ui.components.PageTitle
import com.nguyennquan.rr2autofarmer.ui.components.PageWidth
import com.nguyennquan.rr2autofarmer.ui.components.Section
import com.nguyennquan.rr2autofarmer.ui.components.SwitchSetting
import com.nguyennquan.rr2autofarmer.ui.components.Weight
import com.nguyennquan.rr2autofarmer.ui.theme.Palette
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Danh sách dài, cùng lề và bề rộng với các trang khác. */
@Composable
private fun Records(gap: Dp, content: LazyListScope.() -> Unit) =
    LazyColumn(Modifier.widthIn(max = PageWidth + 40.dp).fillMaxSize(), contentPadding = PagePadding, verticalArrangement = Arrangement.spacedBy(gap), content = content)

@Composable
fun StatisticsScreen(model: RecordsViewModel) {
    val sessions by model.sessions.collectAsStateWithLifecycle()
    val day = remember { SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.ROOT) }
    Records(8.dp) {
        item { PageTitle("Thống kê") }
        val list = sessions ?: return@Records
        if (list.isEmpty()) return@Records item { Hint("Chưa có phiên nào. Bấm Bắt đầu ở Bảng chính; mỗi phiên chạy xong sẽ được lưu ở đây.") }
        item { Totals(list) }
        item { Section("Các phiên gần đây") }
        items(list, key = { it.id }) { Session(it, day) }
        item { ActionButton("Xóa mọi phiên", { model.clearSessions() }, Modifier.padding(vertical = 16.dp), Weight.DANGER) }
    }
}

@Composable
private fun Totals(list: List<SessionRecord>) {
    val real = list.filterNot { it.dryRun }
    val runtime = real.sumOf { it.runtimeMs }
    val wins = real.sumOf { it.wins }; val losses = real.sumOf { it.losses }; val pearls = real.sumOf { it.earnedPearls }
    Column {
        Section("Tổng cộng")
        Hint("Chỉ tính các phiên thật, không tính ${list.size - real.size} phiên chạy thử.")
        Ledger(
            listOf(
                "Số phiên" to DisplayText.number(real.size),
                "Thời gian chạy" to DisplayText.duration(runtime),
                "Trận đã đánh" to DisplayText.number(real.sumOf { it.battles }),
                "Thắng" to DisplayText.number(wins),
                "Thua" to DisplayText.number(losses),
                "Tỷ lệ thắng" to DisplayText.percent((wins + losses).takeIf { it > 0 }?.let { 100.0 * wins / it }),
                "Rương đã mở" to DisplayText.number(real.sumOf { it.chests }),
                "Ngọc tím kiếm được" to DisplayText.number(pearls),
                "Vàng đã dùng" to DisplayText.number(real.sumOf { it.goldSpent }),
                "Thức ăn đã dùng" to DisplayText.number(real.sumOf { it.foodSpent }),
            ),
        )
    }
}

@Composable
private fun Session(s: SessionRecord, day: SimpleDateFormat) = Column(Modifier.padding(vertical = 6.dp), Arrangement.spacedBy(2.dp)) {
    Text(day.format(Date(s.startedAtMs)) + if (s.dryRun) ", chạy thử" else "", style = MaterialTheme.typography.titleSmall)
    Text("Chạy ${DisplayText.duration(s.runtimeMs)}, xem ${s.searched} đối thủ, đánh ${s.battles} trận, thắng ${s.wins}, thua ${s.losses}, ngọc tím +${s.earnedPearls}", style = MaterialTheme.typography.bodyMedium)
    Text("Kết thúc: ${s.ending}", color = Palette.Mist, style = MaterialTheme.typography.bodySmall)
    HorizontalDivider(Modifier.padding(top = 8.dp), color = Palette.Mortar)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LogScreen(model: RecordsViewModel) {
    val logs by model.logs.collectAsStateWithLifecycle()
    val filter by model.onlyProblems.collectAsStateWithLifecycle()
    val message by model.message.collectAsStateWithLifecycle()
    val resolver = LocalContext.current.contentResolver
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri -> if (uri != null) model.export(uri, resolver) }
    val clock = remember { SimpleDateFormat("dd/MM HH:mm:ss", Locale.ROOT) }
    Records(6.dp) {
        item { PageTitle("Nhật ký") }
        item { SwitchSetting("Chỉ hiện cảnh báo và lỗi", null, filter) { model.onlyProblems.value = it } }
        if (!logs.isNullOrEmpty()) item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ActionButton("Lưu ra file", { save.launch("rr2-auto-farmer-nhat-ky.txt") })
                ActionButton("Xóa nhật ký", { model.clearLogs() }, weight = Weight.DANGER)
            }
        }
        message?.let { item { Hint(it) } }
        val list = logs ?: return@Records
        if (list.isEmpty()) return@Records item { Hint(if (filter) "Không có cảnh báo hay lỗi nào." else "Nhật ký trống. App ghi lại từng bước ở đây khi bạn bấm Bắt đầu.") }
        items(list, key = { it.id }) { Line(it, clock) }
    }
}

@Composable
private fun Line(record: LogRecord, clock: SimpleDateFormat) = SelectionContainer {
    Column(Modifier.padding(vertical = 4.dp)) {
        Text("${clock.format(Date(record.timeMs))}, ${record.state}", color = Palette.Mist, style = MaterialTheme.typography.bodySmall)
        Text(
            record.message, style = MaterialTheme.typography.bodyMedium,
            color = when (record.level) { LogLevel.ERROR.name -> Palette.Ember; LogLevel.WARNING.name -> Palette.Gold; else -> Palette.Paper },
        )
    }
}
