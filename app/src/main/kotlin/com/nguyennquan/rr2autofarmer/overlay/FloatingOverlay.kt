package com.nguyennquan.rr2autofarmer.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.DisplayMetrics
import android.view.Display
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
import com.nguyennquan.rr2autofarmer.core.FrameSize
import com.nguyennquan.rr2autofarmer.core.PointPx
import com.nguyennquan.rr2autofarmer.core.RectPx
import kotlin.math.abs

/**
 * Cửa sổ nổi trên game: kéo để dời, tự tránh chỗ app sắp chạm, và luôn báo vùng nó che để bộ nhận diện bỏ qua vùng đó.
 *
 * Cửa sổ không nhận bàn phím nên game vẫn là ứng dụng đang ở trước.
 */
class FloatingOverlay(private val context: Context) {
    private val windows = context.getSystemService(WindowManager::class.java)
    private val displays = context.getSystemService(DisplayManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val margin = (MARGIN_DP * context.resources.displayMetrics.density).toInt()
    private var root: DragLayout? = null
    private var owner: Owner? = null

    /** Vùng đang che và vùng vừa rời đi, vì ảnh chụp có thể còn hiện vị trí cũ thêm vài khung hình. */
    @Volatile private var area: RectPx? = null
    @Volatile private var left: Pair<RectPx, Long>? = null

    /** Thu nhỏ còn một dòng. */
    var collapsed by mutableStateOf(true)

    var opacity: Float = 1f
        set(value) {
            field = value
            main.post { root?.alpha = value }
        }

    val isShown: Boolean get() = area != null

    private val params = LayoutParams(
        LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, LayoutParams.TYPE_APPLICATION_OVERLAY,
        LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_NOT_TOUCH_MODAL or LayoutParams.FLAG_LAYOUT_IN_SCREEN or LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        title = "RR2 Auto Farmer"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) layoutInDisplayCutoutMode = LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
    }

    /** @return `false` nếu người dùng chưa cho phép hiển thị trên ứng dụng khác. */
    @MainThread
    fun show(content: @Composable () -> Unit): Boolean {
        if (root != null) return true
        if (!Settings.canDrawOverlays(context)) return false
        val life = Owner().also { owner = it }
        val view = DragLayout(context, ::dragBy, ::snapInside)
        view.addView(ComposeView(context).apply { setContent(content) })
        view.setViewTreeLifecycleOwner(life)
        view.setViewTreeSavedStateRegistryOwner(life)
        view.alpha = opacity
        view.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> main.post(::track) }
        params.x = 0
        params.y = displaySize().height / 3
        windows.addView(view, params)
        root = view
        life.resume()
        return true
    }

    @MainThread
    fun hide() {
        root?.let(windows::removeViewImmediate)
        owner?.destroy()
        root = null
        owner = null
        area = null
        left = null
    }

    /** Tạm ẩn trong lúc chụp ảnh căn chỉnh để ảnh không dính cửa sổ này. */
    @MainThread
    fun veil(on: Boolean) {
        root?.visibility = if (on) View.INVISIBLE else View.VISIBLE
    }

    /** Các vùng, theo tọa độ màn hình, mà bộ nhận diện phải bỏ qua. Gọi được từ mọi luồng. */
    fun hiddenAreas(): List<RectPx> {
        val recent = left?.takeIf { SystemClock.elapsedRealtime() - it.second < GHOST_MS }?.first
        return listOfNotNull(area, recent)
    }

    /**
     * Dời khỏi các điểm sắp chạm. Trả về `true` nếu phải dời (hoặc phải thu nhỏ vì không còn chỗ), khi đó người gọi
     * chưa được chạm vội. Gọi được từ mọi luồng.
     */
    fun makeWay(points: List<PointPx>): Boolean {
        val window = area ?: return false
        val free = OverlayPlacement.makeWay(window, points, displaySize(), margin)
        if (free == window) return false
        main.post { if (free == null) collapsed = true else moveTo(free.left, free.top) }
        return true
    }

    /** Sau khi xoay máy, kéo cửa sổ trở lại trong màn hình. */
    @MainThread
    fun snapInside() {
        val view = root ?: return
        val inside = OverlayPlacement.keepInside(RectPx(params.x, params.y, params.x + view.width, params.y + view.height), displaySize())
        moveTo(inside.left, inside.top)
    }

    private fun dragBy(dx: Int, dy: Int) = moveTo(params.x + dx, params.y + dy)

    private fun moveTo(x: Int, y: Int) {
        val view = root ?: return
        if (params.x != x || params.y != y) {
            area?.let { left = it to SystemClock.elapsedRealtime() }
            params.x = x
            params.y = y
            windows.updateViewLayout(view, params)
        }
        main.post(::track)
    }

    private fun track() {
        val view = root ?: return
        val at = IntArray(2).also(view::getLocationOnScreen)
        area = if (view.width > 0) RectPx(at[0], at[1], at[0] + view.width, at[1] + view.height) else null
        val size = displaySize()
        if (area != null && (at[0] < 0 || at[1] < 0 || at[0] + view.width > size.width || at[1] + view.height > size.height) && !view.dragging) snapInside()
    }

    private fun displaySize(): FrameSize {
        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION") displays.getDisplay(Display.DEFAULT_DISPLAY).getRealMetrics(metrics)
        return FrameSize(metrics.widthPixels, metrics.heightPixels)
    }

    /** Nhận thao tác kéo từ mọi chỗ trong cửa sổ, kể cả trên nút, nhưng vẫn để cú chạm thường tới được nút. */
    private class DragLayout(context: Context, private val onDrag: (Int, Int) -> Unit, private val onDrop: () -> Unit) : FrameLayout(context) {
        private val slop = ViewConfiguration.get(context).scaledTouchSlop
        private var lastX = 0f
        private var lastY = 0f
        var dragging = false
            private set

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
                    onDrag((event.rawX - lastX).toInt(), (event.rawY - lastY).toInt())
                    lastX = event.rawX
                    lastY = event.rawY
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
        const val GHOST_MS = 400L
    }
}
