package com.nguyennquan.rr2autofarmer.automation

import android.os.SystemClock
import com.nguyennquan.rr2autofarmer.testing.Evidence
import com.nguyennquan.rr2autofarmer.testing.FarmRig
import com.nguyennquan.rr2autofarmer.testing.Phone
import com.nguyennquan.rr2autofarmer.testing.Scene
import com.nguyennquan.rr2autofarmer.testing.Simulator
import com.nguyennquan.rr2autofarmer.testing.await
import com.nguyennquan.rr2autofarmer.testing.awaitTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** Vòng farm trọn vẹn trên trình mô phỏng, đối chiếu số liệu của app với những gì màn hình thật sự nhận được. */
class FarmLoopTest {
    @get:Rule val rig = FarmRig()

    @Test fun farmsManyBattlesWithoutHelp() {
        val wanted = Phone.argument("battles")?.toInt() ?: 12
        rig.playForReal { copy(maximumBattles = wanted, maximumConsecutiveLosses = 100) }
        Simulator.start(Scene.LOADING) { putInt("offerEvery", 5) }
        rig.markChests()
        val started = SystemClock.elapsedRealtime()
        rig.start()
        awaitTrue("đánh đủ $wanted trận", wanted * 120) { rig.ui.engine.state in GameState.RESTING }

        val seen = Simulator.journal; val told = rig.ui.stats; val minutes = (SystemClock.elapsedRealtime() - started) / 60_000.0
        Evidence.write(
            "vong-farm.txt",
            """
            Kết thúc: ${rig.ui.engine.cause} ${rig.ui.engine.message}
            Thời gian: ${"%.1f".format(minutes)} phút, trung bình mỗi vòng ${told.averageLoopSeconds?.let { "%.1f".format(it) }} giây
            Trận: ${seen.battles} (thắng ${seen.wins}, thua ${seen.losses}), vòng khép kín ${seen.loops}
            Đối thủ: đã hiện ${seen.opponents}, app đếm ${told.searched}, bỏ qua ${told.skipped}; cup đã đánh ${seen.attackedCups}
            Rương: ${seen.chests}, chạm lại rương đã mở ${seen.reopenedChests}
            Ngọc tím: ${Simulator.START_PEARLS} thành ${seen.pearls}, app đọc ${told.initialPearls} thành ${told.currentPearls}, kiếm được ${told.earnedPearls}
            Vàng app đếm đã dùng: ${told.goldSpent}; thức ăn: ${told.foodSpent} (thật ${Simulator.START_FOOD - seen.food})
            Quân đã gọi ${seen.troops}, phép đã dùng ${seen.spells}, chạm ô đang hồi ${seen.wastedSlotTaps}
            Tổng cú chạm ${seen.touches}, chạm trượt ${seen.missed}, nút bị cấm ${seen.forbidden}
            Lỗi nhận diện ${told.recognitionErrors}, khôi phục ${told.recoveries}, thao tác bị chặn ${told.blockedActions}
            """.trimIndent(),
        )
        assertEquals(HaltCause.BATTLE_LIMIT, rig.ui.engine.cause)
        assertEquals("không được chạm nút tốn tiền", emptyList<String>(), seen.forbidden)
        assertTrue("chỉ đánh đối thủ 0 đến 500: ${seen.attackedCups}", seen.attackedCups.all { it in 0..500 })
        assertEquals("không mở lại rương", 0, seen.reopenedChests)
        assertEquals(wanted, seen.battles)
        assertEquals("số trận", seen.battles, told.battles); assertEquals("số trận thắng", seen.wins, told.wins); assertEquals("số trận thua", seen.losses, told.losses)
        assertEquals("số đối thủ", seen.opponents, told.searched); assertEquals("số rương", seen.chests, told.chestsOpened)
        assertEquals("ngọc tím hiện tại", seen.pearls, told.currentPearls); assertEquals("ngọc tím kiếm được", seen.pearls - Simulator.START_PEARLS, told.earnedPearls)
        assertEquals("thức ăn đã dùng", (Simulator.START_FOOD - seen.food).toLong(), told.foodSpent)
        assertEquals("vàng tìm đối thủ", (seen.opponents - seen.battles).toLong() * Simulator.SEARCH_PRICE, told.goldSpent)
        assertEquals("đá quý còn nguyên", Simulator.START_GEMS, seen.gems)

        val saved = await("phiên được lưu", 15) { runBlocking { rig.app.history.latest(1).first() }.firstOrNull()?.takeIf { it.battles == told.battles && it.ending != "Đang chạy" } }
        assertEquals(told.earnedPearls, saved.earnedPearls)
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
}
