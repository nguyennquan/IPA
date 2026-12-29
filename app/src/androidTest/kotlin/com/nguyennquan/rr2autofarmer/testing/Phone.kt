package com.nguyennquan.rr2autofarmer.testing

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Instrumentation
import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationManager
import android.app.UiAutomation
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import androidx.test.platform.app.InstrumentationRegistry
import com.nguyennquan.rr2autofarmer.accessibility.AccessibilityGestureService
import com.nguyennquan.rr2autofarmer.automation.FarmCommand
import com.nguyennquan.rr2autofarmer.core.FrameSize
import com.nguyennquan.rr2autofarmer.core.PointPx
import com.nguyennquan.rr2autofarmer.core.RealDisplay
import com.nguyennquan.rr2autofarmer.core.RectPx
import java.util.concurrent.TimeoutException
import kotlin.math.abs

/** Hỏi lại [read] cho tới khi có câu trả lời; hết giờ thì báo lỗi kèm những gì đang hiện trên màn hình. */
fun <T : Any> await(what: String, seconds: Int = 10, read: () -> T?): T {
    val end = SystemClock.elapsedRealtime() + seconds * 1_000L * Phone.patience
    while (true) {
        read()?.let { return it }
        if (SystemClock.elapsedRealtime() > end) throw AssertionError("Chờ quá ${seconds * Phone.patience} giây: $what. Đang hiện: ${Phone.describe()}")
        SystemClock.sleep(50)
    }
}

fun awaitTrue(what: String, seconds: Int = 10, check: () -> Boolean) {
    await(what, seconds) { true.takeIf { check() } }
}

/**
 * Điều khiển máy như một người dùng: chạm, kéo, xoay, bật quyền, trả lời hộp thoại hệ thống.
 *
 * Dùng thẳng UiAutomation vì hai lý do: dịch vụ Trợ năng của app phải tiếp tục chạy trong lúc test, và màn hình game
 * luôn chuyển động nên các công cụ chờ "giao diện đứng yên" sẽ chờ mãi.
 */
object Phone {
    private val instrumentation: Instrumentation get() = InstrumentationRegistry.getInstrumentation()
    val context: Context get() = instrumentation.targetContext.applicationContext

    fun argument(name: String): String? = InstrumentationRegistry.getArguments().getString(name)

    /** Nhân mọi thời gian chờ khi chạy trên máy ảo không có tăng tốc phần cứng: `-e patience 10`. */
    val patience: Int by lazy { argument("patience")?.toInt() ?: 1 }

