package com.nguyennquan.rr2autofarmer.overlay

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import android.widget.FrameLayout
import androidx.annotation.MainThread
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.nguyennquan.rr2autofarmer.accessibility.OwnWindow
import com.nguyennquan.rr2autofarmer.core.PointPx
import com.nguyennquan.rr2autofarmer.core.RealDisplay
import com.nguyennquan.rr2autofarmer.core.RectPx
import kotlin.math.abs

/**
 * Cửa sổ nổi trên game: kéo để dời, tự tránh chỗ app sắp chạm, về chỗ ban đầu khi che thứ app cần đọc, và luôn báo vùng nó
 * che để bộ nhận diện bỏ qua vùng đó.
 *
 * Cửa sổ thuộc về dịch vụ Trợ năng: không cần thêm quyền "Hiển thị trên ứng dụng khác" (Android Go không cấp quyền đó cho
 * app nào), và tự biến mất khi dịch vụ bị tắt. Cửa sổ không nhận bàn phím nên game vẫn là ứng dụng đang ở trước.
 */
class FloatingOverlay(context: Context) : OwnWindow {
    private val screen = RealDisplay(context)
    private val main = Handler(Looper.getMainLooper())
    private val density = context.resources.displayMetrics.density
    private val margin = (MARGIN_DP * density).toInt()
    private var windows: WindowManager? = null
    private var root: DragLayout? = null
    private var owner: Owner? = null
    private val veils = HashSet<Veil>()

    /** Phần màn hình dùng được lúc cửa sổ được đặt vào chỗ hiện tại. */
    private var placedOn = screen.clearArea

    /** Vùng đang che. */
    @Volatile private var area: RectPx? = null

    /** Các vùng vừa rời đi và lúc rời đi, vì ảnh chụp có thể còn hiện chỗ cũ, hay cỡ cũ, của cửa sổ thêm vài khung hình. */
    @Volatile private var left = emptyList<Pair<RectPx, Long>>()

    /** Lần gần nhất người dùng chạm vào cửa sổ, và ngón tay đó còn đặt hay không. */
    @Volatile private var touchedAtMs = -USER_BUSY_MS
    @Volatile private var fingerDown = false

    /** Lần gần nhất app chạm vào game, theo đồng hồ của các sự kiện chạm. */
    @Volatile private var ownTouch = LongRange.EMPTY

    /** Thu nhỏ còn một dòng. */
    var collapsed by mutableStateOf(true)

    var opacity: Float = 1f
        set(value) {
            field = value
            main.post { root?.alpha = value }
        }

    val isShown: Boolean get() = area != null

    /** Đang bấm, hoặc vừa bấm xong và có thể bấm tiếp. Lúc đó app không được chạm vào game. Gọi được từ mọi luồng. */
    override val isInUse: Boolean get() = sinceMs(touchedAtMs) < if (fingerDown) LONGEST_PRESS_MS else NEXT_PRESS_MS

