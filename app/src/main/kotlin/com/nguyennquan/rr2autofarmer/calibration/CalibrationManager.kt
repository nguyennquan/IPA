package com.nguyennquan.rr2autofarmer.calibration

import com.nguyennquan.rr2autofarmer.capture.Pictures
import com.nguyennquan.rr2autofarmer.core.FrameSize
import com.nguyennquan.rr2autofarmer.core.RectPx
import com.nguyennquan.rr2autofarmer.settings.SettingsRepository
import com.nguyennquan.rr2autofarmer.vision.IconTemplate
import com.nguyennquan.rr2autofarmer.vision.UserTemplate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Scalar
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID

/** Profile căn chỉnh, ảnh mẫu và ảnh chụp thử. Tất cả nằm trong thư mục riêng của app. */
class CalibrationManager(root: File, private val settings: SettingsRepository) {
    private val profiles = File(root, "profiles")
    private val answers = File(root, "answers.json")
    private val lock = Mutex()

    private fun folder(id: String) = File(profiles, id)

    fun picture(profile: CalibrationProfile, template: CalibrationTemplate) = File(folder(profile.id), template.file)

    suspend fun all(): List<CalibrationProfile> = io { readAll() }

    suspend fun active(): CalibrationProfile? = settings.activeProfile.first()?.let { id -> io { read(id) } }

    suspend fun create(name: String, frame: FrameSize): CalibrationProfile {
        val profile = CalibrationProfile(newId(), name.trim().ifEmpty { "Máy này" }, frame.width, frame.height)
        save(profile)
        settings.selectProfile(profile.id)
        return profile
    }

    suspend fun save(profile: CalibrationProfile) = io {
        val target = folder(profile.id).apply { mkdirs() }
        // Ghi ra file tạm rồi đổi tên, để mất điện giữa chừng không làm hỏng profile đang có.
        val draft = File(target, "$PROFILE.tmp")
        draft.writeText(CalibrationCodec.encode(profile))
        check(draft.renameTo(File(target, PROFILE))) { "Không lưu được profile ${profile.name}" }
    }

    suspend fun delete(profile: CalibrationProfile) {
        io { folder(profile.id).deleteRecursively() }
        if (settings.activeProfile.first() == profile.id) settings.selectProfile(null)
    }

    /** Cắt [area] của [rgb] thành ảnh mẫu; [replacing] thì thay ảnh cũ. */
    suspend fun addTemplate(profile: CalibrationProfile, region: CalibrationRegion, name: String, rgb: Mat, area: RectPx, replacing: CalibrationTemplate? = null): CalibrationProfile {
        val id = replacing?.id ?: newId()
        val template = CalibrationTemplate(id, name, region, "$id.png", rgb.cols(), rgb.rows())
        io {
            val part = rgb.submat(area.top, area.bottom, area.left, area.right)
            Pictures.save(part, picture(profile, template))
            part.release()
        }
        return profile.copy(templates = profile.templates.filterNot { it.id == id } + template).also { save(it) }
    }

    suspend fun removeTemplate(profile: CalibrationProfile, template: CalibrationTemplate): CalibrationProfile {
        io { picture(profile, template).delete() }
        return profile.copy(templates = profile.templates - template).also { save(it) }
    }

    /** Người gọi giải phóng các ảnh mẫu. */
    suspend fun templates(profile: CalibrationProfile): List<UserTemplate> = io {
        profile.templates.mapNotNull { t ->
            val rgb = Pictures.load(picture(profile, t)) ?: return@mapNotNull null
            val mask = Mat(rgb.rows(), rgb.cols(), CvType.CV_8UC1, Scalar(255.0))
            UserTemplate(t.region, IconTemplate(t.name, rgb, mask), t.frameHeight)
        }
    }

    suspend fun export(profile: CalibrationProfile, out: OutputStream) = io {
        CalibrationArchive.write(profile, { name -> File(folder(profile.id), name).takeIf { it.isFile }?.readBytes() }, out)
    }

    /** @throws IllegalArgumentException khi file không phải gói căn chỉnh hợp lệ. */
    suspend fun import(input: InputStream): CalibrationProfile {
        val archive = io { CalibrationArchive.read(input) }
        val profile = archive.profile.copy(id = newId())
        io {
            val target = folder(profile.id).apply { mkdirs() }
            archive.files.forEach { (name, data) -> File(target, name).writeBytes(data) }
        }
        save(profile)
        settings.selectProfile(profile.id)
        return profile
    }

    /** Đáp án người dùng ghi cho từng ảnh chụp thử, theo tên file. */
    suspend fun answers(): Map<String, ExpectedScreen> = io { readAnswers() }

    suspend fun answer(file: String, expected: ExpectedScreen?) = io {
        lock.withLock {
            val next = readAnswers().let { if (expected == null) it - file else it + (file to expected) }
            answers.parentFile?.mkdirs()
            answers.writeText(json.encodeToString(next))
        }
    }

    private fun readAnswers(): Map<String, ExpectedScreen> = try {
        if (answers.isFile) json.decodeFromString(answers.readText()) else emptyMap()
    } catch (_: SerializationException) {
        emptyMap()
    }

    private fun readAll() = profiles.listFiles { f -> f.isDirectory }.orEmpty().mapNotNull { read(it.name) }.sortedBy { it.name.lowercase() }

    private fun read(id: String): CalibrationProfile? {
        val file = File(folder(id), PROFILE)
        return if (file.isFile) runCatching { CalibrationCodec.decode(file.readText()).copy(id = id) }.getOrNull() else null
    }

    private fun newId() = UUID.randomUUID().toString()

    private suspend fun <T> io(block: suspend () -> T): T = withContext(Dispatchers.IO) { block() }

    private companion object {
        const val PROFILE = "profile.json"
        val json = Json { ignoreUnknownKeys = true; prettyPrint = true }
    }
}
