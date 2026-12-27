package com.nguyennquan.rr2autofarmer.simulator

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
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

/** Vẽ [World] và chuyển mỗi lần chạm thành thao tác. Mọi hình ở đây đều tự vẽ, không lấy gì từ game thật. */
class SimulatorView(context: Context, private val world: World) : View(context) {
    private var layout = Layout(1280, 720)
    private val icons = HashMap<Int, Drawable>()
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD) }
    private val ground = Paint().apply { shader = BitmapShader(gravel(), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT) }
    private val groundShift = Matrix()

    /** Ngón tay đang nhấn nút nào, và ngón nào đang dẫn hero. */
    private val pressed = HashMap<Int, Button>()
    private var steering = -1

    override fun onSizeChanged(w: Int, h: Int, oldW: Int, oldH: Int) {
        layout = Layout(w, h)
    }

    // --- chạm ---

    @SuppressLint("ClickableViewAccessibility") // đây là màn hình game giả lập, không phải giao diện cho người dùng
    override fun onTouchEvent(event: MotionEvent): Boolean = synchronized(world) {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> down(event, event.actionIndex)
            MotionEvent.ACTION_MOVE -> steer(event)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> up(event, event.actionIndex)
            MotionEvent.ACTION_CANCEL -> { pressed.clear(); release() }
        }
        true
    }

    private fun down(event: MotionEvent, index: Int) {
        val id = event.getPointerId(index)
        val x = event.getX(index) / layout.pixelsPerUnit; val y = event.getY(index) / layout.pixelsPerUnit
        world.journal.touches++
        if (world.scene == Scene.TOUCHPAD) {
            val at = IntArray(2).also(::getLocationOnScreen)
            world.journal.points += event.getX(index) + at[0] to event.getY(index) + at[1]
            return
        }
        val button = layout.buttons(world.scene).firstOrNull { it.bounds.contains(x, y) }
        when {
            button != null -> pressed[id] = button
            world.scene == Scene.BATTLE -> battleTouch(event, id, x, y)
            world.scene == Scene.CHAMBER -> (0 until world.scenario.chests).firstOrNull { layout.chest(it).contains(x, y) }?.let(world::openChest) ?: world.journal.missed++
            else -> world.journal.missed++
        }
    }

    private fun battleTouch(event: MotionEvent, id: Int, x: Float, y: Float) {
        for (i in world.troops.indices) if (layout.troopSlot(i).contains(x, y)) return world.tapSlot(troop = true, i)
        for (i in world.spells.indices) if (layout.spellSlot(i).contains(x, y)) return world.tapSlot(troop = false, i)
        steering = id
        steer(event)
    }

    private fun steer(event: MotionEvent) {
        val index = event.findPointerIndex(steering)
        if (steering < 0 || index < 0) return
        world.steer(World.headingTo(event.getX(index) / layout.pixelsPerUnit - layout.centerX, event.getY(index) / layout.pixelsPerUnit - layout.height * 0.46f))
    }

    private fun up(event: MotionEvent, index: Int) {
        val id = event.getPointerId(index)
        if (id == steering) release()
        val button = pressed.remove(id) ?: return
        // Nút chỉ có tác dụng khi nhấc tay ngay trên nó và màn hình chưa đổi.
        val still = layout.buttons(world.scene).any { it.press == button.press }
        if (still && button.bounds.contains(event.getX(index) / layout.pixelsPerUnit, event.getY(index) / layout.pixelsPerUnit)) world.press(button.press)
    }

    private fun release() {
        steering = -1
        world.steer(null)
    }

    // --- vẽ ---

    override fun onDraw(canvas: Canvas) = synchronized(world) {
        world.tick()
        canvas.save()
        canvas.scale(layout.pixelsPerUnit, layout.pixelsPerUnit)
        canvas.draw(world.scene)
        canvas.restore()
        postInvalidateDelayed(world.scenario.frameMs)
    }

    private fun Canvas.draw(scene: Scene) {
        when (scene) {
            Scene.TOUCHPAD -> drawColor(Color.rgb(24, 26, 40))
            Scene.LOADING -> { castle(); caption("Loading") }
            Scene.CONNECTING -> { castle(); caption("Connecting...") }
            Scene.BATTLE_LOADING -> { drawColor(Color.rgb(28, 34, 56)); caption("Loading") }
            Scene.CASTLE -> { castle(); resources() }
            Scene.SEARCHING -> { castle(); shade(); panel(layout.opponentPanel, Color.rgb(66, 84, 132)); spinner() }
            Scene.OPPONENT -> { castle(); shade(); opponent() }
            Scene.BATTLE -> battle()
            Scene.PAUSED -> { battle(); shade(); dialog("Battle paused") }
            Scene.REVIVE -> { battle(); shade(); dialog("Your hero has fallen") }
            Scene.VICTORY -> { battle(); shade(); result("VICTORY!", crowns = 3) }
            Scene.DEFEAT -> { battle(); shade(); result("DEFEAT!", crowns = 0) }
            Scene.CHAMBER -> { castle(); shade(); chamber() }
            Scene.ITEM -> { castle(); shade(); dialog("NEW ITEM") }
            Scene.TRAP -> { castle(); shade(); dialog("Better luck next time") }
            Scene.CONNECTION_LOST -> { castle(); shade(); dialog("Please check your internet connection") }
            Scene.OFFER -> { castle(); resources(); shade(); dialog("Special offer!") }
            Scene.STRANGE -> { drawColor(Color.rgb(90, 40, 70)); strange() }
        }
        layout.buttons(scene).forEach { button(it) }
    }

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
        groundShift.setTranslate(-world.heroX, world.heroY)
        ground.shader.setLocalMatrix(groundShift)
        drawRect(0f, 0f, layout.width, layout.height, ground)
        val x = layout.centerX; val y = layout.height * 0.46f
        circle(x, y + 26, 30f, Color.rgb(60, 48, 40)); circle(x, y, 26f, Color.rgb(196, 60, 58)); circle(x, y - 30, 16f, Color.rgb(238, 200, 160))
        bar(RectF(x - 50, y - 74, x + 50, y - 60), world.health, Color.rgb(92, 220, 96))
        bar(RectF(layout.centerX - 160, 26f, layout.centerX + 160, 44f), world.travelled / world.scenario.roadLength, Color.rgb(240, 196, 70))
        for (i in world.troops.indices) slot(layout.troopSlot(i), R.drawable.frame_troop, R.drawable.icon_troop, world.troops[i])
        for (i in world.spells.indices) slot(layout.spellSlot(i), R.drawable.frame_spell, if (i == World.HEAL_SLOT) R.drawable.spell_heal else R.drawable.spell_fire, world.spells[i])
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
            if (open && i % 2 == 1) { icon(R.drawable.icon_pearl, at.centerX() - 18, at.centerY() + 22, 34f); text("${World.CHEST_PEARLS}", at.centerX() + 6, at.centerY() + 22, 24f, Paint.Align.LEFT) }
            if (!open) circle(at.centerX(), at.centerY(), 12f, Color.rgb(250, 226, 140))
        }
    }

    private fun Canvas.dialog(message: String) {
        val p = layout.popup
        panel(p, Color.rgb(66, 84, 132))
        text(message, p.centerX(), p.top + 95, 16f)
    }

    /** Màn hình không có chữ hay nút nào app biết. */
    private fun Canvas.strange() {
        for (i in 0 until 7) { rect(RectF(120f + i * 130, 150f + i * 40, 210f + i * 130, 230f + i * 40), Color.rgb(200 - i * 20, 90 + i * 20, 120)); circle(180f + i * 140, 520f - i * 30, 34f, Color.rgb(90, 200 - i * 15, 210)) }
    }

    /** Nút có giá: nhãn ở trên, hàng dưới là icon tiền rồi con số, cả hàng canh giữa nút. */
    private fun Canvas.button(b: Button) {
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

    private fun Canvas.shade() = drawColor(Color.argb(150, 10, 10, 24))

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
        val bitmap = Bitmap.createBitmap(700, 700, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        canvas.drawColor(Color.rgb(112, 128, 74))
        repeat(420) {
            val shade = random.nextInt(70)
            paint.color = Color.rgb(80 + shade, 90 + shade, 50 + shade / 2)
            canvas.drawCircle(random.nextInt(700).toFloat(), random.nextInt(700).toFloat(), 8f + random.nextInt(26), paint)
        }
        return bitmap
    }

    private companion object {
        /** Chữ in hoa và chữ số trong font của game cao bằng 0,84 cỡ chữ; trong font đậm của Android là 0,711. */
        const val CAPITAL = 0.84f
        const val SAME_HEIGHT = CAPITAL / 0.711f

        val NAMES = listOf("Sir Aldric", "Lady Wren", "Duke Orin", "Baron Vale", "Queen Isolde", "Knight Rowan", "Earl Bram")
    }
}
