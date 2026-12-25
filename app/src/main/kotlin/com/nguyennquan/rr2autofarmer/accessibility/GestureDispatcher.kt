package com.nguyennquan.rr2autofarmer.accessibility

import com.nguyennquan.rr2autofarmer.automation.Gesture
import com.nguyennquan.rr2autofarmer.automation.GestureExecutor
import com.nguyennquan.rr2autofarmer.capture.CaptureGeometry
import com.nguyennquan.rr2autofarmer.core.PointPx
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Đổi tọa độ từ khung hình sang màn hình rồi gửi từng cử chỉ một, không bao giờ hai cử chỉ cùng lúc. */
class GestureDispatcher(
    private val geometry: () -> CaptureGeometry?,
    /** Dời cửa sổ nổi nếu nó che các điểm sắp chạm; trả về `true` nếu đã phải dời. */
    private val clearTheWay: (List<PointPx>) -> Boolean,
) : GestureExecutor {
    private val oneAtATime = Mutex()
    @Volatile private var running: Job? = null

    override suspend fun perform(gesture: Gesture): Boolean = oneAtATime.withLock {
        val service = AccessibilityGestureService.connected.value ?: return false
        val shown = geometry() ?: return false
        val touches = GesturePlan.of(gesture).map { it.copy(at = shown.toDisplay(it.at)) }
        // Cửa sổ nổi vừa dời nên khung hình đã cũ: báo chưa làm được để engine nhìn lại rồi mới chạm.
        if (clearTheWay(touches.map { it.at })) return false
        running = currentCoroutineContext()[Job]
        try {
            service.touch(touches)
        } finally {
            running = null
        }
    }

    /**
     * Thôi chờ cử chỉ đang chạy và không gửi thêm. Ngón tay của cử chỉ đó tự nhấc sau tối đa vài trăm mili giây;
     * nếu lệnh dừng đến từ một cú chạm của người dùng thì hệ thống đã hủy cử chỉ ngay lúc chạm.
     */
    override fun cancel() {
        running?.cancel(CancellationException("Dừng cử chỉ"))
    }
}
