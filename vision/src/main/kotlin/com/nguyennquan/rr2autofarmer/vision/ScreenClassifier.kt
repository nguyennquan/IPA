package com.nguyennquan.rr2autofarmer.vision

import com.nguyennquan.rr2autofarmer.core.RectPx
import com.nguyennquan.rr2autofarmer.ocr.GameText
import com.nguyennquan.rr2autofarmer.ocr.GameText.*
import com.nguyennquan.rr2autofarmer.ocr.LabelHit

/** Icon của game dùng làm mốc nhận diện. */
enum class IconId { BATTLE, BACK, PAUSE, CLOSE, CROWN, TROPHY, PEARL, GEM, GOLD, FOOD }

data class IconHit(val icon: IconId, val bounds: RectPx, val confidence: Float)

data class ScreenGuess(val screen: ScreenKind, val confidence: Float, val elements: List<DetectedElement>)

/** Quyết định màn hình từ chữ và icon đã thấy. Các luật xét từ trên xuống, luật đầu tiên khớp được chọn. */
object ScreenClassifier {
    private class Rule(
        val screen: ScreenKind,
        val anyOf: Set<GameText> = emptySet(),
        val allOf: Set<GameText> = emptySet(),
        val noneOf: Set<GameText> = emptySet(),
        val icon: IconId? = null,
    )

    private val leaving = setOf(CONTINUE, TAP_TO_CONTINUE, COLLECT, CLAIM)

    private val rules = listOf(
        Rule(ScreenKind.ACCOUNT_BLOCKED, anyOf = setOf(BANNED)),
        Rule(ScreenKind.FORCED_BREAK, anyOf = setOf(GameText.FORCED_BREAK)),
        Rule(ScreenKind.UPDATE_REQUIRED, anyOf = setOf(UPDATE_AVAILABLE)),
        Rule(ScreenKind.MAINTENANCE, anyOf = setOf(GameText.MAINTENANCE), noneOf = setOf(SHOP_MAINTENANCE)),
        Rule(ScreenKind.CONSENT, anyOf = setOf(TERMS, DOWNLOAD_REQUIRED, ENTER_NAME)),
        Rule(ScreenKind.LOGIN, anyOf = setOf(SIGN_IN_CHOICE, SESSION_EXPIRED)),

        Rule(ScreenKind.REVIVE, allOf = setOf(RESURRECT, RETREAT)),
        Rule(ScreenKind.BATTLE_PAUSED, anyOf = setOf(GameText.BATTLE_PAUSED)),
        Rule(ScreenKind.CHAMBER_TRAP, anyOf = setOf(TRAP_MESSAGE, GIVE_UP)),
        Rule(ScreenKind.ITEM_FOUND, anyOf = setOf(NEW_ITEM)),
        Rule(ScreenKind.ITEM_FOUND, allOf = setOf(GET_IT, SELL)),

        Rule(ScreenKind.CONNECTING, anyOf = setOf(RETRYING_IN)),
        Rule(ScreenKind.CONNECTION_LOST, anyOf = setOf(GameText.CONNECTION_LOST, CONNECT_FAILED, OTHER_DEVICE)),
        Rule(ScreenKind.NO_OPPONENT, anyOf = setOf(GameText.NO_OPPONENT)),
        Rule(ScreenKind.OPPONENT_UNAVAILABLE, anyOf = setOf(OPPONENT_ONLINE, TOO_MANY_RAIDS)),
        Rule(ScreenKind.GENERIC_ERROR, anyOf = setOf(ERROR_TRY_AGAIN)),
        Rule(ScreenKind.NO_FOOD, anyOf = setOf(NOT_ENOUGH_FOOD, GET_FOOD)),
        Rule(ScreenKind.NO_FOOD, anyOf = setOf(SILO_TOO_SMALL), noneOf = setOf(ATTACK)),
        Rule(ScreenKind.NO_GOLD, anyOf = setOf(GET_GOLD)),

        Rule(ScreenKind.OPPONENT, allOf = setOf(NEW_ENEMY, ATTACK)),
        Rule(ScreenKind.OPPONENT, allOf = setOf(MAXIMUM_REWARD), anyOf = setOf(NEW_ENEMY, ATTACK)),

        Rule(ScreenKind.RESULT_DEFEAT, anyOf = setOf(DEFEAT)),
        Rule(ScreenKind.RESULT_VICTORY, anyOf = setOf(VICTORY, SIEGE)),
        Rule(ScreenKind.RESULT_VICTORY, anyOf = setOf(RAID), noneOf = setOf(ATTACK)),
        Rule(ScreenKind.RESULT_VICTORY, anyOf = setOf(RAID), icon = IconId.CROWN),

        Rule(ScreenKind.LEVEL_UP, anyOf = setOf(GameText.LEVEL_UP, REWARDS_UNLOCKED)),
        Rule(ScreenKind.OFFER, anyOf = setOf(SPECIAL_OFFER, DAILY_REWARDS, DAILY_GEMS, RATE_GAME)),
        Rule(ScreenKind.SHOP, anyOf = setOf(LIMITED_OFFERS)),
        Rule(ScreenKind.CHAMBER_OF_FORTUNE, anyOf = setOf(CHAMBER_TITLE, CHAMBER_HINT)),

        Rule(ScreenKind.BATTLE, icon = IconId.PAUSE),
        Rule(ScreenKind.DOWNLOADING, anyOf = setOf(GameText.DOWNLOADING)),
        Rule(ScreenKind.CONNECTING, anyOf = setOf(GameText.CONNECTING, RECONNECTING, RECONNECTING_SHORT)),
        Rule(ScreenKind.POPUP, icon = IconId.CLOSE),
        Rule(ScreenKind.MAIN_MENU, icon = IconId.BATTLE),
        Rule(ScreenKind.REWARD, anyOf = leaving),
        Rule(ScreenKind.LOADING, anyOf = setOf(GameText.LOADING)),
    )

