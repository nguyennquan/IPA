package com.nguyennquan.rr2autofarmer.automation

import com.nguyennquan.rr2autofarmer.core.PointPx
import com.nguyennquan.rr2autofarmer.vision.NumberField
import com.nguyennquan.rr2autofarmer.vision.ScreenObservation

/** Những gì engine cần đọc ở khung hình kế tiếp; bộ nhận diện chỉ OCR đúng các vùng này. */
data class ObservationRequest(val state: GameState, val numbers: Set<NumberField> = emptySet(), val battleHud: Boolean = false)

interface ScreenObserver {
    /** Chụp và nhận diện một khung hình mới. `null` nếu chưa có khung hình. */
    suspend fun observe(request: ObservationRequest): ScreenObservation?

    /** Đưa những gì app tự đặt trên game về chỗ không che gì. Trả về `true` nếu trước đó có thứ đứng ngoài chỗ ấy. */
    fun clearView(): Boolean
}

data class HeroMove(val to: PointPx, val durationMs: Long)

sealed interface Gesture {
    data class Tap(val at: PointPx, val durationMs: Long = 80) : Gesture

    /** Giữ một ngón để hero đi, đồng thời ngón khác chạm các ô quân/phép: một cử chỉ duy nhất nên không xung đột. */
    data class Combat(val move: HeroMove?, val taps: List<PointPx>) : Gesture
}

interface GestureExecutor {
    /** Trả về khi cử chỉ kết thúc; `false` nếu hệ thống từ chối hoặc cử chỉ bị hủy. */
    suspend fun perform(gesture: Gesture): Boolean

    /** Nhả mọi ngón tay ngay lập tức. Gọi được từ mọi luồng. */
    fun cancel()
}

interface DeviceMonitor {
    fun status(): DeviceStatus
}

interface GameLauncher {
    fun launch(): Boolean
}

enum class LogLevel { DEBUG, INFO, WARNING, ERROR }

data class LogEntry(val timeMs: Long, val level: LogLevel, val state: GameState, val message: String)

fun interface AutomationLog {
    fun write(entry: LogEntry)
}

/** Lưu ảnh chẩn đoán trong bộ nhớ riêng của app, chỉ khi người dùng cho phép. Trả về đường dẫn. */
fun interface DiagnosticSink {
    suspend fun save(reason: String): String?
}
