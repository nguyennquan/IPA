package com.nguyennquan.rr2autofarmer.simulator

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LightingColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.view.MotionEvent
import android.view.View
import java.util.Locale
import java.util.Random
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt

/** Vẽ [World] và chuyển mỗi lần chạm thành thao tác. Mọi hình ở đây đều tự vẽ, không lấy gì từ game thật. */
class SimulatorView(context: Context, private val world: World) : View(context) {
    private var layout = Layout(1280, 720)
    private val icons = HashMap<Int, Drawable>()
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD) }
    private val ground = Paint(Paint.FILTER_BITMAP_FLAG).apply { shader = BitmapShader(gravel(), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT) }
    private val groundView = Matrix()
    private val lens = Matrix()
    private val dimmed = Paint().apply { colorFilter = LightingColorFilter(Color.rgb(0xA0, 0xA0, 0xA0), 0) }

    /** Một ngón tay đang đặt trên thứ nhấn được; [act] chỉ chạy khi nó nhấc lên ngay tại đó. */
    private class Hold(val on: RectF, val button: Button?, val act: () -> Unit) {
        var inside = true
    }

    private val holds = HashMap<Int, Hold>()

    /** Ngón tay đang dẫn hero. */
    private var steering = -1

    private val nextFrame = Runnable(::invalidate)

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        world.onChange = ::postInvalidateOnAnimation
    }

    override fun onDetachedFromWindow() {
        world.onChange = {}
        super.onDetachedFromWindow()
    }

    override fun onSizeChanged(w: Int, h: Int, oldW: Int, oldH: Int) {
        layout = Layout(w, h)
    }

    // --- chạm ---

    @SuppressLint("ClickableViewAccessibility") // đây là màn hình game giả lập, không phải giao diện cho người dùng
    override fun onTouchEvent(event: MotionEvent): Boolean = synchronized(world) {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> down(event, event.actionIndex)
            MotionEvent.ACTION_MOVE -> { follow(event); steer(event) }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> up(event, event.actionIndex)
            MotionEvent.ACTION_CANCEL -> { holds.clear(); release() }
        }
        postInvalidateOnAnimation()
        true
    }

    private fun down(event: MotionEvent, index: Int) {
        val id = event.getPointerId(index)
        val x = event.getX(index) / layout.pixelsPerUnit; val y = event.getY(index) / layout.pixelsPerUnit
        world.journal.touches++
        if (world.scene == Scene.TOUCHPAD) { world.journal.points += onScreen(event, index); return }
        val hold = under(x, y)
        when {
            hold != null -> holds[id] = hold
            world.scene == Scene.BATTLE -> { steering = id; steer(event) }
            else -> world.journal.missed++
        }
    }

    private fun under(x: Float, y: Float): Hold? {
        layout.buttons(world.scene).firstOrNull { it.bounds.contains(x, y) }?.let { return Hold(it.bounds, it) { world.press(it.press) } }
        fun first(count: Int, area: (Int) -> RectF, act: (Int) -> Unit) = (0 until count).firstOrNull { area(it).contains(x, y) }?.let { Hold(area(it), null) { act(it) } }
        return when (world.scene) {
            Scene.BATTLE -> first(world.troops.size, layout::troopSlot) { world.tapSlot(troop = true, it) } ?: first(world.spells.size, layout::spellSlot) { world.tapSlot(troop = false, it) }
            Scene.CHAMBER -> first(world.scenario.chests, layout::chest, world::openChest)
            else -> null
        }
    }

    /** Ngón tay trượt ra khỏi nút thì nút không còn được nhấn, trượt trở vào thì lại được. */
    private fun follow(event: MotionEvent) {
        for (i in 0 until event.pointerCount) holds[event.getPointerId(i)]?.let { it.inside = it.on.contains(event.getX(i) / layout.pixelsPerUnit, event.getY(i) / layout.pixelsPerUnit) }
    }

    private fun steer(event: MotionEvent) {
        val index = event.findPointerIndex(steering)
        if (steering < 0 || index < 0) return
        world.steer(event.getX(index) / layout.pixelsPerUnit - layout.centerX, layout.centerY - event.getY(index) / layout.pixelsPerUnit)
    }

    private fun onScreen(event: MotionEvent, index: Int): Pair<Float, Float> {
        val corner = IntArray(2).also(::getLocationOnScreen)
        return event.getX(index) + corner[0] to event.getY(index) + corner[1]
    }

    private fun up(event: MotionEvent, index: Int) {
        if (world.scene == Scene.TOUCHPAD) world.journal.lifts += onScreen(event, index)
        val id = event.getPointerId(index)
        if (id == steering) release()
        follow(event)
        val hold = holds.remove(id) ?: return
        // Màn hình đã đổi thì thứ dưới ngón tay không còn là thứ đã nhấn xuống.
        if (hold.inside && under(hold.on.centerX(), hold.on.centerY())?.button?.press == hold.button?.press) hold.act() else hold.button?.let { world.leave(it.press) }
    }

    private fun release() {
        steering = -1
        world.release()
    }

    // --- vẽ ---

    override fun onDraw(canvas: Canvas) {
        synchronized(world) {
            world.tick()
            canvas.save()
            canvas.scale(layout.pixelsPerUnit, layout.pixelsPerUnit)
            canvas.draw(world.scene)
            canvas.restore()
            removeCallbacks(nextFrame)
            if (world.sceneMs < FADE_MS) postOnAnimation(nextFrame) else postDelayed(nextFrame, world.scenario.frameMs)
        }
    }

    private fun Canvas.draw(scene: Scene) {
        save()
        when (scene) {
            Scene.TOUCHPAD -> drawColor(Color.rgb(24, 26, 40))
            Scene.LOADING -> { castle(); caption("Loading") }
            Scene.CONNECTING -> { castle(); caption("Connecting...") }
            Scene.BATTLE_LOADING -> { drawColor(Color.rgb(28, 34, 56)); caption("Loading") }
            Scene.CASTLE -> { castle(); resources() }
            Scene.BATTLE -> battle()
            Scene.STRANGE -> { drawColor(Color.rgb(90, 40, 70)); strange() }
            Scene.SEARCHING -> popup(over = Scene.CASTLE) { panel(layout.opponentPanel, Color.rgb(66, 84, 132)); spinner() }
            Scene.OPPONENT -> popup(over = Scene.CASTLE) { opponent() }
            Scene.PAUSED -> popup(over = Scene.BATTLE) { dialog("Battle paused") }
            Scene.REVIVE -> popup(over = Scene.BATTLE) { dialog("Your hero has fallen", layout.revive, 30f) }
            Scene.VICTORY -> popup(over = Scene.BATTLE) { result("VICTORY!", crowns = 3) }
            Scene.DEFEAT -> popup(over = Scene.BATTLE) { result("DEFEAT!", crowns = 0) }
            Scene.CHAMBER -> popup(over = Scene.CASTLE) { chamber() }
            Scene.ITEM -> popup(over = Scene.CASTLE) { dialog("NEW ITEM") }
            Scene.TRAP -> popup(over = Scene.CASTLE) { dialog("Better luck next time") }
            Scene.CONNECTION_LOST -> popup(over = world.returnTo) { dialog("Please check your internet connection") }
            Scene.OFFER -> popup(over = world.returnTo) { dialog("Special offer!") }
        }
        layout.buttons(scene).forEach { button(it) }
        restore()
    }

    /**
     * Như trong mã của game: hộp thoại hiện dần trong 133 ms, vừa hiện vừa trượt 15 đơn vị, và làm tối một nửa mọi thứ phía
     * sau, kể cả các nút. Hộp mở từ một hộp khác thì nền đã tối sẵn.
     */
    private fun Canvas.popup(over: Scene, content: Canvas.() -> Unit) {
        draw(if (over == Scene.BATTLE) Scene.BATTLE else Scene.CASTLE)
        drawColor(Color.argb((HALF_DARK * if (world.before in POPUPS) 1f else shown()).toInt(), 0, 0, 0))
        translate(0f, (1 - shown()) * 15)
        content()
    }

    private fun shown(): Float = (world.sceneMs / FADE_MS.toFloat()).coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }

    private fun Canvas.castle() {
        val w = layout.width; val h = layout.height
        drawColor(Color.rgb(126, 178, 214))
        shape(Color.rgb(96, 148, 92)) { moveTo(0f, h * 0.62f); quadTo(w * 0.3f, h * 0.45f, w * 0.62f, h * 0.6f); quadTo(w * 0.85f, h * 0.7f, w, h * 0.58f); lineTo(w, h); lineTo(0f, h) }
        shape(Color.rgb(120, 116, 130)) {
            val x = w * 0.42f; val y = h * 0.34f
            moveTo(x, y); for (i in 0 until 5) { lineTo(x + i * 48 + 24, y); lineTo(x + i * 48 + 24, y + 22); lineTo(x + i * 48 + 48, y + 22); lineTo(x + i * 48 + 48, y) }
            lineTo(x + 240, h * 0.66f); lineTo(x, h * 0.66f)
        }
        shape(Color.rgb(170, 70, 60)) { moveTo(w * 0.42f + 90, h * 0.34f); lineTo(w * 0.42f + 120, h * 0.2f); lineTo(w * 0.42f + 150, h * 0.34f) }
    }

    private fun Canvas.resources() {
        val values = listOf(Coin.GOLD to world.gold, Coin.GEM to world.gems, Coin.PEARL to world.pearls, Coin.FOOD to world.food)
        values.forEachIndexed { row, (coin, amount) ->
            val at = layout.balance(row)
            panel(RectF(at.left, at.top + 14, at.right, at.bottom - 13), Color.rgb(44, 40, 62))
            icon(coin.icon, at.left + 32, at.centerY(), if (coin == Coin.FOOD) 57.6f else 64f)
            text("%,d".format(Locale.US, amount), at.left + 72, at.centerY() + 3, 20f, Paint.Align.LEFT)
        }
    }

    private fun Canvas.opponent() {
        val p = layout.opponentPanel
        panel(p, Color.rgb(66, 84, 132))
        val name = p.top + 58
        icon(R.drawable.icon_crown, p.left + 60, name, 48f)
        text(NAMES[world.opponent % NAMES.size] + " " + (world.opponent + 1), p.left + 95, name, 30f, Paint.Align.LEFT)
        icon(R.drawable.icon_trophy, p.right - 190, name, 40f)
        text("${world.cup}", p.right - 162, name, 16f, Paint.Align.LEFT)
        text("MAXIMUM REWARD:", p.centerX(), p.top + 130, 16f)
        val reward = p.top + 176
        icon(R.drawable.icon_gold, p.left + 190, reward, 36f)
        text("%,d".format(Locale.US, 900 + world.opponent * 13), p.left + 216, reward, 30f, Paint.Align.LEFT)
        icon(R.drawable.icon_trophy, p.right - 250, reward, 36f)
        text("${world.gain}", p.right - 224, reward, 30f, Paint.Align.LEFT)
    }

    private fun Canvas.battle() {
        val march = world.march
        save()
        translate(layout.centerX, layout.centerY)
        field(march)
        soldiers(march.camera)
        circle(0f, 0f, 30f, Color.rgb(60, 48, 40)); circle(0f, -26f, 26f, Color.rgb(196, 60, 58)); circle(0f, -56f, 16f, Color.rgb(238, 200, 160))
        bar(RectF(-50f, -100f, 50f, -86f), world.health, Color.rgb(92, 220, 96))
        restore()
        bar(RectF(layout.centerX - 160, 26f, layout.centerX + 160, 44f), march.along / march.length, Color.rgb(240, 196, 70))
        for (i in world.troops.indices) slot(layout.troopSlot(i), R.drawable.frame_troop, R.drawable.icon_troop, world.troops[i])
        for (i in world.spells.indices) slot(layout.spellSlot(i), R.drawable.frame_spell, if (i == World.HEAL_SLOT) R.drawable.spell_heal else R.drawable.spell_fire, world.spells[i])
    }

    /** Con đường, tường hai bên và những thứ chắn đường, nhìn qua camera của game. Gốc tọa độ là chân hero, ở giữa màn hình. */
    private fun Canvas.field(march: March) {
        val hero = march.hero
        groundView.setScale(1 / PER_UNIT, 1 / PER_UNIT)
        groundView.postTranslate(-(hero.x % (GRAVEL / PER_UNIT)), -(hero.y % (GRAVEL / PER_UNIT)))
        groundView.postConcat(lens.apply { setValues(march.camera.matrix()) })
        ground.shader.setLocalMatrix(groundView)
        drawRect(-layout.centerX, -layout.centerY, layout.centerX, layout.centerY, ground)

        /** Điểm cách giữa đường [aside] đơn vị về bên trái, ở quãng [along] và độ cao [height]. */
        fun spot(along: Float, aside: Float, height: Float = 0f): Shown {
            val middle = march.road.at(along); val direction = march.road.directionAt(along)
            return march.camera.project(middle.x - aside * sin(direction) - hero.x, middle.y + aside * cos(direction) - hero.y, height)
        }
        fun outline(color: Int, points: List<Shown>) = shape(color) {
            points.forEachIndexed { i, p -> if (i == 0) moveTo(p.right, -p.up) else lineTo(p.right, -p.up) }
        }
        fun strip(from: Float, to: Float, left: Float, right: Float, color: Int) {
            val steps = (0..ceil((to - from) / CURVE_STEP).toInt()).map { minOf(from + it * CURVE_STEP, to) }
            outline(color, steps.map { spot(it, left) } + steps.asReversed().map { spot(it, right) })
        }
        fun barrier(along: Float, height: Float, color: Int) {
            outline(color, listOf(spot(along, HALF_ROAD), spot(along, -HALF_ROAD), spot(along, -HALF_ROAD, height), spot(along, HALF_ROAD, height)))
            outline(LIGHT_STONE, listOf(spot(along, HALF_ROAD, height), spot(along, -HALF_ROAD, height), spot(along + 0.5f, -HALF_ROAD, height), spot(along + 0.5f, HALF_ROAD, height)))
        }

        val from = floor(march.along - BEHIND); val to = minOf(march.along + AHEAD, march.length)
        strip(from, to, HALF_ROAD, -HALF_ROAD, Color.argb(120, 214, 172, 108))
        for (block in 0 until ceil(to - from).toInt()) for (side in listOf(HALF_ROAD, -HALF_ROAD)) {
            val at = from + block
            strip(at, minOf(at + 1, to), side, side * 1.25f, if (at.toInt() % 2 == 0) LIGHT_STONE else DARK_STONE)
        }
        if (march.length < march.along + AHEAD) barrier(march.length, 3f, DARK_STONE)
        for (i in march.obstacles.asReversed()) if (march.obstacleAt(i) < march.along + AHEAD) barrier(march.obstacleAt(i), 1.3f, Color.rgb(134, 86, 46))
    }

    /** Quân đi thành đám quanh hero nên gần như không rời chỗ trên màn hình, chỉ mặt đất dưới chân họ là trôi. */
    private fun Canvas.soldiers(camera: Camera) {
        for (i in 0 until world.soldiers) {
            val direction = i * GOLDEN_ANGLE
            val away = 1.1f + 0.5f * sqrt(i.toFloat()) + 0.15f * sin(world.time / 250f + i)
            fun ball(height: Float, radius: Float, color: Int) = camera.project(away * cos(direction), away * sin(direction), height).let { circle(it.right, -it.up, radius * it.scale, color) }
            ball(0.35f, 0.25f, UNIFORMS[i % UNIFORMS.size])
            ball(0.8f, 0.15f, Color.rgb(232, 190, 150))
        }
    }

    private fun Canvas.slot(at: RectF, frame: Int, picture: Int, slot: Slot) {
        icon(picture, at.centerX(), at.centerY(), at.width() * 0.96f)
        icon(frame, at.centerX(), at.centerY(), at.width())
        if (!slot.isReady(world.time)) circle(at.centerX(), at.centerY(), at.width() * 0.5f, Color.argb(165, 0, 0, 0))
    }

    private fun Canvas.result(title: String, crowns: Int) {
        val p = layout.opponentPanel
        panel(p, Color.rgb(72, 64, 118))
        text(title, p.centerX(), p.top + 74, 52f, fill = Color.rgb(255, 214, 92))
        for (i in 0 until crowns) icon(R.drawable.icon_crown, p.centerX() - 90 + i * 90, p.top + 180, 70f)
        icon(R.drawable.icon_gold, p.centerX() - 50, p.top + 270, 36f)
        text(if (crowns > 0) "700" else "0", p.centerX() - 24, p.top + 270, 30f, Paint.Align.LEFT)
    }

    private fun Canvas.chamber() {
        val p = layout.chamber
        panel(p, Color.rgb(58, 46, 88))
        text("Chamber of Fortune", p.centerX(), p.top + 48, 34f)
        text("Pick a chest", p.centerX(), p.top + 96, 20f)
        for (i in 0 until world.scenario.chests) {
            val at = layout.chest(i)
            val open = i in world.opened
            rect(at, if (open) Color.rgb(70, 56, 48) else Color.rgb(150, 92, 44))
            rect(RectF(at.left, at.top + at.height() * 0.38f, at.right, at.top + at.height() * 0.5f), Color.rgb(222, 178, 78))
            if (world.heldPearls(i)) { icon(R.drawable.icon_pearl, at.centerX() - 18, at.centerY() + 22, 34f); text("${World.CHEST_PEARLS}", at.centerX() + 6, at.centerY() + 22, 24f, Paint.Align.LEFT) }
            if (!open) circle(at.centerX(), at.centerY(), 12f, Color.rgb(250, 226, 140))
        }
    }

    private fun Canvas.dialog(message: String, p: RectF = layout.popup, below: Float = 95f) {
        panel(p, Color.rgb(66, 84, 132))
        text(message, p.centerX(), p.top + below, 16f)
    }

    /** Màn hình không có chữ hay nút nào app biết. */
    private fun Canvas.strange() {
        for (i in 0 until 7) { rect(RectF(120f + i * 130, 150f + i * 40, 210f + i * 130, 230f + i * 40), Color.rgb(200 - i * 20, 90 + i * 20, 120)); circle(180f + i * 140, 520f - i * 30, 34f, Color.rgb(90, 200 - i * 15, 210)) }
    }

    /** Nút đang được nhấn thì thụt xuống 4 đơn vị và tối còn 0,627, đúng như trong mã của game. */
    private fun Canvas.button(b: Button) {
        if (holds.values.none { it.inside && it.button?.press == b.press }) return face(b)
        saveLayer(b.bounds.left, b.bounds.top, b.bounds.right, b.bounds.bottom + 4, dimmed)
        translate(0f, 4f)
        face(b)
        restore()
    }

    /** Nút có giá: nhãn ở trên, hàng dưới là icon tiền rồi con số, cả hàng canh giữa nút. */
    private fun Canvas.face(b: Button) {
        b.icon?.let { return icon(it, b.bounds.centerX(), b.bounds.centerY(), b.bounds.width()) }
        panel(b.bounds, Color.rgb(196, 128, 36))
        val middle = b.bounds.centerX()
        val price = b.price
        if (price == null) return text(b.label.orEmpty(), middle, b.bounds.centerY(), 20f)
        val name = b.bounds.top + b.bounds.height() * 0.3f; val row = b.bounds.top + b.bounds.height() * 0.71f
        text(b.label.orEmpty(), middle, name, 20f)
        val coin = if (price.coin == null) 0f else 40f
        val start = middle - (coin + width(price.text, 36f)) / 2
        price.coin?.let { icon(it.icon, start + 16, row, 32f) }
        text(price.text, start + coin, row, 36f, Paint.Align.LEFT)
    }

    private fun Canvas.caption(message: String) = text(message, layout.centerX, layout.height * 0.72f, 30f)

    private fun Canvas.spinner() {
        val angle = world.sceneMs / 5f % 360
        fill.style = Paint.Style.STROKE; fill.strokeWidth = 12f; fill.color = Color.WHITE
        drawArc(RectF(layout.centerX - 40, layout.centerY - 40, layout.centerX + 40, layout.centerY + 40), angle, 250f, false, fill)
        fill.style = Paint.Style.FILL
    }

    private fun Canvas.bar(at: RectF, part: Float, color: Int) {
        rect(at, Color.rgb(28, 24, 34))
        rect(RectF(at.left + 2, at.top + 2, at.left + 2 + (at.width() - 4) * part.coerceIn(0f, 1f), at.bottom - 2), color)
    }

    private fun Canvas.panel(at: RectF, color: Int) {
        fill.color = Color.rgb(232, 188, 92); drawRoundRect(at, 14f, 14f, fill)
        fill.color = color; drawRoundRect(RectF(at.left + 4, at.top + 4, at.right - 4, at.bottom - 4), 11f, 11f, fill)
    }

    private fun Canvas.rect(at: RectF, color: Int) { fill.color = color; drawRect(at, fill) }

    private fun Canvas.circle(x: Float, y: Float, radius: Float, color: Int) { fill.color = color; drawCircle(x, y, radius, fill) }

    private fun Canvas.shape(color: Int, outline: Path.() -> Unit) { fill.color = color; drawPath(Path().apply(outline).apply { close() }, fill) }

    private fun Canvas.icon(id: Int, x: Float, y: Float, width: Float) {
        val picture = icons.getOrPut(id) { context.getDrawable(id)!! }
        // Vẽ ở đúng cỡ pixel rồi mới đặt vào chỗ, vì ảnh vector bị nhòe khi canvas đang phóng to.
        save()
        scale(1 / layout.pixelsPerUnit, 1 / layout.pixelsPerUnit)
        val half = width * layout.pixelsPerUnit / 2; val cx = x * layout.pixelsPerUnit; val cy = y * layout.pixelsPerUnit
        picture.setBounds((cx - half).toInt(), (cy - half).toInt(), (cx + half).toInt(), (cy + half).toInt())
        picture.draw(this)
        restore()
    }

    /** Chữ sáng viền tối, như cách game vẽ chữ và số. [size] là cỡ chữ của game, [y] là đường ngang giữa chữ in hoa. */
    private fun Canvas.text(value: String, x: Float, y: Float, size: Float, align: Paint.Align = Paint.Align.CENTER, fill: Int = Color.rgb(255, 250, 236)) {
        val baseline = y + size * CAPITAL / 2
        ink.textSize = size * SAME_HEIGHT; ink.textAlign = align
        ink.style = Paint.Style.STROKE; ink.strokeWidth = size * 0.16f; ink.strokeJoin = Paint.Join.ROUND; ink.color = Color.rgb(44, 28, 20)
        drawText(value, x, baseline, ink)
        ink.style = Paint.Style.FILL; ink.color = fill
        drawText(value, x, baseline, ink)
    }

    private fun width(value: String, size: Float): Float {
        ink.textSize = size * SAME_HEIGHT
        return ink.measureText(value)
    }

    private fun gravel(): Bitmap {
        val random = Random(5)
        val bitmap = Bitmap.createBitmap(GRAVEL, GRAVEL, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        canvas.drawColor(Color.rgb(112, 128, 74))
        repeat(420) {
            val shade = random.nextInt(70)
            paint.color = Color.rgb(80 + shade, 90 + shade, 50 + shade / 2)
            canvas.drawCircle(random.nextInt(GRAVEL).toFloat(), random.nextInt(GRAVEL).toFloat(), 8f + random.nextInt(26), paint)
        }
        return bitmap
    }

    private companion object {
        /** Chữ in hoa và chữ số trong font của game cao bằng 0,84 cỡ chữ; trong font đậm của Android là 0,711. */
        const val CAPITAL = 0.84f
        const val SAME_HEIGHT = CAPITAL / 0.711f

        /** Hoa văn mặt đất: cạnh của ảnh, và bao nhiêu pixel của nó cho một đơn vị của game. */
        const val GRAVEL = 700
        const val PER_UNIT = 72f

        /** Nửa bề rộng con đường, và con đường được vẽ từ đâu tới đâu so với hero. */
        const val HALF_ROAD = 1.5f
        const val BEHIND = 7f
        const val AHEAD = 16f
        const val CURVE_STEP = 0.5f
        val LIGHT_STONE = Color.rgb(166, 162, 172)
        val DARK_STONE = Color.rgb(112, 108, 124)

        /** Góc xoay này rải các chấm đều quanh một điểm mà không chấm nào đè lên nhau. */
        const val GOLDEN_ANGLE = 2.4f
        val UNIFORMS = listOf(Color.rgb(70, 96, 190), Color.rgb(196, 148, 52), Color.rgb(128, 70, 150))

        const val FADE_MS = 133L
        const val HALF_DARK = 127.5f
        val POPUPS = setOf(
            Scene.SEARCHING, Scene.OPPONENT, Scene.PAUSED, Scene.REVIVE, Scene.VICTORY, Scene.DEFEAT, Scene.CHAMBER, Scene.ITEM, Scene.TRAP,
            Scene.CONNECTION_LOST, Scene.OFFER,
        )

        val NAMES = listOf("Sir Aldric", "Lady Wren", "Duke Orin", "Baron Vale", "Queen Isolde", "Knight Rowan", "Earl Bram")
    }
}
