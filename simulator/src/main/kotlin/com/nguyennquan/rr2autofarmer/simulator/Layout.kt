package com.nguyennquan.rr2autofarmer.simulator

import android.graphics.RectF
import com.nguyennquan.rr2autofarmer.core.FrameSize
import com.nguyennquan.rr2autofarmer.core.GameUiScale

enum class Coin(val icon: Int) { GOLD(R.drawable.icon_gold), FOOD(R.drawable.icon_food), GEM(R.drawable.icon_gem), PEARL(R.drawable.icon_pearl) }

class Price(val coin: Coin?, val text: String)

/** Một nút trên màn hình, tọa độ tính bằng đơn vị UI. Nút không có [label] thì vẽ bằng [icon]. */
class Button(val press: Press, val bounds: RectF, val label: String? = null, val price: Price? = null, val icon: Int? = null)

/**
 * Vị trí mọi thứ theo đơn vị UI. Cùng cách co giãn với game: UI giữ cỡ theo chiều cao màn hình, các góc bám vào mép,
 * hộp thoại nằm giữa. Nhờ vậy test chạy được ở nhiều độ phân giải và tỷ lệ.
 */
class Layout(widthPx: Int, heightPx: Int) {
    val pixelsPerUnit = GameUiScale.pixelsPerUnit(FrameSize(widthPx, heightPx))
    val width = widthPx / pixelsPerUnit
    val height = heightPx / pixelsPerUnit
    val centerX = width / 2
    val centerY = height / 2

    private fun box(centerX: Float, centerY: Float, w: Float, h: Float) = RectF(centerX - w / 2, centerY - h / 2, centerX + w / 2, centerY + h / 2)

    val opponentPanel = box(centerX, centerY + 10, 700f, 430f)
    val popup = box(centerX, centerY, 560f, 300f)
    val chamber = box(centerX, centerY + 20, 820f, 500f)

    fun chest(index: Int): RectF = box(chamber.left + 130 + index % 4 * 187, chamber.top + 190 + index / 4 * 170, 130f, 110f)
    fun troopSlot(index: Int): RectF = box(80f + index * 112, height - 70, 96f, 96f)
    fun spellSlot(index: Int): RectF = box(width - 304 + index * 112, height - 70, 96f, 96f)

    private fun left(panel: RectF, w: Float = 230f) = box(panel.left + panel.width() * 0.27f, panel.bottom - 62, w, 88f)
    private fun right(panel: RectF, w: Float = 230f) = box(panel.left + panel.width() * 0.73f, panel.bottom - 62, w, 88f)
    private fun middle(panel: RectF) = box(panel.centerX(), panel.bottom - 62, 250f, 76f)
    private fun corner(panel: RectF) = box(panel.right - 16, panel.top + 16, 49f, 49f)

    fun buttons(scene: Scene): List<Button> = when (scene) {
        Scene.CASTLE -> listOf(
            Button(Press.BATTLE, RectF(width - 185, height - 185, width - 20, height - 20), icon = R.drawable.icon_battle),
            Button(Press.SHOP, RectF(24f, height - 92, 184f, height - 24), "Shop"),
        )
        Scene.SEARCHING -> listOf(Button(Press.CLOSE_OPPONENT, corner(opponentPanel), icon = R.drawable.icon_close))
        Scene.OPPONENT -> listOf(
            Button(Press.NEW_ENEMY, left(opponentPanel), "NEW ENEMY", Price(Coin.GOLD, "${World.SEARCH_PRICE}")),
            Button(Press.ATTACK, right(opponentPanel), "ATTACK!", Price(Coin.FOOD, "${World.ATTACK_PRICE}")),
            Button(Press.CLOSE_OPPONENT, corner(opponentPanel), icon = R.drawable.icon_close),
        )
        Scene.BATTLE -> listOf(Button(Press.PAUSE, RectF(20f, 20f, 100f, 100f), icon = R.drawable.icon_pause))
        Scene.PAUSED -> listOf(Button(Press.RETREAT, left(popup), "RETREAT"), Button(Press.RESUME, right(popup), "CONTINUE"))
        Scene.REVIVE -> listOf(Button(Press.RETREAT, left(popup), "RETREAT"), Button(Press.RESURRECT, right(popup), "RESURRECT", Price(Coin.GEM, "${World.REVIVE_PRICE}")))
        Scene.VICTORY, Scene.DEFEAT -> listOf(Button(Press.CONTINUE, middle(opponentPanel), "CONTINUE"))
        Scene.ITEM -> listOf(Button(Press.KEEP, left(popup), "GET IT"), Button(Press.SELL, right(popup), "SELL", Price(Coin.GOLD, "90")))
        Scene.TRAP -> listOf(Button(Press.GIVE_UP, left(popup), "GIVE UP"), Button(Press.TRY_AGAIN, right(popup), "TRY AGAIN!", Price(Coin.GEM, "${World.RETRY_PRICE}")))
        Scene.CONNECTION_LOST -> listOf(Button(Press.RECONNECT, middle(popup), "Take me back!"))
        Scene.OFFER -> listOf(Button(Press.BUY, middle(popup), "BUY", Price(null, "4,99 €")), Button(Press.CLOSE_OFFER, corner(popup), icon = R.drawable.icon_close))
        else -> emptyList()
    }
}
