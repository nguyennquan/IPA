package com.nguyennquan.rr2autofarmer.simulator

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/** Một điểm trên mặt đất, tính bằng đơn vị của game: một ô đường dài năm đơn vị. */
class Spot(val x: Float, val y: Float)

/** Hình của một điểm trên màn hình, tính bằng đơn vị UI từ giữa màn hình. [scale] là một đơn vị nằm ngang ở đó dài bao nhiêu. */
class Shown(val right: Float, val up: Float, val scale: Float)

/** Góc phải quay để đi từ hướng [from] sang hướng [to], trong khoảng -π..π. */
private fun turn(from: Float, to: Float): Float = atan2(sin(to - from), cos(to - from))

/**
 * Con đường ghép từ các ô như trong game: `S` là ô thẳng, `L` là ô rẽ trái, `R` là ô rẽ phải. Hết [pattern] thì lặp lại từ đầu nên
 * đường dài bao nhiêu cũng được.
 */
class Road(private val pattern: String) {
    private class Tile(val x: Float, val y: Float, val direction: Float, val bend: Int, val from: Float) {
        val length = if (bend == 0) SIZE else BEND * PI.toFloat() / 2

        fun directionAt(s: Float) = direction + bend * s / BEND

        fun at(s: Float): Spot = if (bend == 0) Spot(x + s * cos(direction), y + s * sin(direction)) else {
            val now = directionAt(s)
            Spot(x + bend * BEND * (sin(now) - sin(direction)), y - bend * BEND * (cos(now) - cos(direction)))
        }

        /** Chỗ gần [spot] nhất trên ô này, tính từ đầu ô. */
        fun nearest(spot: Spot): Float {
            val dx = spot.x - x; val dy = spot.y - y
            val s = if (bend == 0) dx * cos(direction) + dy * sin(direction) else {
                val outX = dx + bend * BEND * sin(direction); val outY = dy - bend * BEND * cos(direction)
                bend * turn(direction, atan2(bend * outX, -bend * outY)) * BEND
            }
            return s.coerceIn(0f, length)
        }
    }

    private val tiles = arrayListOf(tile(0, null))

    private fun tile(index: Int, before: Tile?): Tile {
        val bend = when (pattern[index % pattern.length]) { 'L' -> 1; 'R' -> -1; else -> 0 }
        val start = before?.at(before.length) ?: Spot(0f, 0f)
        return Tile(start.x, start.y, before?.directionAt(before.length) ?: 0f, bend, before?.let { it.from + it.length } ?: 0f)
    }

    private fun get(index: Int): Tile {
        while (tiles.size <= index) tiles += tile(tiles.size, tiles.last())
        return tiles[index]
    }

    private fun indexAt(along: Float): Int {
        while (tiles.last().from + tiles.last().length < along) get(tiles.size)
        return tiles.binarySearch { it.from.compareTo(along) }.let { if (it >= 0) it else (-it - 2).coerceAtLeast(0) }
    }

    fun lengthOf(count: Int): Float = get(count).from

    fun at(along: Float): Spot = tiles[indexAt(along)].let { it.at(along - it.from) }

    fun directionAt(along: Float): Float = tiles[indexAt(along)].let { it.directionAt(along - it.from) }

    /** Chỗ gần [spot] nhất trên đường, chỉ xét các ô quanh [along]. */
    fun nearest(spot: Spot, along: Float): Float {
        val index = indexAt(along)
        return (maxOf(index - 1, 0)..index + 1).map { get(it) }.map { it.from + it.nearest(spot) }
            .minBy { val there = at(it); hypot(there.x - spot.x, there.y - spot.y) }
    }

    private companion object {
        const val SIZE = 5f

        /** Ô rẽ đi từ giữa cạnh này sang giữa cạnh bên, nên là một phần tư vòng tròn bán kính nửa ô. */
        const val BEND = SIZE / 2
    }
}

