package com.nguyennquan.rr2autofarmer.settings

import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/**
 * Con số nào trên màn hình đối thủ được dùng làm "chỉ số phòng thủ (cup)".
 *
 * Bản 12.11.0 chỉ vẽ tổng cup của đối thủ cạnh tên, không có chỉ số phòng thủ riêng. Vì vậy app không tự chọn
 * thay người dùng: còn [UNCONFIRMED] thì chỉ đọc và ghi log, không tấn công thật.
 */
@Serializable
enum class DefenseMetric { UNCONFIRMED, OPPONENT_TROPHIES, TROPHY_GAIN, CUSTOM_REGION }

@Serializable
enum class PerformanceMode(val intervalFactor: Float) { BATTERY_SAVER(2.0f), BALANCED(1.0f), HIGH_PERFORMANCE(0.6f) }

@Serializable
enum class ChestOrder { LEFT_TO_RIGHT, RIGHT_TO_LEFT, CENTER_FIRST, RANDOM }

@Serializable
enum class ItemAction { KEEP, SELL }

@Serializable
data class FarmSettings(
    val minimumDefenseCup: Int = 0,
    val maximumDefenseCup: Int = 500,
    val defenseMetric: DefenseMetric = DefenseMetric.UNCONFIRMED,
    val autoSearchOpponent: Boolean = true,
    val autoBattle: Boolean = true,
    val autoSummonTroops: Boolean = true,
    val autoUseSpells: Boolean = true,
    val autoCollectRewards: Boolean = true,
    val autoOpenFreeChests: Boolean = true,
    val stopOnUnknownScreen: Boolean = true,
    val stopOnLowBattery: Boolean = true,
    val minimumBatteryPercent: Int = 20,
    val maximumConsecutiveLosses: Int = 5,
    val maximumRecognitionRetries: Int = 3,
    val dryRunMode: Boolean = true,

    /** 0 nghĩa là không giới hạn, áp dụng cho các giới hạn bên dưới. */
    val maximumBattles: Int = 0,
    val maximumRuntimeMinutes: Int = 0,
    val pearlGoal: Int = 0,
    val searchGoldLimit: Int = 0,
    val maximumSearchesPerBattle: Int = 30,
    val minimumFood: Int = 0,

    val maximumBattleSeconds: Int = 240,
    val confidenceThreshold: Float = 0.80f,
    val framesRequired: Int = 3,
    /** Bắt buộc hai bộ đọc số (ML Kit và font của game) cùng ra một kết quả thì mới tin. */
    val requireTwoReaders: Boolean = true,
    val captureIntervalMs: Int = 400,
    val performanceMode: PerformanceMode = PerformanceMode.BALANCED,
    val maximumBatteryTemperatureC: Float = 45f,

    val troopPriority: List<Int> = listOf(1, 2, 3),
    val spellOrder: List<Int> = listOf(1, 2, 3),
    /** Ô phép hồi máu (1..3); 0 nghĩa là để app tự nhận ra bằng icon. */
    val healSpellSlot: Int = 0,
    val healBelowPercent: Int = 45,
    val chestOrder: ChestOrder = ChestOrder.LEFT_TO_RIGHT,
    val itemAction: ItemAction = ItemAction.KEEP,

    /** Mở lại game khi nó tự đóng về màn hình chính của máy. Không bao giờ giành màn hình với app khác. */
    val relaunchWhenGameCloses: Boolean = true,
    val saveDiagnosticScreenshots: Boolean = false,
    val overlayOpacityPercent: Int = 85,
) {
    // Khóa cứng theo yêu cầu "tuyệt đối không": không nằm trong constructor nên file nhập vào cũng không bật được.
    val allowPremiumCurrencySpending: Boolean get() = false
    val allowPaidChest: Boolean get() = false
    val allowPaidRevive: Boolean get() = false
    val allowInAppPurchase: Boolean get() = false

    val effectiveCaptureIntervalMs: Long get() = (captureIntervalMs * performanceMode.intervalFactor).toLong()

    /** Đưa mọi giá trị về khoảng an toàn; khoảng cup chỉ có thể hẹp lại, không bao giờ rộng ra. */
    fun sanitized(): FarmSettings {
        val max = maximumDefenseCup.coerceIn(0, MAX_CUP)
        return copy(
            maximumDefenseCup = max,
            minimumDefenseCup = minimumDefenseCup.coerceIn(0, max),
            minimumBatteryPercent = minimumBatteryPercent.coerceIn(5, 100),
            maximumConsecutiveLosses = maximumConsecutiveLosses.coerceIn(1, 100),
            maximumRecognitionRetries = maximumRecognitionRetries.coerceIn(1, 20),
            maximumBattles = maximumBattles.coerceAtLeast(0),
            maximumRuntimeMinutes = maximumRuntimeMinutes.coerceAtLeast(0),
            pearlGoal = pearlGoal.coerceAtLeast(0),
            searchGoldLimit = searchGoldLimit.coerceAtLeast(0),
            maximumSearchesPerBattle = maximumSearchesPerBattle.coerceIn(1, 500),
            minimumFood = minimumFood.coerceAtLeast(0),
            maximumBattleSeconds = maximumBattleSeconds.coerceIn(30, 900),
            confidenceThreshold = if (confidenceThreshold.isNaN()) 0.80f else confidenceThreshold.coerceIn(0.5f, 0.99f),
            framesRequired = framesRequired.coerceIn(2, 10),
            captureIntervalMs = captureIntervalMs.coerceIn(100, 5_000),
            maximumBatteryTemperatureC = maximumBatteryTemperatureC.coerceIn(35f, 50f),
            troopPriority = slotOrder(troopPriority),
            spellOrder = slotOrder(spellOrder),
            healSpellSlot = healSpellSlot.coerceIn(0, SLOTS),
            healBelowPercent = healBelowPercent.coerceIn(5, 95),
            overlayOpacityPercent = overlayOpacityPercent.coerceIn(30, 100),
        )
    }

    private fun slotOrder(order: List<Int>): List<Int> = (order.filter { it in 1..SLOTS } + (1..SLOTS)).distinct()

    companion object {
        const val SLOTS = 3
        private const val MAX_CUP = 99_999
    }
}

object SettingsCodec {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = true; coerceInputValues = true }

    fun encode(settings: FarmSettings): String = json.encodeToString(FarmSettings.serializer(), settings)

    /** @throws IllegalArgumentException khi nội dung không phải cấu hình hợp lệ. */
    fun decode(text: String): FarmSettings = try {
        json.decodeFromString(FarmSettings.serializer(), text).sanitized()
    } catch (e: SerializationException) {
        throw IllegalArgumentException("File cấu hình không hợp lệ", e)
    }

    fun decodeOrDefault(text: String?): FarmSettings =
        if (text == null) FarmSettings() else runCatching { decode(text) }.getOrDefault(FarmSettings())
}
