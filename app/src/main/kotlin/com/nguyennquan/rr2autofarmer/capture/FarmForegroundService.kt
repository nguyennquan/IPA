package com.nguyennquan.rr2autofarmer.capture

import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import com.nguyennquan.rr2autofarmer.R
import com.nguyennquan.rr2autofarmer.accessibility.AccessibilityGestureService
import com.nguyennquan.rr2autofarmer.app.AppContainer
import com.nguyennquan.rr2autofarmer.app.container
import com.nguyennquan.rr2autofarmer.automation.FarmCommand
import com.nguyennquan.rr2autofarmer.automation.RunMode
import com.nguyennquan.rr2autofarmer.automation.SessionUi
import com.nguyennquan.rr2autofarmer.automation.label
import com.nguyennquan.rr2autofarmer.overlay.FloatingOverlay
import com.nguyennquan.rr2autofarmer.ui.MainActivity
import com.nguyennquan.rr2autofarmer.ui.overlay.OverlayPanel
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Giữ app chạy trong lúc ghi màn hình, kèm thông báo có nút dừng. Tự tắt khi không còn việc gì. */
class FarmForegroundService : Service() {
    private val scope = MainScope()
    private var watching: Job? = null
    private val app: AppContainer get() = container

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val channel = NotificationChannel(CHANNEL, getString(R.string.channel_name), NotificationManager.IMPORTANCE_LOW)
        channel.description = getString(R.string.channel_description)
        channel.setShowBadge(false)
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CAPTURE -> beginCapture(intent)
            ACTION_COMMAND -> intent.getStringExtra(EXTRA_COMMAND)?.let { app.sessions.run(FarmCommand.valueOf(it)) }
            else -> stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun beginCapture(intent: Intent) {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION else 0
        ServiceCompat.startForeground(this, NOTIFICATION, notification(app.sessions.ui.value), type)
        try {
            val data = IntentCompat.getParcelableExtra(intent, EXTRA_DATA, Intent::class.java)
            val projection = data?.let { getSystemService(MediaProjectionManager::class.java).getMediaProjection(intent.getIntExtra(EXTRA_CODE, 0), it) }
            app.capture.start(requireNotNull(projection) { "hệ thống không trả về quyền ghi màn hình" })
        } catch (@Suppress("TooGenericExceptionCaught") e: RuntimeException) {
            app.sessions.onCaptureRefused("Không ghi được màn hình, hãy thử bấm lại. Android báo: ${e.message}")
            if (watching == null) stopSelf()
            return
        }
        if (watching == null) watching = scope.launch { watch() }
        app.sessions.onCaptureReady()
    }

    private suspend fun watch() = coroutineScope {
        // Cửa sổ nổi thuộc về dịch vụ Trợ năng nên hiện và ẩn theo dịch vụ đó.
        launch {
            AccessibilityGestureService.connected.collect { service ->
                app.overlay.hide()
                if (service != null) app.overlay.show(service) { OverlayPanel(app) }
            }
        }
        launch {
            app.sessions.ui.map(::headline).distinctUntilChanged().collect {
                getSystemService(NotificationManager::class.java).notify(NOTIFICATION, notification(app.sessions.ui.value))
            }
        }
        launch { lockChanges().collect { locked -> app.overlay.veil(FloatingOverlay.Veil.LOCKED, locked) } }
        launch { app.settings.settings.map { it.overlayOpacityPercent }.distinctUntilChanged().collect { app.overlay.opacity = it / 100f } }
        launch {
            val idle = app.sessions.ui.map { it.mode == RunMode.NONE }.distinctUntilChanged()
            idle.collectLatest { if (it) { delay(IDLE_LIMIT_MS); app.capture.stop() } }
        }
        combine(app.capture.geometry, app.sessions.ui) { geometry, ui -> geometry != null || ui.mode != RunMode.NONE }
            .distinctUntilChanged().collect { needed -> if (!needed) stopSelf() }
    }

