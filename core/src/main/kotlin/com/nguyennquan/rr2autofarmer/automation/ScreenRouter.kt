package com.nguyennquan.rr2autofarmer.automation

import com.nguyennquan.rr2autofarmer.vision.ScreenKind

/** Màn hình bình thường nào ứng với trạng thái nào. `null` nghĩa là phải xử lý như sự cố. */
object ScreenRouter {
    fun stateFor(screen: ScreenKind): GameState? = when (screen) {
        ScreenKind.LOADING -> GameState.WAIT_LOADING
        ScreenKind.CONNECTING -> GameState.WAIT_SERVER_CONNECTION
        ScreenKind.DOWNLOADING -> GameState.WAIT_RESOURCE_DOWNLOAD
        ScreenKind.MAIN_MENU -> GameState.MAIN_MENU
        ScreenKind.SEARCHING -> GameState.SEARCH_OPPONENT
        ScreenKind.OPPONENT -> GameState.READ_OPPONENT_STATS
        ScreenKind.BATTLE_LOADING -> GameState.WAIT_BATTLE_LOADING
        ScreenKind.BATTLE -> GameState.IN_BATTLE
        ScreenKind.RESULT_VICTORY, ScreenKind.RESULT_DEFEAT -> GameState.BATTLE_FINISHED
        ScreenKind.REWARD -> GameState.CLAIM_REWARD
        ScreenKind.CHAMBER_OF_FORTUNE -> GameState.OPEN_CHEST
        ScreenKind.ITEM_FOUND -> GameState.COLLECT_ITEMS
        ScreenKind.UNKNOWN, ScreenKind.BLACK, ScreenKind.POPUP, ScreenKind.LOGIN, ScreenKind.CONSENT, ScreenKind.BATTLE_PAUSED, ScreenKind.REVIVE,
        ScreenKind.CHAMBER_TRAP, ScreenKind.LEVEL_UP, ScreenKind.OFFER, ScreenKind.SHOP, ScreenKind.NO_FOOD, ScreenKind.NO_GOLD,
        ScreenKind.OPPONENT_UNAVAILABLE, ScreenKind.NO_OPPONENT, ScreenKind.CONNECTION_LOST, ScreenKind.MAINTENANCE,
        ScreenKind.UPDATE_REQUIRED, ScreenKind.ACCOUNT_BLOCKED, ScreenKind.FORCED_BREAK, ScreenKind.GENERIC_ERROR -> null
    }
}
