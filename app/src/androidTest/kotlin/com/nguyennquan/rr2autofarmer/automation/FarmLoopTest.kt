package com.nguyennquan.rr2autofarmer.automation

import android.os.SystemClock
import com.nguyennquan.rr2autofarmer.database.LogRecord
import com.nguyennquan.rr2autofarmer.testing.Evidence
import com.nguyennquan.rr2autofarmer.testing.FarmRig
import com.nguyennquan.rr2autofarmer.testing.Phone
import com.nguyennquan.rr2autofarmer.testing.Scene
import com.nguyennquan.rr2autofarmer.testing.Simulator
import com.nguyennquan.rr2autofarmer.testing.await
import com.nguyennquan.rr2autofarmer.testing.awaitTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** Vòng farm trọn vẹn trên trình mô phỏng, đối chiếu số liệu của app với những gì màn hình thật sự nhận được. */
class FarmLoopTest {
    @get:Rule val rig = FarmRig()

    @After fun restore() = Phone.restoreDisplay()

    @Test fun farmsManyBattlesWithoutHelp() {
        val wanted = Phone.argument("battles")?.toInt() ?: 12
        val from = rig.app.now()
        rig.playForReal { copy(maximumBattles = wanted, maximumConsecutiveLosses = 100) }
        // Trận cuối phải là trận thắng: chỉ khi về thẳng từ phòng rương thì cửa sổ nổi mới có thể đang nằm trên số ngọc tím.
        Simulator.start(Scene.LOADING) { putInt("offerEvery", 5); putInt("deadlyEvery", DEADLY_EVERY) }
        rig.markChests()
        val started = SystemClock.elapsedRealtime()
        rig.start()
        // Một vòng dài nhất: trận 80 giây, sáu rương mỗi rương 6 giây, ba đối thủ mỗi người 8 giây, tải và kết quả 15 giây.
        awaitTrue("đánh đủ $wanted trận", wanted * 155) { rig.ui.engine.state in GameState.RESTING }

        val seen = Simulator.journal; val told = rig.ui.stats; val minutes = (SystemClock.elapsedRealtime() - started) / 60_000.0
        Evidence.write(
            "vong-farm.txt",
            """
            Kết thúc: ${rig.ui.engine.cause} ${rig.ui.engine.message}
            Thời gian: ${"%.1f".format(minutes)} phút, trung bình mỗi vòng ${told.averageLoopSeconds?.let { "%.1f".format(it) }} giây
            Trận: ${seen.battles} (thắng ${seen.wins}, thua ${seen.losses}), vòng khép kín ${seen.loops}, app đếm ${told.loops}
            Đối thủ: đã hiện ${seen.opponents}, app đếm ${told.searched}, bỏ qua ${told.skipped}; cup đã đánh ${seen.attackedCups}
            Rương: ${seen.chests}, app đếm ${told.chestsOpened}, chạm lại rương đã mở ${seen.reopenedChests}
            Ngọc tím: ${Simulator.START_PEARLS} thành ${seen.pearls}, app đọc ${told.initialPearls} thành ${told.currentPearls}, kiếm được ${told.earnedPearls}
            Vàng app đếm đã dùng: ${told.goldSpent}; thức ăn: ${told.foodSpent} (thật ${Simulator.START_FOOD - seen.food})
            Quân đã gọi ${seen.troops}, phép đã dùng ${seen.spells}, chạm ô đang hồi ${seen.wastedSlotTaps}
            Tổng cú chạm ${seen.touches}, chạm trượt ${seen.missed}, nút bị cấm ${seen.forbidden}, rút tay kịp ${seen.escaped}
            Lỗi nhận diện ${told.recognitionErrors}, khôi phục ${told.recoveries}, thao tác bị chặn ${told.blockedActions}
            """.trimIndent(),
        )
        Evidence.write("doi-thu.txt", opponentsSince(from))
        Evidence.write("tran-dau.txt", battlesSince(from, seen.fights))
        assertEquals(HaltCause.BATTLE_LIMIT, rig.ui.engine.cause)
        assertEquals("không được chạm nút tốn tiền", emptyList<String>(), seen.forbidden)
        assertTrue("chỉ đánh đối thủ 0 đến 500: ${seen.attackedCups}", seen.attackedCups.all { it in 0..500 })
        assertEquals("không mở lại rương", 0, seen.reopenedChests)
        assertEquals(wanted, seen.battles)
        assertEquals("trận nào hero không bị đánh gục thì phải tới được cổng thành", wanted - wanted / DEADLY_EVERY, seen.wins)
        assertEquals("số trận", seen.battles, told.battles); assertEquals("số trận thắng", seen.wins, told.wins); assertEquals("số trận thua", seen.losses, told.losses); assertEquals("số vòng", seen.loops, told.loops)
        assertEquals("số đối thủ", seen.opponents, told.searched); assertEquals("số rương", seen.chests, told.chestsOpened)
        assertEquals("rương mở đầu tiên sau mỗi trận thắng cho ngọc tím", Simulator.START_PEARLS + seen.wins * Simulator.CHEST_PEARLS, seen.pearls)
        assertEquals("ngọc tím hiện tại", seen.pearls, told.currentPearls); assertEquals("ngọc tím kiếm được", seen.pearls - Simulator.START_PEARLS, told.earnedPearls)
        assertEquals("thức ăn đã dùng", (Simulator.START_FOOD - seen.food).toLong(), told.foodSpent)
        assertEquals("vàng tìm đối thủ", (seen.opponents - seen.battles).toLong() * Simulator.SEARCH_PRICE, told.goldSpent)
        assertEquals("đá quý còn nguyên", Simulator.START_GEMS, seen.gems)

        val saved = await("phiên được lưu", 15) { runBlocking { rig.app.history.latest(1).first() }.firstOrNull()?.takeIf { it.battles == told.battles && it.ending != "Đang chạy" } }
        assertEquals(told.earnedPearls, saved.earnedPearls)
    }

