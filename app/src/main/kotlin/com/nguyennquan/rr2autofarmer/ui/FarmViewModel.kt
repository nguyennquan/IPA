package com.nguyennquan.rr2autofarmer.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nguyennquan.rr2autofarmer.accessibility.AccessibilityGestureService
import com.nguyennquan.rr2autofarmer.app.AppContainer
import com.nguyennquan.rr2autofarmer.automation.FarmCommand
import com.nguyennquan.rr2autofarmer.automation.SessionUi
import com.nguyennquan.rr2autofarmer.settings.FarmSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Phiên đang chạy, cấu hình và quyền: những thứ Bảng chính, Điều khiển, Cài đặt và Quyền cùng cần. */
class FarmViewModel(private val app: AppContainer, context: Context) : ViewModel() {
    private val context = context.applicationContext
    val clock: () -> Long = app.now
    val session: StateFlow<SessionUi> = app.sessions.ui
    val settings: StateFlow<FarmSettings> = app.settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, FarmSettings())

    private val permissionState = MutableStateFlow(PermissionState.read(this.context))
    val permissions: StateFlow<PermissionState> = permissionState.asStateFlow()

    init {
        viewModelScope.launch { combine(AccessibilityGestureService.connected, app.capture.geometry) { _, _ -> }.collect { refreshPermissions() } }
    }

    /** Quyền có thể vừa đổi trong Cài đặt hệ thống nên đọc lại mỗi khi quay về app. */
    fun refreshPermissions() {
        permissionState.value = PermissionState.read(context)
    }

    fun run(command: FarmCommand) = app.sessions.run(command)

    fun openGame(): Boolean = app.game.launch()

    fun change(update: (FarmSettings) -> FarmSettings) {
        viewModelScope.launch { app.settings.update(update) }
    }
}
