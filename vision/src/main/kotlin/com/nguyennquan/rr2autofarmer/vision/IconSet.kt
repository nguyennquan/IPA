package com.nguyennquan.rr2autofarmer.vision

import com.nguyennquan.rr2autofarmer.calibration.CalibrationRegion
import com.nguyennquan.rr2autofarmer.core.GameUiScale
import com.nguyennquan.rr2autofarmer.core.RectPx
import kotlin.math.abs

/** Mọi ảnh mẫu lấy từ bản game đang cài trên máy. Khung nút dùng để tìm ô quân và ô phép, icon phép để nhận ra phép hồi máu. */
class IconSet(
    val icons: Map<IconId, IconTemplate>,
    val troopFrames: List<IconTemplate> = emptyList(),
    val spellFrames: List<IconTemplate> = emptyList(),
    val spells: Map<String, IconTemplate> = emptyMap(),
) {
    fun release() = (icons.values + troopFrames + spellFrames + spells.values).forEach { it.release() }

    companion object {
        const val HEAL = "heal"
    }
}

/** Ảnh mẫu người dùng tự cắt ở màn hình calibration, kèm chiều cao khung hình lúc cắt. */
class UserTemplate(val region: CalibrationRegion, val icon: IconTemplate, val frameHeight: Int)

/**
 * Nơi game vẽ icon tiền. [sizes] là các cỡ game dùng ở đó so với cỡ trên nút, đọc được từ mã của bản 12.11.0.
 * Cỡ học thêm được ở nơi này không áp dụng cho nơi kia.
 */
internal enum class MoneyPlace(val sizes: List<Float>) {
    /** Trên nút có giá; nút thu gọn vẽ nhỏ hơn. */
    PRICE(listOf(1f, 0.8f)),

    /** Trên thanh tài nguyên ở lâu đài; riêng thức ăn vẽ nhỏ hơn các loại khác một chút. */
    BALANCE(listOf(2f, 1.8f)),
}

/**
 * Tìm icon đúng vùng và đúng cỡ.
 *
 * Trước hết chỉ so ở những cỡ đã biết. Phần lớn icon vắng mặt trên màn hình đang xem, vì vậy khi không thấy thì
 * vài lượt nhìn mới dò lại mọi cỡ một lần, phòng khi game vẽ khác đi.
 */
internal class IconFinder(private val icons: IconSet, private val matcher: IconSearch = TemplateMatcher) {
    /** Các cỡ đã biết của một icon hoặc của tiền ở một nơi, so với cỡ gốc; cỡ vừa gặp đứng đầu. */
    private class Sizes(var known: List<Float>) {
        val every = EVERY_SIZE.map { it * known.first() }
        private var lastFull: Long? = null

        fun learn(size: Float) {
            known = (listOf(size) + known.filter { abs(it / size - 1) > SAME_SIZE }).take(MAX_SIZES)
        }

        /** Các vùng khác nhau trong cùng một khung hình được dò cùng lượt, nếu không vùng xét sau sẽ mãi không tới lượt. */
        fun mayTryAll(look: Long): Boolean {
            val last = lastFull
            if (last != null && look > last && look - last < FULL_EVERY) return false
            lastFull = look
            return true
        }
    }

    private val learnt = HashMap<Any, Sizes>()

    /** Điểm cao nhất từng thấy của mỗi icon: khớp gần bằng thế rồi thì không cần dò cỡ kỹ hơn. */
    private val best = HashMap<IconId, Float>()

    private fun sizesOf(id: IconId) = learnt.getOrPut(id) { Sizes(if (id == IconId.TROPHY) TROPHY_SIZES else listOf(1f)) }
    private fun sizesAt(place: MoneyPlace) = learnt.getOrPut(place) { Sizes(place.sizes) }