/**
 * Camera trong trận của game (`Battle::updateCamera`): cách hero 7,5 đơn vị ra sau và 7,5 đơn vị lên cao, nhìn thẳng vào chân hero, góc
 * nhìn 45 độ. Nó xoay theo con đường, sao cho lối đi luôn chếch lên bên phải màn hình, nhưng xoay từ từ.
 */
class Camera(road: Float) {
    /** Hướng nhìn trên mặt đất. */
    var angle = road + ASIDE
        private set
    private var turning = 0f

    fun follow(road: Float, seconds: Float) {
        val off = turn(angle, road + ASIDE)
        val side = if (off < 0) -1 else 1
        turning = side * minOf(side * turning + seconds * TURN_FASTER, sqrt(TURN_LIMIT * abs(off)))
        angle += if (side * turning * seconds > abs(off)) off else turning * seconds
    }

    /** Điểm cách hero ([dx], [dy]) trên mặt đất và cao [height] thì nằm ở đâu trên màn hình. */
    fun project(dx: Float, dy: Float, height: Float = 0f): Shown {
        val ahead = dx * cos(angle) + dy * sin(angle)
        val aside = dx * sin(angle) - dy * cos(angle)
        val depth = ahead + 2 * AWAY - height
        return Shown(LENS * aside / (depth * HALF_ROOT), LENS * (ahead + height) / depth, LENS / (depth * HALF_ROOT))
    }

    /** Như [project] cho cả mặt đất: ma trận 3x3 đổi vị trí so với hero sang đơn vị UI từ giữa màn hình, chiều dọc hướng xuống. */
    fun matrix(): FloatArray {
        val c = cos(angle); val s = sin(angle); val wide = LENS / HALF_ROOT
        return floatArrayOf(wide * s, -wide * c, 0f, -LENS * c, -LENS * s, 0f, c, s, 2 * AWAY)
    }

    /** Chỗ trên mặt đất nằm dưới một điểm của màn hình, tính từ hero. */
    fun ground(right: Float, up: Float): Spot {
        val ahead = 2 * AWAY * up / (LENS - up)
        return along(right * (ahead + 2 * AWAY) * HALF_ROOT / LENS, ahead)
    }

    /** Đi sang phải [aside] và ra xa [ahead], theo hướng nhìn của camera. */
    fun along(aside: Float, ahead: Float) = Spot(ahead * cos(angle) + aside * sin(angle), ahead * sin(angle) - aside * cos(angle))

    companion object {
        const val AWAY = 7.5f

        /** Trong mã: camera đứng ở hướng của đường trừ 2,4 radian. */
        private const val ASIDE = PI.toFloat() - 2.4f
        private const val TURN_FASTER = 0.75f
        private const val TURN_LIMIT = 1.5f
        const val HALF_ROOT = 0.70710678f

        /** Màn hình cao 640 đơn vị UI và nhìn được 45 độ. */
        const val LENS = 772.548f
    }
}

/**
 * Hero đi trên [road], theo các con số đọc được trong mã và dữ liệu của game 12.11.0: nhanh nhất 3 đơn vị mỗi giây, tăng tốc trong 0,2
 * giây, nhả tay thì trượt thêm nửa giây, gặp tường thì trượt dọc theo tường. Trên đường có [fights] chướng ngại vật chắn ngang; hero tự
 * đánh nên chỉ cần đứng trước nó đủ lâu.
 *
 * [stick] là chế độ điều khiển "Cần" của game: hướng đi tính từ chỗ ngón tay đặt xuống, không phải từ hero.
 */
class March(val road: Road, tiles: Int, private val fights: Int, private val stick: Boolean = false, fightSeconds: Float = FIGHT_SECONDS) {
    val length = if (tiles == Int.MAX_VALUE) Float.POSITIVE_INFINITY else road.lengthOf(tiles)
    val camera = Camera(road.directionAt(0f))

    /** Hero đã đi tới đâu trên đường, và lệch bao nhiêu sang trái so với giữa đường. */
    var along = 0f
        private set
    private var aside = 0f
    val hero: Spot get() = road.at(along).let { Spot(it.x - aside * sin(road.directionAt(along)), it.y + aside * cos(road.directionAt(along))) }
    val arrived: Boolean get() = along >= length