    private fun logSince(from: Long) = runBlocking { rig.app.log.latest(10_000).first() }.reversed().filter { it.timeMs >= from }

    /** Từng đối thủ đã được thấy, đọc và quyết định ra sao, theo nhật ký của app. */
    private fun opponentsSince(from: Long): String = logSince(from)
        .filter { OPPONENT_STEPS.any { step -> step in it.message } }
        .joinToString("\n") { "${(it.timeMs - from) / 1_000}s ${it.message.substringAfter(": ")}" }

    /** Từng trận theo trình mô phỏng, kèm số nhịp của app. Trận hero còn sống mà không tới được cổng thì ghi rõ từng nhịp. */
    private fun battlesSince(from: Long, fights: List<String>): String {
        val battles = ArrayList<ArrayList<LogRecord>>()
        for (line in logSince(from)) {
            if (BATTLE_START.matches(line.message)) battles += ArrayList<LogRecord>()
            battles.lastOrNull()?.add(line)
        }
        return fights.withIndex().joinToString("\n") { (i, fight) ->
            val battle = battles.getOrNull(i).orEmpty()
            val steps = battle.filter { it.message.startsWith(STEP) }
            val late = fight.startsWith("thua") && "còn 0% máu" !in fight
            "Trận ${i + 1}: $fight; app ${steps.size} nhịp, đi vòng ${battle.count { "đi vòng" in it.message }} lần" +
                if (late) steps.joinToString("") { "\n  ${(it.timeMs - battle.first().timeMs) / 1_000}s ${it.message.removePrefix(STEP)}" } else ""
        }
    }

