package com.nguyennquan.rr2autofarmer.battle

import com.nguyennquan.rr2autofarmer.core.RectPx
import com.nguyennquan.rr2autofarmer.testing.GroundView
import com.nguyennquan.rr2autofarmer.testing.Pictures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.opencv.core.Core
import org.opencv.core.Mat
import org.opencv.core.Point
import org.opencv.core.Rect
import org.opencv.core.Scalar
import org.opencv.imgproc.Imgproc
import java.util.Random
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

class BattleReadersTest {
    init { Pictures.load() }

    private val area = RectPx(100, 50, 300, 70)

    private fun bar(fill: Double, color: Scalar, fromRight: Boolean = false): Mat = Pictures.noise(400, 120).also {
        Imgproc.rectangle(it, Rect(100, 50, 200, 20), Scalar(30.0, 28.0, 26.0), -1)
        val w = (200 * fill).toInt()
        if (w > 0) Imgproc.rectangle(it, Rect(if (fromRight) 300 - w else 100, 50, w, 20), color, -1)
    }

    @Test fun `bar fill is measured for both directions and colours`() {
        for (fill in listOf(0.1, 0.35, 0.6, 0.9, 1.0)) for (color in listOf(Scalar(60.0, 200.0, 50.0), Scalar(210.0, 40.0, 30.0))) {
            assertEquals(fill.toFloat(), BarReader.fill(bar(fill, color), area)!!, 0.03f)
            assertEquals(fill.toFloat(), BarReader.fill(bar(fill, color, fromRight = true), area, fromRight = true)!!, 0.03f)
        }
        assertEquals(0f, BarReader.fill(bar(0.0, Scalar(0.0, 0.0, 0.0)), area)!!, 0.03f)
    }

    @Test fun `a region that is not a bar gives nothing`() {
        assertNull(BarReader.fill(Pictures.noise(400, 120, blur = 1.0, low = 0.0, high = 255.0), RectPx(100, 20, 300, 100)))
    }

    private fun slot(brightness: Double): Mat = Pictures.noise(200, 200, seed = 9, low = 60.0, high = 230.0).also { Core.multiply(it, Scalar.all(brightness), it) }

    @Test fun `a slot is ready only when it is bright`() {
        val reader = SlotReader()
        val r = RectPx(40, 40, 160, 160)
        assertTrue(reader.read(slot(1.0), r, 1).ready)
        assertFalse(reader.read(slot(0.45), r, 1).ready)
        assertTrue(reader.read(slot(0.97), r, 1).ready)
    }

    @Test fun `a partly darkened slot is still cooling down`() {
        val reader = SlotReader()
        val r = RectPx(40, 40, 160, 160)
        reader.read(slot(1.0), r, 2)
        val half = slot(1.0).also { m -> m.submat(Rect(40, 40, 120, 60)).let { Core.multiply(it, Scalar.all(0.4), it) } }
        assertFalse(reader.read(half, r, 2).ready)
    }

    @Test fun `camera movement is measured in screen pixels`() {
        val world = Pictures.noise(1600, 1000, seed = 3, blur = 6.0)
        fun view(x: Int, y: Int) = Mat(world, Rect(x, y, 1280, 720)).clone()
        val motion = CameraMotionEstimator()
        assertNull("khung hình đầu chưa có gì để so", motion.update(view(100, 100)))
        val moved = motion.update(view(130, 112))!!
        assertEquals(-30f, moved.dx, 4f); assertEquals(-12f, moved.dy, 4f)
        assertTrue(moved.isMoving)
        val still = motion.update(view(130, 112))!!
        assertEquals(0f, still.dx, 1f); assertEquals(0f, still.dy, 1f)
        assertFalse(still.isMoving)
    }

