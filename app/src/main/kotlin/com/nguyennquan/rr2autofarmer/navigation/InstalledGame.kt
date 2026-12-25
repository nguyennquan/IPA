package com.nguyennquan.rr2autofarmer.navigation

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.SystemClock
import androidx.core.content.pm.PackageInfoCompat
import com.nguyennquan.rr2autofarmer.assets.GameAssetSource
import com.nguyennquan.rr2autofarmer.automation.GameLauncher
import java.io.IOException

/** Bản Royal Revolt 2 đang cài trên máy: mở game và đọc (chỉ đọc) icon, font của nó. Không bao giờ ghi vào game. */
class InstalledGame(private val context: Context, val packageName: String = ROYAL_REVOLT_2) : GameLauncher, GameAssetSource {
    data class Version(val name: String, val code: Long, val updatedAtMs: Long)

    @Volatile private var installedCheck = false to Long.MIN_VALUE / 2

    /** Được hỏi ở mỗi bước nên kết quả được nhớ trong vài giây. */
    val isInstalled: Boolean
        get() {
            val now = SystemClock.elapsedRealtime()
            val (known, at) = installedCheck
            if (now - at < CHECK_EVERY_MS) return known
            return (version() != null).also { installedCheck = it to now }
        }

    fun version(): Version? = try {
        val info = context.packageManager.getPackageInfo(packageName, 0)
        Version(info.versionName.orEmpty(), PackageInfoCompat.getLongVersionCode(info), info.lastUpdateTime)
    } catch (_: PackageManager.NameNotFoundException) {
        null
    }

    override fun launch(): Boolean {
        val intent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return false
        return try {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED))
            true
        } catch (_: ActivityNotFoundException) {
            false
        }
    }

    override fun open(name: String): ByteArray? = try {
        context.createPackageContext(packageName, 0).assets.open(name).use { it.readBytes() }
    } catch (_: IOException) {
        null
    } catch (_: PackageManager.NameNotFoundException) {
        null
    }

    companion object {
        const val ROYAL_REVOLT_2 = "com.flaregames.rrtournament"
        private const val CHECK_EVERY_MS = 5_000L
    }
}
