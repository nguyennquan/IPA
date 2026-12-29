package com.nguyennquan.rr2autofarmer.vision

import com.nguyennquan.rr2autofarmer.automation.GameState
import com.nguyennquan.rr2autofarmer.automation.ObservationRequest
import com.nguyennquan.rr2autofarmer.core.FrameSize
import com.nguyennquan.rr2autofarmer.core.RectPx
import com.nguyennquan.rr2autofarmer.ocr.TextLine
import com.nguyennquan.rr2autofarmer.testing.DrawnArt
import com.nguyennquan.rr2autofarmer.testing.GameScreen
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Nhìn lại một nút trong lúc ngón tay còn đặt trên nó. Hình tự vẽ, nhưng cỡ, độ dời và độ tối là số đọc được trong mã của game. */
class StillThereIntegrationTest {
    private var lines: List<TextLine> = emptyList()
    private var time = 0L
    private var engine = newEngine()
    private val sizes = listOf(FrameSize(1280, 720), FrameSize(1920, 1080), FrameSize(2400, 1080))

    private fun newEngine() = ImageRecognitionEngine({ _, _ -> lines }, DrawnArt.icons, DrawnArt.digits)

    private fun onEverySize(check: (FrameSize) -> Unit) = sizes.forEach { size ->
        engine = newEngine()
        check(size)
        engine.close()
    }

    private fun frame(screen: GameScreen, hidden: List<RectPx> = emptyList(), afterMs: Long = 400): Frame { time += afterMs; return Frame(time, time, screen.rgb, hidden) }

    private fun see(screen: GameScreen, state: GameState = GameState.START_BATTLE, afterMs: Long = 400): ScreenObservation {
        lines = screen.lines
        return runBlocking { engine.recognize(frame(screen, afterMs = afterMs), ObservationRequest(state, emptySet(), state == GameState.IN_BATTLE)) }
    }

    /** Hộp đối thủ; [attack] vẽ những gì nằm ở chỗ nút tấn công. [moment] làm đồng xu trên nút bên cạnh xoay sang hình khác. */
    private fun popup(size: FrameSize, moment: Int = 0, attack: GameScreen.() -> Unit = { attack(TOP) }) = GameScreen(size, DrawnArt, moment = moment).apply {
        priced("NEW ENEMY", IconId.GOLD, "75", 400f, TOP)
        attack()
    }

    private fun GameScreen.attack(top: Float) { priced("ATTACK!", IconId.FOOD, "38", X, top, WIDTH) }

    private fun attackButton(size: FrameSize) = see(popup(size)).find(UiElement.ATTACK_BUTTON)!!

    private fun stillThere(anchor: DetectedElement, screen: GameScreen, pressed: Boolean = true, hidden: List<RectPx> = emptyList(), afterMs: Long = 400) =
        engine.stillThere(anchor, pressed, frame(screen, hidden, afterMs))

    @Test fun `a button that did not change is still there`() = onEverySize { size ->
        assertTrue("$size", stillThere(attackButton(size), popup(size, moment = 7)))
    }

    @Test fun `a button drawn as pressed is the button under the finger`() = onEverySize { size ->
        val anchor = attackButton(size)
        val pressed = popup(size, moment = 7) { pressed(X, TOP, WIDTH) { attack(it) } }
        assertTrue("$size", stillThere(anchor, pressed))
        assertFalse("$size: không ngón nào đặt trên nó", stillThere(anchor, pressed, pressed = false))
    }

    @Test fun `a picture drawn as pressed is the button under the finger`() = onEverySize { size ->
        for (seed in 1..3) {
            fun check(element: UiElement, draw: GameScreen.(pressed: Boolean) -> Unit) {
                fun screen(pressed: Boolean) = GameScreen(size, DrawnArt, seed).apply { draw(pressed) }
                val anchor = checkNotNull(see(screen(false), GameState.MAIN_MENU).find(element)) { "$size $element $seed" }
                assertTrue("$size $element $seed", stillThere(anchor, screen(true)))
                assertFalse("$size $element $seed sau hộp thoại", stillThere(anchor, screen(false).darkened()))
            }
            check(UiElement.CLOSE_BUTTON) { if (it) pressedIcon(IconId.CLOSE, 900f, 170f, 49f) else icon(IconId.CLOSE, 900f, 170f, 49f) }
            // Nút Trận chiến nằm ở góc dưới bên phải lâu đài.
            check(UiElement.BATTLE_BUTTON) { if (it) pressedIcon(IconId.BATTLE, width - 184, height - 103, 165f) else icon(IconId.BATTLE, width - 184, height - 103, 165f) }
        }
    }

    @Test fun `a button behind a popup is never touched, however often that happens`() = onEverySize { size ->
        repeat(4) { assertFalse("$size lần $it", stillThere(attackButton(size), popup(size).darkened())) }
    }

    @Test fun `another button at the same place is not the same button`() = onEverySize { size ->
        val anchor = attackButton(size)
        for ((name, other) in listOf<Pair<String, GameScreen.() -> Unit>>(
            "RESURRECT" to { priced("RESURRECT", IconId.GEM, "20", X, TOP, WIDTH) },
            "RESURRECT đang bị nhấn" to { pressed(X, TOP, WIDTH) { priced("RESURRECT", IconId.GEM, "20", X, it, WIDTH) } },
            "BUY" to { button("BUY", X, TOP, WIDTH) },
            "chỗ trống" to { },
        )) assertFalse("$size $name", stillThere(anchor, popup(size, attack = other)))
    }