    private val automation: UiAutomation by lazy {
        instrumentation.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES).apply {
            serviceInfo = serviceInfo.apply { flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS or AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS }
        }
    }

    fun shell(command: String): String =
        ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(command)).bufferedReader().use { it.readText() }.trim()

    fun onMain(action: () -> Unit) = instrumentation.runOnMainSync(action)

    // --- quyền ---

    private val service = ComponentName("com.nguyennquan.rr2autofarmer", AccessibilityGestureService::class.java.name).flattenToString()

    fun allowAccessibility() {
        if (AccessibilityGestureService.connected.value != null) return
        automation // phải kết nối với đúng cờ trước khi dịch vụ được bật
        shell("settings delete secure enabled_accessibility_services")
        shell("settings put secure enabled_accessibility_services $service")
        shell("settings put secure accessibility_enabled 1")
        await("dịch vụ Trợ năng kết nối", 20) { AccessibilityGestureService.connected.value }
    }

    fun forbidAccessibility() {
        shell("settings delete secure enabled_accessibility_services")
        awaitTrue("dịch vụ Trợ năng tắt", 20) { AccessibilityGestureService.connected.value == null }
    }

    /** Nút từ chối là button2 hoặc button3 tùy phiên bản Android. */
    private fun captureButton(allow: Boolean): AccessibilityNodeInfo? {
        val ids = if (allow) setOf("android:id/button1") else setOf("android:id/button2", "android:id/button3")
        // Lúc hộp thoại đang trượt vào, nút còn nằm ngoài màn hình và hệ thống báo một vùng rỗng hoặc ngược.
        return nodes().firstOrNull { it.packageName == "com.android.systemui" && it.viewIdResourceName in ids && it.isEnabled && !it.bounds.isEmpty }
    }

    /** Trả lời hộp thoại xin ghi màn hình của hệ thống. */
    fun answerCapture(allow: Boolean) {
        await("hộp thoại xin ghi màn hình", 20) { captureButton(allow) }
        SystemClock.sleep(300) // hộp thoại bỏ qua cú chạm trong lúc còn đang mở ra
        captureButton(allow)?.let(::tap)
        awaitTrue("hộp thoại xin ghi màn hình đóng lại") { captureButton(allow) == null }
    }

    // --- màn hình ---

    val size: FrameSize get() = RealDisplay(context).size

    fun wake() {
        shell("input keyevent KEYCODE_WAKEUP")
        shell("wm dismiss-keyguard")
        closeNotifications() // còn mở nếu một lần chạy trước bị ngắt giữa chừng
        shell("svc power stayon true")
        // "Luôn sáng" chỉ có tác dụng khi đang cắm sạc; lúc giả vờ rút sạc thì màn hình tắt theo thời hạn này, tính từ lần chạm cuối.
        shell("settings put system screen_off_timeout $SCREEN_ON_MS")
        // Lần đầu có app chiếm toàn màn hình, Android phủ lời nhắc "Vuốt từ trên xuống để thoát" lên cả game.
        shell("settings put secure immersive_mode_confirmations confirmed")
    }

    /** Test vừa đổi màn hình, hoặc chưa biết trước đó có gì vừa đổi nó. */
    private var restless = true

    /** Hướng tự nhiên của máy là dọc (điện thoại) hay ngang (máy tính bảng, máy ảo). */
    private val isTallByNature: Boolean by lazy { shell("wm size").lines().first().substringAfter(':').trim().split('x').map(String::toInt).let { (width, height) -> height > width } }

    /** Đổi độ phân giải; [longSide] x [shortSide] là kích thước khi cầm ngang. Mật độ điểm ảnh theo máy thật cùng cỡ. */
    fun resize(longSide: Int, shortSide: Int) {
        restless = true
        shell("wm size " + if (isTallByNature) "${shortSide}x$longSide" else "${longSide}x$shortSide")
        shell("wm density ${shortSide * 7 / 18}")
        awaitTrue("màn hình đổi sang $longSide x $shortSide") { size.let { maxOf(it.width, it.height) == longSide && minOf(it.width, it.height) == shortSide } }
    }

    fun restoreDisplay() {
        restless = true
        shell("wm size reset")
        shell("wm density reset")
        automation.setRotation(UiAutomation.ROTATION_UNFREEZE)
    }

    fun hold(upright: Boolean) {
        restless = true
        check(automation.setRotation(if (isTallByNature == upright) UiAutomation.ROTATION_FREEZE_0 else UiAutomation.ROTATION_FREEZE_90))
        awaitTrue("màn hình ${if (upright) "dọc" else "ngang"}") { size.let { it.height > it.width } == upright }
    }

    /**
     * Sau khi màn hình đổi cỡ, Android còn đổi cấu hình thêm vài lần trong nhiều giây, ví dụ khi tính lại màu giao diện theo hình
     * nền. Mỗi lần như thế nó dựng lại hộp thoại xin ghi màn hình và báo cho app là bị từ chối. Người dùng thật không gặp chuyện
     * này vì họ không đổi độ phân giải ngay trước khi bấm Bắt đầu, nên test phải đợi cho qua.
     */
    fun awaitSteadyDisplay() {
        if (!restless) return
        val quiet = QUIET_MS * patience.coerceAtMost(2)
        var last = ""; var since = 0L
        awaitTrue("cấu hình màn hình thôi đổi", 30) {
            val now = SystemClock.elapsedRealtime()
            configuration().let { if (it != last) { last = it; since = now } }
            now - since > quiet
        }
        restless = false
    }

    /** Có số thứ tự tăng lên mỗi lần đổi, kể cả khi mọi giá trị khác vẫn như cũ. */
    private fun configuration() = context.resources.configuration.toString()

    /** Màn hình đang ở trước phủ kín [longSide] x [shortSide]; có máy ảo làm khung cửa sổ hụt một pixel. */
    fun frontCovers(longSide: Int, shortSide: Int): Boolean = frontWindow()?.let { it.width() in longSide - 2..longSide && it.height() in shortSide - 2..shortSide } == true

    fun screenshot(): Bitmap? = automation.takeScreenshot()

    /** Vì sao màn hình tắt hoặc bị khóa. */
    fun whyDark(): String {
        fun String.about(vararg names: String) = lines().map(String::trim).filter { line -> names.any { it in line } }.joinToString("; ") { it.take(120) }
        return listOf(
            shell("dumpsys power").about("mWakefulness=", "mLastSleepReason", "mLastGlobalSleepReason", "mStayOn=", "mIsPowered=", "mScreenOffTimeoutSetting", "lastUserActivityTime", "Screen off timeout"),
            shell("dumpsys battery").about("powered", "level", "present", "status"),
            "khóa màn hình: ${context.getSystemService(KeyguardManager::class.java).isKeyguardLocked}",
            shell("logcat -d -v time -b events screen_toggled:V power_screen_state:V power_sleep_requested:V wm_sleep_token:V *:S").lines().takeLast(8).joinToString("; "),
        ).joinToString("\n")
    }

    // --- tìm và chạm ---

    fun open(packageName: String) {
        // Hộp thoại xin ghi màn hình thuộc về hệ thống nên còn nằm lại khi một lần chạy trước bị ngắt giữa chừng.
        if (captureButton(allow = false) != null) answerCapture(allow = false)
        val intent = checkNotNull(context.packageManager.getLaunchIntentForPackage(packageName)) { "Chưa cài $packageName" }
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        awaitTrue("$packageName ở trước", 20) { waitForOtherApps(); frontPackage() == packageName }
    }

    /**
     * Máy ảo vừa bật còn bận nên Android hay báo app khác "không phản hồi", và hộp thoại đó che màn hình.
     * Người dùng sẽ bấm Chờ. Nếu app không phản hồi là chính app đang thử thì đó là lỗi thật.
     */
    private fun waitForOtherApps() {
        val wait = nodes().firstOrNull { it.viewIdResourceName == "android:id/aerr_wait" && !it.bounds.isEmpty } ?: return
        val title = nodes().firstOrNull { it.viewIdResourceName == "android:id/alertTitle" }?.label.orEmpty()
        check(context.applicationInfo.loadLabel(context.packageManager) !in title) { title }
        tap(wait)
        SystemClock.sleep(500)
    }

    fun home() {
        shell("input keyevent KEYCODE_HOME")
    }

    fun inShade(label: String): AccessibilityNodeInfo? =
        nodes().firstOrNull { it.packageName == "com.android.systemui" && it.text?.toString().equals(label, ignoreCase = true) && it.isVisibleToUser && !it.bounds.isEmpty }

    /**
     * Kéo khay thông báo xuống, mở rộng thông báo của app và cuộn tới nút của nó. Android gập các thông báo im lặng, có bản còn bỏ
     * cả tên app, và xếp chúng ở cuối; màn hình nằm ngang thì chỉ đủ chỗ cho vài thông báo đầu.
     */
    fun openNotification() {
        val posted = context.getSystemService(NotificationManager::class.java)
        shell("cmd statusbar expand-notifications")
        var down = true
        await("nút trong thông báo của app", 30) {
            inShade(FarmCommand.STOP.label) ?: null.also {
                val titles = posted.activeNotifications.map { it.notification.extras.getCharSequence(Notification.EXTRA_TITLE).toString() }
                val shade = nodes().filter { it.packageName == "com.android.systemui" }.toList()
                val folded = shade.filter { AccessibilityNodeInfo.AccessibilityAction.ACTION_EXPAND in it.actionList && tree(it).any { part -> part.text?.toString() in titles } }
                if (folded.none { it.performAction(AccessibilityNodeInfo.ACTION_EXPAND) }) {
                    val list = shade.firstOrNull { it.viewIdResourceName == "com.android.systemui:id/notification_stack_scroller" }
                    if (list?.performAction(if (down) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) != true) down = !down
                }
                SystemClock.sleep(1_000)
            }
        }
    }

    fun closeNotifications() {
        shell("cmd statusbar collapse")
    }

    /** Khung của cửa sổ đang ở trước, theo tọa độ màn hình. */
    fun frontWindow(): Rect? = automation.windows.firstOrNull { it.isFocused }?.let { Rect().also(it::getBoundsInScreen) }

    /** Thanh trạng thái hoặc thanh điều hướng đang nằm trên ứng dụng; cú chạm rơi vào đó không tới ứng dụng. */
    fun showsSystemBars(): Boolean = automation.windows.any { it.root?.packageName == "com.android.systemui" }

    fun frontPackage(): String? = automation.windows.firstOrNull { it.isFocused }?.root?.packageName?.toString()

    /** Mọi nút trên mọi cửa sổ, gồm cả hộp thoại hệ thống và cửa sổ nổi. */
    fun nodes(): Sequence<AccessibilityNodeInfo> = windowsNow().asSequence().mapNotNull { it.root }.flatMap(::tree)

    private fun windowsNow(): List<AccessibilityWindowInfo> {
        // Hệ thống giữ lại bản cũ của cây giao diện, có khi cả sau lúc trang đã cuộn.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) automation.clearCache() else automation.serviceInfo = automation.serviceInfo
        return automation.windows
    }

    /**
     * Hệ thống đã đặt cửa sổ nổi đúng ở [area]. App biết chỗ của cửa sổ trước khi nó được vẽ ra; trong khoảng đó cú chạm vẫn
     * rơi xuống ứng dụng bên dưới.
     */
    fun showsOverlayAt(area: RectPx): Boolean = windowsNow().any { window ->
        val at = Rect().also(window::getBoundsInScreen)
        val offs = listOf(at.left - area.left, at.top - area.top, at.right - area.right, at.bottom - area.bottom)
        window.type == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY && offs.all { abs(it) <= SAME_PLACE_PX }
    }

    private fun tree(node: AccessibilityNodeInfo): Sequence<AccessibilityNodeInfo> = sequence {
        yield(node)
        for (i in 0 until node.childCount) node.getChild(i)?.let { yieldAll(tree(it)) }
    }

    val AccessibilityNodeInfo.label: String? get() = text?.toString() ?: contentDescription?.toString()

    /** Chính nút bấm; với Compose thì chữ trên nút là một node con. */
    private val AccessibilityNodeInfo.control: AccessibilityNodeInfo get() = generateSequence(this) { it.parent }.firstOrNull { it.isClickable } ?: this

    val AccessibilityNodeInfo.isChosen: Boolean get() = generateSequence(this) { it.parent }.any { it.isSelected }

    private val AccessibilityNodeInfo.bounds: Rect get() = Rect().also(::getBoundsInScreen)

    val AccessibilityNodeInfo.area: RectPx get() = bounds.let { RectPx(it.left, it.top, it.right, it.bottom) }

    fun find(label: String): AccessibilityNodeInfo? = nodes().firstOrNull { it.label == label && it.isVisibleToUser }

    /** Cuộn tới khi [label] nằm trọn trong màn hình, như người dùng tìm một mục trong trang. */
    fun reveal(label: String): AccessibilityNodeInfo {
        var down = true
        await("mục \"$label\"", 20) {
            find(label) ?: null.also {
                val action = if (down) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
                if (nodes().filter { it.isScrollable }.toList().none { it.performAction(action) }) down = !down
                settle()
            }
        }.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SHOW_ON_SCREEN.id)
        settle()
        return await("mục \"$label\" sau khi cuộn") { find(label) }
    }

    /** Chờ giao diện đứng yên, nhiều nhất 2 giây vì cửa sổ nổi có thể đổi số liên tục. */
    fun settle() {
        try {
            automation.waitForIdle(250L * patience.coerceAtMost(4), 2_000L * patience)
        } catch (_: TimeoutException) {
            // vẫn còn chuyển động ở nơi khác trên màn hình
        }
    }

    /** Chạm thật vào giữa nút có nhãn [label], sau khi nút đã bấm được. */
    fun press(label: String) {
        reveal(label)
        tap(await("nút \"$label\" bấm được", 20) { find(label)?.takeIf { it.control.isEnabled } })
    }

    fun tap(node: AccessibilityNodeInfo) = tap(node.area.center)

    fun tap(at: PointPx) = drag(at, at, steps = 0)

    /** Như [tap] nhưng không báo lỗi khi hệ thống chưa nhận cú chạm, để hỏi xem nó đã nhận chưa. */
    fun touch(at: PointPx) {
        val down = SystemClock.uptimeMillis()
        send(down, MotionEvent.ACTION_DOWN, at)
        SystemClock.sleep(50)
        send(down, MotionEvent.ACTION_UP, at)
    }

    /** Đặt một ngón tay ở [at] và giữ nguyên cho tới khi [Finger.lift]. */
    fun press(at: PointPx): Finger {
        val down = SystemClock.uptimeMillis()
        check(send(down, MotionEvent.ACTION_DOWN, at)) { "Hệ thống không nhận thao tác chạm" }
        return Finger { send(down, MotionEvent.ACTION_UP, at) }
    }

    /** Hệ thống có thể đã hủy ngón tay này trước khi nó nhấc, nên nhấc lên không báo lỗi. */
    class Finger(private val up: () -> Unit) {
        fun lift() = up()
    }

    private fun send(down: Long, action: Int, at: PointPx): Boolean {
        val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, at.x, at.y, 0).apply { source = InputDevice.SOURCE_TOUCHSCREEN }
        return automation.injectInputEvent(event, true).also { event.recycle() }
    }

    /** Vì sao một cú chạm không tới nơi: trạng thái của bộ phân phối chạm, và các cửa sổ của màn hình chính từ trên xuống. */
    fun touchSystem(): String {
        val log = shell("logcat -d -v time InputDispatcher:V InputManager:V InputReader:W AccessibilityInputFilter:V MotionEventInjector:V AccessibilityManagerService:V *:S")
        val said = log.lines().filterNot { it.isBlank() || it.startsWith("---") }.takeLast(10).map { it.drop(6).take(170) }
        val lines = shell("dumpsys input").lines().map(String::trim)
        val switches = lines.filter { line -> listOf("Viewport INTERNAL", "DispatchEnabled", "DispatchFrozen", "InputFilterEnabled").any(line::startsWith) && "displayId=-1" !in line }.distinct().map { it.take(200) }
        val windows = lines.filter { Regex("""^\d+: name=""").containsMatchIn(it) && "displayId=0," in it && "Gesture Monitor" !in it }.take(6).map { line ->
            listOf("name=", "displayId=", "inputConfig=", "flags=", "alpha=", "frame=", "touchableRegion=").mapNotNull { key ->
                line.indexOf(key).takeIf { it >= 0 }?.let { at -> line.substring(at).substringBefore(", ").take(110) }
            }.joinToString()
        }
        return (windows + said + switches).joinToString("\n").take(2_600)
    }

    /** Đặt một ngón tay ở [from], kéo tới [to] rồi nhấc lên. */
    fun drag(from: PointPx, to: PointPx, steps: Int = 20) {
        val down = SystemClock.uptimeMillis()
        fun send(action: Int, at: PointPx) = check(send(down, action, at)) { "Hệ thống không nhận thao tác chạm" }
        send(MotionEvent.ACTION_DOWN, from)
        for (i in 1..steps) {
            SystemClock.sleep(16)
            send(MotionEvent.ACTION_MOVE, PointPx(from.x + (to.x - from.x) * i / steps, from.y + (to.y - from.y) * i / steps))
        }
        if (steps == 0) SystemClock.sleep(50)
        send(MotionEvent.ACTION_UP, to)
    }

    fun describe(): String = automation.windows.joinToString(" / ") { window ->
        val root = window.root
        "${root?.packageName ?: window.title}: ${root?.let(::tree)?.mapNotNull { it.label }?.filter { it.isNotBlank() }?.take(25)?.joinToString("; ")}"
    }.take(1_500)

    private const val SCREEN_ON_MS = 1_800_000
    private const val QUIET_MS = 5_000L
    private const val SAME_PLACE_PX = 8
}