    /** Icon đang bị phủ tối nghĩa là nằm sau một hộp thoại nên không được tính. */
    fun find(frame: Frame, id: IconId, zone: RectPx, minScore: Float = MIN_SCORE, minBrightness: Float = MIN_BRIGHTNESS): IconMatch? =
        findAll(frame, id, zone, limit = 1, minScore = minScore, minBrightness = minBrightness).firstOrNull()

    /** Nhiều nhất [limit] icon. Thấy ít hơn [expected] thì có thể còn icon ở cỡ khác nên sẽ dò thêm. */
    fun findAll(frame: Frame, id: IconId, zone: RectPx, limit: Int, expected: Int = 1, minScore: Float = MIN_SCORE, minBrightness: Float = MIN_BRIGHTNESS): List<IconMatch> {
        val sizes = sizesOf(id)
        fun at(some: List<Float>) = search(frame, id, zone, some, limit, minScore, minBrightness)
        val quick = at(sizes.known)
        val hits = if (quick.size < expected && sizes.mayTryAll(frame.id)) at(sizes.every).takeIf { it.size > quick.size } ?: quick else quick
        hits.asReversed().forEach { sizes.learn(it.sizeOf(frame, id)) }
        return hits
    }

    private fun search(frame: Frame, id: IconId, zone: RectPx, sizes: List<Float>, limit: Int, minScore: Float, minBrightness: Float): List<IconMatch> {
        val icon = icons.icons[id] ?: return emptyList()
        val base = icon.scaleFor(GameUiScale.pixelsPerUnit(frame.size))
        val goodEnough = best[id]?.minus(NEARLY) ?: 1f
        return matcher.findAll(frame.rgb, icon, zone, sizes.map { it * base }, minScore, limit, goodEnough)
            .filter { it.brightness >= minBrightness && !frame.covers(it.bounds) }
            .onEach { best.merge(id, it.score, ::maxOf) }
    }

    private fun IconMatch.sizeOf(frame: Frame, id: IconId) = scale / icons.icons.getValue(id).scaleFor(GameUiScale.pixelsPerUnit(frame.size))

    /** Icon tiền tệ khớp nhất trong [zone]; hai loại quá sát điểm nhau thì coi như không biết. */
    fun currencyIn(frame: Frame, zone: RectPx, place: MoneyPlace, among: Collection<IconId> = CURRENCIES): Pair<IconId, IconMatch>? {
        val sizes = sizesAt(place)
        fun ranked(some: List<Float>) = among.mapNotNull { id -> search(frame, id, zone, some, 1, MIN_MONEY_SCORE, 0f).firstOrNull()?.let { id to it } }.sortedByDescending { it.second.score }
        val found = ranked(sizes.known).ifEmpty { if (sizes.mayTryAll(frame.id)) ranked(sizes.every) else emptyList() }
        val best = found.firstOrNull() ?: return null
        sizes.learn(best.second.sizeOf(frame, best.first))
        val rival = found.getOrNull(1)
        return best.takeIf { rival == null || best.second.score - rival.second.score >= CURRENCY_MARGIN }
    }

    companion object {
        const val MIN_SCORE = 0.76f
        const val MIN_BRIGHTNESS = 0.70f

        // Icon tiền chuyển động nên khớp kém hơn icon tĩnh. Đo trên hình thật của game: đúng loại từ 0,73; mọi hình khác không quá 0,66.
        private const val MIN_MONEY_SCORE = 0.68f
        private const val CURRENCY_MARGIN = 0.04f
        private const val NEARLY = 0.01f
        private const val SAME_SIZE = 0.04f
        private const val MAX_SIZES = 3
        private const val FULL_EVERY = 4
        private val TROPHY_SIZES = listOf(1f, 0.9f)
        private val CURRENCIES = listOf(IconId.GEM, IconId.GOLD, IconId.FOOD, IconId.PEARL)
        private val EVERY_SIZE = listOf(0.56f, 0.64f, 0.74f, 0.85f, 0.98f, 1.12f, 1.29f, 1.48f)
    }
}
