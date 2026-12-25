package com.nguyennquan.rr2autofarmer.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nguyennquan.rr2autofarmer.settings.ChestOrder
import com.nguyennquan.rr2autofarmer.settings.DefenseMetric
import com.nguyennquan.rr2autofarmer.settings.FarmSettings
import com.nguyennquan.rr2autofarmer.settings.ItemAction
import com.nguyennquan.rr2autofarmer.settings.PerformanceMode
import com.nguyennquan.rr2autofarmer.settings.explanation
import com.nguyennquan.rr2autofarmer.settings.label
import com.nguyennquan.rr2autofarmer.ui.FarmViewModel
import com.nguyennquan.rr2autofarmer.ui.components.ActionButton
import com.nguyennquan.rr2autofarmer.ui.components.ChoiceSetting
import com.nguyennquan.rr2autofarmer.ui.components.Hint
import com.nguyennquan.rr2autofarmer.ui.components.NumberSetting
import com.nguyennquan.rr2autofarmer.ui.components.OrderSetting
import com.nguyennquan.rr2autofarmer.ui.components.Page
import com.nguyennquan.rr2autofarmer.ui.components.Section
import com.nguyennquan.rr2autofarmer.ui.components.SwitchSetting
import com.nguyennquan.rr2autofarmer.ui.components.Weight

@Composable
fun SettingsScreen(farm: FarmViewModel) {
    val s by farm.settings.collectAsStateWithLifecycle()
    fun set(update: FarmSettings.() -> FarmSettings) = farm.change { it.update() }

    Page("Cài đặt") {
        Hint("Thay đổi được lưu ngay và có hiệu lực từ phiên kế tiếp.")
        SwitchSetting("Chạy thử (Dry Run)", "App nhìn màn hình và ghi lại việc sẽ làm, nhưng không chạm vào game. Nên giữ bật cho tới khi bạn đã kiểm tra nhận diện.", s.dryRunMode) { set { copy(dryRunMode = it) } }
        Opponents(s, ::set)
        Battles(s, ::set)
        Rewards(s, ::set)
        Limits(s, ::set)
        Recognition(s, ::set)
        Behaviour(s, ::set)
        Reset { set { FarmSettings() } }
    }
}

private typealias Update = (FarmSettings.() -> FarmSettings) -> Unit

@Composable
private fun Opponents(s: FarmSettings, set: Update) {
    Section("Chọn đối thủ")
    ChoiceSetting("Con số nào là chỉ số phòng thủ?", DefenseMetric.entries, s.defenseMetric, { it.label }, { it.explanation }) { set { copy(defenseMetric = it) } }
    NumberSetting("Chỉ số thấp nhất được đánh", null, s.minimumDefenseCup, 0..s.maximumDefenseCup, "cup") { set { copy(minimumDefenseCup = it) } }
    NumberSetting("Chỉ số cao nhất được đánh", "Cao hơn mức này thì bỏ qua. Không đọc được số thì không bao giờ tấn công.", s.maximumDefenseCup, s.minimumDefenseCup..99_999, "cup") { set { copy(maximumDefenseCup = it) } }
    SwitchSetting("Tự tìm đối thủ", "Tắt thì app chờ bạn mở màn hình đối thủ.", s.autoSearchOpponent) { set { copy(autoSearchOpponent = it) } }
    NumberSetting("Số lần tìm tối đa cho mỗi trận", null, s.maximumSearchesPerBattle, 1..500, "lần") { set { copy(maximumSearchesPerBattle = it) } }
    NumberSetting("Vàng tối đa dùng để tìm đối thủ", "0 là không giới hạn.", s.searchGoldLimit, 0..999_999_999) { set { copy(searchGoldLimit = it) } }
}

