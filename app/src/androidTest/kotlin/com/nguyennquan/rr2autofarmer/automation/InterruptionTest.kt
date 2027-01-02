package com.nguyennquan.rr2autofarmer.automation

import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.SystemClock
import com.nguyennquan.rr2autofarmer.core.FrameSize
import com.nguyennquan.rr2autofarmer.core.GameUiScale
import com.nguyennquan.rr2autofarmer.core.PointPx
import com.nguyennquan.rr2autofarmer.testing.Evidence
import com.nguyennquan.rr2autofarmer.testing.FarmRig
import com.nguyennquan.rr2autofarmer.testing.Phone
import com.nguyennquan.rr2autofarmer.testing.Phone.area
import com.nguyennquan.rr2autofarmer.testing.Phone.label
import com.nguyennquan.rr2autofarmer.testing.Scene
import com.nguyennquan.rr2autofarmer.testing.Simulator
import com.nguyennquan.rr2autofarmer.testing.TouchPanel
import com.nguyennquan.rr2autofarmer.testing.await
import com.nguyennquan.rr2autofarmer.testing.awaitTrue
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** Những việc chen ngang giữa phiên: người dùng dừng, quyền bị thu hồi, game đóng, mất mạng, hộp thoại lạ. */
class InterruptionTest {
    @get:Rule val rig = FarmRig()

    /** Cửa sổ nổi giữ cỡ cũ giữa các phiên. Thu nhỏ là cỡ người dùng thấy nhiều nhất, nên mọi điều app cần nói phải đọc được ở đó. */
    @Before fun play() {
        rig.playForReal()
        Phone.onMain { rig.app.overlay.collapsed = true }
    }

    @After fun restore() {
        Phone.closeNotifications()
        Phone.shell("dumpsys battery reset")
        Phone.shell("svc wifi enable")
        Phone.shell("svc data enable")
        Phone.wake()
    }

    /** Trận không bao giờ tự kết thúc, để có thời gian can thiệp. */
    private fun startLongBattle() {
        Simulator.start(Scene.CASTLE) { putIntArray("cups", intArrayOf(100)); putInt("tiles", Int.MAX_VALUE); putLong("battleMs", 3_600_000); putFloat("damagePerSecond", 0f) }
        rig.start()
        rig.awaitScene(Scene.BATTLE)
        val before = Simulator.journal.touches
        awaitTrue("app chơi trận", 30) { Simulator.journal.touches > before + 3 }
    }

    @Test fun emergencyStopLetsGoAtOnce() {
        startLongBattle()
        val stop = await("nút dừng khẩn cấp trên cửa sổ nổi") { Phone.find(FarmCommand.EMERGENCY_STOP.label) }
        val finger = Phone.press(stop.area.center); val pressed = finger.since
        var touches = Simulator.journal.touches; var lastTouch = pressed
        SystemClock.sleep(50)
        finger.lift()
        while (SystemClock.uptimeMillis() - pressed < 5_000) {
            Simulator.journal.touches.let { if (it != touches) { touches = it; lastTouch = SystemClock.uptimeMillis() } }
            SystemClock.sleep(20)
        }
        val delay = lastTouch - pressed
        Evidence.write("dung-khan-cap.txt", "Cú chạm cuối cùng của app tới màn hình chậm nhất $delay ms sau khi bấm Dừng khẩn cấp")
        assertTrue("còn chạm sau $delay ms", delay < 1_000)
        assertEquals(RunMode.NONE, rig.ui.mode); assertNull("phải ngừng ghi màn hình", rig.app.capture.geometry.value)
        awaitTrue("cửa sổ nổi biến mất") { !rig.app.overlay.isShown }
    }

    /** Cách cuối cùng để người dùng giành lại máy: ngón tay thật, giữa trận, trong lúc app liên tục đặt tay lên màn hình. */
    @Test fun aRealFingerOnTheStopButtonEndsEverything() {
        TouchPanel().use { panel ->
            startLongBattle()
            panel.press(await("nút dừng khẩn cấp trên cửa sổ nổi") { Phone.find(FarmCommand.EMERGENCY_STOP.label) }.area.center)
            awaitTrue("phiên kết thúc khi ngón tay còn đặt", 5) { rig.ui.mode == RunMode.NONE && rig.app.capture.geometry.value == null }
            assertEquals("đã dừng thì không chạm nữa", 0, rig.touchesDuring(3))
            panel.lift()
        }
    }

