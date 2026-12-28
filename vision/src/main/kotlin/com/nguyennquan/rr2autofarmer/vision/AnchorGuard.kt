package com.nguyennquan.rr2autofarmer.vision

import com.nguyennquan.rr2autofarmer.core.GameUiScale
import com.nguyennquan.rr2autofarmer.core.RectPx
import org.opencv.core.Core
import org.opencv.core.Mat
import org.opencv.core.Rect
import org.opencv.imgproc.Imgproc
import kotlin.math.hypot

/**
 * Nhìn lại một nút trong lúc ngón tay còn đặt, để biết có gì vừa hiện ra đè lên nó không.
 *
 * So thẳng từng điểm ảnh với chính nút đó ở lần nhận diện gần nhất nên chỉ mất vài mili giây. Các con số dưới đây đọc được
 * trong mã của game 12.11.0: nút đang bị nhấn thấp xuống 4 đơn vị và chỉ còn sáng 160/255; mọi thứ nằm sau một hộp thoại
 * chỉ còn sáng một nửa.
 */
internal class AnchorGuard : AutoCloseable {
    private class Refusal(val anchor: DetectedElement, val picture: Mat)

    private val last = Mat()
    private var refusal: Refusal? = null
    private val learned = HashMap<UiElement, ArrayDeque<Mat>>()

    override fun close() {
        last.release()
        refusal?.picture?.release()
        learned.values.flatten().forEach(Mat::release)
    }

    /**
     * Ghi nhớ khung hình vừa nhận diện. Nút vừa bị từ chối mà vẫn y nguyên ở đây thì lúc đó không có gì đè lên nó cả:
     * thứ đã thấy chính là hình của nút khi bị nhấn, lần sau sẽ được chấp nhận.
     */
    fun remember(frame: Frame, seen: ScreenObservation) {
        refusal?.let { (anchor, picture) ->
            if (seen.elements.any { it.isSameAs(anchor, frame) }) {
                val known = learned.getOrPut(anchor.element, ::ArrayDeque)
                known += picture
                if (known.size > LOOKS_KEPT) known.removeFirst().release()
            } else {
                picture.release()
            }
        }
        refusal = null
        Imgproc.cvtColor(frame.rgb, last, Imgproc.COLOR_RGB2GRAY)
    }

    /** [pressed] nghĩa là ngón tay đang đặt trên chính [anchor], nên hình nút đang bị nhấn cũng là đúng. */
    fun isStillThere(anchor: DetectedElement, pressed: Boolean, frame: Frame): Boolean {
        if (last.size() != frame.rgb.size()) return false
        val unit = GameUiScale.pixelsPerUnit(frame.size)
        fun px(units: Float) = Math.round(units * unit)
        val picture = anchor.element in PICTURES
        val inside = if (picture) anchor.bounds else anchor.bounds.expand(px(BESIDE_TEXT), px(AROUND_TEXT))
        val zone = inside.insideOf(frame.rgb)
        if (zone.width < MIN_SIDE || zone.height < MIN_SIDE || frame.covers(zone)) return false
        val around = RectPx(zone.left - px(SWAY), zone.top - px(SWAY), zone.right + px(SWAY), zone.bottom + px(SWAY + PRESSED_DOWN)).insideOf(frame.rgb)
        return matScope {
            val now = mat()
            Imgproc.cvtColor(own(frame.rgb.submat(around.toCv())), now, Imgproc.COLOR_RGB2GRAY)
            val before = own(last.submat(zone.toCv()))
            // Góc của một nút tròn để lộ nền phía sau, mà nền không tối đi theo nút, nên chỉ đo độ sáng ở giữa hình.
            val best = compare(before, now, lightFrom = if (picture) 0.25 else 0.0)
            val down = (best.y - (zone.top - around.top)) / unit
            when {
                best.score >= SAME_PICTURE && down in -SWAY..SWAY && best.light in UNTOUCHED -> true
                !pressed -> false
                best.score >= SAME_PICTURE && down in PRESSED_DOWN - SWAY..PRESSED_DOWN + SWAY && best.light in PRESSED -> true
                // Vẫn nút đó nhưng tối hơn hẳn: nó đang nằm sau một hộp thoại, không bao giờ được coi là hình bình thường.
                best.score >= SAME_PICTURE && best.light < PRESSED.start -> false
                learned[anchor.element].orEmpty().any { known -> known.size() == now.size() && compare(known, now).let { it.score >= SAME_LOOK && it.light in SAME_LIGHT } } -> true
                else -> false.also {
                    refusal?.picture?.release()
                    refusal = Refusal(anchor, now.clone())
                }
            }
        }
    }

    private class Match(val score: Double, val y: Int, val light: Double)

    /** Tìm [before] trong [now]. Độ sáng được đo sau khi bỏ đi mỗi cạnh một phần [lightFrom]. */
    private fun compare(before: Mat, now: Mat, lightFrom: Double = 0.0): Match = matScope {
        val scores = mat()
        Imgproc.matchTemplate(now, before, scores, Imgproc.TM_CCOEFF_NORMED)
        val best = Core.minMaxLoc(scores)
        val aside = (before.cols() * lightFrom).toInt(); val above = (before.rows() * lightFrom).toInt()
        fun light(of: Mat, x: Int, y: Int) = Core.mean(own(of.submat(Rect(x + aside, y + above, before.cols() - 2 * aside, before.rows() - 2 * above)))).`val`[0]
        Match(best.maxVal, best.maxLoc.y.toInt(), light(now, best.maxLoc.x.toInt(), best.maxLoc.y.toInt()) / light(before, 0, 0).coerceAtLeast(1.0))
    }

    private fun DetectedElement.isSameAs(other: DetectedElement, frame: Frame): Boolean {
        val a = center; val b = other.center
        return element == other.element && cost == other.cost && hypot(a.x - b.x, a.y - b.y) <= SAME_PLACE * GameUiScale.pixelsPerUnit(frame.size)
    }

    private operator fun Refusal.component1() = anchor
    private operator fun Refusal.component2() = picture

    private companion object {
        /**
         * Đo trên chữ thật của game: cùng một nút giống nhau từ 0,98 trở lên, 420 cặp nút khác chữ nằm đúng chỗ của nhau
         * giống nhau nhiều nhất 0,61.
         */
        const val SAME_PICTURE = 0.75

        // Đơn vị UI của game.
        const val PRESSED_DOWN = 4f
        const val SWAY = 1.5f
        const val SAME_PLACE = 6f

        /** Phần nền của nút quanh chữ, nhờ nó một chữ ngắn không khớp với đoạn giữa của một chữ dài. */
        const val BESIDE_TEXT = 14f
        const val AROUND_TEXT = 4f

        val UNTOUCHED = 0.8..1.25
        val PRESSED = 0.565..0.69

        const val SAME_LOOK = 0.9
        val SAME_LIGHT = 0.9..1.1
        const val LOOKS_KEPT = 3
        const val MIN_SIDE = 6

        /** Những thứ có khung là chính hình của nó, không phải một dòng chữ trên nền nút. */
        val PICTURES = setOf(UiElement.PAUSE_BUTTON, UiElement.BATTLE_BUTTON, UiElement.CLOSE_BUTTON, UiElement.BACK_BUTTON, UiElement.CHEST)
    }
}
