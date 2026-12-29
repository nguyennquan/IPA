package com.nguyennquan.rr2autofarmer.accessibility

import com.nguyennquan.rr2autofarmer.automation.Gesture
import com.nguyennquan.rr2autofarmer.core.FrameSize
import com.nguyennquan.rr2autofarmer.core.PointPx

/** Một ngón tay đặt xuống tại [from] sau [downMs], trượt tới [at], và còn giữ thêm [holdMs] ở đó sau khi đã được phép nhấc. */
data class Finger(val from: PointPx, val at: PointPx, val downMs: Long, val holdMs: Long)

/** Các ngón của một cử chỉ. Tới [lookMs] thì mọi ngón đã đặt đủ lâu để nhìn lại màn hình trước khi nhấc. */
data class GesturePlan(val fingers: List<Finger>, val lookMs: Long) {
    companion object {
        /**
         * Hộp thoại của game hiện hết trong 133 ms. Giữ ngón tay lâu hơn thế thì hộp nào mở ra trước khi ngón tay chạm xuống
         * cũng đã hiện rõ lúc nhìn lại; hộp mở sau đó thì không nhận ngón tay đã đặt sẵn từ trước.
         */
        private const val SETTLED_MS = 150L
        private const val SLOT_DOWN_MS = 60L

        /** Dừng khẩn cấp thì nhấc tay ngay giữa chừng; giới hạn này là để cú giữ nào cũng tự hết nếu app không còn trả lời. */
        private const val LONGEST_MS = 2_000L

        /** Phần chiều ngắn của màn hình; hơn hai lần chiều cao nút lớn nhất của game. */
        private const val AWAY = 0.34f

        fun of(gesture: Gesture): GesturePlan = when (gesture) {
            is Gesture.Tap -> GesturePlan(listOf(Finger(gesture.at, gesture.at, 0, 0)), SETTLED_MS)
            is Gesture.Combat -> {
                val slot = gesture.slot?.let { Finger(it, it, SLOT_DOWN_MS, 0) }
                val look = (slot?.downMs ?: 0) + SETTLED_MS
                val rest = (gesture.move.durationMs.coerceAtMost(LONGEST_MS) - look).coerceAtLeast(0)
                GesturePlan(listOfNotNull(Finger(gesture.move.from, gesture.move.to, 0, rest), slot), look)
            }
        }

        /** Nơi rút ngón tay về: thẳng lên hoặc xuống phía giữa màn hình, chắc chắn ra khỏi nút đang nằm dưới nó. */
        fun away(from: PointPx, size: FrameSize): PointPx {
            val far = minOf(size.width, size.height) * AWAY
            return PointPx(from.x, if (from.y > size.height / 2f) from.y - far else from.y + far)
        }
    }
}