    /**
     * Trên màn hình 16:9, hộp hồi sinh tốn đá quý mở ra ngay trên ô quân thứ ba, đúng lúc app đang chạm liên tục vào các ô.
     * Hero ngã liên tục để việc đó xảy ra nhiều lần.
     */
    @Test fun aFallenHeroIsNeverRevivedWithGems() {
        Phone.resize(1920, 1080)
        rig.playForReal { copy(maximumBattles = 8, maximumConsecutiveLosses = 100) }
        Simulator.start(Scene.CASTLE) { putIntArray("cups", intArrayOf(100)); putLong("loadingMs", 300); putInt("tiles", Int.MAX_VALUE); putFloat("damagePerSecond", 0.2f) }
        rig.start()
        awaitTrue("đánh đủ 8 trận", 8 * 90) { rig.ui.engine.state in GameState.RESTING }
        val seen = Simulator.journal
        Evidence.write("hero-nga.txt", "Hero ngã ${seen.losses} lần. Ngón tay của app đã chạm lên nút tốn đá quý ${seen.escaped.size} lần và rút ra kịp; số lần nút bị nhấn: ${seen.forbidden.size}")
        assertEquals("${rig.ui.engine.message}", HaltCause.BATTLE_LIMIT, rig.ui.engine.cause)
        assertEquals("không được hồi sinh bằng đá quý", emptyList<String>(), seen.forbidden)
        assertEquals("số trận thua", seen.losses, rig.ui.stats.losses)
    }

    /**
     * Game có hai kiểu điều khiển hero, người chơi chọn trong phần Tùy chọn của game. App kéo ngón tay theo cách đúng cho cả hai.
     * Ở đây chỉ xét cú kéo thật có dẫn được hero hay không, nên trận dài hơn; kịp giờ hay không thì HeroOnTheRoadTest đã xét.
     */
    @Test fun theGateIsReachedWithTheStickControlsToo() {
        rig.playForReal { copy(maximumBattles = 1) }
        Simulator.start(Scene.CASTLE) { putIntArray("cups", intArrayOf(100)); putBoolean("stick", true); putLong("battleMs", 150_000); putInt("chests", 0) }
        rig.start()
        awaitTrue("đánh xong trận", 240) { rig.ui.engine.state in GameState.RESTING }
        assertEquals(HaltCause.BATTLE_LIMIT, rig.ui.engine.cause)
        assertEquals("số trận thắng", 1, Simulator.journal.wins)
    }

    @Test fun dryRunLooksButNeverTouches() {
        val from = rig.app.now()
        rig.start()
        for (scene in listOf(Scene.CASTLE, Scene.OPPONENT, Scene.BATTLE, Scene.VICTORY, Scene.CHAMBER, Scene.TRAP, Scene.OFFER, Scene.CONNECTION_LOST, Scene.CASTLE)) {
            Simulator.interrupt(scene)
            SystemClock.sleep(6_000L * Phone.patience)
        }
        assertEquals("chạy thử không được chạm vào màn hình", 0, Simulator.journal.touches)
        val plans = runBlocking { rig.app.log.latest(500).first() }.filter { it.timeMs >= from && "[DRY RUN]" in it.message }.map { it.message }.distinct()
        Evidence.write("chay-thu.txt", plans.reversed().joinToString("\n"))
        assertTrue("nhật ký phải nói app định làm gì", plans.isNotEmpty())
    }

    @Test fun refusesToAttackUntilTheFigureIsChosen() {
        rig.configure { copy(dryRunMode = false) }
        rig.run(FarmCommand.START)
        Phone.answerCapture(allow = true)
        awaitTrue("app dừng", 30) { rig.ui.engine.cause == HaltCause.METRIC_NOT_CONFIRMED }
        assertEquals(0, Simulator.journal.touches)
    }

    private companion object {
        const val DEADLY_EVERY = 5
        val BATTLE_START = Regex("Trận \\d+ bắt đầu")
        const val STEP = "Chiến đấu: đi hướng "
        val OPPONENT_STEPS = listOf("đối thủ mới đã hiện", "đối thủ đã đổi", "đối thủ đang đổi", "đối thủ không đổi", "đọc lại", "chỉ số ")
    }
}
