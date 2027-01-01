package com.nguyennquan.rr2autofarmer.automation

import com.nguyennquan.rr2autofarmer.vision.ScreenKind
import com.nguyennquan.rr2autofarmer.vision.UiElement
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ScreenProbeTest {
    private val logs = mutableListOf<String>()
    private val shown = mutableListOf<ProbeReading?>()

    private fun TestScope.probe(game: SimulatedGame) = ScreenProbe(game, game, game, intervalMs = 400, log = { logs += it }, now = { testScheduler.currentTime })

    private fun TestScope.whileProbing(game: SimulatedGame, body: () -> Unit) {
        val job = launch { probe(game).run { shown += it } }
        body()
        job.cancel()
    }

    @Test fun `only the game itself is ever recognised`() = runTest {
        val g = SimulatedGame({ testScheduler.currentTime }).apply { status = status.copy(gameInForeground = false); launchMs = 3_000; lookMs = 700 }
        whileProbing(g) {
            advanceTimeBy(30_000)
            assertEquals(1, g.launches)
            assertEquals("màn hình lâu đài", ScreenKind.MAIN_MENU, shown.last()?.observation?.screen)

            g.status = g.status.copy(gameInForeground = false, homeInForeground = true)
            advanceTimeBy(5_000)
            assertNull("người dùng đã rời game", shown.last())
            assertEquals("không kéo game trở lại", 1, g.launches)

            g.status = g.status.copy(gameInForeground = true, homeInForeground = false)
            advanceTimeBy(5_000)
            assertNotNull(shown.last())
        }
        assertTrue("đã nhận diện giao diện của app: $logs", shown.none { it?.observation?.screen == ScreenKind.REWARD })
        assertEquals(700L, shown.last()?.tookMs); assertEquals(0, g.gestures)
    }

    @Test fun `a look under way when the user stops is thrown away`() = runTest {
        val g = SimulatedGame({ testScheduler.currentTime }).apply { lookMs = 10_000 }
        val job = launch { probe(g).run { shown += it } }
        advanceTimeBy(5_000)
        job.cancelAndJoin()
        assertTrue("lượt nhìn phải còn dở lúc dừng", testScheduler.currentTime > 10_000)
        assertEquals(emptyList<String>(), logs); assertEquals(emptyList<ProbeReading?>(), shown)
    }

    @Test fun `a chest under the app's own window is uncovered`() = runTest {
        val g = SimulatedGame({ testScheduler.currentTime }, chests = 6).apply { chestUnderFirstPlace = 2 }
        whileProbing(g) {
            advanceTimeBy(1_000)
            g.show(ScreenKind.CHAMBER_OF_FORTUNE)
            advanceTimeBy(5_000)
        }
        assertEquals(6, shown.last()?.observation?.elements?.count { it.element == UiElement.CHEST })
        assertEquals(listOf(ScreenKind.CHAMBER_OF_FORTUNE), g.movedAwayOn)
    }

    @Test fun `a strange screen makes the window step aside once`() = runTest {
        val g = SimulatedGame({ testScheduler.currentTime }).apply { overlay = ScreenKind.UNKNOWN; cover = SimulatedGame.Cover() }
        whileProbing(g) { advanceTimeBy(20_000) }
        assertEquals(1, g.movedAwayOn.size); assertEquals(1, logs.count { "cửa sổ nổi" in it })
    }

    @Test fun `a window that is put back over a strange screen is left alone`() = runTest {
        val g = SimulatedGame({ testScheduler.currentTime }).apply { overlay = ScreenKind.UNKNOWN; cover = SimulatedGame.Cover() }
        whileProbing(g) {
            advanceTimeBy(10_000)
            g.cover = SimulatedGame.Cover()
            advanceTimeBy(20_000)
            assertEquals("người dùng đã tự kéo nó trở lại", 1, g.movedAwayOn.size)

            g.overlay = null
            advanceTimeBy(5_000)
            g.overlay = ScreenKind.UNKNOWN
            g.cover = SimulatedGame.Cover()
            advanceTimeBy(10_000)
        }
        assertEquals("lần sau gặp màn hình lạ thì lại dời", 2, g.movedAwayOn.size)
    }

    @Test fun `without the game installed it says so instead of looking`() = runTest {
        val g = SimulatedGame({ testScheduler.currentTime }).apply { installed = false; status = status.copy(gameInForeground = false, gameInstalled = false) }
        val cause = async { probe(g).run { shown += it } }
        advanceTimeBy(5_000)
        assertTrue("phải tự kết thúc", cause.isCompleted)
        assertEquals(HaltCause.GAME_NOT_INSTALLED, cause.await()); assertTrue(shown.isEmpty())
        cause.cancel()
    }
}
