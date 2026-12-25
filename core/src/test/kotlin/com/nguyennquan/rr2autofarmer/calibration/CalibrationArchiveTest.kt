package com.nguyennquan.rr2autofarmer.calibration

import com.nguyennquan.rr2autofarmer.core.RelativeRect
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class CalibrationArchiveTest {
    private val picture = byteArrayOf(1, 2, 3, 4)
    private val profile = CalibrationProfile("p1", "Máy của tôi", 2400, 1080)
        .withRegion(CalibrationRegion.PEARLS, listOf(RelativeRect(0.1f, 0f, 0.2f, 0.1f)))
        .copy(templates = listOf(CalibrationTemplate("t1", "Nút đánh", CalibrationRegion.ATTACK, "t1.png", 2400, 1080)))

    private fun zip(vararg entries: Pair<String, ByteArray>) = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { z -> entries.forEach { (name, data) -> z.putNextEntry(ZipEntry(name)); z.write(data); z.closeEntry() } }
    }.toByteArray()

    private fun read(data: ByteArray) = CalibrationArchive.read(ByteArrayInputStream(data))
    private fun json(p: CalibrationProfile) = CalibrationCodec.encode(p).toByteArray()

    @Test fun `an exported profile comes back with its pictures`() {
        val out = ByteArrayOutputStream()
        CalibrationArchive.write(profile, { name -> picture.takeIf { name == "t1.png" } }, out)
        val imported = read(out.toByteArray())
        assertEquals(profile, imported.profile)
        assertArrayEquals(picture, imported.files.getValue("t1.png"))
    }

    @Test fun `a template without its picture is dropped`() =
        assertEquals(emptyList<CalibrationTemplate>(), read(zip("profile.json" to json(profile))).profile.templates)

    @Test fun `files outside the profile folder and unknown files are ignored`() {
        val imported = read(zip("profile.json" to json(profile), "../../evil.png" to picture, "/etc/x.png" to picture, "a/b.png" to picture, "t1.png" to picture, "stray.png" to picture))
        assertEquals(setOf("t1.png"), imported.files.keys)
    }

    @Test fun `damaged or oversized archives are refused`() {
        assertThrows(IllegalArgumentException::class.java) { read(byteArrayOf(9, 9, 9)) }
        assertThrows(IllegalArgumentException::class.java) { read(zip("other.txt" to picture)) }
        assertThrows(IllegalArgumentException::class.java) { read(zip("profile.json" to "không phải json".toByteArray())) }
        assertThrows(IllegalArgumentException::class.java) { read(zip("profile.json" to json(profile), "t1.png" to ByteArray(CalibrationArchive.MAX_FILE_BYTES + 1))) }
    }
}
