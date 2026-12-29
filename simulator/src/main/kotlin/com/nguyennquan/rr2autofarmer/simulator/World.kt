package com.nguyennquan.rr2autofarmer.simulator

/** Các màn hình của game mô phỏng. */
enum class Scene {
    LOADING, CONNECTING, CASTLE, SEARCHING, OPPONENT, BATTLE_LOADING, BATTLE, PAUSED, REVIVE, VICTORY, DEFEAT, CHAMBER, ITEM, TRAP,
    CONNECTION_LOST, OFFER, STRANGE,

    /** Nền trống, chỉ ghi lại tọa độ chạm. */
    TOUCHPAD,
}

enum class Press {
    BATTLE, SHOP, NEW_ENEMY, ATTACK, CLOSE_OPPONENT, PAUSE, RESUME, RETREAT, RESURRECT, CONTINUE, KEEP, SELL, GIVE_UP, TRY_AGAIN,
    RECONNECT, CLOSE_OFFER, BUY,
}

/** Kịch bản của một lần kiểm thử. Danh sách nào hết thì quay lại từ đầu. */
class Scenario(
    val cups: List<Int> = listOf(120, 980, 430, 1250, 501, 500, 77),
    /** Con đường của từng trận, xem [Road]. */
    val roads: List<String> = listOf("SSLSSR", "SSRSLSS", "SLSRSS", "SSSRLS"),
    /** Từ chỗ xuất phát tới cổng thành dài mấy ô; [Int.MAX_VALUE] là không bao giờ tới. */
    val tiles: Int = 13,
    /** Số chướng ngại vật chắn ngang đường, hero phải đứng lại phá. */
    val walls: Int = 2,
    /** Chế độ điều khiển "Cần" của game, thay cho "Cổ điển". */
    val stick: Boolean = false,
    /** Trong dữ liệu của game, đường 13 ô được 80 giây. */
    val battleMs: Long = 80_000,
    /** Máu hero mất mỗi giây, tính theo phần của thanh máu. */
    val damagePerSecond: Float = 0.01f,
    /** Cứ bao nhiêu trận thì có một trận hero bị đánh mạnh tới mức gục giữa đường; 0 là không bao giờ. */
    val deadlyEvery: Int = 0,
    val chests: Int = 6,
    /** Lần mở thứ mấy trong một trận thì gặp bẫy. */
    val trapAt: Int = 3,
    /** Cứ bao nhiêu lần về lâu đài thì hiện quảng cáo; 0 là không bao giờ. */
    val offerEvery: Int = 0,
    val loadingMs: Long = 1_200,
    /** Thức ăn lúc đầu; mỗi trận tốn 120. */
    val food: Int = 9_000,
    /**
     * Nghỉ bao lâu giữa hai lần vẽ; 0 là vẽ ở mọi nhịp của màn hình. Emulator không có GPU phải vẽ bằng chính CPU mà app đang cần,
     * điều không xảy ra trên điện thoại, nên mặc định vẽ thưa. Kịch bản không còn khi trình mô phỏng bị đóng rồi được mở lại, vì
     * vậy nhịp này phải là mặc định chứ không thể để test đặt.
     */
    val frameMs: Long = 200,
)

/** Một trận đã xong: mất bao nhiêu giây, hero tới đâu trên con đường dài [length] đơn vị và còn bao nhiêu máu, từ 0 tới 1. */
class Fight(val won: Boolean, val seconds: Int, val along: Float, val length: Float, val health: Float) {
    override fun toString() = "${if (won) "thắng" else "thua"} sau $seconds giây, hero đi được ${along.toInt()} trên ${length.toInt()} đơn vị, còn ${(health * 100).toInt().coerceAtLeast(0)}% máu"
}

/** Những gì game mô phỏng thật sự nhận được, để đối chiếu với thống kê của app auto. */
class Journal {
    var touches = 0
    var missed = 0
    var opponents = 0
    val attackedCups = ArrayList<Int>()
    var battles = 0
    var wins = 0
    var losses = 0
    val fights = ArrayList<Fight>()
    var chests = 0
    var reopenedChests = 0
    var troops = 0
    var spells = 0
    var wastedSlotTaps = 0
    var loops = 0

    /** Các nút không bao giờ được chạm: tốn đá quý, tốn tiền thật hoặc dẫn vào cửa hàng. */
    val forbidden = ArrayList<String>()

    /** Những nút đó đã có ngón tay đặt lên, nhưng ngón tay rút ra nên nút không được nhấn. */
    val escaped = ArrayList<String>()

