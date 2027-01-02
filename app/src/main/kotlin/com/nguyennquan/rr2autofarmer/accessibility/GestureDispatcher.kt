package com.nguyennquan.rr2autofarmer.accessibility

import com.nguyennquan.rr2autofarmer.automation.Gesture
import com.nguyennquan.rr2autofarmer.automation.GestureExecutor
import com.nguyennquan.rr2autofarmer.automation.GestureResult
import com.nguyennquan.rr2autofarmer.capture.CaptureGeometry
import com.nguyennquan.rr2autofarmer.core.PointPx
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Cửa sổ của app nằm trên game: người dùng bấm ở đó trên cùng màn hình cảm ứng mà app đang chạm vào game. */
interface OwnWindow {
    /** Người dùng đang bấm trong đó. */
    val isInUse: Boolean

    /** App sắp đặt ngón tay xuống các điểm này. Trả về `true` nếu cửa sổ phải tránh ra, khi đó người gọi chưa được chạm vội. */
    fun makeWay(points: List<PointPx>): Boolean

    /** App bắt đầu chạm, hoặc đã nhấc hết tay. */
    fun appTouches(touching: Boolean)
}

/** Đổi tọa độ từ khung hình sang màn hình rồi gửi từng cử chỉ một, không bao giờ hai cử chỉ cùng lúc. */
class GestureDispatcher(private val geometry: () -> CaptureGeometry?, private val overlay: OwnWindow) : GestureExecutor {
    private val oneAtATime = Mutex()
    @Volatile private var running: Job? = null

    override suspend fun perform(gesture: Gesture, stillRight: suspend () -> Boolean): GestureResult = oneAtATime.withLock {
        running = currentCoroutineContext()[Job]
        try {
            // Cử chỉ mới có thể làm hệ thống hủy mọi cú chạm đang diễn ra, kể cả ngón tay người dùng đang nhấn Dừng.
            while (overlay.isInUse) delay(USER_CHECK_MS)
            val service = AccessibilityGestureService.connected.value ?: return GestureResult.REFUSED
            val shown = geometry() ?: return GestureResult.REFUSED
            val plan = GesturePlan.of(gesture).run { copy(fingers = fingers.map { it.copy(from = shown.toDisplay(it.from), at = shown.toDisplay(it.at)) }) }
            // Cửa sổ nổi vừa dời nên khung hình đã cũ: báo chưa làm được để engine nhìn lại rồi mới chạm.
            // Cửa sổ nào nhận ngón tay là do chỗ đặt xuống quyết định, sau đó kéo đi đâu cũng vẫn là cửa sổ đó.
            if (overlay.makeWay(plan.fingers.map { it.from })) return GestureResult.REFUSED
            overlay.appTouches(true)
            try {
                var userTookOver = false
                val result = service.touch(plan, shown.display) {
                    // Tới Android 15, ngón tay thật của người dùng làm hệ thống tự hủy cử chỉ này. Từ Android 16 thì không, nên app phải rút tay.
                    stillRight() && !overlay.isInUse.also { userTookOver = it }
                }
                if (userTookOver) GestureResult.REFUSED else result
            } finally {
                overlay.appTouches(false)
            }
        } finally {
            running = null
        }
    }

    /**
     * Rút mọi ngón tay còn đang đặt và không gửi thêm. Ngón dẫn hero đã qua lần nhìn lại thì tự nhấc trong vòng một giây; tới
     * Android 15, nếu lệnh dừng đến từ ngón tay thật của người dùng thì hệ thống đã hủy nó ngay lúc chạm.
     */
    override fun cancel() {
        running?.cancel(CancellationException("Dừng cử chỉ"))
    }

    private companion object {
        const val USER_CHECK_MS = 50L
    }
}