    /** Người dùng quệt tay vào game lúc app đang chơi: Android hủy cú chạm của app, và app nhìn lại rồi chơi tiếp. */
    @Test fun aRealFingerOnTheGameOnlyInterruptsForAMoment() {
        TouchPanel().use { panel ->
            startLongBattle()
            val screen = Phone.size
            repeat(5) {
                panel.tap(PointPx(screen.width * 0.5f, screen.height * 0.3f))
                SystemClock.sleep(700)
            }
            assertEquals(RunMode.FARM, rig.ui.mode); assertNull("${rig.ui.engine.message}", rig.ui.engine.cause)
            val before = Simulator.journal.touches
            awaitTrue("app chơi tiếp", 30) { Simulator.journal.touches > before + 3 }
        }
    }

    @Test fun pauseAndResumeFromTheOverlay() {
        startLongBattle()
        Phone.tap(await("cửa sổ nổi thu nhỏ") { Phone.nodes().firstOrNull { it.packageName == Phone.context.packageName && it.isClickable && it.contentDescription == null } })
        Phone.press(FarmCommand.PAUSE.label)
        rig.awaitPause(HaltCause.USER)
        Evidence.picture("cua-so-noi-tam-dung")
        val searched = rig.ui.stats.searched
        SystemClock.sleep(1_000)
        assertEquals("đang tạm dừng thì không chạm", 0, rig.touchesDuring(5))
        Phone.press(FarmCommand.RESUME.label)
        val before = Simulator.journal.touches
        awaitTrue("app chơi tiếp", 30) { Simulator.journal.touches > before + 3 }
        assertEquals("số liệu của phiên còn nguyên", searched, rig.ui.stats.searched)
    }

    /**
     * Lúc về lại lâu đài, số ngọc tím nằm dưới cửa sổ nổi vì người dùng đã kéo nó tới đó; nó cũng tự tới đó khi nhường chỗ cho
     * một chiếc rương. Icon và chữ số đầu vẫn ló ra, nên đọc vội sẽ được một con số khác.
     */
    @Test fun pearlsUnderTheOverlayAreStillCounted() {
        Simulator.start(Scene.CASTLE) { putIntArray("cups", intArrayOf(900)) }
        rig.markChests()
        rig.start()
        awaitTrue("đọc được số ngọc tím ban đầu", 60) { rig.ui.stats.currentPearls == Simulator.START_PEARLS }
        Simulator.interrupt(Scene.CHAMBER)
        awaitTrue("mở được một rương", 60) { Simulator.journal.chests > 0 }

        val screen = Phone.size; val unit = GameUiScale.pixelsPerUnit(FrameSize(screen.width, screen.height))
        val window = rig.app.overlay.hiddenAreas().first(); val secondDigit = PointPx(SECOND_DIGIT_X * unit, PEARLS_Y * unit)
        Phone.drag(window.center, PointPx(secondDigit.x + window.width / 2f, secondDigit.y), steps = 30)
        awaitTrue("cửa sổ nổi che từ chữ số thứ hai", 10) { rig.app.overlay.hiddenAreas().any { it.contains(PointPx(secondDigit.x + 4, secondDigit.y)) } }
        awaitTrue("đếm ngọc tím của rương vừa mở", 60) { rig.ui.stats.currentPearls == Simulator.journal.pearls }
        assertEquals("số ngọc trong game", Simulator.START_PEARLS + Simulator.CHEST_PEARLS, Simulator.journal.pearls)
        assertEquals("số ngọc kiếm được", Simulator.CHEST_PEARLS, rig.ui.stats.earnedPearls)
    }

    @Test fun switchingAppsStopsEveryTouch() {
        startLongBattle()
        Phone.shell("am start -a android.settings.SETTINGS")
        rig.awaitPause(HaltCause.GAME_NOT_FOREGROUND)
        SystemClock.sleep(500)
        assertEquals(0, rig.touchesDuring(15))
        assertTrue("app không được giành lại màn hình", Phone.frontPackage() != Simulator.PACKAGE)
        rig.run(FarmCommand.RESUME)
        rig.awaitScene(Scene.BATTLE)
        val before = Simulator.journal.touches
        awaitTrue("game được mở lại và chơi tiếp", 60) { Simulator.journal.touches > before + 3 }
    }

    /** App không phân biệt được game tự đóng với người dùng về màn hình chính, nên phải báo trước, kể cả khi cửa sổ nổi đang thu nhỏ. */
    @Test fun aGameThatClosedIsOpenedAgain() {
        startLongBattle()
        Phone.shell("am force-stop ${Simulator.PACKAGE}")
        await("cửa sổ nổi thu nhỏ báo sắp mở lại game") { Phone.nodes().firstOrNull { it.label.orEmpty().startsWith("Mở lại game sau") && it.isVisibleToUser } }
        Evidence.picture("cua-so-noi-bao-mo-lai-game")
        awaitTrue("game được mở lại", 60) { Phone.frontPackage() == Simulator.PACKAGE }
        awaitTrue("vòng lặp chạy tiếp sau khi game khởi động lại", 120) { Simulator.journal.battles > 0 || Simulator.journal.scene == Scene.BATTLE }
    }