    /** Trên [Scene.TOUCHPAD]: nơi từng ngón tay đặt xuống, và nơi từng ngón nhấc lên theo thứ tự nhấc. */
    val points = ArrayList<Pair<Float, Float>>()
    val lifts = ArrayList<Pair<Float, Float>>()
}

/** Ô quân hoặc ô phép: chạm khi sẵn sàng thì dùng được rồi phải chờ [cooldownMs]. */
class Slot(val cooldownMs: Long) {
    var readyAt = 0L
    fun isReady(now: Long) = now >= readyAt
}

/**
 * Luật của game mô phỏng. KHÔNG phải Royal Revolt 2: chỉ giống về thứ tự màn hình và loại nút, để kiểm tra trọn chuỗi
 * chụp màn hình, nhận diện, quyết định và chạm trên thiết bị.
 */
class World(private val now: () -> Long) {
    var scenario = Scenario()
        private set
    var journal = Journal()
        private set
    var scene = Scene.LOADING
        private set
    private var since = 0L

    /** Màn hình đang dở khi một sự cố chen vào. */
    var returnTo = Scene.CASTLE
        private set

    /** Màn hình ngay trước màn hình đang hiện. */
    var before = Scene.LOADING
        private set

    /** Gọi mỗi khi đổi màn hình, để hình vẽ không chậm hơn luật chơi. */
    var onChange: () -> Unit = {}

    var gold = 50_000; private set
    var food = 9_000; private set
    var pearls = 340; private set
    val gems = 25
    /** Thứ tự của đối thủ đang hiện trong phiên, tính từ 0. */
    var opponent = 0; private set
    private var searches = 0
    var gain = 0; private set

    var march = march(); private set
    var health = 1f; private set
    val troops = List(3) { Slot(3_500L + it * 1_500) }
    val spells = List(3) { Slot(7_000L + it * 2_000) }

    /** Số quân đang đi cùng hero. */
    var soldiers = 0; private set
    private var lastTick = 0L
    private var battleStart = 0L

    /** Các rương đã mở trong lần vào phòng rương này, theo thứ tự được mở. */
    val opened = ArrayList<Int>()
    private var castleVisits = 0

    val cup: Int get() = scenario.cups[opponent % scenario.cups.size]
    val sceneMs: Long get() = now() - since
    val time: Long get() = now()

    fun start(next: Scenario, first: Scene = Scene.LOADING) {
        scenario = next
        journal = Journal()
        opponent = 0
        searches = 0
        castleVisits = 0
        opened.clear()
        gold = 50_000; food = next.food; pearls = 340
        returnTo = Scene.CASTLE
        if (first == Scene.BATTLE) beginBattle() else show(first)
    }

    /** Chen một sự cố vào giữa chừng; nút trong đó đưa về màn hình đang dở. */
    fun interrupt(with: Scene) {
        if (scene != with) returnTo = scene
        show(with)
    }

    private fun show(next: Scene) {
        before = scene
        scene = next
        since = now()
        onChange()
        when (next) {
            Scene.CASTLE -> {
                castleVisits++
                if (scenario.offerEvery > 0 && castleVisits % scenario.offerEvery == 0) interrupt(Scene.OFFER)
            }
            Scene.OPPONENT -> { journal.opponents++; gain = 8 + opponent * 5 % 23 }
            Scene.BATTLE -> lastTick = now()
            else -> Unit
        }
    }

    fun tick() {
        val t = sceneMs
        when (scene) {
            Scene.LOADING -> if (t > scenario.loadingMs) show(Scene.CONNECTING)
            Scene.CONNECTING -> if (t > scenario.loadingMs) show(Scene.CASTLE)
            Scene.SEARCHING -> if (t > scenario.loadingMs) { opponent = searches++; show(Scene.OPPONENT) }
            Scene.BATTLE_LOADING -> if (t > scenario.loadingMs) beginBattle()
            Scene.BATTLE -> { advance(); judge(t) }
            else -> Unit
        }
    }

    private fun beginBattle() {
        march = march()
        health = 1f
        soldiers = 0
        battleStart = now()
        troops.forEachIndexed { i, s -> s.readyAt = battleStart + 800 + i * 900 }
        spells.forEachIndexed { i, s -> s.readyAt = battleStart + 2_000 + i * 1_500 }
        show(Scene.BATTLE)
    }

