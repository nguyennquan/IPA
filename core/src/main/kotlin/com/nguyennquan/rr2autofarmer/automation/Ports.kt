package com.nguyennquan.rr2autofarmer.automation

import com.nguyennquan.rr2autofarmer.core.PointPx
import com.nguyennquan.rr2autofarmer.core.RectPx
import com.nguyennquan.rr2autofarmer.vision.DetectedElement
import com.nguyennquan.rr2autofarmer.vision.NumberField
import com.nguyennquan.rr2autofarmer.vision.ScreenObservation
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Những gì engine cần đọc ở khung hình kế tiếp; bộ nhận diện chỉ OCR đúng các vùng này. */
data class ObservationRequest(val state: GameState, val numbers: Set<NumberField> = emptySet(), val battleHud: Boolean = false)

interface ScreenObserver {
    /** Chụp và nhận diện một khung hình mới. `null` nếu chưa có khung hình. */
    suspend fun observe(request: ObservationRequest): ScreenObservation?

    /**
     * Nhìn nhanh màn hình hiện tại mà không đọc chữ: [anchor] có còn nguyên như lần [observe] gần nhất không. [pressed] là khi
     * ngón tay đang đặt trên chính nó, lúc đó hình một nút đang bị nhấn cũng là đúng. Không chắc thì trả về `false`.
     */
    suspend fun stillThere(anchor: DetectedElement, pressed: Boolean): Boolean

    /**
     * Dời những gì app tự đặt trên game để không che [needed], theo tọa độ khung hình. Danh sách rỗng nghĩa là đưa về chỗ ban đầu,
     * nơi thường không che gì. Trả về `true` nếu có thứ phải dời; khi đó khung hình vừa nhìn đã cũ.
     */
    fun clearView(needed: List<RectPx> = emptyList()): Boolean
}

/** Một lượt nhìn không ngắt giữa chừng được. Người dùng tạm dừng hay dừng trong lúc đó thì bỏ kết quả, không làm gì tiếp theo nó. */
internal suspend inline fun <T> unlessStopped(look: () -> T): T = look().also { currentCoroutineContext().ensureActive() }

/** Kéo ngón tay từ [from] tới [to] rồi giữ yên; tính từ lúc đặt xuống thì ngón tay ở trên màn hình [durationMs]. */
data class HeroMove(val from: PointPx, val to: PointPx, val durationMs: Long)

sealed interface Gesture {
    data class Tap(val at: PointPx) : Gesture

    /** Kéo rồi giữ một ngón để hero đi, đồng thời ngón khác chạm một ô quân hoặc ô phép, như người chơi dùng hai ngón cái. */
    data class Combat(val move: HeroMove, val slot: PointPx?) : Gesture
}

enum class GestureResult {
    /** Mọi ngón tay đã nhấc ngay tại chỗ. */
    DONE,

    /** Màn hình đã đổi trong lúc ngón tay còn đặt, nên mọi ngón trượt ra ngoài rồi mới nhấc: không nút nào được nhấn. */
    WITHDRAWN,

    /** Hệ thống không nhận cử chỉ, hoặc người dùng vừa chạm vào màn hình nên hệ thống hay chính app đã hủy nó: không nút nào được nhấn. */
    REFUSED,
}

interface GestureExecutor {
    /**
     * Đặt các ngón tay xuống, giữ đủ lâu để một hộp thoại vừa mở hiện hết, rồi hỏi [stillRight]. Đúng thì nhấc tay tại chỗ,
     * sai thì rút tay ra. Game chỉ tính là nhấn khi ngón tay đặt xuống và nhấc lên trên cùng một nút, nên nhờ vậy thứ gì
     * hiện ra vào giây cuối, trước hay sau khi ngón tay chạm xuống, đều không bị nhấn nhầm.
     */
    suspend fun perform(gesture: Gesture, stillRight: suspend () -> Boolean): GestureResult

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
