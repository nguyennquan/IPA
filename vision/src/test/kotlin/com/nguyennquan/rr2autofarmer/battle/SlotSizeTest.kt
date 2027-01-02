package com.nguyennquan.rr2autofarmer.battle

import com.nguyennquan.rr2autofarmer.core.RectPx
import com.nguyennquan.rr2autofarmer.testing.Pictures
import com.nguyennquan.rr2autofarmer.vision.Frame
import com.nguyennquan.rr2autofarmer.vision.IconMatch
import com.nguyennquan.rr2autofarmer.vision.IconSearch
import com.nguyennquan.rr2autofarmer.vision.IconSet
import com.nguyennquan.rr2autofarmer.vision.IconTemplate
import org.junit.Assert.assertEquals
import org.junit.Test
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Scalar
import kotlin.math.abs

/** Dò khung nút là phép tính đắt nhất trong trận, mà game chỉ dùng hai cỡ và giữ một cỡ suốt phiên. */
class SlotSizeTest {
    init { Pictures.load() }

    private val frame = Mat(720, 1280, CvType.CV_8UC3, Scalar(0.0, 0.0, 0.0))
    private fun template(name: String) = IconTemplate(name, Mat(96, 96, CvType.CV_8UC3, Scalar(9.0, 9.0, 9.0)), Mat(96, 96, CvType.CV_8UC1, Scalar(255.0)))
    private val icons = IconSet(emptyMap(), troopFrames = listOf(template("quân")), spellFrames = listOf(template("phép")))

    private var size = 0.8f
    private var score = 0.92f
    private var visible = true
    private val asked = ArrayList<Int>()

    private val search = IconSearch { _, icon, _, scales, _, _, _ ->
        asked += scales.size
        val left = if (icon.name == "quân") 100 else 900
        if (!visible || scales.none { abs(it / size - 1) <= 0.021f }) emptyList()
        else List(3) { i -> (96 * size).toInt().let { side -> IconMatch(RectPx(left + 120 * i, 580, left + 120 * i + side, 580 + side), score, size, 1f) } }
    }
    private val locator = SlotLocator(icons, search)

    private fun look(everySize: Boolean = false): Int {
        asked.clear()
        return locator.locate(frame, everySize).size
    }

    @Test fun `only the two sizes of the game are tried and then just the one that fits`() {
        assertEquals(6, look())
        assertEquals(listOf(2, 2), asked)
        assertEquals(6, look())
        assertEquals(listOf(1, 1), asked)
    }

    @Test fun `the other size is found again after the player changes the hero controls`() {
        look()
        size = 1f
        assertEquals(6, look())
        assertEquals(listOf(1, 2, 1, 2), asked)
        assertEquals(6, look())
        assertEquals(listOf(1, 1), asked)
    }

    @Test fun `a size the game does not use today is only searched on request`() {
        for (strange in listOf(0.64f, 0.71f, 0.9f, 1.13f, 1.2f)) {
            val fresh = SlotLocator(icons, search)
            size = strange
            assertEquals("$strange", 0, fresh.locate(frame).size)
            assertEquals("$strange", 6, fresh.locate(frame, everySize = true).size)
            asked.clear()
            assertEquals("$strange", 6, fresh.locate(frame).size)
            assertEquals("đã nhớ cỡ $strange", listOf(1, 1), asked)
        }
    }

    @Test fun `a doubtful match does not fix the size`() {
        score = 0.75f
        assertEquals(6, look())
        assertEquals(6, look())
        assertEquals(listOf(2, 2), asked)
    }

    /** Khung xanh và khung tím chỉ khác màu, mà bước tìm thô chỉ xét độ sáng: tìm riêng từng màu là làm hai lần một việc. */
    @Test fun `frames that differ only in colour are searched for together`() {
        val two = SlotLocator(IconSet(emptyMap(), troopFrames = listOf(template("quân"), template("quân")), spellFrames = listOf(template("phép"), template("phép"))), search)
        assertEquals(6, two.locate(frame).size)
        assertEquals(listOf(2, 2), asked)
    }

    @Test fun `only a button that looks like the healing spell is compared with the other spells`() {
        val compared = ArrayList<String>()
        val spells = IconSearch { frame, icon, area, scales, minScore, limit, goodEnough ->
            if (icon.name !in listOf(IconSet.HEAL, "lửa", "choáng")) search.findAll(frame, icon, area, scales, minScore, limit, goodEnough)
            else {
                compared += icon.name
                val likeness = if (icon.name == IconSet.HEAL) 0.9f else 0.7f
                if (area.left < 950) listOf(IconMatch(area, likeness, 1f, 1f)) else emptyList()
            }
        }
        val set = IconSet(emptyMap(), troopFrames = listOf(template("quân")), spellFrames = listOf(template("phép")), spells = listOf("lửa", IconSet.HEAL, "choáng").associateWith(::template))
        assertEquals(listOf(true, false, false), SlotLocator(set, spells).locate(frame).spells.map { it.isHeal })
        assertEquals(listOf(IconSet.HEAL, "lửa", "choáng", IconSet.HEAL, IconSet.HEAL), compared)
    }

    @Test fun `hidden buttons cost no more than the usual sizes`() {
        visible = false
        assertEquals(0, look())
        assertEquals(listOf(2, 2), asked)
    }

    @Test fun `a battle whose buttons stay unseen gets one search of every size`() {
        size = 0.9f
        BattleReader(icons, digits = null, calibration = null, locator).use { reader ->
            fun troopsAt(ms: Long) = reader.read(Frame(ms, ms, this.frame, emptyList())).troops.size
            assertEquals(listOf(0, 0, 0, 3), listOf(0L, 1_500L, 4_000L, 10_000L).map(::troopsAt))
        }
    }

    /** Những lúc app dò ô trong một trận 80 giây, khi mỗi lần dò mất [searchMs] và mỗi nhịp còn lại mất một giây. */
    private fun searchesInABattle(searchMs: Long): List<Long> {
        var now = 0L
        val costly = IconSearch { frame, icon, area, scales, minScore, limit, goodEnough ->
            now += searchMs / 2
            search.findAll(frame, icon, area, scales, minScore, limit, goodEnough)
        }
        val times = ArrayList<Long>()
        BattleReader(icons, digits = null, calibration = null, SlotLocator(icons, costly), clock = { now }).use { reader ->
            while (now < 80_000) {
                val asked = now
                assertEquals("lúc $asked ms", 3, reader.read(Frame(asked, asked, frame, emptyList())).troops.size)
                if (now > asked) times += asked
                now += 1_000
            }
        }
        return times
    }

    @Test fun `a fast phone looks for buttons several times, because a banner may cover some at first`() =
        assertEquals(listOf(0L, 2_100L, 4_200L, 10_300L), searchesInABattle(searchMs = 100))

    /** Trong lúc dò, hero đứng chờ: dò đủ bốn lần là mất gần một phần ba trận. */
    @Test fun `a slow phone that sees the buttons does not spend the battle looking for more`() =
        assertEquals(listOf(0L), searchesInABattle(searchMs = 6_000))
}