    private val params = LayoutParams(
        LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        // SPLIT_TOUCH: thiếu nó thì khi một ngón đang tì lên game, Android bỏ luôn cú nhấn của ngón thứ hai vào cửa sổ này.
        LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_NOT_TOUCH_MODAL or LayoutParams.FLAG_SPLIT_TOUCH or
            LayoutParams.FLAG_LAYOUT_IN_SCREEN or LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        title = "RR2 Auto Farmer"
        x = placedOn.left
        y = firstTop(placedOn)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) layoutInDisplayCutoutMode = LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        // Không nhường chỗ cho thanh hệ thống nào: cửa sổ nằm đúng tọa độ đã xin.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) fitInsetsTypes = 0
    }

    /** Chỗ được chọn cho cửa sổ. Khi to ra mà không còn vừa màn hình thì nó phải dịch khỏi đó, thu nhỏ lại thì nó về đó. */
    private var chosen = params.x to params.y

    /** Hiện cửa sổ trên dịch vụ này. Khi dịch vụ kết nối lại thì gọi lại, vì cửa sổ cũ mất cùng kết nối cũ. */
    @MainThread
    fun show(service: AccessibilityService, content: @Composable () -> Unit) {
        hide()
        val life = Owner().also { owner = it }
        val view = DragLayout(service, ::onFinger, { it in ownTouch }, ::dragBy, ::snapInside)
        view.addView(ComposeView(service).apply { setContent(content) })
        view.setViewTreeLifecycleOwner(life)
        view.setViewTreeSavedStateRegistryOwner(life)
        view.alpha = opacity
        view.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> main.post(::track) }
        val manager = service.getSystemService(WindowManager::class.java)
        // Lần thêm trước, Android đã ghi token của kết nối cũ vào đây và sẽ dùng lại nó nếu không xóa.
        params.token = null
        try {
            manager.addView(view, params)
        } catch (_: WindowManager.BadTokenException) {
            // Người dùng vừa tắt Trợ năng: hệ thống đã thu hồi quyền vẽ nhưng dịch vụ chưa nhận được tin.
            hide()
            return
        }
        windows = manager
        root = view
        applyVeil()
        life.resume()
    }

    @MainThread
    fun hide() {
        root?.let { windows?.removeViewImmediate(it) }
        owner?.destroy()
        windows = null
        root = null
        owner = null
        area = null
        left = emptyList()
        fingerDown = false
    }

    private fun onFinger(down: Boolean) {
        fingerDown = down
        touchedAtMs = SystemClock.elapsedRealtime()
    }

    private fun sinceMs(moment: Long) = SystemClock.elapsedRealtime() - moment

    /** Những lúc cửa sổ phải tạm ẩn. */
    enum class Veil { TAKING_PICTURE, LOCKED, OWN_APP_IN_FRONT }

    @MainThread
    fun veil(reason: Veil, on: Boolean) {
        if (if (on) veils.add(reason) else veils.remove(reason)) applyVeil()
    }

    private fun applyVeil() {
        root?.visibility = if (veils.isEmpty()) View.VISIBLE else View.INVISIBLE
        main.post(::track)
    }

    /** Các vùng, theo tọa độ màn hình, mà bộ nhận diện phải bỏ qua. Gọi được từ mọi luồng. */
    fun hiddenAreas(): List<RectPx> {
        // Phải đọc trước [left]: khi cửa sổ rời đi thì [left] được ghi trước, nên không lúc nào thiếu cả chỗ cũ lẫn chỗ mới.
        val now = area
        return listOfNotNull(now) + left.filter(::isRecent).map { it.first }
    }

    private fun isRecent(place: Pair<RectPx, Long>) = sinceMs(place.second) < GHOST_MS

    /** Dời sang chỗ khác, hoặc thu nhỏ khi không còn chỗ. Gọi được từ mọi luồng. */
    override fun makeWay(points: List<PointPx>): Boolean {
        val window = area ?: return false
        val free = OverlayPlacement.makeWay(window, points, screen.clearArea, margin)
        if (free == window) return false
        main.post {
            if (free == null) collapsed = true
            // Thu nhỏ thì ở nguyên tại chỗ: về lại chỗ cũ lúc này có thể đúng vào nơi app sắp chạm.
            moveTo(free?.left ?: params.x, free?.top ?: params.y)
        }
        return true
    }

    override fun appTouches(touching: Boolean) {
        val now = SystemClock.uptimeMillis()
        ownTouch = if (touching) now..Long.MAX_VALUE else ownTouch.first..now
    }

    /** Đang ẩn, hoặc đang thu nhỏ ở chỗ ban đầu: nơi thường không che gì mà app cần đọc. */
    val isAside: Boolean get() = area?.let { window -> collapsed && screen.clearArea.let { window.left == it.left && abs(window.top - firstTop(it)) <= margin } } ?: true

    /**
     * Thu nhỏ và về chỗ ban đầu; nếu ngay ở đó mà vẫn che một phần của [needed], theo tọa độ màn hình, thì sang chỗ gần nhất không che
     * phần nào. Trả về `false` nếu không dời: cửa sổ vốn không che gì, không còn chỗ nào khác, hoặc người dùng vừa chạm vào nó
     * và có thể sắp bấm nút trong đó. Gọi được từ mọi luồng.
     */
    fun stepAside(needed: List<RectPx> = emptyList()): Boolean {
        val window = area ?: return false
        if (sinceMs(touchedAtMs) < USER_BUSY_MS || needed.isNotEmpty() && needed.none(window::intersects)) return false
        val room = screen.clearArea
        val place = if (isAside) OverlayPlacement.uncover(window, needed, room)?.takeIf { it != window } ?: return false else null
        main.post {
            collapsed = true
            moveTo(place?.left ?: room.left, place?.top ?: firstTop(room))
        }
        return true
    }

    private fun firstTop(room: RectPx) = OverlayPlacement.firstTop(room, (COLLAPSED_DP * density).toInt())

    /** Kéo cửa sổ trở lại trong màn hình; nếu máy vừa xoay thì đưa nó tới chỗ tương ứng của màn hình mới. */
    @MainThread
    fun snapInside() {
        val view = root ?: return
        val room = screen.clearArea
        val window = RectPx(params.x, params.y, params.x + view.width, params.y + view.height)
        val place = if (room == placedOn) OverlayPlacement.keepInside(window, room) else OverlayPlacement.follow(window, placedOn, room)
        placedOn = room
        moveTo(place.left, place.top)
    }

    private fun dragBy(dx: Int, dy: Int) = moveTo(params.x + dx, params.y + dy)

    private fun moveTo(x: Int, y: Int) {
        chosen = x to y
        shiftTo(x, y)
    }

    private fun shiftTo(x: Int, y: Int) {
        val view = root ?: return
        if (params.x == x && params.y == y) return
        params.x = x
        params.y = y
        windows?.updateViewLayout(view, params)
        main.post(::track)
    }

    private fun track() {
        val view = root ?: return
        val at = placeOf(view)
        val window = RectPx(at[0], at[1], at[0] + view.width, at[1] + view.height)
        val now = window.takeIf { view.width > 0 && veils.isEmpty() }
        area?.takeIf { it != now }?.let { left = left.filter(::isRecent) + (it to SystemClock.elapsedRealtime()) }
        area = now
        if (now == null || view.dragging) return
        val room = screen.clearArea
        if (room != placedOn) return snapInside()
        // Bảng mở rộng cao thấp theo chữ bên trong. Nó chỉ dịch khi không còn vừa, nếu không thì các nút chạy khỏi ngón tay.
        val (x, y) = if (collapsed) chosen else params.x to params.y
        val place = OverlayPlacement.keepInside(RectPx(x, y, x + view.width, y + view.height), room)
        shiftTo(place.left, place.top)
    }

    /**
     * Từ Android 11, cửa sổ nằm đúng chỗ đã xin. Đừng hỏi view: khi cửa sổ vừa hiện đã phải dời, Android có lúc gửi muộn vị trí
     * trước khi dời và không sửa lại. Các bản cũ hơn vẫn đẩy cửa sổ ra khỏi thanh điều hướng nên ở đó chỉ view mới biết.
     */
    private fun placeOf(view: View): IntArray =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) intArrayOf(params.x, params.y) else IntArray(2).also(view::getLocationOnScreen)

    /**
     * Nhận thao tác kéo từ mọi chỗ trong cửa sổ, kể cả trên nút, nhưng vẫn để cú chạm thường tới được nút.
     *
     * [onFinger] báo ngón tay còn đặt hay đã nhấc. [appTouchedAt] cho biết app có đang chạm vào game ở thời điểm ấy không.
     */
    private class DragLayout(
        context: Context,
        private val onFinger: (Boolean) -> Unit,
        private val appTouchedAt: (Long) -> Boolean,
        private val onDrag: (Int, Int) -> Unit,
        private val onDrop: () -> Unit,
    ) : FrameLayout(context) {
        private val slop = ViewConfiguration.get(context).scaledTouchSlop
        private var lastX = 0f
        private var lastY = 0f
        private var held: MotionEvent? = null
        var dragging = false
            private set

        override fun dispatchTouchEvent(event: MotionEvent): Boolean {
            val before = held
            val action = event.actionMasked
            // Phần sau của một cú nhấn đã được kết thúc ở dưới.
            if (before == null && action != MotionEvent.ACTION_DOWN) return true
            // Cú chạm của app làm hệ thống hủy ngón tay người dùng, dù họ không rút lại cú nhấn. Với ngón tay do phần mềm đặt, như
            // khi điều khiển điện thoại từ máy tính, hệ thống lại không hủy mà chuyển luôn cử chỉ của app vào đây. Mỗi cú nhấn có
            // một thời điểm đặt xuống riêng nên phân biệt được, trừ khi Android 14 tách một ngón ra khỏi cử chỉ hai ngón: ngón đó
            // mang thời điểm của cú nhấn đang có sẵn, chỉ còn khác ở dấu Trợ năng. Dù cách nào thì tọa độ lúc này cũng là của app.
            val interrupted = before != null && action != MotionEvent.ACTION_DOWN && appTouchedAt(event.eventTime) &&
                (action == MotionEvent.ACTION_CANCEL || event.downTime != before.downTime || event.isByAccessibility != before.isByAccessibility)
            val over = interrupted || action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL
            held = if (over) null else MotionEvent.obtain(event)
            onFinger(!over)
            // Hoàn tất cú nhấn ở chỗ ngón tay họ vừa ở.
            val finished = before?.takeIf { interrupted }?.apply { this.action = if (dragging || pointerCount > 1) MotionEvent.ACTION_CANCEL else MotionEvent.ACTION_UP }
            return super.dispatchTouchEvent(finished ?: event).also { before?.recycle() }
        }

        /** Do một dịch vụ Trợ năng gửi. Android 13 và 14 có đánh dấu, nhưng hằng số `FLAG_IS_ACCESSIBILITY_EVENT` bị ẩn khỏi SDK. */
        private val MotionEvent.isByAccessibility get() = flags and 0x800 != 0

        override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> { dragging = false; lastX = event.rawX; lastY = event.rawY }
                MotionEvent.ACTION_MOVE -> if (abs(event.rawX - lastX) > slop || abs(event.rawY - lastY) > slop) dragging = true
            }
            return dragging
        }

        @SuppressLint("ClickableViewAccessibility") // Chỉ xử lý kéo; mọi nút bên trong vẫn nhận cú chạm bình thường.
        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_MOVE -> {
                    // Phần lẻ của pixel được dồn sang lần sau, nếu không thì kéo chậm cửa sổ sẽ đứng yên.
                    val dx = (event.rawX - lastX).toInt(); val dy = (event.rawY - lastY).toInt()
                    onDrag(dx, dy)
                    lastX += dx
                    lastY += dy
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { dragging = false; onDrop() }
            }
            return true
        }
    }

    /** Compose cần một vòng đời để vẽ; cửa sổ nổi không thuộc Activity nào nên tự có vòng đời riêng. */
    private class Owner : SavedStateRegistryOwner {
        private val registry = LifecycleRegistry(this)
        private val saved = SavedStateRegistryController.create(this)
        override val lifecycle: Lifecycle get() = registry
        override val savedStateRegistry: SavedStateRegistry get() = saved.savedStateRegistry

        init {
            saved.performRestore(null)
            registry.currentState = Lifecycle.State.CREATED
        }

        fun resume() { registry.currentState = Lifecycle.State.RESUMED }

        fun destroy() { registry.currentState = Lifecycle.State.DESTROYED }
    }

    private companion object {
        const val MARGIN_DP = 12
        const val COLLAPSED_DP = 48
        const val GHOST_MS = 400L
        const val USER_BUSY_MS = 8_000L
        const val NEXT_PRESS_MS = 1_000L

        /** Ngón tay giữ lâu hơn thế mà không báo gì thêm thì coi như đã mất dấu nó. */
        const val LONGEST_PRESS_MS = 10_000L
    }
}
