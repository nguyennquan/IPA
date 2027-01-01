package com.nguyennquan.rr2autofarmer.capture

import android.app.Activity
import android.content.Intent
import android.os.Binder
import android.os.Bundle
import android.os.Parcel
import android.os.SystemClock
import com.nguyennquan.rr2autofarmer.automation.FarmCommand
import com.nguyennquan.rr2autofarmer.automation.RunMode
import com.nguyennquan.rr2autofarmer.core.FrameSize
import com.nguyennquan.rr2autofarmer.testing.FarmRig
import com.nguyennquan.rr2autofarmer.testing.Phone
import com.nguyennquan.rr2autofarmer.testing.Simulator
import com.nguyennquan.rr2autofarmer.testing.awaitTrue
import com.nguyennquan.rr2autofarmer.vision.ScreenKind
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.opencv.android.Utils
import org.opencv.core.Mat
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.abs

/** Xin quyền ghi màn hình, vẫn thấy đúng game khi máy xoay hoặc đổi độ phân giải, và trả quyền khi xong. */
class CaptureTest {
    @get:Rule val rig = FarmRig()

    @After fun restore() = Phone.restoreDisplay()

    @Test fun refusingTheCaptureStartsNothing() {
        rig.run(FarmCommand.START)
        Phone.answerCapture(allow = false)
        awaitTrue("app giải thích vì sao không chạy") { rig.ui.notice != null }
        assertFalse("đã từ chối thì không hỏi lại", Phone.asksForCapture())
        assertEquals(RunMode.NONE, rig.ui.mode); assertNull(rig.app.capture.geometry.value)
        assertEquals(0, rig.touchesDuring(3))
    }

    /** Hộp thoại của Android 13 tự đóng và trả lời "không" khi máy xoay. Người dùng chưa từ chối, nên app phải hỏi lại. */
    @Test fun asksAgainWhenThePhoneTurnsDuringTheRequest() {
        Phone.open(Phone.context.packageName)
        Phone.hold(upright = true)
        Phone.awaitSteadyDisplay()
        rig.run(FarmCommand.PROBE)
        awaitTrue("hộp thoại xin ghi màn hình", 20) { Phone.asksForCapture() }
        Phone.hold(upright = false)
        Phone.awaitSteadyDisplay()
        assertTrue("vẫn đang hỏi, app báo: ${rig.ui.notice}", Phone.asksForCapture())
        Phone.answerCapture(allow = true)
        awaitTrue("phiên bắt đầu", 30) { rig.ui.mode == RunMode.PROBE }
    }

    /** Máy chậm thì hộp thoại hiện muộn, và người dùng dễ bấm thêm lần nữa. */
    @Test fun pressingTwiceAsksOnce() {
        repeat(2) { rig.run(FarmCommand.PROBE) }
        awaitTrue("hộp thoại xin ghi màn hình", 20) { Phone.asksForCapture() }
        SystemClock.sleep(3_000)
        assertEquals("số câu hỏi đang chờ", 1, Phone.captureQuestions)
        Phone.answerCapture(allow = true)
        awaitTrue("phiên bắt đầu", 30) { rig.ui.mode == RunMode.PROBE }
    }

    /** Hệ thống có quyền không nhận sự đồng ý vừa rồi, ví dụ vì nó đã hết hạn. App phải nói ra chứ không được tắt ngang. */
    @Test fun explainsWhenTheSystemTurnsTheCaptureDown() {
        val expired = object : Binder() {
            override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean = throw SecurityException("đã hết hạn")
        }
        val answer = Intent().putExtras(Bundle().apply { putBinder("android.media.projection.extra.EXTRA_MEDIA_PROJECTION", expired) })
        Phone.open(Phone.context.packageName)
        // Từ Android 14 hệ thống chỉ cho dịch vụ ghi màn hình chạy khi người dùng đã đồng ý, mà ở đây chưa hỏi ai cả.
        Phone.shell("appops set ${Phone.context.packageName} PROJECT_MEDIA allow")
        try {
            FarmForegroundService.start(Phone.context, Activity.RESULT_OK, answer)
            awaitTrue("app giải thích vì sao không ghi được") { rig.ui.notice.orEmpty().contains("đã hết hạn") }
        } finally {
            Phone.shell("appops set ${Phone.context.packageName} PROJECT_MEDIA ignore")
        }
        SystemClock.sleep(2_000)
        assertTrue("lời giải thích còn đó khi dịch vụ đã đóng: ${rig.ui.notice}", rig.ui.notice.orEmpty().contains("đã hết hạn"))
        assertEquals(RunMode.NONE, rig.ui.mode); assertNull(rig.app.capture.geometry.value)
    }

