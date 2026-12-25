package com.nguyennquan.rr2autofarmer.ui.control

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nguyennquan.rr2autofarmer.automation.FarmCommand
import com.nguyennquan.rr2autofarmer.automation.RunMode
import com.nguyennquan.rr2autofarmer.automation.label
import com.nguyennquan.rr2autofarmer.settings.label
import com.nguyennquan.rr2autofarmer.ui.FarmViewModel
import com.nguyennquan.rr2autofarmer.ui.Place
import com.nguyennquan.rr2autofarmer.ui.components.ActionButton
import com.nguyennquan.rr2autofarmer.ui.components.Hint
import com.nguyennquan.rr2autofarmer.ui.components.Ledger
import com.nguyennquan.rr2autofarmer.ui.components.Notice
import com.nguyennquan.rr2autofarmer.ui.components.Page
import com.nguyennquan.rr2autofarmer.ui.components.Section
import com.nguyennquan.rr2autofarmer.ui.components.SwitchSetting
import com.nguyennquan.rr2autofarmer.ui.components.Weight
import com.nguyennquan.rr2autofarmer.ui.numberLines
import com.nguyennquan.rr2autofarmer.ui.percent
import com.nguyennquan.rr2autofarmer.ui.theme.Palette

@Composable
fun ControlScreen(farm: FarmViewModel, open: (Place) -> Unit) {
    val ui by farm.session.collectAsStateWithLifecycle()
    val settings by farm.settings.collectAsStateWithLifecycle()
    val permissions by farm.permissions.collectAsStateWithLifecycle()
    var gameMissing by remember { mutableStateOf(false) }
    val ready = permissions.missing.isEmpty()

    Page("Điều khiển") {
        if (!ready) Notice("Bạn cần ${permissions.missing.joinToString(", ")} trước khi bắt đầu.", "Mở mục Quyền", { open(Place.PERMISSIONS) }, important = true)
        ui.notice?.let { Text(it, color = Palette.Gold, style = MaterialTheme.typography.bodyMedium) }

        SwitchSetting("Chạy thử (Dry Run)", "App nhìn màn hình và ghi lại việc sẽ làm, nhưng không chạm vào game.", settings.dryRunMode) { on -> farm.change { it.copy(dryRunMode = on) } }
        Ledger(listOf("Đánh đối thủ có chỉ số" to "${settings.minimumDefenseCup} đến ${settings.maximumDefenseCup}", "Chỉ số dùng để so" to settings.defenseMetric.label))

        Section("Phiên farm")
        Control(FarmCommand.START.label, "Mở game và chạy vòng farm.", ready && ui.mode == RunMode.NONE, Weight.MAIN) { farm.run(FarmCommand.START) }
        Control(FarmCommand.PAUSE.label, "Ngừng thao tác, giữ nguyên số liệu của phiên.", ui.mode == RunMode.FARM && !ui.isPaused) { farm.run(FarmCommand.PAUSE) }
        Control(FarmCommand.RESUME.label, "Nhìn lại màn hình rồi chạy tiếp từ đó.", ui.isPaused, Weight.MAIN) { farm.run(FarmCommand.RESUME) }
        Control(FarmCommand.STOP.label, "Kết thúc phiên và lưu số liệu.", ui.mode != RunMode.NONE) { farm.run(FarmCommand.STOP) }
        Control(FarmCommand.EMERGENCY_STOP.label, "Nhả tay ngay, kết thúc phiên và ngừng ghi màn hình.", ui.mode != RunMode.NONE, Weight.DANGER) { farm.run(FarmCommand.EMERGENCY_STOP) }

        Section("Kiểm tra")
        Control(FarmCommand.PROBE.label, "Mở game rồi báo app đang nhìn thấy gì. Không bao giờ chạm vào game.", permissions.gameInstalled && ui.mode == RunMode.NONE) { farm.run(FarmCommand.PROBE) }
        Control("Mở game", "Chỉ mở Royal Revolt 2, không làm gì thêm.", true) { gameMissing = !farm.openGame() }
        if (gameMissing) Notice("Máy này chưa cài Royal Revolt 2 (com.flaregames.rrtournament). Hãy cài game rồi thử lại.", important = true)

        val probe = ui.probe
        if (ui.mode == RunMode.PROBE && probe != null) {
            Section("App đang thấy")
            Ledger(listOf("Màn hình" to "${probe.observation.screen.label}, chắc ${percent(probe.observation.screenConfidence)}", "Thời gian nhận diện" to "${probe.tookMs} ms") + probe.observation.numberLines())
        } else {
            Hint("Trong lúc kiểm tra, cửa sổ nổi trên game cho biết app nhận ra màn hình nào và đọc được số gì.")
        }
    }
}

@Composable
private fun Control(label: String, effect: String, enabled: Boolean, weight: Weight = Weight.QUIET, onClick: () -> Unit) =
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
        ActionButton(label, onClick, Modifier.widthIn(min = 148.dp), weight, enabled)
        Column(Modifier.weight(1f)) { Text(effect, color = Palette.Mist, style = MaterialTheme.typography.bodySmall) }
    }