    private val commonButtons = mapOf(
        BUY to UiElement.BUY_BUTTON, GET_GEMS to UiElement.BUY_BUTTON, GET_GOLD to UiElement.BUY_BUTTON,
        GET_FOOD to UiElement.GET_FOOD_BUTTON, WATCH_VIDEO to UiElement.WATCH_VIDEO_BUTTON, YES to UiElement.YES_BUTTON,
        RESURRECT to UiElement.RESURRECT_BUTTON,
        NO to UiElement.NO_BUTTON, CANCEL to UiElement.CANCEL_BUTTON, CLOSE to UiElement.CLOSE_BUTTON, BACK to UiElement.BACK_BUTTON, OK to UiElement.OK_BUTTON, TAKE_ME_BACK to UiElement.OK_BUTTON,
        CONTINUE to UiElement.CONTINUE_BUTTON, TAP_TO_CONTINUE to UiElement.TAP_TO_CONTINUE, COLLECT to UiElement.COLLECT_BUTTON, CLAIM to UiElement.CLAIM_BUTTON,
        MELT_DOWN to UiElement.MELT_BUTTON,
    )

    /** Nút chỉ có nghĩa trên đúng một loại màn hình; ghi đè bảng chung. */
    private val screenButtons = mapOf(
        ScreenKind.OPPONENT to mapOf(NEW_ENEMY to UiElement.NEXT_OPPONENT_BUTTON, ATTACK to UiElement.ATTACK_BUTTON),
        ScreenKind.CHAMBER_TRAP to mapOf(GIVE_UP to UiElement.GIVE_UP_BUTTON, TRY_AGAIN to UiElement.TRY_AGAIN_FOR_GEMS_BUTTON),
        ScreenKind.REVIVE to mapOf(RETREAT to UiElement.RETREAT_BUTTON),
        ScreenKind.BATTLE_PAUSED to mapOf(RETREAT to UiElement.RETREAT_BUTTON, CONTINUE to UiElement.RESUME_BUTTON),
        ScreenKind.ITEM_FOUND to mapOf(GET_IT to UiElement.KEEP_BUTTON, SELL to UiElement.SELL_BUTTON),
        ScreenKind.CONNECTION_LOST to mapOf(RETRY to UiElement.RETRY_BUTTON, TAKE_ME_BACK to UiElement.RETRY_BUTTON),
        ScreenKind.GENERIC_ERROR to mapOf(RETRY to UiElement.RETRY_BUTTON),
    )

    private val iconButtons = mapOf(
        IconId.BATTLE to UiElement.BATTLE_BUTTON, IconId.BACK to UiElement.BACK_BUTTON,
        IconId.PAUSE to UiElement.PAUSE_BUTTON, IconId.CLOSE to UiElement.CLOSE_BUTTON,
    )

    fun classify(labels: List<LabelHit>, icons: List<IconHit>): ScreenGuess {
        val text = labels.groupBy { it.text }.mapValues { (_, hits) -> hits.maxOf { it.confidence } }
        val icon = icons.groupBy { it.icon }.mapValues { (_, hits) -> hits.maxOf { it.confidence } }
        for (rule in rules) {
            val confidence = rule.confidence(text, icon) ?: continue
            return ScreenGuess(rule.screen, confidence, elements(rule.screen, labels, icons))
        }
        return ScreenGuess(ScreenKind.UNKNOWN, 0f, elements(ScreenKind.UNKNOWN, labels, icons))
    }

    private fun Rule.confidence(text: Map<GameText, Float>, icons: Map<IconId, Float>): Float? {
        if (noneOf.any { it in text }) return null
        val evidence = ArrayList<Float>()
        allOf.forEach { evidence += text[it] ?: return null }
        if (anyOf.isNotEmpty()) evidence += anyOf.mapNotNull { text[it] }.maxOrNull() ?: return null
        if (icon != null) evidence += icons[icon] ?: return null
        return evidence.min()
    }

    private fun elements(screen: ScreenKind, labels: List<LabelHit>, icons: List<IconHit>): List<DetectedElement> {
        val own = screenButtons[screen].orEmpty()
        return labels.mapNotNull { hit -> (own[hit.text] ?: commonButtons[hit.text])?.let { DetectedElement(it, hit.bounds, hit.confidence) } } +
            icons.mapNotNull { hit -> iconButtons[hit.icon]?.let { DetectedElement(it, hit.bounds, hit.confidence) } }
    }
}
