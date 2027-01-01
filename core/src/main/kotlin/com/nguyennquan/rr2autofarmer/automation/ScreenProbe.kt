package com.nguyennquan.rr2autofarmer.automation

import com.nguyennquan.rr2autofarmer.vision.NumberField
import com.nguyennquan.rr2autofarmer.vision.ScreenKind
import com.nguyennquan.rr2autofarmer.vision.ScreenObservation
import kotlinx.coroutines.delay

/** Một lần nhận diện trong lúc kiểm tra, không kèm thao tác nào. */
data class ProbeReading(val observation: ScreenObservation, val tookMs: Long)

/**
 * Chế độ "Kiểm tra nhận diện": chỉ nhìn và báo lại, không bao giờ chạm vào màn hình.
 *
 * Chỉ nhìn khi game đang ở trước. Nhìn lúc khác thì app nhận diện chính giao diện của nó, nơi cũng có nút "Tiếp tục" như game.
 */
class ScreenProbe(
    private val observer: ScreenObserver,
    private val device: DeviceMonitor,
    private val launcher: GameLauncher,
    private val intervalMs: Long,
    private val log: (String) -> Unit,
    private val now: () -> Long,
) {
    private var last: ScreenKind? = null
    private var unknowns = 0

    /** Đã dời cửa sổ nổi vì chính màn hình lạ này. Người dùng kéo nó trở lại thì để yên. */
    private var madeRoom = false

    /** Chạy tới khi bị hủy, hoặc trả về lý do không chạy được. [show] nhận `null` khi người dùng rời game. */
    suspend fun run(show: (ProbeReading?) -> Unit): HaltCause {
        if (!launcher.launch()) return HaltCause.GAME_NOT_INSTALLED
        var inFront = false
        while (true) {
            val before = inFront
            inFront = device.status().gameInForeground
            when {
                before && inFront -> look()?.let(show)
                before -> show(null)
            }
            delay(if (before && inFront) intervalMs else if (inFront) APPEAR_MS else AWAY_CHECK_MS)
        }
    }

    private suspend fun look(): ProbeReading? {
        val started = now()
        val seen = unlessStopped { observer.observe(everything) } ?: return null
        if (seen.screen != last) log("Kiểm tra nhận diện: màn hình ${seen.screen.label}, độ tin cậy ${(seen.screenConfidence * 100).toInt()}%")
        last = seen.screen
        unknowns = if (seen.screen == ScreenKind.UNKNOWN) unknowns + 1 else 0
        if (unknowns == 0) madeRoom = false
        if (seen.mustSee.isNotEmpty() && observer.clearView(seen.mustSee)) log("Dời cửa sổ nổi vì nó đang che một chỗ app phải thấy")
        if (unknowns >= UNKNOWNS_BEFORE_MOVING && !madeRoom && observer.clearView()) {
            madeRoom = true
            log("Đưa cửa sổ nổi về mép trái, vì có thể nó đang che màn hình game")
        }
        return ProbeReading(seen, now() - started)
    }

    private companion object {
        val everything = ObservationRequest(GameState.IDLE, NumberField.entries.toSet(), battleHud = true)
        const val UNKNOWNS_BEFORE_MOVING = 3
        const val AWAY_CHECK_MS = 250L

        /** Game vừa ra trước thì ảnh chụp còn cảnh chuyển cửa sổ, có thể còn thấy ứng dụng cũ. */
        const val APPEAR_MS = 1_000L
    }
}
