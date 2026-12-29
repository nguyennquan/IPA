package com.nguyennquan.rr2autofarmer.simulator

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Luật của game mô phỏng mà các bài kiểm thử trên thiết bị dựa vào. */
class WorldTest {
    private var clock = 0L
    private val world = World { clock }

    /** App mở rương theo thứ tự người dùng chọn, nên phần thưởng không được phụ thuộc vào rương nào. */
    @Test fun `whichever chests are opened, the first pays pearls, the next an item, and then comes the trap`() {
        for ((first, second, third) in listOf(listOf(0, 4, 1), listOf(5, 1, 3))) {
            world.start(Scenario(trapAt = 3), Scene.CHAMBER)
            val before = world.pearls
            world.openChest(first)
            assertEquals("rương $first", before + World.CHEST_PEARLS, world.pearls)
            assertEquals(Scene.CHAMBER, world.scene)
            world.openChest(second)
            assertEquals("rương $second", Scene.ITEM, world.scene)
            world.press(Press.KEEP)
            world.openChest(third)
            assertEquals("rương $third", Scene.TRAP, world.scene)
            assertEquals(before + World.CHEST_PEARLS, world.pearls)
        }
    }

    @Test fun `every battle is written down with its time and how far the hero got`() {
        world.start(Scenario(battleMs = 10_000), Scene.BATTLE)
        world.steer(300f, 200f)
        while (world.scene == Scene.BATTLE) { clock += 100; world.tick() }
        val fight = world.journal.fights.single()
        assertFalse(fight.won)
        assertEquals(10, fight.seconds)
        assertTrue("hero đã đi ${fight.along} trên ${fight.length}", fight.along > 5f && fight.along < fight.length)
    }

    @Test fun `summoned soldiers walk with the hero until the battle is over`() {
        world.start(Scenario(), Scene.BATTLE)
        assertEquals("chưa gọi quân", 0, world.soldiers)
        clock += 5_000
        world.tapSlot(troop = true, index = 0)
        val called = world.soldiers
        assertTrue("$called quân", called > 0)
        world.tapSlot(troop = true, index = 0)
        assertEquals("ô còn đang hồi thì không có thêm quân", called, world.soldiers)
        world.start(Scenario(), Scene.BATTLE)
        assertEquals("trận mới", 0, world.soldiers)
    }
}