    /** Lớp phủ của dịch vụ Trợ năng nằm trên cả màn hình khóa, nên phải tự ẩn khi máy bị khóa. */
    private fun lockChanges(): Flow<Boolean> = callbackFlow {
        val keyguard = getSystemService(KeyguardManager::class.java)
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                trySend(
                    when (intent.action) {
                        Intent.ACTION_SCREEN_OFF -> true
                        Intent.ACTION_USER_PRESENT -> false
                        else -> keyguard.isKeyguardLocked
                    },
                )
            }
        }
        val changes = IntentFilter().apply { listOf(Intent.ACTION_SCREEN_OFF, Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT).forEach(::addAction) }
        // USER_PRESENT do System UI gửi, tức là một ứng dụng khác: đăng ký NOT_EXPORTED thì hệ thống bỏ qua nó.
        // Cả ba đều là protected broadcast nên ứng dụng thường không giả mạo được.
        ContextCompat.registerReceiver(this@FarmForegroundService, receiver, changes, ContextCompat.RECEIVER_EXPORTED)
        awaitClose { unregisterReceiver(receiver) }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        app.overlay.snapInside()
    }

    override fun onDestroy() {
        scope.cancel()
        app.overlay.hide()
        app.sessions.run(FarmCommand.CLOSE)
        super.onDestroy()
    }

    // --- thông báo ---

    private fun headline(ui: SessionUi): Pair<String, String> {
        val title = when (ui.mode) {
            RunMode.NONE -> "Sẵn sàng"
            RunMode.PREPARING -> "Đang chuẩn bị"
            RunMode.PROBE -> "Đang kiểm tra nhận diện"
            RunMode.FARM -> if (ui.engine.dryRun) "Chạy thử: ${ui.engine.state.label}" else ui.engine.state.label
        }
        val stats = ui.stats
        val text = ui.engine.message.takeIf { ui.isPaused && it.isNotEmpty() } ?: "Thắng ${stats.wins}, thua ${stats.losses}, ngọc tím +${stats.earnedPearls}"
        return title to text
    }

    private fun notification(ui: SessionUi): Notification {
        val (title, text) = headline(ui)
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val builder = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification).setColor(getColor(R.color.gold))
            .setContentTitle(title).setContentText(text).setContentIntent(open)
            .setOngoing(true).setOnlyAlertOnce(true).setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
        val commands = when {
            ui.isPaused -> listOf(FarmCommand.RESUME, FarmCommand.STOP)
            ui.isWorking -> listOfNotNull(FarmCommand.PAUSE.takeIf { ui.mode == RunMode.FARM }, FarmCommand.STOP, FarmCommand.EMERGENCY_STOP)
            else -> listOf(FarmCommand.START, FarmCommand.CLOSE)
        }
        commands.forEach { builder.addAction(0, it.label, pending(it)) }
        return builder.build()
    }

    private fun pending(command: FarmCommand): PendingIntent = PendingIntent.getService(
        this, command.ordinal + 1, Intent(this, FarmForegroundService::class.java).setAction(ACTION_COMMAND).putExtra(EXTRA_COMMAND, command.name), PendingIntent.FLAG_IMMUTABLE,
    )

    companion object {
        private const val CHANNEL = "session"
        private const val NOTIFICATION = 1
        private const val ACTION_CAPTURE = "com.nguyennquan.rr2autofarmer.CAPTURE"
        private const val ACTION_COMMAND = "com.nguyennquan.rr2autofarmer.COMMAND"
        private const val EXTRA_CODE = "code"
        private const val EXTRA_DATA = "data"
        private const val EXTRA_COMMAND = "command"

        /** Không dùng tới trong chừng này thì ngừng ghi màn hình, để không quên bật quyền này cả ngày. */
        private const val IDLE_LIMIT_MS = 10 * 60_000L

        fun start(context: Context, code: Int, data: Intent) = ContextCompat.startForegroundService(
            context, Intent(context, FarmForegroundService::class.java).setAction(ACTION_CAPTURE).putExtra(EXTRA_CODE, code).putExtra(EXTRA_DATA, data),
        )
    }
}
