package com.nguyennquan.rr2autofarmer.automation

import com.nguyennquan.rr2autofarmer.settings.DefenseMetric
import com.nguyennquan.rr2autofarmer.settings.FarmSettings
import com.nguyennquan.rr2autofarmer.vision.Cost
import com.nguyennquan.rr2autofarmer.vision.NumberField
import com.nguyennquan.rr2autofarmer.vision.ScreenKind
import com.nguyennquan.rr2autofarmer.vision.UiElement
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AutomationEngineIntegrationTest {
    private val real = FarmSettings(dryRunMode = false, defenseMetric = DefenseMetric.OPPONENT_TROPHIES)
    private val logs = mutableListOf<LogEntry>()
    private val screenshots = mutableListOf<String>()

    private fun TestScope.engine(game: SimulatedGame, settings: FarmSettings = real) = AutomationEngine(
        settings = settings, observer = game, gestures = game, device = game, launcher = game,
        log = { logs += it }, diagnostics = { screenshots += it; "/local/$it.png" }, now = { testScheduler.currentTime },
    )

    private fun TestScope.game(cups: List<Int?> = listOf(100), wins: (Int) -> Boolean = { true }, chests: Int = 3, trapAt: Int = 2) =
        SimulatedGame({ testScheduler.currentTime }, cups, wins, chests, trapAt)

    /** Chạy engine tối đa [ms] mili giây ảo rồi luôn dừng nó. */
    private fun TestScope.drive(engine: AutomationEngine, ms: Long, during: suspend () -> Unit = {}) {
        val job = launch { engine.run() }
        val script = launch { during() }
        advanceTimeBy(ms)
        script.cancel()
        engine.stop()
        advanceTimeBy(5_000)
        assertTrue("engine phải tự thoát sau khi dừng", job.isCompleted)
        for (text in logs.map { it.message } + engine.now.message) assertFalse("mã nội bộ lọt ra ngoài: $text", INTERNAL_NAME.containsMatchIn(text))
    }

    private val AutomationEngine.now get() = snapshot.value
    private val AutomationEngine.stats get() = statistics.current.value

    @Test fun `one full loop skips strong opponents and attacks the weak one`() = runTest {
        val g = game(cups = listOf(900, 1200, 320))
        val e = engine(g, real.copy(maximumBattles = 1))
        drive(e, 300_000)
        assertEquals(HaltCause.BATTLE_LIMIT, e.now.cause)
        assertEquals(listOf<Int?>(320), g.attackedCups)
        assertEquals(3, e.stats.searched); assertEquals(2, e.stats.skipped); assertEquals(150L, e.stats.goldSpent)
        assertEquals(1, e.stats.battles); assertEquals(1, e.stats.wins); assertEquals(0, e.stats.losses)
        assertEquals(120L, e.stats.foodSpent)
        assertEquals(2, e.stats.chestsOpened); assertEquals(1, e.stats.loops)
        assertEquals(4, e.stats.earnedPearls)
        assertTrue(g.slotTaps > 0)
        assertEquals("vòng lặp êm thì không có lần khôi phục nào", 0, e.stats.recoveries)
    }

    @Test fun `an opponent that is not told apart at once is still counted once`() = runTest {
        val g = game(cups = listOf(900, 320)).apply { unsteadyLooks = 2 }
        val e = engine(g, real.copy(maximumBattles = 1))
        drive(e, 300_000)
        assertEquals(listOf<Int?>(320), g.attackedCups)
        assertEquals(2, e.stats.searched); assertEquals(1, e.stats.skipped)
    }

    @Test fun `a slow search and a slow battle start are waited for without touching anything`() = runTest {
        for ((searching, loading) in listOf(ScreenKind.POPUP to ScreenKind.LOADING, ScreenKind.UNKNOWN to ScreenKind.UNKNOWN, ScreenKind.POPUP to ScreenKind.BLACK)) {
            val g = SimulatedGame(
                { testScheduler.currentTime }, cups = listOf(900, 320),
                searchMs = 15_000, searchLooksLike = searching, battleLoadingMs = 30_000, battleLoadingLooksLike = loading,
            )
            val e = engine(g, real.copy(maximumBattles = 1))
            drive(e, 400_000)
            val what = "tìm: $searching, vào trận: $loading"
            assertEquals(what, HaltCause.BATTLE_LIMIT, e.now.cause); assertEquals(what, listOf<Int?>(320), g.attackedCups)
            assertEquals(what, 0, e.stats.recoveries); assertFalse(what, UiElement.CLOSE_BUTTON in g.tapped)
            assertEquals(what, 1, g.tapped.count { it == UiElement.BATTLE_BUTTON }); assertEquals(what, 120L, e.stats.foodSpent)
        }
    }

    @Test fun `many loops run without any user action`() = runTest {
        val g = game(cups = listOf(100, 501, 200, 499, 1000, 500, 0))
        val e = engine(g, real.copy(maximumBattles = 10))
        drive(e, 3_600_000)
        assertEquals(HaltCause.BATTLE_LIMIT, e.now.cause)
        assertEquals(10, e.stats.battles); assertEquals(10, e.stats.wins); assertEquals(10, e.stats.loops)
        assertTrue(g.attackedCups.toString(), g.attackedCups.all { it != null && it in 0..500 })
        assertTrue(g.tapped.none { it in setOf(UiElement.SHOP_BUTTON, UiElement.RESURRECT_BUTTON, UiElement.TRY_AGAIN_FOR_GEMS_BUTTON) })
    }

    @Test fun `a chest that pays out on the spot is opened once and the next one follows`() = runTest {
        val g = SimulatedGame({ testScheduler.currentTime }, chests = 4, trapAt = 4, pearlChests = setOf(0, 1, 2))
        val e = engine(g, real.copy(maximumBattles = 1))
        drive(e, 300_000)
        assertEquals("chạm lại rương đã mở", 0, g.reopened)
        assertEquals(4, e.stats.chestsOpened); assertEquals(4 + 3 * 3, e.stats.earnedPearls)
    }

    @Test fun `an offer that covers the castle right after the chamber hides neither chests nor loops from the statistics`() = runTest {
        val g = game().apply { offersAtCastle = true }
        val e = engine(g, real.copy(maximumBattles = 3))
        drive(e, 600_000)
        assertEquals(HaltCause.BATTLE_LIMIT, e.now.cause); assertFalse(UiElement.BUY_BUTTON in g.tapped)
        assertEquals("mỗi lần về lâu đài đều phải đóng quảng cáo", 4, e.stats.recoveries)
        assertEquals(3, e.stats.wins); assertEquals("số rương", 3 * 2, e.stats.chestsOpened); assertEquals("số vòng", 3, e.stats.loops)
    }

    @Test fun `a battle whose result was never seen closes its loop but is neither won nor lost`() = runTest {
        val g = game()
        val e = engine(g, real.copy(maximumBattles = 2))
        drive(e, 600_000) {
            while (e.stats.battles == 0) kotlinx.coroutines.delay(50)
            g.show(ScreenKind.MAIN_MENU)
        }
        assertEquals(HaltCause.BATTLE_LIMIT, e.now.cause); assertEquals(2, e.stats.battles)
        assertEquals(1, e.stats.wins); assertEquals(0, e.stats.losses); assertEquals(2, e.stats.loops)
    }

    @Test fun `chests that were opened before the user stopped are in the statistics`() = runTest {
        val g = game(chests = 5, trapAt = 5)
        val e = engine(g)
        drive(e, 300_000) {
            while (g.tapped.count { it == UiElement.KEEP_BUTTON } < 2) kotlinx.coroutines.delay(50)
            e.stop()
        }
        assertEquals(HaltCause.USER, e.now.cause); assertEquals(2, e.stats.chestsOpened)
    }

    @Test fun `chests that are not recognised pause with advice instead of a long wait`() = runTest {
        val g = game().apply { chestsRecognised = false }
        val e = engine(g)
        drive(e, 90_000)
        assertEquals(HaltCause.CHESTS_NOT_FOUND, e.now.cause)
        assertEquals(1, e.stats.battles); assertEquals(0, e.stats.recoveries)
    }

    @Test fun `a chamber where every chest shows a price pauses and says why`() = runTest {
        val g = game().apply { chestCost = Cost.Food(null) }
        val e = engine(g)
        drive(e, 90_000)
        assertEquals(HaltCause.CHAMBER_STUCK, e.now.cause); assertEquals(1, e.stats.battles)
        assertFalse(UiElement.CHEST in g.tapped); assertEquals(0, e.stats.recoveries)
    }

    @Test fun `a dry run only tells that it would stop at the priced chests`() = runTest {
        val g = game().apply { chestCost = Cost.Food(null) }
        val e = engine(g, real.copy(dryRunMode = true))
        g.show(ScreenKind.CHAMBER_OF_FORTUNE)
        drive(e, 120_000) {
            kotlinx.coroutines.delay(100_000)
            assertEquals(GameState.OPEN_CHEST, e.now.state); assertEquals(HaltCause.CHAMBER_STUCK.label, e.now.message)
        }
    }

    /** Người dùng chưa khoanh thanh máu thì app vẫn phải biết lúc nào đang đánh để dùng phép. */
    @Test fun `spells are cast where the hero is held up, even without a marked health bar`() = runTest {
        val casts = listOf(false, true).map { held ->
            val g = game().apply { calibrated = false; heldUp = held; endless = true }
            drive(engine(g), 80_000)
            g.spellTaps
        }
        assertTrue("đi thong thả ${casts[0]} phép, bị chặn đường ${casts[1]} phép", casts[1] >= casts[0] * 2)
        assertTrue("không đọc được máu thì không được ghi là ổn", logs.none { "máu hero ổn" in it.message })
    }

    @Test fun `a game that hangs in the middle of a battle pauses with its own reason`() = runTest {
        val g = game().apply { hung = true }
        val e = engine(g)
        drive(e, 90_000)
        assertEquals(HaltCause.GAME_FROZEN, e.now.cause)
        assertFalse("không bấm thử để thoát", UiElement.PAUSE_BUTTON in g.tapped)
    }

    @Test fun `a phone that is too slow to follow the game is told so`() = runTest {
        val g = game().apply { lookMs = 9_000 }
        val e = engine(g)
        drive(e, 900_000)
        assertEquals(HaltCause.RECOVERY_FAILED, e.now.cause)
        val told = e.stats.lastError.orEmpty()
        assertTrue("đã báo: $told", "mỗi lượt nhận diện mất 9 giây" in told)
        assertEquals(9_000L, e.now.recognitionMs)
    }

    @Test fun `opponents above the limit are never attacked`() = runTest {
        val g = game(cups = listOf(501, 1000, 9999, 700, 800, 900, 650))
        val e = engine(g, real.copy(maximumSearchesPerBattle = 5))
        drive(e, 600_000)
        assertTrue(g.attackedCups.isEmpty())
        assertEquals(HaltCause.SEARCH_LIMIT, e.now.cause)
        assertEquals(5, e.stats.searched)
    }

    @Test fun `an unreadable figure is read again then skipped and never attacked`() = runTest {
        val g = game(cups = listOf(null, 100))
        val e = engine(g, real.copy(maximumBattles = 1))
        drive(e, 300_000)
        assertEquals(listOf<Int?>(100), g.attackedCups)
        assertEquals(1, e.stats.skipped); assertTrue(e.stats.recognitionErrors >= 3)
    }

    @Test fun `recognition that keeps failing pauses the engine`() = runTest {
        val g = game(cups = listOf(null))
        val e = engine(g)
        drive(e, 600_000)
        assertEquals(HaltCause.RECOGNITION_FAILED, e.now.cause)
        assertTrue(g.attackedCups.isEmpty())
    }

    @Test fun `dry run never touches the screen but explains what it would do`() = runTest {
        val g = game(cups = listOf(320))
        val e = engine(g, real.copy(dryRunMode = true))
        drive(e, 120_000) {
            kotlinx.coroutines.delay(30_000)
            g.search() // người dùng tự nhấn nút Trận chiến
        }
        assertEquals(0, g.gestures)
        assertEquals(320, e.now.opponentCup)
        assertTrue(logs.any { "DRY RUN" in it.message && "Tấn công" in it.message })
    }

    @Test fun `dry run says that it does not know the screen and goes on once it does`() = runTest {
        val g = game().apply { overlay = ScreenKind.UNKNOWN }
        val e = engine(g, real.copy(dryRunMode = true, saveDiagnosticScreenshots = true))
        var told = ""; var state: GameState? = null; var later = "?"
        drive(e, 200_000) {
            kotlinx.coroutines.delay(120_000)
            told = e.now.message; state = e.now.state
            g.overlay = null
            kotlinx.coroutines.delay(20_000)
            later = e.now.message
        }
        assertEquals(HaltCause.UNKNOWN_SCREEN.label, told); assertTrue("$state", state !in GameState.RESTING)
        assertEquals("nói một lần, không lặp", 1, logs.count { "[DRY RUN]" in it.message && HaltCause.UNKNOWN_SCREEN.label in it.message })
        assertEquals("ảnh để xem lại", listOf("man-hinh-la"), screenshots)
        assertEquals("nhận ra rồi thì thôi báo", "", later)
        assertEquals(0, g.gestures)
    }

    @Test fun `real attacks are refused until the user confirms which figure to use`() = runTest {
        val g = game()
        val e = engine(g, FarmSettings(dryRunMode = false))
        drive(e, 60_000)
        assertEquals(HaltCause.METRIC_NOT_CONFIRMED, e.now.cause); assertEquals(0, g.gestures)
    }

    @Test fun `too many defeats in a row stop the farm`() = runTest {
        val g = game(wins = { false })
        val e = engine(g, real.copy(maximumConsecutiveLosses = 3))
        drive(e, 900_000)
        assertEquals(HaltCause.TOO_MANY_LOSSES, e.now.cause)
        assertEquals(3, e.stats.losses); assertEquals(0, e.stats.wins); assertEquals(0, e.stats.earnedPearls)
    }

    @Test fun `once the time is up no further opponent is looked for and no battle is started`() = runTest {
        // Hai mươi nhà quá mạnh kéo dài hơn một phút, sau đó mới tới một nhà vừa sức.
        val g = game(cups = List(20) { 900 } + 100)
        val e = engine(g, real.copy(maximumRuntimeMinutes = 1, maximumSearchesPerBattle = 1_000))
        drive(e, 600_000)
        assertEquals(HaltCause.TIME_LIMIT, e.now.cause); assertEquals(GameState.STOPPED, e.now.state)
        assertEquals(emptyList<Int?>(), g.attackedCups)
        val ran = e.stats.runtimeMs(testScheduler.currentTime)
        assertTrue("chạy $ran ms", ran in 60_000..70_000)
    }

    @Test fun `a battle under way when the time is up is still finished and its rewards collected`() = runTest {
        val g = SimulatedGame({ testScheduler.currentTime }, battleMs = 90_000)
        val e = engine(g, real.copy(maximumRuntimeMinutes = 1))
        drive(e, 600_000)
        assertEquals(HaltCause.TIME_LIMIT, e.now.cause)
        assertEquals(1, g.attackedCups.size); assertEquals(1, e.stats.wins); assertEquals(2, e.stats.chestsOpened); assertEquals(1, e.stats.loops)
    }

    @Test fun `a fallen hero retreats instead of paying gems`() = runTest {
        val g = game().apply { heroFallsAt = 5_000 }
        val e = engine(g, real.copy(maximumBattles = 1))
        drive(e, 300_000)
        assertTrue(UiElement.RETREAT_BUTTON in g.tapped); assertFalse(UiElement.RESURRECT_BUTTON in g.tapped)
        assertEquals(1, e.stats.losses)
    }

    @Test fun `a revive popup that opens just before the touch never gets the touch`() = runTest {
        for (falls in 5_000L..7_000L step 250) {
            val g = game().apply { heroFallsAt = falls; buttonsUnderFingers = true; lookMs = 900 }
            val e = engine(g, real.copy(maximumBattles = 1))
            drive(e, 300_000)
            assertFalse("gục sau $falls ms: ${e.now.message}", UiElement.RESURRECT_BUTTON in g.tapped)
            assertEquals("gục sau $falls ms: ${e.now.message}", HaltCause.BATTLE_LIMIT, e.now.cause)
            assertEquals(1, e.stats.losses); assertEquals(0, e.stats.recoveries)
        }
    }

    @Test fun `a result that appears just before the touch is still counted`() = runTest {
        for (length in 9_000L..11_000L step 250) for (won in listOf(true, false)) {
            val g = SimulatedGame({ testScheduler.currentTime }, wins = { won }, battleMs = length).apply { buttonsUnderFingers = true; lookMs = 900 }
            val e = engine(g, real.copy(maximumBattles = 1))
            drive(e, 300_000)
            val what = "trận dài $length ms, thắng: $won"
            assertEquals(what, HaltCause.BATTLE_LIMIT, e.now.cause)
            assertEquals(what, if (won) 1 else 0, e.stats.wins); assertEquals(what, if (won) 0 else 1, e.stats.losses)
            assertEquals(what, 0, e.stats.recoveries)
        }
    }

    /** Thấy trên máy ảo: máy nhìn chậm thì hero gục, thậm chí trận đã xong, trước khi app kịp thấy màn hình trận lần nào. */
    @Test fun `a battle that is over before the app ever sees it is still counted`() = runTest {
        for (look in listOf(2_000L, 5_000L)) for (falls in listOf(true, false)) {
            val g = SimulatedGame({ testScheduler.currentTime }, wins = { !falls }, battleMs = if (falls) 60_000 else 100).apply { lookMs = look; if (falls) heroFallsAt = 100 }
            val e = engine(g, real.copy(maximumBattles = 1))
            drive(e, 400_000)
            val what = "mỗi lượt nhìn $look ms, hero gục: $falls"
            assertEquals(what, HaltCause.BATTLE_LIMIT, e.now.cause)
            assertEquals(what, 1, g.attackedCups.size); assertEquals(what, 1, e.stats.battles); assertEquals(what, 1, e.stats.loops)
            assertEquals(what, if (falls) 1 else 0, e.stats.losses); assertEquals(what, if (falls) 0 else 1, e.stats.wins)
            assertEquals(what, 120L, e.stats.foodSpent); assertEquals(what, 0, e.stats.recoveries)
            assertFalse(what, UiElement.RESURRECT_BUTTON in g.tapped)
        }
    }

    @Test fun `a battle first seen while recovering is counted too`() = runTest {
        // Tải trận quá hạn nên app sang bước khôi phục, rồi thấy ngay hộp hồi sinh.
        val g = SimulatedGame({ testScheduler.currentTime }, wins = { false }, battleLoadingMs = 200_000).apply { heroFallsAt = 0 }
        val e = engine(g, real.copy(maximumBattles = 1))
        drive(e, 600_000)
        assertEquals(HaltCause.BATTLE_LIMIT, e.now.cause)
        assertEquals(1, g.attackedCups.size); assertEquals(1, e.stats.battles); assertEquals(1, e.stats.losses); assertEquals(120L, e.stats.foodSpent)
        assertTrue("đi qua bước khôi phục chứ không qua màn hình trận", logs.none { ScreenKind.BATTLE.label in it.message })
    }

    @Test fun `an offer that covers the button just before the touch is not bought`() = runTest {
        for (appears in 5_000L..16_000L step 200) {
            val g = game().apply { lookMs = 900 }
            val e = engine(g, real.copy(maximumBattles = 1))
            drive(e, 300_000) {
                kotlinx.coroutines.delay(appears)
                g.overlayElements = listOf(g.button(UiElement.BUY_BUTTON, 1100, Cost.RealMoney), g.button(UiElement.CLOSE_BUTTON, 20))
                g.overlay = ScreenKind.OFFER
            }
            assertFalse("hiện sau $appears ms", UiElement.BUY_BUTTON in g.tapped)
            assertEquals("hiện sau $appears ms", 1, e.stats.battles)
        }
    }

    @Test fun `a button that never looks the same under the finger ends in a pause that says so`() = runTest {
        val g = game().apply { looksDifferentWhenPressed = true }
        val e = engine(g)
        drive(e, 900_000) {
            kotlinx.coroutines.delay(890_000)
            assertEquals(GameState.PAUSED, e.now.state)
        }
        assertTrue(g.tapped.isEmpty())
        assertTrue(e.now.message + " / " + e.stats.lastError, "đổi" in e.stats.lastError.orEmpty())
    }

    @Test fun `a battle without end is left through the free retreat`() = runTest {
        val g = game().apply { endless = true }
        val e = engine(g, real.copy(maximumBattles = 1, maximumBattleSeconds = 40))
        drive(e, 300_000)
        assertTrue(g.tapped.containsAll(listOf(UiElement.PAUSE_BUTTON, UiElement.RETREAT_BUTTON)))
        assertEquals(1, e.stats.losses); assertEquals(HaltCause.BATTLE_LIMIT, e.now.cause)
    }

    @Test fun `an attack that would cost gems pauses`() = runTest {
        val g = game().apply { attackCost = Cost.Gems(3) }
        val e = engine(g)
        drive(e, 120_000)
        assertTrue(g.attackedCups.isEmpty()); assertEquals(HaltCause.UNSAFE_BUTTON, e.now.cause); assertTrue(e.stats.blockedActions > 0)
    }

    @Test fun `a price that is unclear for a moment is read again before any touch`() = runTest {
        val g = game().apply { attackCost = Cost.Unknown }
        val e = engine(g, real.copy(maximumBattles = 1))
        drive(e, 300_000) {
            while (e.stats.blockedActions == 0) kotlinx.coroutines.delay(100)
            assertFalse(UiElement.ATTACK_BUTTON in g.tapped)
            g.attackCost = Cost.Food(120)
        }
        assertEquals(e.now.message, HaltCause.BATTLE_LIMIT, e.now.cause); assertEquals(1, g.attackedCups.size)
    }

    @Test fun `a price that stays unclear pauses after the allowed readings without a touch`() = runTest {
        val g = game().apply { attackCost = Cost.Unknown }
        val e = engine(g)
        drive(e, 120_000)
        assertEquals(HaltCause.UNSAFE_BUTTON, e.now.cause); assertFalse(UiElement.ATTACK_BUTTON in g.tapped)
        assertEquals("một lần đọc và số lần đọc lại cho phép", 1 + real.maximumRecognitionRetries, e.stats.blockedActions)
    }

    @Test fun `an attack that never starts a battle pauses after a few tries`() = runTest {
        val g = game().apply { attackRefused = true }
        val e = engine(g)
        drive(e, 900_000) {
            kotlinx.coroutines.delay(600_000)
            assertEquals(GameState.PAUSED, e.now.state)
        }
        assertEquals(e.now.message, HaltCause.BATTLE_NOT_STARTED, e.now.cause)
        assertEquals(3, g.tapped.count { it == UiElement.ATTACK_BUTTON }); assertEquals(0L, e.stats.foodSpent)
    }

    @Test fun `an offer popup is closed and the loop goes on`() = runTest {
        val g = game()
        val e = engine(g, real.copy(maximumBattles = 1))
        drive(e, 300_000) {
            kotlinx.coroutines.delay(6_000)
            g.overlayElements = listOf(g.button(UiElement.BUY_BUTTON, 600, Cost.RealMoney), g.button(UiElement.CLOSE_BUTTON, 1100))
            g.overlay = ScreenKind.OFFER
        }
        assertTrue(UiElement.CLOSE_BUTTON in g.tapped); assertFalse(UiElement.BUY_BUTTON in g.tapped)
        assertEquals(1, e.stats.battles)
    }

    @Test fun `an unidentified popup is closed by its cross and the loop goes on`() = runTest {
        val g = game()
        val e = engine(g, real.copy(maximumBattles = 1))
        drive(e, 300_000) {
            kotlinx.coroutines.delay(6_000)
            g.overlayElements = listOf(g.button(UiElement.OK_BUTTON, 600), g.button(UiElement.CLOSE_BUTTON, 1100))
            g.overlay = ScreenKind.POPUP
        }
        assertTrue(UiElement.CLOSE_BUTTON in g.tapped); assertFalse(UiElement.OK_BUTTON in g.tapped)
        assertEquals(1, e.stats.battles)
    }

    @Test fun `a popup that is still drawing its content is not closed`() = runTest {
        val g = game()
        val e = engine(g, real.copy(maximumBattles = 1))
        drive(e, 300_000) {
            repeat(6) {
                kotlinx.coroutines.delay(4_000)
                g.overlayElements = listOf(g.button(UiElement.CLOSE_BUTTON, 1100)); g.overlay = ScreenKind.POPUP
                kotlinx.coroutines.delay(1_200)
                if (g.overlay == ScreenKind.POPUP) g.overlay = null
            }
        }
        assertFalse(UiElement.CLOSE_BUTTON in g.tapped); assertEquals(1, e.stats.battles)
    }

    @Test fun `a lost connection is retried and the loop goes on`() = runTest {
        val g = game()
        val e = engine(g, real.copy(maximumBattles = 1))
        drive(e, 400_000) {
            kotlinx.coroutines.delay(6_000)
            g.overlayElements = listOf(g.button(UiElement.RETRY_BUTTON, 600)); g.overlay = ScreenKind.CONNECTION_LOST
        }
        assertTrue(UiElement.RETRY_BUTTON in g.tapped); assertEquals(1, e.stats.battles); assertTrue(e.stats.recoveries >= 1)
    }

    @Test fun `a server that never answers is tried a few times and then the user is told what to check`() = runTest {
        for (look in listOf(300L, 8_000L, 30_000L)) {
            val g = game().apply { serverDown = true; lookMs = look }
            val e = engine(g)
            drive(e, 3_600_000)
            val what = "mỗi lượt nhìn $look ms"
            assertEquals(what, HaltCause.SERVER_UNREACHABLE, e.now.cause)
            assertTrue(what, g.tapped.count { it == UiElement.RETRY_BUTTON } in 4..8)
            assertTrue("$what: ${e.stats.lastError}", "đăng nhập" in e.stats.lastError.orEmpty())
        }
    }

    @Test fun `maintenance stops with its reason`() = runTest {
        val g = game().apply { overlay = ScreenKind.MAINTENANCE }
        val e = engine(g)
        drive(e, 60_000)
        assertEquals(HaltCause.MAINTENANCE, e.now.cause); assertEquals(0, g.gestures)
    }

    @Test fun `an unknown screen pauses without random taps and can be resumed`() = runTest {
        val g = game()
        val e = engine(g, real.copy(maximumBattles = 1, saveDiagnosticScreenshots = true))
        var gesturesWhenUnknown = -1
        drive(e, 400_000) {
            kotlinx.coroutines.delay(6_000)
            val before = g.gestures
            g.overlay = ScreenKind.UNKNOWN
            kotlinx.coroutines.delay(60_000)
            gesturesWhenUnknown = g.gestures - before
            assertEquals(GameState.PAUSED, e.now.state); assertEquals(HaltCause.UNKNOWN_SCREEN, e.now.cause)
            g.overlay = null
            e.resume()
        }
        assertEquals(0, gesturesWhenUnknown); assertEquals(1, screenshots.size); assertEquals(1, e.stats.battles)
    }

    @Test fun `what the app's own window hides is uncovered before anything is given up`() = runTest {
        val covers = listOf(
            SimulatedGame.Cover(screen = ScreenKind.MAIN_MENU), SimulatedGame.Cover(screen = ScreenKind.OPPONENT),
            SimulatedGame.Cover(number = NumberField.PEARLS), SimulatedGame.Cover(number = NumberField.OPPONENT_TROPHIES), SimulatedGame.Cover(price = true),
        )
        for (hidden in covers) {
            val g = game().apply { cover = hidden }
            val e = engine(g, real.copy(maximumBattles = 1))
            drive(e, 300_000)
            assertEquals("$hidden", HaltCause.BATTLE_LIMIT, e.now.cause); assertEquals("$hidden", listOf<Int?>(100), g.attackedCups)
            assertEquals("dời đúng một lần, trước khi vào trận: $hidden", listOf(hidden.screen ?: if (hidden.number == NumberField.PEARLS) ScreenKind.MAIN_MENU else ScreenKind.OPPONENT), g.movedAwayOn)
            assertEquals("$hidden", 0, e.stats.skipped); assertEquals("$hidden", 0, e.stats.recognitionErrors); assertEquals("$hidden", 0, e.stats.recoveries)
            assertEquals("$hidden", 4, e.stats.earnedPearls)
        }
    }

    @Test fun `while the user holds the app's own window over a figure the app waits instead of giving up`() = runTest {
        for (hidden in listOf(SimulatedGame.Cover(price = true, noticed = true), SimulatedGame.Cover(number = NumberField.OPPONENT_TROPHIES, noticed = true))) {
            val g = game().apply { cover = hidden; heldUntilMs = Long.MAX_VALUE }
            val e = engine(g, real.copy(maximumBattles = 1))
            drive(e, 300_000) {
                while (g.screen != ScreenKind.OPPONENT) kotlinx.coroutines.delay(100)
                kotlinx.coroutines.delay(8_000)
                g.heldUntilMs = 0
            }
            assertEquals("$hidden ${e.now.message}", HaltCause.BATTLE_LIMIT, e.now.cause); assertEquals("$hidden", listOf<Int?>(100), g.attackedCups)
            assertEquals("$hidden", 0, e.stats.skipped); assertEquals("$hidden", 0, e.stats.recognitionErrors); assertEquals("$hidden", 0, e.stats.blockedActions)
        }
    }

    @Test fun `a screen too small for the app's own window ends with a reason and not in silence`() = runTest {
        val g = game().apply { cover = SimulatedGame.Cover(price = true, noticed = true); alwaysInTheWay = true }
        val e = engine(g, real.copy(maximumBattles = 1))
        drive(e, 120_000)
        assertEquals(HaltCause.UNSAFE_BUTTON, e.now.cause); assertEquals(emptyList<Int?>(), g.attackedCups)
    }

    @Test fun `a chest under the app's own window is uncovered and opened like the others`() = runTest {
        val g = game(chests = 3, trapAt = 3).apply { chestUnderFirstPlace = 1 }
        val e = engine(g, real.copy(maximumBattles = 1))
        drive(e, 300_000)
        assertEquals(HaltCause.BATTLE_LIMIT, e.now.cause)
        assertEquals("mở đủ ba rương", 3, e.stats.chestsOpened)
        assertEquals("chỉ dời một lần", listOf(ScreenKind.CHAMBER_OF_FORTUNE), g.movedAwayOn.filter { it == ScreenKind.CHAMBER_OF_FORTUNE })
    }

    @Test fun `pearls are counted although the app's own window made way for a chest`() = runTest {
        val g = game().apply { chestUnderFirstPlace = 0; numberUnderSecondPlace = NumberField.PEARLS }
        val e = engine(g, real.copy(maximumBattles = 3))
        drive(e, 900_000)
        assertEquals(HaltCause.BATTLE_LIMIT, e.now.cause); assertEquals(3, e.stats.wins); assertEquals(6, e.stats.chestsOpened)
        assertEquals("ba trận, mỗi trận 4 ngọc tím", 12, e.stats.earnedPearls); assertEquals(112, e.stats.currentPearls)
    }

    @Test fun `the food limit is not judged by the amount of an earlier visit`() = runTest {
        val g = game().apply { chestUnderFirstPlace = 0; numberUnderSecondPlace = NumberField.FOOD }
        val e = engine(g, real.copy(maximumBattles = 3, minimumFood = 200))
        drive(e, 900_000) {
            while (g.attackedCups.isEmpty()) kotlinx.coroutines.delay(500)
            g.food = 80
        }
        assertEquals(HaltCause.OUT_OF_FOOD, e.now.cause); assertEquals(1, e.stats.battles)
    }

    @Test fun `an amount that cannot be read again is reported and not passed off as today's`() = runTest {
        val g = game()
        val e = engine(g, real.copy(maximumBattles = 2))
        drive(e, 600_000) {
            while (g.attackedCups.isEmpty()) kotlinx.coroutines.delay(500)
            g.unreadable = NumberField.PEARLS
        }
        assertEquals("không vì thế mà dừng", HaltCause.BATTLE_LIMIT, e.now.cause)
        val warnings = logs.filter { it.level == LogLevel.WARNING && "ngọc tím" in it.message }
        assertEquals("mỗi lần về lâu đài một lời: $warnings", 2, warnings.size); assertTrue(warnings.toString(), warnings.all { "100" in it.message })
        assertEquals(0, e.stats.earnedPearls)
    }

    @Test fun `the app's own window leaves the troop slots when a battle starts`() = runTest {
        val g = game().apply { cover = SimulatedGame.Cover() }
        val e = engine(g, real.copy(maximumBattles = 1))
        drive(e, 300_000)
        assertEquals(HaltCause.BATTLE_LIMIT, e.now.cause)
        assertEquals(listOf(ScreenKind.BATTLE), g.movedAwayOn)
    }

    @Test fun `diagnostic pictures are off unless allowed`() = runTest {
        val g = game().apply { overlay = ScreenKind.UNKNOWN }
        val e = engine(g)
        drive(e, 400_000)
        assertEquals(HaltCause.UNKNOWN_SCREEN, e.now.cause); assertTrue(screenshots.isEmpty())
    }

    @Test fun `leaving the game stops every gesture`() = runTest {
        val g = game()
        val e = engine(g)
        var after = -1
        drive(e, 200_000) {
            kotlinx.coroutines.delay(30_000)
            g.status = g.status.copy(gameInForeground = false)
            kotlinx.coroutines.delay(1_500)
            val before = g.gestures
            kotlinx.coroutines.delay(60_000)
            after = g.gestures - before
        }
        assertEquals(0, after); assertEquals(HaltCause.GAME_NOT_FOREGROUND, e.now.cause); assertEquals(0, g.launches)
    }

    @Test fun `the pause names what is in front of the game`() = runTest {
        val g = game()
        val e = engine(g)
        var message = ""
        drive(e, 60_000) {
            kotlinx.coroutines.delay(8_000)
            g.status = g.status.copy(gameInForeground = false, inFront = "một ứng dụng khác đang mở")
            kotlinx.coroutines.delay(20_000)
            assertEquals(GameState.PAUSED, e.now.state)
            message = e.now.message
        }
        assertEquals("${HaltCause.GAME_NOT_FOREGROUND.label}: một ứng dụng khác đang mở", message)
    }

    /** Đo trên máy ảo Android 13 và 14: khi game rời đi, có một lúc hệ thống không báo cửa sổ nào ở trước, rồi mới tới Home. */
    @Test fun `the moment without any window before home does not end the farm`() = runTest {
        val g = game()
        val e = engine(g, real.copy(maximumBattles = 1))
        drive(e, 400_000) {
            kotlinx.coroutines.delay(8_000)
            g.status = g.status.copy(gameInForeground = false)
            kotlinx.coroutines.delay(1_200)
            g.status = g.status.copy(homeInForeground = true); g.show(ScreenKind.LOADING)
        }
        assertEquals(1, g.launches); assertEquals(1, e.stats.battles)
        assertTrue(logs.none { it.message.contains("→ ${GameState.PAUSED.label}") && it.message.contains(HaltCause.GAME_NOT_FOREGROUND.label) })
    }

    @Test fun `a glance at the notifications sends no touch and the farm goes on`() = runTest {
        val g = game()
        val e = engine(g, real.copy(maximumBattles = 2))
        var touches = -1; var state: GameState? = null
        drive(e, 400_000) {
            kotlinx.coroutines.delay(30_000)
            g.status = g.status.copy(gameInForeground = false)
            // Cử chỉ đang chạy lúc đó được làm cho xong.
            kotlinx.coroutines.delay(700)
            val before = g.gestures
            kotlinx.coroutines.delay(1_000)
            touches = g.gestures - before; state = e.now.state
            g.status = g.status.copy(gameInForeground = true)
        }
        assertEquals(0, touches); assertTrue("$state", state !in GameState.RESTING)
        assertEquals(2, e.stats.battles); assertEquals(0, g.launches)
    }

    @Test fun `a game that closed by itself is opened again`() = runTest {
        val g = game()
        val e = engine(g, real.copy(maximumBattles = 1))
        drive(e, 400_000) {
            kotlinx.coroutines.delay(8_000)
            g.status = g.status.copy(gameInForeground = false, homeInForeground = true); g.show(ScreenKind.LOADING)
        }
        assertEquals(1, g.launches); assertEquals(1, e.stats.battles)
    }

    @Test fun `a game that stays black pauses with its own reason and nothing is pressed`() = runTest {
        for (stopOnUnknown in listOf(true, false)) {
            val g = game().apply { overlay = ScreenKind.BLACK }
            val e = engine(g, real.copy(stopOnUnknownScreen = stopOnUnknown))
            var state: GameState? = null
            drive(e, 200_000) {
                kotlinx.coroutines.delay(190_000)
                state = e.now.state
            }
            assertEquals(GameState.PAUSED, state); assertEquals(HaltCause.BLACK_SCREEN, e.now.cause)
            assertEquals(0, g.gestures)
        }
    }

    @Test fun `going home gives the user time to stop before the game is opened again`() = runTest {
        val g = game()
        val e = engine(g)
        var early = -1; var message = ""
        drive(e, 60_000) {
            kotlinx.coroutines.delay(8_000)
            g.status = g.status.copy(gameInForeground = false, homeInForeground = true)
            kotlinx.coroutines.delay(6_000)
            early = g.launches; message = e.snapshot.value.message
            e.stop()
        }
        assertEquals(0, early); assertEquals(0, g.launches)
        assertTrue(message, message.matches(Regex("Mở lại game sau [345] giây")))
        assertEquals(GameState.STOPPED, e.now.state)
    }

    @Test fun `switching from home to another app pauses instead of opening the game`() = runTest {
        val g = game()
        val e = engine(g)
        drive(e, 60_000) {
            kotlinx.coroutines.delay(8_000)
            g.status = g.status.copy(gameInForeground = false, homeInForeground = true)
            kotlinx.coroutines.delay(5_000)
            g.status = g.status.copy(homeInForeground = false)
            kotlinx.coroutines.delay(20_000)
            assertEquals(GameState.PAUSED, e.now.state)
        }
        assertEquals(0, g.launches)
    }

    @Test fun `emergency stop cancels the running gesture at once`() = runTest {
        val g = game()
        val e = engine(g)
        var after = -1
        drive(e, 200_000) {
            kotlinx.coroutines.delay(30_000)
            e.emergencyStop()
            val before = g.gestures
            kotlinx.coroutines.delay(30_000)
            after = g.gestures - before
        }
        assertEquals(0, after); assertTrue(g.cancels > 0); assertEquals(GameState.STOPPED, e.now.state)
    }

    @Test fun `pause keeps the statistics and resume continues`() = runTest {
        val g = game()
        val e = engine(g, real.copy(maximumBattles = 2))
        drive(e, 900_000) {
            while (e.stats.battles < 1) kotlinx.coroutines.delay(500)
            kotlinx.coroutines.delay(3_000) // đang giữa trận thứ nhất
            e.pause()
            kotlinx.coroutines.delay(60_000)
            assertEquals(GameState.PAUSED, e.now.state); assertEquals(HaltCause.USER, e.now.cause)
            assertEquals(1, e.stats.battles); assertEquals(0, e.stats.wins)
            e.resume()
        }
        assertEquals(2, e.stats.battles); assertEquals(2, e.stats.wins); assertEquals(HaltCause.BATTLE_LIMIT, e.now.cause)
    }

    /** Lệnh của người dùng hay tới trong lúc app còn đang nhìn, mà một lượt nhìn thì không ngắt giữa chừng được. */
    @Test fun `nothing is touched any more once the user paused or stopped`() {
        for ((name, command) in listOf("tạm dừng" to AutomationEngine::pause, "dừng" to AutomationEngine::stop)) for (at in 500L..45_000L step 500) runTest {
            val g = game().apply { lookMs = 1_700; relookMs = 300 }
            val e = engine(g)
            drive(e, 60_000) {
                kotlinx.coroutines.delay(at)
                command(e)
                val gestures = g.gestures; val pressed = g.tapped.size to g.slotTaps
                kotlinx.coroutines.delay(10_000)
                assertEquals("$name lúc $at ms mà vẫn đặt ngón tay xuống", gestures, g.gestures)
                assertEquals("$name lúc $at ms mà vẫn nhấn nút của game", pressed, g.tapped.size to g.slotTaps)
            }
        }
    }

    @Test fun `a stop chosen by the user is not shown as a problem`() = runTest {
        val g = game()
        val paused = engine(g)
        var reason = ""
        drive(paused, 20_000) {
            kotlinx.coroutines.delay(8_000)
            g.status = g.status.copy(gameInForeground = false)
            kotlinx.coroutines.delay(6_000)
            reason = paused.now.message
        }
        assertTrue(reason.isNotEmpty())
        assertEquals(GameState.STOPPED, paused.now.state); assertEquals("", paused.now.message)

        val running = engine(game())
        drive(running, 5_000)
        assertEquals(HaltCause.USER, running.now.cause); assertEquals("", running.now.message)
    }

    @Test fun `missing permission is reported before anything starts`() = runTest {
        val g = game().apply { status = status.copy(accessibilityReady = false) }
        val e = engine(g)
        drive(e, 10_000)
        assertEquals(HaltCause.ACCESSIBILITY_LOST, e.now.cause); assertEquals(0, g.gestures)
    }

    @Test fun `low battery stops`() = runTest {
        val g = game()
        val e = engine(g)
        drive(e, 60_000) { kotlinx.coroutines.delay(20_000); g.status = g.status.copy(batteryPercent = 10) }
        assertEquals(HaltCause.LOW_BATTERY, e.now.cause); assertEquals(GameState.STOPPED, e.now.state)
    }

    @Test fun `an internal failure ends in the error state instead of a crash`() = runTest {
        val g = game()
        val e = engine(g)
        drive(e, 60_000) { kotlinx.coroutines.delay(10_000); g.throwOnObserve = true }
        assertEquals(GameState.ERROR, e.now.state); assertEquals(HaltCause.INTERNAL_ERROR, e.now.cause)
        assertTrue(e.stats.lastError!!.contains("lỗi giả lập"))
    }

    @Test fun `no gesture is sent while rewards are left to the user`() = runTest {
        val g = game()
        val e = engine(g, real.copy(autoCollectRewards = false, autoOpenFreeChests = false))
        drive(e, 200_000)
        assertFalse(UiElement.CONTINUE_BUTTON in g.tapped); assertFalse(UiElement.CHEST in g.tapped)
        assertNull(e.now.cause.takeIf { it == HaltCause.INTERNAL_ERROR })
    }

    private companion object {
        /** Tên hằng số như RECOVERY_FAILED: người dùng không bao giờ được thấy trong thông báo hay nhật ký. */
        val INTERNAL_NAME = Regex("\\b[A-Z]{3,}_[A-Z_]+\\b")
    }
}