    /** Như người dùng thật: bấm Bắt đầu lúc cầm máy dọc, rồi game mở ra và tự xoay ngang. */
    @Test fun seesTheGameThatTurnsThePhone() {
        Phone.open(Phone.context.packageName)
        Phone.hold(upright = true)
        rig.start(FarmCommand.PROBE)
        awaitCastle()
    }

    @Test fun followsRotationAndResolution() {
        rig.start(FarmCommand.PROBE)
        // App tự đưa game ra trước ngay trước lượt nhận diện đầu tiên, nên phải đợi xong việc đó rồi mới mở màn hình khác.
        awaitCastle()
        // App này xoay tự do nên dùng nó để xoay; game luôn nằm ngang.
        Phone.open(Phone.context.packageName)
        repeat(3) {
            for (upright in listOf(true, false)) {
                Phone.hold(upright)
                awaitTruePicture(if (upright) "dọc" else "ngang")
            }
        }
        Phone.open(Simulator.PACKAGE)
        for ((long, short) in listOf(1280 to 720, 2400 to 1080)) {
            Phone.resize(long, short)
            awaitCastle()
        }
        assertEquals(RunMode.PROBE, rig.ui.mode)
    }

    /** Thấy khung hình thôi chưa đủ: hình trong đó phải đúng chỗ và đúng tỷ lệ thì mới nhận ra được game. */
    private fun awaitCastle() {
        val since = rig.app.now()
        awaitTrue("lâu đài trên màn hình ${Phone.size}", 30) {
            val seen = rig.ui.probe?.observation ?: return@awaitTrue false
            seen.timeMs > since && isShapedLikeTheScreen(seen.size) && seen.screen == ScreenKind.MAIN_MENU
        }
    }

    /**
     * Khung hình app đang giữ phải giống ảnh do chính hệ thống chụp. Không nhờ bộ nhận diện được, vì nó chỉ nhìn khi game ở trước
     * mà game thì luôn nằm ngang.
     */
    private fun awaitTruePicture(held: String) {
        var likeness = 0.0
        try {
            awaitTrue("khung hình khi cầm $held", 30) { likeness().also { likeness = it } > SAME_PICTURE }
        } catch (e: AssertionError) {
            throw AssertionError("${e.message}\nGiống ảnh chụp của hệ thống ${"%.3f".format(likeness)}, khung hình ${rig.app.capture.geometry.value}", e)
        }
    }

    /** 1 là giống hệt; 0 khi khác hình dạng, hoặc khi chưa có ảnh để so. */
    private fun likeness(): Double {
        val shot = Phone.screenshot() ?: return 0.0
        val rgba = Mat(); val expected = Mat(); val seen = Mat(); val result = Mat()
        try {
            val size = runBlocking { rig.app.capture.withFrame(rig.app.now()) { shrink(it.rgb, Imgproc.COLOR_RGB2GRAY, seen); it.size } }
            if (size == null || !isShapedLikeTheScreen(size)) return 0.0
            Utils.bitmapToMat(shot, rgba)
            shrink(rgba, Imgproc.COLOR_RGBA2GRAY, expected)
            Imgproc.matchTemplate(seen, expected, result, Imgproc.TM_CCOEFF_NORMED)
            return result.get(0, 0)[0]
        } finally {
            shot.recycle()
            for (picture in listOf(rgba, expected, seen, result)) picture.release()
        }
    }

    /** Đủ nhỏ để không còn phụ thuộc cách hệ thống làm mịn chữ khi thu nhỏ màn hình. */
    private fun shrink(picture: Mat, toGray: Int, into: Mat) {
        val upright = picture.rows() > picture.cols()
        val gray = Mat()
        Imgproc.cvtColor(picture, gray, toGray)
        Imgproc.resize(gray, into, if (upright) Size(90.0, 160.0) else Size(160.0, 90.0), 0.0, 0.0, Imgproc.INTER_AREA)
        gray.release()
    }

    private fun isShapedLikeTheScreen(size: FrameSize): Boolean = Phone.size.let { abs(size.width.toFloat() / size.height - it.width.toFloat() / it.height) < 0.01f }

    @Test fun closingGivesTheCaptureBack() {
        rig.start(FarmCommand.PROBE)
        assertNotNull(rig.app.capture.geometry.value)
        assertTrue("hệ thống đang ghi cho app", Phone.context.packageName in Phone.shell("dumpsys media_projection"))
        rig.run(FarmCommand.CLOSE)
        awaitTrue("hệ thống không còn ghi cho app") { Phone.context.packageName !in Phone.shell("dumpsys media_projection") }
        awaitTrue("dịch vụ chạy nền đã tắt") { "FarmForegroundService" !in Phone.shell("dumpsys activity services ${Phone.context.packageName}") }
    }

    private companion object {
        /** Đồng hồ và hoạt cảnh khiến hai ảnh chụp cách nhau một chút không bao giờ giống hệt. */
        const val SAME_PICTURE = 0.95
    }
}