    /** Đo trên máy ảo: máy chậm thì giữa hai lần nhìn hero đã đi gần 300 đơn vị, không còn đủ phần nền chung để so. */
    @Test fun `a walk too long to be measured is still a walk`() {
        val world = Pictures.noise(2400, 2000, seed = 3, blur = 6.0)
        fun view(x: Int, y: Int) = Mat(world, Rect(x, y, 1280, 720)).clone()
        for ((dx, dy) in listOf(70 to 270, 200 to 200, 500 to 0, 400 to 300)) {
            val motion = CameraMotionEstimator()
            motion.update(view(300, 300))
            val far = motion.update(view(300 + dx, 300 + dy))!!
            assertTrue("$dx, $dy: $far", far.isMoving)
            assertFalse("đứng lại", motion.update(view(300 + dx, 300 + dy))!!.isMoving)
        }
    }

    /** Camera của game nhìn chéo xuống: phần đất gần trôi nhanh gấp nhiều lần phần xa, không như một tấm nền phẳng. */
    @Test fun `under the camera of the game every step is seen and standing is standing`() {
        val ground = GroundView()
        val road = 0.7
        for (troops in listOf(0, 10)) for (far in listOf(0.0, 0.2, 0.5, 1.0, 1.5, 2.0, 3.0, 5.0)) {
            fun look(at: Double, moment: Int) = ground.at(at * cos(road), at * sin(road), road + GroundView.ASIDE).also { crowd(it, moment, troops) }
            val motion = CameraMotionEstimator()
            motion.update(look(0.0, 1))
            val seen = motion.update(look(far, 2))!!
            val what = "đi $far đơn vị giữa $troops quân: $seen"
            // Giữa đám đông thì được phép nói là không rõ, vì khi đó bộ dẫn hero cứ đi tiếp.
            if (far == 0.0) assertTrue(what, if (troops == 0) seen.isClear && !seen.isMoving else !seen.isMoving) else assertTrue(what, seen.isMoving || !seen.isClear)
            if (troops == 0 && far in 0.1..0.5) assertEquals(what, far * ONE_UNIT, hypot(seen.dx, seen.dy) / 720.0, far * ONE_UNIT / 4)
        }
    }

    /** Hero và quân: các hình nhiều màu quanh giữa màn hình, mỗi lúc một chỗ khác. */
    private fun crowd(on: Mat, moment: Int, count: Int) {
        val random = Random(moment.toLong())
        repeat(count) {
            val x = 640 + random.nextGaussian() * 170; val y = 330 + random.nextGaussian() * 80
            Imgproc.circle(on, Point(x, y), 16 + random.nextInt(14), Scalar(40.0 + random.nextInt(200), 40.0 + random.nextInt(200), 40.0 + random.nextInt(200)), -1)
        }
    }

    @Test fun `explosions and flashes on a still background are not a walk`() {
        val world = Pictures.noise(1280, 720, seed = 4, blur = 6.0)
        val motion = CameraMotionEstimator()
        motion.update(world.clone())
        val blast = world.clone().also { Imgproc.circle(it, Point(640.0, 330.0), 170, Scalar(250.0, 190.0, 60.0), -1) }
        assertFalse("vụ nổ giữa màn hình", motion.update(blast)!!.isMoving)
        motion.update(world.clone())
        val flash = world.clone().also { it.convertTo(it, -1, 0.7, 70.0) }
        assertFalse("cả màn hình sáng lên", motion.update(flash)!!.isMoving)
    }

    @Test fun `an animated hero on a still background is not camera movement`() {
        val world = Pictures.noise(1280, 720, seed = 4, blur = 6.0)
        val motion = CameraMotionEstimator()
        fun frame(x: Double) = world.clone().also { Imgproc.circle(it, Point(x, 380.0), 45, Scalar(240.0, 200.0, 40.0), -1) }
        motion.update(frame(600.0))
        assertFalse(motion.update(frame(660.0))!!.isMoving)
    }

    private companion object {
        /** Hero đi một đơn vị trên đường thì mặt đất dưới chân trôi 0,095 chiều cao màn hình. */
        const val ONE_UNIT = 0.095
    }
}