    private val left = FloatArray(fights) { fightSeconds }
    private var finger: Spot? = null
    private var firstTouch: Spot? = null
    private var speedX = 0f
    private var speedY = 0f

    fun obstacleAt(index: Int): Float = length * (index + 1) / (fights + 1)

    /** Các chướng ngại vật còn đứng. */
    val obstacles: List<Int> get() = left.indices.filter { left[it] > 0 }

    /** Ngón tay đang đặt ở đâu, tính bằng đơn vị UI từ giữa màn hình. */
    fun steer(right: Float, up: Float) {
        finger = Spot(right, up)
        if (firstTouch == null) firstTouch = finger
    }

    fun release() {
        finger = null
        firstTouch = null
    }

    fun advance(seconds: Float) {
        var rest = seconds
        while (rest > 0) {
            step(minOf(rest, STEP))
            rest -= STEP
        }
    }

    private fun step(seconds: Float) {
        val wish = wish()
        val change = hypot(wish.x - speedX, wish.y - speedY)
        val most = seconds * if (finger == null) SLOWER else FASTER
        val part = if (change <= most) 1f else most / change
        speedX += (wish.x - speedX) * part
        speedY += (wish.y - speedY) * part

        val spot = hero.let { Spot(it.x + speedX * SPEED * seconds, it.y + speedY * SPEED * seconds) }
        val next = left.indices.firstOrNull { left[it] > 0 }
        val stop = if (next == null) length else obstacleAt(next) - TOUCHING
        along = road.nearest(spot, along).coerceAtMost(stop)
        val middle = road.at(along); val direction = road.directionAt(along)
        aside = ((spot.y - middle.y) * cos(direction) - (spot.x - middle.x) * sin(direction)).coerceIn(-ROOM, ROOM)
        if (next != null && along >= obstacleAt(next) - REACH) left[next] -= seconds

        val behind = road.at(maxOf(along - LOOK, 0f)); val before = road.at(minOf(along + LOOK, length))
        camera.follow(atan2(before.y - behind.y, before.x - behind.x), seconds)
    }

    /** Hướng và tốc độ người chơi muốn, 1 là nhanh nhất. */
    private fun wish(): Spot {
        val at = finger ?: return Spot(0f, 0f)
        if (!stick) {
            val there = camera.ground(at.x, at.y)
            val far = hypot(there.x, there.y)
            val speed = minOf(1f, far * SPEED_PER_UNIT)
            return if (far == 0f) there else Spot(there.x / far * speed, there.y / far * speed)
        }
        val from = firstTouch ?: at
        val push = hypot(at.x - from.x, at.y - from.y)
        if (push < STICK * 0.1f) return Spot(0f, 0f)
        val speed = minOf(1f, minOf(push, STICK) / STICK * 4 / 3)
        // Game xoay hướng của cần theo camera đang cúi 45 độ, nên phần "lên trên" chỉ còn 0,71 trên mặt đất.
        return camera.along((at.x - from.x) / push * speed, (at.y - from.y) / push * speed * Camera.HALF_ROOT)
    }

    companion object {
        const val SPEED = 3f
        private const val FASTER = 5f
        private const val SLOWER = 2f
        private const val SPEED_PER_UNIT = 0.598f

        /** Lối đi rộng 3 đơn vị, hero có bán kính 0,3. */
        const val ROOM = 1.5f - 0.3f

        /** Camera lấy hướng của đường từ hai điểm cách hero năm đơn vị về hai phía. */
        private const val LOOK = 5f

        /** Cần đẩy hết cỡ khi ngón tay cách chỗ đặt xuống một phần tám chiều cao màn hình. */
        private const val STICK = 80f

        private const val REACH = 1.3f
        private const val TOUCHING = 0.5f

        /** Hero cấp 1 một mình phá tường gỗ cấp 1 mất mười giây; có quân đi cùng thì nhanh hơn. */
        const val FIGHT_SECONDS = 6f
        private const val STEP = 0.05f
    }
}
