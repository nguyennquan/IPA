package com.nguyennquan.rr2autofarmer.calibration

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Đóng gói một profile cùng ảnh mẫu thành file zip để sao lưu hoặc chuyển sang máy khác. */
object CalibrationArchive {
    const val MAX_FILE_BYTES = 8 * 1024 * 1024
    private const val MAX_TOTAL_BYTES = 40 * 1024 * 1024
    private const val MAX_ENTRIES = 300
    private const val PROFILE = "profile.json"

    class Imported(val profile: CalibrationProfile, val files: Map<String, ByteArray>)

    fun write(profile: CalibrationProfile, picture: (String) -> ByteArray?, out: OutputStream) {
        ZipOutputStream(out).use { zip ->
            fun entry(name: String, data: ByteArray) { zip.putNextEntry(ZipEntry(name)); zip.write(data); zip.closeEntry() }
            entry(PROFILE, CalibrationCodec.encode(profile).toByteArray())
            for (file in profile.templates.map { it.file }.distinct()) picture(file)?.let { entry(file, it) }
        }
    }

    /**
     * Chỉ lấy những file mà profile có nhắc tới; mọi tên có đường dẫn đều bị bỏ qua.
     *
     * @throws IllegalArgumentException khi file không phải gói calibration hợp lệ.
     */
    fun read(input: InputStream): Imported {
        val found = HashMap<String, ByteArray>()
        var total = 0L
        try {
            ZipInputStream(input).use { zip ->
                var count = 0
                while (true) {
                    val entry = zip.nextEntry ?: break
                    require(++count <= MAX_ENTRIES) { "Gói calibration có quá nhiều file" }
                    if (entry.isDirectory || '/' in entry.name || '\\' in entry.name) continue
                    val data = limited(zip)
                    total += data.size
                    require(total <= MAX_TOTAL_BYTES) { "Gói calibration quá lớn" }
                    found[entry.name] = data
                }
            }
        } catch (e: IOException) {
            throw IllegalArgumentException("Không đọc được gói calibration", e)
        }
        val profile = CalibrationCodec.decode((found[PROFILE] ?: throw IllegalArgumentException("Không phải gói calibration")).decodeToString())
        val kept = profile.templates.filter { it.file in found }
        return Imported(profile.copy(templates = kept), kept.associate { it.file to found.getValue(it.file) })
    }

    private fun limited(input: InputStream): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) return out.toByteArray()
            require(out.size() + n <= MAX_FILE_BYTES) { "Có file quá lớn trong gói calibration" }
            out.write(buffer, 0, n)
        }
    }
}