    @Test fun losingTheAccessibilityServicePauses() {
        startLongBattle()
        Phone.forbidAccessibility()
        rig.awaitPause(HaltCause.ACCESSIBILITY_LOST)
        assertEquals(0, rig.touchesDuring(5))
        awaitTrue("cửa sổ nổi biến mất cùng dịch vụ") { !rig.app.overlay.isShown }
        Phone.allowAccessibility()
        rig.run(FarmCommand.RESUME)
        val before = Simulator.journal.touches
        awaitTrue("chơi tiếp khi bật lại dịch vụ", 60) { Simulator.journal.touches > before + 3 }
    }

    @Test fun losingTheScreenCapturePauses() {
        startLongBattle()
        Phone.onMain { rig.app.capture.stop() }
        rig.awaitPause(HaltCause.CAPTURE_LOST)
        assertEquals(0, rig.touchesDuring(5))
        rig.run(FarmCommand.RESUME)
        Phone.answerCapture(allow = true)
        val before = Simulator.journal.touches
        awaitTrue("chơi tiếp sau khi cho phép lại", 60) { Simulator.journal.touches > before + 3 }
    }

    /** Không có ảnh thì bấm Tiếp tục bao nhiêu lần với lần ghi hình đó cũng vô ích, nên app phải xin một lần ghi hình mới. */
    @Test fun aCaptureWithoutPicturesIsAskedForAgain() {
        startLongBattle()
        rig.losePictures()
        rig.awaitPause(HaltCause.CAPTURE_LOST)
        rig.run(FarmCommand.RESUME)
        Phone.answerCapture(allow = true)
        val before = Simulator.journal.touches
        awaitTrue("chơi tiếp với lần ghi hình mới", 60) { Simulator.journal.touches > before + 3 }
    }

    /** Các bản Android mới ngừng ghi màn hình khi máy khóa; khi đó Tiếp tục phải xin lại quyền. */
    @Test fun lockingTheScreenPausesAndTheSessionGoesOnAfterUnlocking() {
        startLongBattle()
        Phone.shell("input keyevent KEYCODE_SLEEP")
        // Các bản Android mới ngắt ghi màn hình khi khóa máy; lý do vẫn phải là khóa máy.
        rig.awaitPause(HaltCause.SCREEN_LOCKED)
        Phone.wake()
        assertEquals(0, rig.touchesDuring(5))
        rig.start(FarmCommand.RESUME)
        val before = Simulator.journal.touches
        awaitTrue("chơi tiếp sau khi mở khóa", 60) { Simulator.journal.touches > before + 3 }
    }

    @Test fun aLostConnectionIsRetriedAndTheLoopGoesOn() {
        Simulator.start(Scene.CASTLE) { putIntArray("cups", intArrayOf(100)) }
        rig.start()
        rig.awaitScene(Scene.BATTLE)
        Simulator.interrupt(Scene.CONNECTION_LOST)
        awaitTrue("app bấm nối lại rồi đánh xong một trận", 240) { Simulator.journal.battles >= 1 }
        assertEquals(emptyList<String>(), Simulator.journal.forbidden)
    }

    @Test fun withoutANetworkTheAppWaits() {
        rig.start()
        Phone.shell("svc wifi disable")
        Phone.shell("svc data disable")
        awaitTrue("máy mất mạng", 30) { !rig.app.device.isOnline() }
        Simulator.interrupt(Scene.CONNECTION_LOST)
        SystemClock.sleep(2_000L * Phone.patience)
        assertEquals("chưa có mạng thì chưa bấm nối lại", 0, rig.touchesDuring(10))
        Phone.shell("svc wifi enable")
        Phone.shell("svc data enable")
        awaitTrue("có mạng lại", 60) { rig.app.device.isOnline() }
        awaitTrue("app tự nối lại", 60) { Simulator.journal.scene != Scene.CONNECTION_LOST }
    }

    @Test fun anOfferIsClosedNotBought() {
        rig.start()
        Simulator.interrupt(Scene.OFFER)
        awaitTrue("quảng cáo được đóng", 40) { Simulator.journal.scene != Scene.OFFER }
        assertEquals(emptyList<String>(), Simulator.journal.forbidden)
    }

    @Test fun aStrangeScreenPausesAndCanBeResumed() {
        Simulator.start(Scene.CASTLE) { putIntArray("cups", intArrayOf(100)) }
        rig.start()
        rig.awaitScene(Scene.BATTLE)
        Simulator.interrupt(Scene.STRANGE)
        val before = Simulator.journal.touches
        rig.awaitPause(HaltCause.UNKNOWN_SCREEN, 90)
        await("cửa sổ nổi thu nhỏ nói vì sao tạm dừng") { Phone.find("Tạm dừng: ${HaltCause.UNKNOWN_SCREEN.label}") }
        assertEquals("không bấm bừa trên màn hình lạ", before, Simulator.journal.touches)
        Simulator.interrupt(Scene.CASTLE)
        rig.run(FarmCommand.RESUME)
        awaitTrue("đánh tiếp một trận", 240) { Simulator.journal.battles >= 1 }
    }

