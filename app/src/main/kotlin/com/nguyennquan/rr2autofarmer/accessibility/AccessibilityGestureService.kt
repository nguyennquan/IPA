package com.nguyennquan.rr2autofarmer.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.accessibilityservice.GestureDescription.StrokeDescription
import android.content.Intent
import android.graphics.Path
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo
import com.nguyennquan.rr2autofarmer.automation.GestureResult
import com.nguyennquan.rr2autofarmer.core.FrameSize
import com.nguyennquan.rr2autofarmer.core.PointPx
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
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

    /** Cửa sổ của gói [packageName]. [isApp] sai khi đó là cửa sổ của hệ thống, như thanh thông báo hay một cảnh báo. */
    class Front(val packageName: String, val isApp: Boolean)

    /**
     * Cửa sổ đang nhận phím, tức là thứ người dùng đang dùng. Khi kéo thanh thông báo xuống thì đó là giao diện hệ thống chứ
     * không còn là game. `null` khi hệ thống chưa biết, như lúc vừa chuyển ứng dụng. Có thể mất thời gian ở lần đầu gặp một
     * cửa sổ nên đừng gọi từ main thread.
     */
    fun front(): Front? {
        val window = windows.firstOrNull { it.isFocused } ?: return null
        // Hỏi cửa sổ phải chờ ứng dụng kia trả lời, nên ưu tiên tên gói đã biết từ sự kiện.
        val name = packages[window.id] ?: window.root?.packageName?.toString()?.also { packages[window.id] = it } ?: return null
        return Front(name, window.type == AccessibilityWindowInfo.TYPE_APPLICATION)
    }

    /**
     * Đặt các ngón tay của [plan] xuống màn hình cỡ [screen], kéo ngón nào cần kéo rồi giữ yên, sau đó hỏi [stillRight]: đúng thì
     * nhấc tay tại chỗ, sai thì trượt ra ngoài mới nhấc. Ngón tay đã đặt xuống thì luôn được nhấc lên, kể cả khi bị ngắt giữa chừng.
     */
    suspend fun touch(plan: GesturePlan, screen: FrameSize, stillRight: suspend () -> Boolean): GestureResult {
        val started = SystemClock.elapsedRealtime()
        val held = plan.fingers.map { StrokeDescription(slide(it.from, it.at), it.downMs, plan.lookMs - it.downMs, true) }
        var mayBeDown = true
        try {
            val placed = send(held)
            if (placed == false) mayBeDown = false
            if (placed != true) return GestureResult.REFUSED
            // Hệ thống có thể báo xong ngay khi ngón cuối vừa chạm xuống.
            delay(plan.lookMs - (SystemClock.elapsedRealtime() - started))
            if (!stillRight()) return GestureResult.WITHDRAWN
            mayBeDown = false
            val lifted = send(plan.fingers.zip(held) { finger, stroke -> stroke.continueStroke(spot(finger.at), 0, LIFT_MS + finger.holdMs, false) })
            return if (lifted == true) GestureResult.DONE else GestureResult.REFUSED
        } finally {
            if (mayBeDown) withContext(NonCancellable) {
                send(plan.fingers.zip(held) { finger, stroke -> stroke.continueStroke(slide(finger.at, GesturePlan.away(finger.at, screen)), 0, SLIDE_MS, false) })
            }
        }
    }

    private fun spot(at: PointPx) = Path().apply { moveTo(at.x, at.y) }

    private fun slide(from: PointPx, to: PointPx) = spot(from).apply { if (to != from) lineTo(to.x, to.y) }

    /**
     * `false` khi hệ thống không nhận, hoặc đã hủy vì người dùng vừa chạm vào màn hình (tới Android 15): khi đó không còn ngón tay
     * nào của app.
     * `null` khi hệ thống không trả lời.
     */
    private suspend fun send(strokes: List<StrokeDescription>): Boolean? {
        val gesture = GestureDescription.Builder().apply { strokes.forEach(::addStroke) }.build()
        return withTimeoutOrNull(strokes.maxOf { it.startTime + it.duration } + ANSWER_LIMIT_MS) {
            suspendCancellableCoroutine { done ->
                val result = object : GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription?) = done.resume(true)
                    override fun onCancelled(gestureDescription: GestureDescription?) = done.resume(false)
                }
                if (!isAccepted(gesture, result)) done.resume(false)
            }
        }
    }

    /**
     * Người dùng có thể tắt dịch vụ đúng lúc này. Khi hệ thống đã gỡ nó mà app chưa được báo, Android 11 không trả lời "không nhận"
     * mà ném NullPointerException của chính nó (trong AccessibilityServiceConnection.dispatchGesture) sang app.
     */
    private fun isAccepted(gesture: GestureDescription, result: GestureResultCallback): Boolean = try {
        dispatchGesture(gesture, result, null)
    } catch (e: NullPointerException) {
        Log.w("RR2AutoFarmer", "Hệ thống gỡ dịch vụ Trợ năng đúng lúc app gửi cử chỉ", e)
        false
    }

    companion object {
        private const val MANY_WINDOWS = 64
        private const val ANSWER_LIMIT_MS = 3_000L
        private const val LIFT_MS = 10L

        /** Đủ lâu để game thấy ngón tay đã ở ngoài nút trong ít nhất một khung hình trước khi nó nhấc lên. */
        private const val SLIDE_MS = 150L
        private val instance = MutableStateFlow<AccessibilityGestureService?>(null)

        /** Dịch vụ đang được hệ thống kết nối, hoặc `null` khi người dùng chưa bật hay vừa tắt. */
        val connected: StateFlow<AccessibilityGestureService?> = instance.asStateFlow()
    }
}