@Composable
private fun Battles(s: FarmSettings, set: Update) {
    Section("Trận đánh")
    SwitchSetting("Tự đánh", "Tắt thì bạn tự điều khiển trận, app chờ kết quả.", s.autoBattle) { set { copy(autoBattle = it) } }
    SwitchSetting("Tự gọi quân", null, s.autoSummonTroops) { set { copy(autoSummonTroops = it) } }
    OrderSetting("Thứ tự gọi quân", s.troopPriority) { set { copy(troopPriority = it) } }
    SwitchSetting("Tự dùng phép", null, s.autoUseSpells) { set { copy(autoUseSpells = it) } }
    OrderSetting("Thứ tự dùng phép", s.spellOrder) { set { copy(spellOrder = it) } }
    ChoiceSetting("Ô phép hồi máu", listOf(0, 1, 2, 3), s.healSpellSlot, { if (it == 0) "Tự nhận ra bằng biểu tượng" else "Ô $it" }) { set { copy(healSpellSlot = it) } }
    NumberSetting("Hồi máu khi máu hero dưới", "Chỉ dùng được khi app đọc được thanh máu; hãy vẽ vùng này ở mục Căn chỉnh.", s.healBelowPercent, 5..95, "%") { set { copy(healBelowPercent = it) } }
    NumberSetting("Thời gian tối đa một trận", "Quá thời gian này app rút lui.", s.maximumBattleSeconds, 30..900, "giây") { set { copy(maximumBattleSeconds = it) } }
}

@Composable
private fun Rewards(s: FarmSettings, set: Update) {
    Section("Phần thưởng")
    SwitchSetting("Tự nhận thưởng", null, s.autoCollectRewards) { set { copy(autoCollectRewards = it) } }
    SwitchSetting("Tự mở rương miễn phí", "Dừng ngay khi hết lượt miễn phí hoặc không chắc rương có miễn phí hay không.", s.autoOpenFreeChests) { set { copy(autoOpenFreeChests = it) } }
    ChoiceSetting("Thứ tự mở rương", ChestOrder.entries, s.chestOrder, { it.label }) { set { copy(chestOrder = it) } }
    ChoiceSetting("Khi nhận vật phẩm", ItemAction.entries, s.itemAction, { it.label }) { set { copy(itemAction = it) } }
}

@Composable
private fun Limits(s: FarmSettings, set: Update) {
    Section("Khi nào thì dừng")
    Hint("Với các giới hạn dưới đây, 0 là không giới hạn.")
    NumberSetting("Số trận", null, s.maximumBattles, 0..99_999, "trận") { set { copy(maximumBattles = it) } }
    NumberSetting("Thời gian chạy", null, s.maximumRuntimeMinutes, 0..10_080, "phút") { set { copy(maximumRuntimeMinutes = it) } }
    NumberSetting("Ngọc tím kiếm được", null, s.pearlGoal, 0..999_999, "ngọc") { set { copy(pearlGoal = it) } }
    NumberSetting("Thức ăn còn dưới", null, s.minimumFood, 0..999_999_999) { set { copy(minimumFood = it) } }
    NumberSetting("Số trận thua liên tiếp", null, s.maximumConsecutiveLosses, 1..100, "trận") { set { copy(maximumConsecutiveLosses = it) } }
    SwitchSetting("Dừng khi pin yếu", null, s.stopOnLowBattery) { set { copy(stopOnLowBattery = it) } }
    NumberSetting("Mức pin thấp nhất", "Không áp dụng khi đang sạc.", s.minimumBatteryPercent, 5..100, "%") { set { copy(minimumBatteryPercent = it) } }
    NumberSetting("Tạm dừng khi pin nóng tới", null, s.maximumBatteryTemperatureC.toInt(), 35..50, "°C") { set { copy(maximumBatteryTemperatureC = it.toFloat()) } }
    SwitchSetting("Dừng khi gặp màn hình lạ", "App không bao giờ nhấn thử để thoát.", s.stopOnUnknownScreen) { set { copy(stopOnUnknownScreen = it) } }
}