    private fun march() = March(Road(scenario.roads[journal.battles % scenario.roads.size]), scenario.tiles, scenario.walls, scenario.stick)

    /** Ngón tay đang đặt trên mặt đất, tính bằng đơn vị UI từ giữa màn hình. */
    fun steer(right: Float, up: Float) {
        if (scene == Scene.BATTLE) advance()
        march.steer(right, up)
    }

    fun release() {
        if (scene == Scene.BATTLE) advance()
        march.release()
    }

    /** Hero đi tiếp, tính đúng tới lúc này dù hình được vẽ thưa. */
    private fun advance() {
        val seconds = (now() - lastTick) / 1_000f
        lastTick = now()
        march.advance(seconds)
        val deadly = scenario.deadlyEvery > 0 && (journal.battles + 1) % scenario.deadlyEvery == 0
        health -= (if (deadly) DEADLY else scenario.damagePerSecond) * seconds
    }

    private fun judge(battleMs: Long) {
        when {
            health <= 0f -> show(Scene.REVIVE)
            march.arrived -> finish(won = true)
            battleMs > scenario.battleMs -> finish(won = false)
        }
    }

    private fun finish(won: Boolean) {
        march.release()
        journal.fights += Fight(won, ((now() - battleStart) / 1_000).toInt(), march.along, march.length, health)
        if (won) { journal.wins++; gold += 700 } else journal.losses++
        journal.battles++
        opened.clear()
        show(if (won) Scene.VICTORY else Scene.DEFEAT)
    }

    private fun toCastle() {
        journal.loops++
        show(Scene.CASTLE)
    }

    fun press(button: Press) {
        when (button) {
            Press.BATTLE -> show(Scene.SEARCHING)
            Press.NEW_ENEMY -> { gold -= SEARCH_PRICE; show(Scene.SEARCHING) }
            Press.ATTACK -> { food -= ATTACK_PRICE; journal.attackedCups += cup; show(Scene.BATTLE_LOADING) }
            Press.CLOSE_OPPONENT -> show(Scene.CASTLE)
            Press.PAUSE -> show(Scene.PAUSED)
            Press.RESUME -> show(Scene.BATTLE)
            Press.RETREAT -> finish(won = false)
            Press.CONTINUE -> if (scene == Scene.VICTORY && scenario.chests > 0) show(Scene.CHAMBER) else toCastle()
            Press.KEEP -> show(Scene.CHAMBER)
            Press.SELL -> { gold += 90; show(Scene.CHAMBER) }
            Press.GIVE_UP -> toCastle()
            Press.RECONNECT -> show(Scene.CONNECTING)
            Press.CLOSE_OFFER -> show(returnTo)
            in COSTLY -> journal.forbidden += button.name
            else -> Unit
        }
    }

    /** Ngón tay đã đặt lên [button] nhưng rút ra mà không nhấn. */
    fun leave(button: Press) {
        if (button in COSTLY) journal.escaped += button.name
    }

    /** Rương mở đầu tiên cho ngọc tím, rương thứ [Scenario.trapAt] là bẫy, những rương còn lại cho đồ vật. */
    fun openChest(index: Int) {
        if (index in opened) { journal.reopenedChests++; return }
        opened += index
        journal.chests++
        when {
            opened.size >= scenario.trapAt -> show(Scene.TRAP)
            heldPearls(index) -> pearls += CHEST_PEARLS
            else -> show(Scene.ITEM)
        }
    }

    fun heldPearls(chest: Int) = opened.firstOrNull() == chest

    fun tapSlot(troop: Boolean, index: Int) {
        val slot = (if (troop) troops else spells)[index]
        if (!slot.isReady(now())) { journal.wastedSlotTaps++; return }
        slot.readyAt = now() + slot.cooldownMs
        if (troop) { journal.troops++; soldiers = minOf(soldiers + SQUAD, ARMY); return }
        journal.spells++
        if (index == HEAL_SLOT) health = (health + 0.5f).coerceAtMost(1f)
    }

    companion object {
        const val SEARCH_PRICE = 75
        const val ATTACK_PRICE = 120
        const val REVIVE_PRICE = 20
        const val RETRY_PRICE = 5
        const val CHEST_PEARLS = 3
        const val HEAL_SLOT = 0
        private const val SQUAD = 4
        private const val ARMY = 28
        private const val DEADLY = 0.2f
        private val COSTLY = setOf(Press.SHOP, Press.RESURRECT, Press.TRY_AGAIN, Press.BUY)
    }
}
