package com.nguyennquan.rr2autofarmer.assets

import com.nguyennquan.rr2autofarmer.testing.Pictures
import com.nguyennquan.rr2autofarmer.testing.krof
import com.nguyennquan.rr2autofarmer.testing.u16
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfByte
import org.opencv.core.Scalar
import org.opencv.imgcodecs.Imgcodecs
import org.opencv.imgproc.Imgproc
import java.nio.ByteBuffer
import java.nio.ByteOrder

class GameAssetsTest {
    init { Pictures.load() }

    @Test fun `raw texture keeps colours and alpha`() {
        val pixels = byteArrayOf(10, 20, 30, 40, 50, 60, 70, 80)
        val texture = NtxTexture.decode(krof(Triple(0, 4, pixels), Triple(0, 0, u16(44, 20 to 2, 21 to 1))))!!
        assertEquals(2, texture.width); assertEquals(1, texture.height)
        assertArrayEquals(doubleArrayOf(10.0, 20.0, 30.0), texture.rgb.get(0, 0), 0.0)
        assertArrayEquals(doubleArrayOf(80.0), texture.alpha.get(0, 1), 0.0)
        texture.release()
    }

    @Test fun `jpeg texture combines colour and alpha chunks`() {
        val image = Mat(16, 24, CvType.CV_8UC3, Scalar(30.0, 60.0, 200.0)) // BGR: đỏ
        val jpeg = MatOfByte(); Imgcodecs.imencode(".jpg", image, jpeg, Pictures.jpegQuality)
        val alpha = ByteArray(24 * 16) { (it % 256).toByte() }
        val texture = NtxTexture.decode(krof(Triple(257, 2, alpha), Triple(0, 0, jpeg.toArray()), Triple(0, 0, u16(60, 28 to 24, 29 to 16))))!!
        assertTrue("kênh đỏ phải đứng đầu", texture.rgb.get(5, 5)[0] > 180 && texture.rgb.get(5, 5)[2] < 60)
        assertEquals(5.0 * 24 + 7, texture.alpha.get(5, 7)[0], 0.0)
        texture.release()
    }

    @Test fun `damaged or unsupported files give null instead of a wrong picture`() {
        assertNull(NtxTexture.decode(ByteArray(0)))
        assertNull(NtxTexture.decode("KROF".toByteArray()))
        assertNull(NtxTexture.decode(krof(Triple(0, 4, ByteArray(10)), Triple(0, 0, u16(44, 20 to 200, 21 to 100)))))
        assertNull(NtxTexture.decode(krof(Triple(257, 2, ByteArray(24 * 16)), Triple(0, 0, ByteArray(50)), Triple(0, 0, u16(60, 28 to 24, 29 to 16)))))
        val huge = krof(Triple(0, 4, ByteArray(16)), Triple(0, 0, u16(44, 20 to 2, 21 to 2))).also { ByteBuffer.wrap(it).order(ByteOrder.LITTLE_ENDIAN).putInt(16, Int.MAX_VALUE) }
        assertNull(NtxTexture.decode(huge))
    }

    /** Font tối thiểu: một khối ký tự, mỗi chữ số là một ô 10x20 trên trang 0. */
    private fun smallFont(): ByteArray {
        val map = 64; val pages = map + 512; val glyphs = pages + 512
        val data = ByteBuffer.allocate(glyphs + 10 * 18).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until 256) data.putShort(map + 2 * i, if (i in 48..57) (i - 48).toShort() else -1)
        for (i in 0 until 256) data.putShort(pages + 2 * i, if (i == 0) 0 else -1)
        for (d in 0..9) listOf(0, 80, d * 12, d * 12 + 10, 3, 23).forEachIndexed { i, v -> data.putShort(glyphs + 18 * d + 2 * i, v.toShort()) }
        val links = ByteBuffer.allocate(48).order(ByteOrder.LITTLE_ENDIAN)
        listOf(0x08 to map, 0x18 to pages, 0x68 to glyphs).forEach { (at, to) -> links.putInt(0).putInt(at).putInt(to).putInt(0) }
        return krof(Triple(3, 4, data.array()), Triple(0, 0, links.array()), Triple(0, 0, ByteArray(8)))
    }

    @Test fun `font gives the rectangle of each digit`() {
        val font = GameFont.parse(smallFont())!!
        val seven = font.glyph('7')!!
        assertEquals(listOf(84, 3, 94, 23, 0), listOf(seven.left, seven.top, seven.right, seven.bottom, seven.page))
        assertNull(font.glyph('A'))
        assertNull(GameFont.parse(ByteArray(20)))
    }

    @Test fun `real icons and font of the game are readable`() {
        for (name in listOf("button_icon_battle.ntx", "icon_achievements.ntx", "gui_pearl_128_anim000.ntx", "gui_gold_anim0000.ntx", "gui_gem_anim0000.ntx", "bar_food.ntx", "pause_button.ntx", "menu_button_close.ntx")) {
            val texture = NtxTexture.decode(Pictures.realAsset(name))
            assertTrue(name, texture != null && texture.width >= 24 && Core.countNonZero(texture.alpha) > 100)
            texture!!.release()
        }
        val font = GameFont.parse(Pictures.realAsset("font_medium.font"))!!
        val page = NtxTexture.decode(Pictures.realAsset("font_mediumdefaultfont_p00_00.ntx"))!!
        for (digit in '0'..'9') {
            val g = font.glyph(digit)!!
            val cell = page.alpha.submat(g.top, g.bottom, g.left, g.right)
            val ink = Mat(); Imgproc.threshold(cell, ink, 127.0, 255.0, Imgproc.THRESH_BINARY)
            assertTrue("chữ số $digit", Core.countNonZero(ink) > 40 && g.page == 0)
        }
    }
}