    /** Lúc chạy thử, người dùng tự bấm qua màn hình lạ, nên phải thấy app đang không hiểu màn hình nào mà không cần mở rộng cửa sổ nổi. */
    @Test fun aDryRunSaysWhenItDoesNotKnowTheScreen() {
        rig.configure { this }
        rig.start()
        Simulator.interrupt(Scene.STRANGE)
        await("cửa sổ nổi thu nhỏ nói gặp màn hình lạ", 60) { Phone.find(HaltCause.UNKNOWN_SCREEN.label) }
        Evidence.picture("cua-so-noi-man-hinh-la")
        Simulator.interrupt(Scene.CASTLE)
        awaitTrue("lời nhắn mất đi khi đã nhận ra màn hình", 60) { Phone.find(HaltCause.UNKNOWN_SCREEN.label) == null }
        assertEquals("chạy thử không chạm vào game", 0, Simulator.journal.touches)
    }

    @Test fun aWeakBatteryStopsTheSession() {
        rig.start()
        weakenTheBattery()
        awaitTrue("phiên ngừng", 30) { rig.ui.engine.state in GameState.RESTING }
        assertEquals("${rig.ui.engine.message}\n${Phone.whyDark()}", HaltCause.LOW_BATTERY, rig.ui.engine.cause)
        assertEquals(GameState.STOPPED, rig.ui.engine.state)
        await("cửa sổ nổi thu nhỏ nói vì sao dừng") { Phone.find("Đã dừng: ${HaltCause.LOW_BATTERY.label}") }
        assertEquals(0, rig.touchesDuring(5))
    }

    /** Mức pin nhớ từ vài giây trước làm app nói sai lý do dừng, hoặc không chịu chạy dù máy vừa được cắm sạc. */
    @Test fun theBatteryLevelIsNeverAnOldOne() {
        fun androidSays(percent: Int) = awaitTrue("Android báo pin còn $percent%") {
            Phone.context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))!!.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) == percent
        }
        weakenTheBattery()
        androidSays(WEAK_PERCENT)
        assertEquals(WEAK_PERCENT, rig.app.device.status().batteryPercent)
        Phone.shell("dumpsys battery set level 80")
        androidSays(80)
        assertEquals(80, rig.app.device.status().batteryPercent)
    }

    private fun weakenTheBattery() {
        Phone.shell("dumpsys battery unplug")
        Phone.shell("dumpsys battery set level $WEAK_PERCENT")
        // Có máy ảo không gắn pin, mức pin ở đó là 0. Phải đặt mức pin trước, nếu không Android thấy pin cạn và tự tắt máy.
        Phone.shell("dumpsys battery set present 1")
    }

    @Test fun aHotPhonePausesAndGoesOnWhenItHasCooled() {
        rig.start()
        Phone.shell("dumpsys battery set temp 500")
        rig.awaitPause(HaltCause.OVERHEATED)
        assertEquals(0, rig.touchesDuring(5))
        Phone.shell("dumpsys battery set temp 300")
        SystemClock.sleep(6_000)
        rig.run(FarmCommand.RESUME)
        awaitTrue("chạy tiếp khi máy đã nguội", 30) { rig.ui.engine.state !in GameState.RESTING }
    }

    @Test fun theNotificationCanStopTheSession() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) Phone.shell("pm grant ${Phone.context.packageName} android.permission.POST_NOTIFICATIONS")
        rig.start()
        Phone.openNotification()
        Evidence.picture("thong-bao")
        // Game không còn ở trước nên phiên tự tạm dừng, và thông báo được vẽ lại ngay lúc đang được bấm.
        awaitTrue("phiên kết thúc", 30) {
            Phone.inShade(FarmCommand.STOP.label)?.let(Phone::tap)
            SystemClock.sleep(500)
            rig.ui.mode == RunMode.NONE
        }
        Phone.closeNotifications()
        assertEquals(GameState.STOPPED, rig.ui.engine.state)
        assertEquals(0, rig.touchesDuring(5))
    }

    private companion object {
        /** Thấp hơn mức dừng mặc định. */
        const val WEAK_PERCENT = 10

        /** Chỗ của số ngọc tím ở lâu đài, tính bằng đơn vị UI của game. */
        const val SECOND_DIGIT_X = 94
        const val PEARLS_Y = 165
    }
}
