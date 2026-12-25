package com.nguyennquan.rr2autofarmer.core

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.PowerManager
import android.os.SystemClock
import com.nguyennquan.rr2autofarmer.accessibility.AccessibilityGestureService
import com.nguyennquan.rr2autofarmer.automation.DeviceMonitor
import com.nguyennquan.rr2autofarmer.automation.DeviceStatus
import com.nguyennquan.rr2autofarmer.capture.ScreenCaptureManager
import com.nguyennquan.rr2autofarmer.navigation.InstalledGame

/** Tình trạng máy ngay lúc này. Được hỏi ở mỗi bước và ngay trước mỗi cú chạm nên chỉ dùng các lời gọi nhanh. */
class AndroidDeviceMonitor(private val context: Context, private val capture: ScreenCaptureManager, private val game: InstalledGame) : DeviceMonitor {
    private val power = context.getSystemService(PowerManager::class.java)
    private val keyguard = context.getSystemService(KeyguardManager::class.java)
    private val network = context.getSystemService(ConnectivityManager::class.java)

    @Volatile private var lastBattery: Pair<Battery, Long>? = null

    override fun status(): DeviceStatus {
        val service = AccessibilityGestureService.connected.value
        val front = service?.foregroundPackage()
        val battery = battery()
        return DeviceStatus(
            accessibilityReady = service != null,
            captureReady = capture.geometry.value != null,
            gameInForeground = front == game.packageName,
            gameInstalled = game.isInstalled,
            batteryPercent = battery.percent,
            charging = battery.pluggedIn,
            batteryTemperatureC = battery.temperatureC,
            screenOn = power.isInteractive,
            locked = keyguard.isKeyguardLocked,
            online = isOnline(),
            homeInForeground = front != null && front == homePackage(),
        )
    }

    fun battery(): Battery {
        val now = SystemClock.elapsedRealtime()
        lastBattery?.let { (known, at) -> if (now - at < BATTERY_EVERY_MS) return known }
        val sticky = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        fun read(name: String, missing: Int) = sticky?.getIntExtra(name, missing) ?: missing
        val fresh = Battery.read(
            present = sticky?.getBooleanExtra(BatteryManager.EXTRA_PRESENT, true) ?: true,
            level = read(BatteryManager.EXTRA_LEVEL, -1), scale = read(BatteryManager.EXTRA_SCALE, 0),
            pluggedIn = read(BatteryManager.EXTRA_PLUGGED, 0) != 0, tenthsOfDegree = read(BatteryManager.EXTRA_TEMPERATURE, 0),
        )
        lastBattery = fresh to now
        return fresh
    }

    fun isOnline(): Boolean = network.getNetworkCapabilities(network.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true

    private fun homePackage(): String? =
        context.packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName

    private companion object {
        const val BATTERY_EVERY_MS = 5_000L
    }
}