@Composable
private fun Recognition(s: FarmSettings, set: Update) {
    Section("Nhận diện")
    NumberSetting("Độ tin cậy tối thiểu", "Thấp hơn mức này thì app nhìn lại chứ không hành động.", (s.confidenceThreshold * 100).toInt(), 50..99, "%") { set { copy(confidenceThreshold = it / 100f) } }
    NumberSetting("Số khung hình phải khớp nhau", "Chỉ số đối thủ chỉ được tin khi từng này khung hình đọc ra cùng một số.", s.framesRequired, 2..10) { set { copy(framesRequired = it) } }
    SwitchSetting("Bắt buộc hai cách đọc cùng ra một số", "Tắt đi thì đọc được nhiều hơn nhưng dễ sai hơn.", s.requireTwoReaders) { set { copy(requireTwoReaders = it) } }
    NumberSetting("Số lần đọc lại trước khi bỏ qua", null, s.maximumRecognitionRetries, 1..20, "lần") { set { copy(maximumRecognitionRetries = it) } }
    ChoiceSetting("Hiệu suất", PerformanceMode.entries, s.performanceMode, { it.label }, { "Nhìn màn hình mỗi ${(s.captureIntervalMs * it.intervalFactor).toInt()} ms" }) { set { copy(performanceMode = it) } }
    NumberSetting("Khoảng cách giữa hai lần nhìn", "Số nhỏ thì phản ứng nhanh hơn nhưng tốn pin hơn.", s.captureIntervalMs, 100..5_000, "ms") { set { copy(captureIntervalMs = it) } }
}

@Composable
private fun Behaviour(s: FarmSettings, set: Update) {
    Section("Ứng dụng")
    SwitchSetting("Mở lại game khi game tự đóng", "App chờ 10 giây để bạn kịp dừng. Tối đa 3 lần mỗi giờ.", s.relaunchWhenGameCloses) { set { copy(relaunchWhenGameCloses = it) } }
    SwitchSetting("Lưu ảnh khi gặp màn hình lạ", "Ảnh chỉ nằm trong máy, dùng để tìm nguyên nhân. Ảnh có thể chứa tên tài khoản game của bạn.", s.saveDiagnosticScreenshots) { set { copy(saveDiagnosticScreenshots = it) } }
    Opacity(s.overlayOpacityPercent) { set { copy(overlayOpacityPercent = it) } }
    Section("Luôn tắt")
    Hint("App không có cách nào bật các việc sau: tiêu đá quý, mở rương trả phí, hồi sinh trả phí, mua trong ứng dụng.")
}

@Composable
private fun Opacity(percent: Int, onChange: (Int) -> Unit) {
    var dragged by remember(percent) { mutableFloatStateOf(percent.toFloat()) }
    Column(Modifier.padding(vertical = 6.dp), Arrangement.spacedBy(2.dp)) {
        Text("Độ rõ của cửa sổ nổi: ${dragged.toInt()}%", style = MaterialTheme.typography.bodyLarge)
        Slider(dragged, { dragged = it }, valueRange = 30f..100f, onValueChangeFinished = { onChange(dragged.toInt()) })
    }
}

@Composable
private fun Reset(onReset: () -> Unit) {
    var asking by remember { mutableStateOf(false) }
    ActionButton("Đặt lại mặc định", { asking = true }, Modifier.padding(top = 16.dp), Weight.DANGER)
    if (asking) AlertDialog(
        onDismissRequest = { asking = false },
        title = { Text("Đặt lại mặc định?") },
        text = { Text("Mọi cài đặt trở về ban đầu, gồm cả chế độ chạy thử. Số liệu và ảnh căn chỉnh không bị xóa.") },
        confirmButton = { ActionButton("Đặt lại mặc định", { asking = false; onReset() }, weight = Weight.DANGER) },
        dismissButton = { ActionButton("Giữ nguyên", { asking = false }) },
    )
}
