package com.nguyennquan.rr2autofarmer.calibration

import com.nguyennquan.rr2autofarmer.automation.FarmCommand
import com.nguyennquan.rr2autofarmer.automation.label
import com.nguyennquan.rr2autofarmer.capture.Pictures
import com.nguyennquan.rr2autofarmer.core.FrameSize
import com.nguyennquan.rr2autofarmer.core.PointPx
import com.nguyennquan.rr2autofarmer.core.RectPx
import com.nguyennquan.rr2autofarmer.core.RelativeRect
import com.nguyennquan.rr2autofarmer.testing.Evidence
import com.nguyennquan.rr2autofarmer.testing.FarmRig
import com.nguyennquan.rr2autofarmer.testing.Phone
import com.nguyennquan.rr2autofarmer.testing.Phone.area
import com.nguyennquan.rr2autofarmer.testing.await
import com.nguyennquan.rr2autofarmer.testing.awaitTrue
import com.nguyennquan.rr2autofarmer.ui.Place
import com.nguyennquan.rr2autofarmer.vision.ScreenKind
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File

/** Màn hình Căn chỉnh, làm bằng tay từ lúc chụp ảnh tới lúc đo độ chính xác. */
class CalibrationTest {
    @get:Rule val rig = FarmRig()

    private val manager get() = rig.app.calibration
    private val taken = ArrayList<File>()

    private fun profile(): CalibrationProfile? = runBlocking { manager.active() }

    @After fun forget() = runBlocking {
        for (file in taken) {
            manager.answer(file.name, null)
            file.delete()
        }
    }

    private fun takePicture(): File {
        val before = rig.app.snapshots.files().toSet()
        rig.run(FarmCommand.OPEN_TO_SNAPSHOT)
        Phone.answerCapture(allow = true)
        awaitTrue("cửa sổ nổi mở sẵn để chụp", 20) { rig.app.overlay.isShown && !rig.app.overlay.collapsed }
        Phone.press(FarmCommand.SNAPSHOT.label)
        return await("ảnh chụp được lưu", 20) { (rig.app.snapshots.files() - before).firstOrNull() }.also(taken::add)
    }

    /** Khoanh bằng một ngón tay trên ảnh, theo tỷ lệ của ảnh. */
    private fun draw(left: Float, top: Float, right: Float, bottom: Float) {
        val picture = Phone.reveal("Ảnh chụp để khoanh vùng. Có thể nhập tọa độ bằng số ở bên dưới.").area
        fun at(x: Float, y: Float) = PointPx(picture.left + picture.width * x, picture.top + picture.height * y)
        Phone.drag(at(left, top), at(right, bottom), steps = 30)
    }

    @Test fun calibratesByHand() {
        takePicture()
        Phone.open(Phone.context.packageName)
        Phone.press(Place.CALIBRATION.title)

        draw(0.30f, 0.20f, 0.60f, 0.50f)
        Phone.press("Lưu vùng")
        val saved = await("vùng được lưu") { profile()?.regions?.get(CalibrationRegion.DEFENSE_CUP)?.singleOrNull() }
        assertEquals("trái", 0.30f, saved.left, 0.03f); assertEquals("trên", 0.20f, saved.top, 0.03f)
        assertEquals("phải", 0.60f, saved.right, 0.03f); assertEquals("dưới", 0.50f, saved.bottom, 0.03f)
        Evidence.picture("can-chinh-vung")

        draw(0.10f, 0.60f, 0.30f, 0.90f)
        Phone.press("Cắt làm ảnh mẫu")
        Phone.press("Lưu ảnh mẫu")
        val template = await("ảnh mẫu được lưu") { profile()?.templates?.singleOrNull() }
        val first = manager.picture(profile()!!, template).readBytes()
        assertTrue(first.isNotEmpty())

        draw(0.50f, 0.60f, 0.90f, 0.80f)
        Phone.press("Thay bằng vùng đang khoanh")
        awaitTrue("ảnh mẫu được thay") { !manager.picture(profile()!!, template).readBytes().contentEquals(first) }
        assertEquals("thay chứ không thêm", 1, profile()!!.templates.size)

        Phone.press("Thử nhận diện cả ảnh")
        await("kết quả nhận diện", 60) { Phone.nodes().firstOrNull { it.text?.startsWith(ScreenKind.MAIN_MENU.label) == true } }
        Evidence.picture("can-chinh-nhan-dien")

        Phone.press("Màn hình: chưa ghi")
        Phone.press(ScreenKind.MAIN_MENU.label)
        Phone.press("Lưu đáp án")
        Phone.press("Đo trên 1 ảnh có đáp án")
        await("kết quả đo", 60) { Phone.nodes().firstOrNull { it.text?.startsWith("đúng 1, sai 0") == true } }

        Phone.press("Xóa")
        awaitTrue("ảnh mẫu bị xóa cả trong danh sách lẫn trên đĩa") { profile()!!.templates.isEmpty() && !manager.picture(profile()!!, template).exists() }
        Phone.press("Xóa vùng đã lưu")
        awaitTrue("vùng bị xóa") { profile()!!.regions.isEmpty() }
    }

    @Test fun aProfileSurvivesExportAndImport() {
        val rgb = checkNotNull(Pictures.load(takePicture()))
        runBlocking {
            val frame = FrameSize(rgb.cols(), rgb.rows())
            val area = RectPx(10, 20, 110, 90)
            val made = manager.addTemplate(manager.create("Để xuất", frame), CalibrationRegion.ATTACK, "Nút đánh", rgb, area)
                .withRegion(CalibrationRegion.GOLD, listOf(RelativeRect(0.1f, 0.2f, 0.3f, 0.4f)))
            manager.save(made)

            val zip = ByteArrayOutputStream().also { manager.export(made, it) }.toByteArray()
            val back = manager.import(ByteArrayInputStream(zip))
            assertNotEquals("bản nhập không đè lên bản cũ", made.id, back.id)
            assertEquals(made.copy(id = back.id), back)
            assertEquals("bản nhập được dùng ngay", back.id, manager.active()?.id)
            assertArrayEquals(manager.picture(made, made.templates.single()).readBytes(), manager.picture(back, back.templates.single()).readBytes())
            val usable = manager.templates(back)
            assertEquals(1, usable.size)
            usable.forEach { it.icon.rgb.release(); it.icon.mask.release() }
            rgb.release()

            val broken = runCatching { manager.import(ByteArrayInputStream(zip.copyOf(zip.size / 2))) }
            assertTrue("gói hỏng bị từ chối: $broken", broken.exceptionOrNull() is IllegalArgumentException)
        }
    }
}
