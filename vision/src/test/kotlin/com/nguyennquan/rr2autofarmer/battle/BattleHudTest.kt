package com.nguyennquan.rr2autofarmer.battle

import com.nguyennquan.rr2autofarmer.calibration.CalibrationProfile
import com.nguyennquan.rr2autofarmer.calibration.CalibrationRegion
import com.nguyennquan.rr2autofarmer.core.FrameSize
import com.nguyennquan.rr2autofarmer.core.RectPx
import com.nguyennquan.rr2autofarmer.core.RelativeRect
import com.nguyennquan.rr2autofarmer.testing.DrawnArt
import com.nguyennquan.rr2autofarmer.testing.GameScreen
import com.nguyennquan.rr2autofarmer.testing.Pictures
import com.nguyennquan.rr2autofarmer.vision.Frame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.opencv.core.Rect
import org.opencv.core.Scalar
import org.opencv.imgproc.Imgproc

/** Đồng hồ và thanh máu ở chỗ người dùng đã khoanh vùng. */
class BattleHudTest {
    init { Pictures.load() }

    private val screen = GameScreen(FrameSize(1280, 720), DrawnArt)
    private val clock = screen.text("142", left = screen.width / 2, y = 40f, font = 24f).expand(24, 12)
    private val bar = RectPx(120, 420, 320, 440).also {
        Imgproc.rectangle(screen.rgb, Rect(it.left, it.top, it.width, it.height), Scalar(30.0, 28.0, 26.0), -1)
        Imgproc.rectangle(screen.rgb, Rect(it.left, it.top, it.width * 3 / 4, it.height), Scalar(60.0, 200.0, 70.0), -1)
    }
    private val profile = CalibrationProfile("thu", "thử", 1280, 720)
        .withRegion(CalibrationRegion.BATTLE_TIMER, listOf(RelativeRect.of(clock, screen.size)))
        .withRegion(CalibrationRegion.HERO_HEALTH, listOf(RelativeRect.of(bar, screen.size)))

    private fun read(hidden: List<RectPx> = emptyList()) =
        BattleReader(DrawnArt.icons, DrawnArt.digits, profile).use { it.read(Frame(1, 1, screen.rgb, hidden)) }

    @Test fun `clock and health are read where the user marked them`() {
        val hud = read()
        assertEquals(102, hud.timerSeconds); assertEquals(0.75f, hud.heroHealth!!, 0.02f)
    }

    /** Con số trên chính cửa sổ nổi không chạy, nên đọc nó thành đồng hồ thì app sẽ tưởng trận bị treo. */
    @Test fun `the app's own window is neither a clock nor a health bar`() {
        val hidden = listOf(clock, bar).map { place ->
            val left = place.center.x.toInt() - 25; val top = place.center.y.toInt() - 22
            screen.cover(RectPx(left, top, left + 192, top + 44))
        }
        val hud = read(hidden)
        assertNull("đồng hồ", hud.timerSeconds); assertNull("thanh máu", hud.heroHealth)
    }
}
