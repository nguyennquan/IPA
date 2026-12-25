package com.nguyennquan.rr2autofarmer.calibration

import com.nguyennquan.rr2autofarmer.core.FrameSize
import com.nguyennquan.rr2autofarmer.core.RectPx
import com.nguyennquan.rr2autofarmer.core.RelativeRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class CalibrationProfileTest {
    private val area = RelativeRect(0.1f, 0.2f, 0.3f, 0.4f)
    private val profile = CalibrationProfile(id = "p1", name = "Máy của tôi", frameWidth = 2400, frameHeight = 1080)

    @Test fun `regions are stored relative to the frame`() {
        val p = profile.withRegion(CalibrationRegion.DEFENSE_CUP, listOf(area))
        assertEquals(listOf(RectPx(128, 144, 384, 288)), p.pixels(CalibrationRegion.DEFENSE_CUP, FrameSize(1280, 720)))
        assertTrue(p.pixels(CalibrationRegion.PEARLS, FrameSize(1280, 720)).isEmpty())
        assertTrue(p.withRegion(CalibrationRegion.DEFENSE_CUP, emptyList()).regions.isEmpty())
    }

    @Test fun `only chests may have several areas`() {
        val two = listOf(area, RelativeRect(0.5f, 0.2f, 0.7f, 0.4f))
        assertEquals(2, profile.withRegion(CalibrationRegion.CHEST, two).regions.getValue(CalibrationRegion.CHEST).size)
        assertEquals(listOf(two.last()), profile.withRegion(CalibrationRegion.ATTACK, two).regions.getValue(CalibrationRegion.ATTACK))
    }

    @Test fun `export and import keep everything`() {
        val p = profile.withRegion(CalibrationRegion.CHEST, listOf(area)).copy(templates = listOf(CalibrationTemplate("t1", "Nút tấn công", CalibrationRegion.ATTACK, "t1.png", 2400, 1080)))
        assertEquals(p, CalibrationCodec.decode(CalibrationCodec.encode(p)))
    }

    @Test fun `broken or hostile files are rejected`() {
        assertThrows(IllegalArgumentException::class.java) { CalibrationCodec.decode("{") }
        val outside = CalibrationCodec.encode(profile.withRegion(CalibrationRegion.ATTACK, listOf(area))).replace("0.3", "3.0")
        assertTrue("vùng ngoài màn hình bị bỏ", CalibrationCodec.decode(outside).regions.isEmpty())
        val escape = CalibrationCodec.encode(profile.copy(templates = listOf(CalibrationTemplate("t1", "x", CalibrationRegion.ATTACK, "../../secret.png", 2400, 1080))))
        assertTrue("đường dẫn thoát ra ngoài thư mục profile bị bỏ", CalibrationCodec.decode(escape).templates.isEmpty())
    }
}