    @Test fun `a button that moved away is not there`() = onEverySize { size ->
        val anchor = attackButton(size)
        for (by in listOf(-20f, 20f)) assertFalse("$size $by", stillThere(anchor, popup(size) { attack(TOP + by) }))
    }

    @Test fun `a button under the floating overlay cannot be seen`() {
        val anchor = attackButton(sizes[0])
        assertFalse(stillThere(anchor, popup(sizes[0]), hidden = listOf(anchor.bounds.expand(10, 10))))
    }

    @Test fun `a screen that turned or changed its size shows nothing familiar`() {
        assertFalse(stillThere(attackButton(sizes[0]), popup(sizes[1])))
    }

    /** Có nút game vẽ kiểu khác khi bị nhấn, ví dụ to lên. */
    private fun strange(size: FrameSize) = popup(size) { priced("ATTACK!", IconId.FOOD, "38", X + 9, TOP - 9, WIDTH).also { dim(it, 0.8) } }

    @Test fun `an unknown pressed look is learned once nothing turns out to be in the way`() {
        val size = sizes[0]
        val anchor = attackButton(size)
        assertFalse("lần đầu chưa biết nên rút tay", stillThere(anchor, strange(size)))
        assertNotNull(see(popup(size)).find(UiElement.ATTACK_BUTTON))
        assertTrue("không có gì che, nên hình đó là của chính nút này", stillThere(anchor, strange(size)))
        assertFalse(stillThere(anchor, popup(size).darkened()))
    }

    @Test fun `a look is not learned when something else was there`() {
        val size = sizes[0]
        val anchor = attackButton(size)
        assertFalse(stillThere(anchor, strange(size)))
        see(GameScreen(size, DrawnArt).apply { button("CONTINUE", 640f, TOP) })
        see(popup(size))
        assertFalse(stillThere(anchor, strange(size)))
    }

    // --- trong trận, nút tạm dừng cho biết trận còn đang chạy ---

    private fun battle(size: FrameSize, seed: Int = 2, pause: Boolean = true) = GameScreen(size, DrawnArt, seed).apply { if (pause) icon(IconId.PAUSE, 24f, 56f, 80f) }

    @Test fun `the pause button vouches for the battle`() = onEverySize { size ->
        val anchor = see(battle(size), GameState.IN_BATTLE).find(UiElement.PAUSE_BUTTON)!!
        assertTrue("$size", stillThere(anchor, battle(size, seed = 5), pressed = false))
        assertFalse("$size: có hộp thoại mở ra", stillThere(anchor, battle(size).darkened(), pressed = false))
        assertFalse("$size: trận đã xong", stillThere(anchor, battle(size, pause = false), pressed = false))
    }

    @Test fun `a darkened battle is never learned as a normal one`() {
        val size = sizes[0]
        val anchor = see(battle(size), GameState.IN_BATTLE).find(UiElement.PAUSE_BUTTON)!!
        repeat(3) {
            assertFalse(stillThere(anchor, battle(size).darkened(), pressed = false))
            see(battle(size), GameState.IN_BATTLE)
        }
    }

    // --- hero đang đi hay đứng, đo từ lần nhìn lại chứ không từ lần nhận diện trước đó ---

    private val world = com.nguyennquan.rr2autofarmer.testing.Pictures.noise(3200, 1400, seed = 3, blur = 6.0)

    private fun view(x: Int, y: Int, pause: Boolean = true) = battle(sizes[0], pause = pause).also { screen ->
        val part = world.submat(y, y + 720, x, x + 1280); part.copyTo(screen.rgb); part.release()
        if (pause) screen.icon(IconId.PAUSE, 24f, 56f, 80f)
    }

    @Test fun `on a slow phone the walk is measured from the glance`() {
        val first = see(view(100, 100), GameState.IN_BATTLE)
        assertNull("khung hình đầu của trận chưa có gì để so", first.battle!!.motion)
        // Từ lần nhận diện trước tới lần nhìn lại, hero đã đi quá xa để so được.
        assertTrue(stillThere(first.find(UiElement.PAUSE_BUTTON)!!, view(900, 500), pressed = false, afterMs = 9_000))
        val motion = see(view(950, 480), GameState.IN_BATTLE, afterMs = 500).battle!!.motion!!
        assertTrue("$motion", motion.isMoving)
        assertEquals(-50f, motion.dx, 6f); assertEquals(20f, motion.dy, 6f)
    }

    @Test fun `every battle starts without a memory of the one before`() {
        see(view(100, 100), GameState.IN_BATTLE)
        see(GameScreen(sizes[0], DrawnArt).apply { text("VICTORY!", 540f, 120f, 40f); button("CONTINUE", 640f, TOP) }, GameState.IN_BATTLE, afterMs = 2_500)
        assertNull(see(view(130, 100), GameState.IN_BATTLE).battle!!.motion)
    }

    private companion object {
        const val X = 800f
        const val TOP = 440f
        const val WIDTH = 300f
    }
}
