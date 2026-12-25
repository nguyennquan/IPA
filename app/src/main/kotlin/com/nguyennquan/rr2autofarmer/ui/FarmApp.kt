package com.nguyennquan.rr2autofarmer.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nguyennquan.rr2autofarmer.app.AppContainer
import com.nguyennquan.rr2autofarmer.ui.calibration.CalibrationScreen
import com.nguyennquan.rr2autofarmer.ui.calibration.CalibrationViewModel
import com.nguyennquan.rr2autofarmer.ui.components.NoticeBar
import com.nguyennquan.rr2autofarmer.ui.control.ControlScreen
import com.nguyennquan.rr2autofarmer.ui.dashboard.DashboardScreen
import com.nguyennquan.rr2autofarmer.ui.device.DeviceScreen
import com.nguyennquan.rr2autofarmer.ui.device.PermissionScreen
import com.nguyennquan.rr2autofarmer.ui.records.LogScreen
import com.nguyennquan.rr2autofarmer.ui.records.RecordsViewModel
import com.nguyennquan.rr2autofarmer.ui.records.StatisticsScreen
import com.nguyennquan.rr2autofarmer.ui.settings.SettingsScreen
import com.nguyennquan.rr2autofarmer.ui.theme.Palette

enum class Place(val title: String) {
    DASHBOARD("Bảng chính"), CONTROL("Điều khiển"), SETTINGS("Cài đặt"), CALIBRATION("Căn chỉnh"),
    STATISTICS("Thống kê"), LOGS("Nhật ký"), DEVICE("Thiết bị"), PERMISSIONS("Quyền"),
}

@Composable
fun FarmApp(app: AppContainer) {
    val context = LocalContext.current.applicationContext
    val farm = viewModel { FarmViewModel(app) { PermissionState.read(context) } }
    val session by farm.session.collectAsStateWithLifecycle()
    var place by rememberSaveable { mutableStateOf(Place.DASHBOARD) }
    LifecycleResumeEffect(Unit) {
        farm.refreshPermissions()
        onPauseOrDispose { }
    }
    BackHandler(place != Place.DASHBOARD) { place = Place.DASHBOARD }

    Surface(Modifier.fillMaxSize(), color = Palette.Night, contentColor = Palette.Paper) {
        BoxWithConstraints(Modifier.safeDrawingPadding().imePadding()) {
            val open = { next: Place -> place = next }
            if (maxWidth >= 600.dp) Row {
                SideMenu(place, open)
                VerticalDivider(color = Palette.Mortar)
                Content(app, farm, place, open)
            } else Column {
                TopTabs(place, open)
                HorizontalDivider(color = Palette.Mortar)
                Content(app, farm, place, open)
            }
            NoticeBar(session.notice)
        }
    }
}

@Composable
private fun TopTabs(current: Place, open: (Place) -> Unit) = Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup().padding(horizontal = 8.dp)) {
    Place.entries.forEach { Tab(it, it == current, Modifier, open) }
}

@Composable
private fun SideMenu(current: Place, open: (Place) -> Unit) = Column(Modifier.width(132.dp).fillMaxHeight().verticalScroll(rememberScrollState()).selectableGroup().padding(vertical = 8.dp)) {
    Place.entries.forEach { Tab(it, it == current, Modifier.fillMaxWidth(), open) }
}

@Composable
private fun Tab(place: Place, selected: Boolean, modifier: Modifier, open: (Place) -> Unit) {
    val view = remember { BringIntoViewRequester() }
    // Mục mở bằng nút Back hoặc từ một nút trong trang có thể đang nằm ngoài mép màn hình.
    LaunchedEffect(selected) { if (selected) view.bringIntoView() }
    Box(
        modifier.bringIntoViewRequester(view).selectable(selected, role = Role.Tab) { open(place) }.heightIn(min = 48.dp).padding(horizontal = 12.dp),
        Alignment.CenterStart,
    ) { Text(place.title, color = if (selected) Palette.Gold else Palette.Mist, style = MaterialTheme.typography.labelLarge) }
}

@Composable
private fun Content(app: AppContainer, farm: FarmViewModel, place: Place, open: (Place) -> Unit) = when (place) {
    Place.DASHBOARD -> DashboardScreen(farm, open)
    Place.CONTROL -> ControlScreen(farm, open)
    Place.SETTINGS -> SettingsScreen(farm)
    Place.CALIBRATION -> CalibrationScreen(viewModel { CalibrationViewModel(app) }, farm.permissions.collectAsStateWithLifecycle().value.missing)
    Place.STATISTICS -> StatisticsScreen(viewModel { RecordsViewModel(app) })
    Place.LOGS -> LogScreen(viewModel { RecordsViewModel(app) })
    Place.DEVICE -> DeviceScreen(app)
    Place.PERMISSIONS -> PermissionScreen(farm)
}
