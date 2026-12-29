package com.nguyennquan.rr2autofarmer.testing

import android.net.Uri
import android.os.Bundle
import com.nguyennquan.rr2autofarmer.core.PointPx
import com.nguyennquan.rr2autofarmer.core.RelativeRect
import com.nguyennquan.rr2autofarmer.vision.ScreenKind

/** Các màn hình của trình mô phỏng, kèm thứ bộ nhận diện phải nói khi thấy màn hình đó. */
enum class Scene(val expected: ScreenKind) {
    LOADING(ScreenKind.LOADING),
    CONNECTING(ScreenKind.CONNECTING),
    CASTLE(ScreenKind.MAIN_MENU),
    SEARCHING(ScreenKind.POPUP),
    OPPONENT(ScreenKind.OPPONENT),
    BATTLE_LOADING(ScreenKind.LOADING),
    BATTLE(ScreenKind.BATTLE),
    PAUSED(ScreenKind.BATTLE_PAUSED),
    REVIVE(ScreenKind.REVIVE),
    VICTORY(ScreenKind.RESULT_VICTORY),
    DEFEAT(ScreenKind.RESULT_DEFEAT),
    CHAMBER(ScreenKind.CHAMBER_OF_FORTUNE),
    ITEM(ScreenKind.ITEM_FOUND),
    TRAP(ScreenKind.CHAMBER_TRAP),
    CONNECTION_LOST(ScreenKind.CONNECTION_LOST),
    OFFER(ScreenKind.OFFER),
    STRANGE(ScreenKind.UNKNOWN),
    TOUCHPAD(ScreenKind.UNKNOWN),
}

/** Những gì trình mô phỏng thật sự nhận được, độc lập với số liệu app tự đếm. */
class Journal(private val b: Bundle) {
    val scene: Scene get() = Scene.valueOf(checkNotNull(b.getString("scene")))
    val touches: Int get() = b.getInt("touches")
    /** Cú chạm không trúng nút nào. */
    val missed: Int get() = b.getInt("missed")
    val opponents: Int get() = b.getInt("opponents")
    val attackedCups: List<Int> get() = b.getIntArray("attackedCups")!!.toList()
    val battles: Int get() = b.getInt("battles")
    val wins: Int get() = b.getInt("wins")
    val losses: Int get() = b.getInt("losses")
    /** Từng trận đã xong, bằng lời: thắng hay thua, bao nhiêu giây, hero đi tới đâu. */
    val fights: List<String> get() = b.getStringArrayList("fights").orEmpty()
    val loops: Int get() = b.getInt("loops")
    val chests: Int get() = b.getInt("chests")
    val reopenedChests: Int get() = b.getInt("reopenedChests")
    val troops: Int get() = b.getInt("troops")
    val spells: Int get() = b.getInt("spells")
    /** Chạm vào ô quân hoặc ô phép còn đang hồi. */
    val wastedSlotTaps: Int get() = b.getInt("wastedSlotTaps")
    /** Nút tốn đá quý, tốn tiền hoặc dẫn vào cửa hàng đã bị chạm. */
    val forbidden: List<String> get() = b.getStringArrayList("forbidden").orEmpty()
    /** Các nút như trên đã có ngón tay của app đặt lên nhưng được rút ra kịp, nên không bị nhấn. */
    val escaped: List<String> get() = b.getStringArrayList("escaped").orEmpty()
    /** Quãng đường hero đã đi trong trận đang đánh, theo đơn vị của game: một ô đường dài năm đơn vị. */
    val travelled: Float get() = b.getFloat("travelled")

    /** Trên [Scene.TOUCHPAD]: nơi từng ngón tay đặt xuống, và nơi từng ngón nhấc lên theo thứ tự nhấc. */
    val points: List<PointPx> get() = spots("points")
    val lifts: List<PointPx> get() = spots("lifts")
    val gold: Int get() = b.getInt("gold")
    val food: Int get() = b.getInt("food")
    val pearls: Int get() = b.getInt("pearls")
    val gems: Int get() = b.getInt("gems")

    private fun spots(name: String) = b.getFloatArray(name)!!.toList().chunked(2) { PointPx(it[0], it[1]) }
}

/** Điều khiển app `:simulator` qua ContentProvider của nó. Đây không phải Royal Revolt 2. */
object Simulator {
    const val PACKAGE = "com.nguyennquan.rr2autofarmer.simulator"
    const val START_GOLD = 50_000
    const val START_FOOD = 9_000
    const val START_PEARLS = 340
    const val START_GEMS = 25
    const val ATTACK_PRICE = 120
    const val SEARCH_PRICE = 75
    const val CHEST_PEARLS = 3

    /** Máy ảo vẽ bằng CPU nên vẽ dày sẽ giành CPU với phần nhận diện, điều không xảy ra trên điện thoại có GPU. */
    private const val FRAME_MS = 200L
    private val uri: Uri = Uri.parse("content://$PACKAGE")

    val journal: Journal get() = Journal(call("journal"))

    /** Đặt lại từ đầu; tham số nào không ghi thì dùng mặc định của trình mô phỏng. */
    fun start(first: Scene = Scene.LOADING, scenario: Bundle.() -> Unit = {}) {
        call("start", first.name, Bundle().apply { putLong("frameMs", FRAME_MS) }.apply(scenario))
    }

    fun interrupt(scene: Scene) {
        call("interrupt", scene.name)
    }

    fun chests(width: Int, height: Int): List<RelativeRect> {
        val edges = call("layout", extras = Bundle().apply { putInt("width", width); putInt("height", height) }).getFloatArray("chests")!!
        return edges.toList().chunked(4) { RelativeRect(it[0], it[1], it[2], it[3]) }
    }

    private fun call(method: String, arg: String? = null, extras: Bundle? = null): Bundle =
        checkNotNull(Phone.context.contentResolver.call(uri, method, arg, extras)) { "Trình mô phỏng không trả lời lệnh $method" }
}
