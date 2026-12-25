package com.nguyennquan.rr2autofarmer.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.view.accessibility.AccessibilityEvent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume

/**
 * Chỉ làm hai việc: gửi cử chỉ chạm và cho biết tên gói của ứng dụng đang ở trước. Không đọc chữ trong ứng dụng nào,
 * kể cả game; mọi thứ app "thấy" đều đến từ ảnh màn hình.
 */
class AccessibilityGestureService : AccessibilityService() {
    private val packages = ConcurrentHashMap<Int, String>()

    override fun onServiceConnected() {
        instance.value = this
    }

    override fun onUnbind(intent: Intent?): Boolean {
        instance.compareAndSet(this, null)
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        instance.compareAndSet(this, null)
        super.onDestroy()
    }

    override fun onInterrupt() = Unit

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        val name = event.packageName ?: return
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || event.windowId < 0) return
        if (packages.size > MANY_WINDOWS) packages.clear()
        packages[event.windowId] = name.toString()
    }

    /**
     * Gói của cửa sổ đang nhận phím, tức là ứng dụng người dùng đang dùng. Khi kéo thanh thông báo xuống thì đó là
     * giao diện hệ thống chứ không còn là game. Có thể mất thời gian ở lần đầu gặp một cửa sổ nên đừng gọi từ main thread.
     */
    fun foregroundPackage(): String? {
        val window = windows.firstOrNull { it.isFocused } ?: return null
        // Hỏi cửa sổ phải chờ ứng dụng kia trả lời, nên ưu tiên tên gói đã biết từ sự kiện.
        return packages[window.id] ?: window.root?.packageName?.toString()?.also { packages[window.id] = it }
    }

    /** Trả về khi mọi ngón tay đã nhấc lên. Người dùng chạm vào màn hình thì hệ thống tự hủy cử chỉ đang chạy. */
    suspend fun touch(touches: List<Touch>): Boolean {
        if (touches.isEmpty()) return true
        val gesture = GestureDescription.Builder().apply {
            for (t in touches) addStroke(GestureDescription.StrokeDescription(Path().apply { moveTo(t.at.x, t.at.y) }, t.startMs, t.durationMs))
        }.build()
        return withTimeoutOrNull(touches.maxOf { it.endMs } + ANSWER_LIMIT_MS) {
            suspendCancellableCoroutine { done ->
                val result = object : GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription?) = done.resume(true)
                    override fun onCancelled(gestureDescription: GestureDescription?) = done.resume(false)
                }
                if (!dispatchGesture(gesture, result, null)) done.resume(false)
            }
        } ?: false
    }

    companion object {
        private const val MANY_WINDOWS = 64
        private const val ANSWER_LIMIT_MS = 3_000L
        private val instance = MutableStateFlow<AccessibilityGestureService?>(null)

        /** Dịch vụ đang được hệ thống kết nối, hoặc `null` khi người dùng chưa bật hay vừa tắt. */
        val connected: StateFlow<AccessibilityGestureService?> = instance.asStateFlow()
    }
}
