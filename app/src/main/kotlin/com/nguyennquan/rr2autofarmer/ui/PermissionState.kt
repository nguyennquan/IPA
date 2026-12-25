package com.nguyennquan.rr2autofarmer.ui

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import com.nguyennquan.rr2autofarmer.accessibility.AccessibilityGestureService
import com.nguyennquan.rr2autofarmer.app.container

data class PermissionState(
    val accessibility: Boolean,
    /** Đã bật trong Cài đặt nhưng hệ thống chưa kết nối dịch vụ, thường do app vừa bị buộc dừng. */
    val accessibilityStuck: Boolean,
    val notifications: Boolean,
    val capture: Boolean,
    val gameInstalled: Boolean,
) {
    /** Những thứ còn thiếu để bắt đầu; quyền ghi màn hình được hỏi ngay lúc bắt đầu. */
    val missing: List<String>
        get() = listOfNotNull("cài Royal Revolt 2".takeIf { !gameInstalled }, "bật dịch vụ Trợ năng".takeIf { !accessibility })

    companion object {
        fun read(context: Context): PermissionState {
            val connected = AccessibilityGestureService.connected.value != null
            val enabled = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
                .split(':').any { ComponentName.unflattenFromString(it) == ComponentName(context, AccessibilityGestureService::class.java) }
            return PermissionState(
                accessibility = connected,
                accessibilityStuck = enabled && !connected,
                notifications = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED,
                capture = context.container.capture.geometry.value != null,
                gameInstalled = context.container.game.isInstalled,
            )
        }
    }
}

object SystemScreens {
    fun accessibility() = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
    fun appInfo(context: Context) = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri())
    fun battery() = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
}
