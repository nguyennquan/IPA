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
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.Choreographer
import android.view.InputDevice
import android.view.MotionEvent
import android.view.Surface
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import com.nguyennquan.rr2autofarmer.accessibility.AccessibilityGestureService
import com.nguyennquan.rr2autofarmer.automation.FarmCommand
import com.nguyennquan.rr2autofarmer.capture.CaptureConsentActivity
import com.nguyennquan.rr2autofarmer.core.FrameSize
import com.nguyennquan.rr2autofarmer.core.PointPx
import com.nguyennquan.rr2autofarmer.core.RealDisplay
import com.nguyennquan.rr2autofarmer.core.RectPx
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import kotlin.math.abs
import kotlin.math.roundToInt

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

/** Như [awaitTrue], nhưng hết giờ thì chỉ trả lời là chưa. */
fun within(seconds: Int, check: () -> Boolean): Boolean {
    val end = SystemClock.elapsedRealtime() + seconds * 1_000L * Phone.patience
    while (!check()) {
        if (SystemClock.elapsedRealtime() > end) return false
        SystemClock.sleep(50)
    }
    return true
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

    /** Chạy một lệnh mà không chờ nó kết thúc. */
    fun begin(command: String) = automation.executeShellCommand(command).close()

    fun onMain(action: () -> Unit) = instrumentation.runOnMainSync(action)

    /** Làm [action] trong lúc main thread của app bị giữ, nên app chưa nhận được tin nào của hệ thống. */
    fun <T> whileTheAppHearsNothing(action: () -> T): T {
        val held = CountDownLatch(1); val done = CountDownLatch(1)
        Handler(Looper.getMainLooper()).post { held.countDown(); done.await() }
        held.await()
        return try { action() } finally { done.countDown() }
    }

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
    private fun captureButtons(allow: Boolean): List<AccessibilityNodeInfo> {
        val ids = if (allow) setOf("android:id/button1") else setOf("android:id/button2", "android:id/button3")
        return nodes().filter { it.packageName == "com.android.systemui" && it.viewIdResourceName in ids && it.isEnabled }.toList()
    }

    /**
     * Nút đã hiện ra và chạm được. Hệ thống báo một vùng rỗng hoặc ngược khi nút còn nằm ngoài màn hình: hộp thoại đang trượt vào, hoặc nó
     * cao hơn màn hình nên phải cuộn mới thấy nút, như trên Android 15 khi cầm ngang.
     */
    private fun captureButton(allow: Boolean): AccessibilityNodeInfo? {
        val buttons = captureButtons(allow)
        return buttons.firstOrNull { !it.bounds.isEmpty } ?: null.also { buttons.firstOrNull()?.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SHOW_ON_SCREEN.id) }
    }

    fun asksForCapture(): Boolean = captureButtons(allow = true).isNotEmpty()

    /**
     * Những màn hình có tên trong [about] được mở, dựng lại hay đóng lúc nào, và cấu hình đổi lúc nào, theo nhật ký sự kiện của chính
     * Android. Con số ở dòng configuration_changed là các cờ CONFIG_ của ActivityInfo.
     */
    fun systemStory(vararg about: String): String = shell("logcat -b events -d -v time").lines()
        .filter { line -> "configuration_changed" in line || listOf("create_activity", "relaunch", "finish_activity").any(line::contains) && about.any(line::contains) }
        .takeLast(20).joinToString("\n") { it.drop(6).take(180) }

    /**
     * Trả lời hộp thoại xin ghi màn hình của hệ thống, tới khi app nhận được câu trả lời. Android 13 có lúc tự đóng hộp thoại, ví dụ
     * khi tính lại màu giao diện sau lần xoay máy trước đó, và app hỏi lại; người dùng cũng sẽ trả lời lại. Cú chạm không có tác dụng
     * thì họ cũng chạm lại. Những lần đó được ghi lại chứ không bỏ qua trong im lặng.
     */
    fun answerCapture(allow: Boolean) {
        await("hộp thoại xin ghi màn hình", 20) { captureButton(allow) }
        var answers = 0
        awaitTrue("app nhận được câu trả lời về ghi màn hình", 30) {
            if (captureButton(allow) != null) {
                if (++answers > 1) Evidence.write("hoi-lai-quyen-ghi-hinh-${SystemClock.elapsedRealtime() / 1_000}.txt", "Phải trả lời hộp thoại ghi màn hình lần $answers\n${systemStory("MediaProjectionPermission", "CaptureConsent")}")
                // Chạm sớm hơn thì cú chạm mất hút trong lúc Android còn đang mở hộp thoại, hoặc lọt xuống game và kéo game lên che nó.
                if (!within(5) { systemDialogTakesTouches() }) Evidence.write("hop-thoai-chua-nhan-cham-${SystemClock.elapsedRealtime() / 1_000}.txt", topWindows())
                SystemClock.sleep(300)
                captureButton(allow)?.let(::tap)
                within(3) { captureButton(allow) == null }
            }
            captureQuestions == 0
        }
    }

    /** Số màn hình xin quyền của app còn chờ câu trả lời, kể cả trong lúc hộp thoại của hệ thống đang được dựng lại. */
    val captureQuestions: Int
        get() {
            var open = 0
            onMain {
                val monitor = ActivityLifecycleMonitorRegistry.getInstance()
                open = Stage.entries.filter { it != Stage.DESTROYED }.flatMap(monitor::getActivitiesInStage).count { it is CaptureConsentActivity && !it.isFinishing }
            }
            return open
        }

    // --- màn hình ---

    val size: FrameSize get() = RealDisplay(context).size

    fun wake() {
        shell("input keyevent KEYCODE_WAKEUP")
        shell("wm dismiss-keyguard")
        // Cả hai còn mở nếu một test trước bị ngắt giữa chừng, và sẽ che mọi test sau.
        closeNotifications()
        captureButtons(allow = false).firstOrNull()?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        shell("svc power stayon true")
        // "Luôn sáng" chỉ có tác dụng khi đang cắm sạc; lúc giả vờ rút sạc thì màn hình tắt theo thời hạn này, tính từ lần chạm cuối.
        shell("settings put system screen_off_timeout $SCREEN_ON_MS")
        // Lần đầu có app chiếm toàn màn hình, Android phủ lời nhắc "Vuốt từ trên xuống để thoát" lên cả game.
        shell("settings put secure immersive_mode_confirmations confirmed")
    }

    /** Test vừa đổi màn hình, hoặc chưa biết trước đó có gì vừa đổi nó. */
    private var restless = true

    /** Hướng tự nhiên của máy là dọc (điện thoại) hay ngang (máy tính bảng, máy ảo). */
    private val isTallByNature: Boolean by lazy { shell("wm size").lines().last(String::isNotBlank).substringAfter(':').trim().split('x').map(String::toInt).let { (width, height) -> height > width } }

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

    /**
     * Emulator Android 16 có lần nhận lệnh xoay mà suốt 10 giây không xoay, khi bị xoay nhiều lần liên tiếp. Người cầm máy gặp thế thì xoay
     * lại; bộ test cũng vậy, và ghi lại lúc đó hệ thống đang nghĩ gì.
     */
    fun hold(upright: Boolean) {
        restless = true
        var turns = 0
        awaitTrue("màn hình ${if (upright) "dọc" else "ngang"}", 30) {
            if (++turns > 1) Evidence.write("xoay-lai-${SystemClock.elapsedRealtime() / 1_000}.txt", "Phải xoay lần $turns mới ${if (upright) "dọc" else "ngang"}. ${topWindows()}\n" +
                shell("dumpsys window displays").lines().filter { "otation" in it }.joinToString("\n") { it.trim().take(160) }.take(1_500))
            check(automation.setRotation(if (isTallByNature == upright) UiAutomation.ROTATION_FREEZE_0 else UiAutomation.ROTATION_FREEZE_90))
            within(5) { size.let { it.height > it.width } == upright }
        }
    }

    /**
     * Sau khi màn hình đổi cỡ hoặc xoay, Android còn đổi cấu hình thêm vài lần trong nhiều giây, ví dụ khi tính lại màu giao diện
     * theo hình nền, và mỗi lần như thế nó dựng lại những màn hình đang mở. Đợi cho qua thì test chỉ thấy đúng thay đổi nó gây ra.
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

    /** Vì sao màn hình tắt hoặc bị khóa. Khi SystemUI chết, Android coi như máy đang khóa cho tới khi nó chạy lại. */
    fun whyDark(): String {
        fun String.about(vararg names: String) = lines().map(String::trim).filter { line -> names.any { it in line } }.joinToString("; ") { it.take(120) }
        return listOf(
            shell("dumpsys power").about("mWakefulness=", "mLastSleepReason", "mLastGlobalSleepReason", "mStayOn=", "mIsPowered=", "mScreenOffTimeoutSetting", "lastUserActivityTime", "Screen off timeout"),
            shell("dumpsys battery").about("powered", "level", "present", "status"),
            "khóa màn hình: ${context.getSystemService(KeyguardManager::class.java).isKeyguardLocked}; " +
                shell("dumpsys window policy").about("mIsShowing=", "mInputRestricted=", "screenState=", "interactiveState="),
            "SystemUI: chạy được ${shell("pidof com.android.systemui").trim().takeIf { it.isNotEmpty() }?.let { shell("ps -o ETIME= -p $it").trim() } ?: "0 giây, đang không chạy"}; " +
                shell("logcat -d -v time -b crash").lines().filter { "com.android.systemui" in it || "Exception" in it }.takeLast(3).joinToString("; ") { it.take(160) },
            shell("logcat -d -v time -b events screen_toggled:V power_screen_state:V power_sleep_requested:V wm_sleep_token:V wm_set_keyguard_shown:V *:S")
                .lines().takeLast(10).joinToString("; ") { it.drop(6) },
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

    /** Một cửa sổ của màn hình chính theo cách bộ phân phối chạm của Android đang thấy nó. */
    private class InputWindow(listed: String) {
        /** Android 16 không còn đặt tên trong dấu nháy. */
        val name = listed.substringAfter("name=").let { if (it.startsWith("'")) it.drop(1).substringBefore("'") else it.substringBefore(", id=") }
        val isShown = "NOT_VISIBLE" !in listed && "visible=false" !in listed
        val takesTouches = isShown && "touchableRegion=<empty>" !in listed
        /** Android 11 ghi "Window{ea7e28f u0 RR2 Auto Farmer}", các bản sau ghi "95146ee RR2 Auto Farmer". */
        val isOverlay = name.removeSuffix("}").endsWith(OVERLAY)

        /** Hộp thoại mang tên gói, hoặc "Sys2017:" rồi tới tên Activity như ở Android 13. Cửa sổ của chính Activity nằm dưới nó không có tiền tố đó. */
        val isSystemDialog = Regex(""" (com\.android\.systemui|Sys\d+:com\.android\.systemui/\S+)$""").containsMatchIn(name.removeSuffix("}"))
        val frame = Regex("""\bframe=\[(-?\d+),(-?\d+)]\[(-?\d+),(-?\d+)]""").find(listed)?.destructured?.let { (l, t, r, b) -> Rect(l.toInt(), t.toInt(), r.toInt(), b.toInt()) } ?: Rect()
        override fun toString() = "$name $frame${if (takesTouches) "" else ", không nhận chạm"}"
    }

    /** Từ trên xuống dưới. */
    private fun inputWindows(input: String = shell("dumpsys input")): List<InputWindow> =
        input.lines().map(String::trim).filter { Regex("""^\d+: name=""").containsMatchIn(it) && "displayId=0," in it }.map(::InputWindow)

    /**
     * Hệ thống đã đặt cửa sổ nổi đúng ở [area] và chuyển cú chạm ở đó cho nó. App biết chỗ của cửa sổ trước khi nó được vẽ ra;
     * trong khoảng đó cú chạm vẫn rơi xuống ứng dụng bên dưới. Danh sách cửa sổ của dịch vụ Trợ năng thì có thể chậm hơn cả hai.
     */
    fun showsOverlayAt(area: RectPx): Boolean {
        val input = shell("dumpsys input")
        val places = listOf(area, onPanel(area, input))
        return inputWindows(input).any { window ->
            window.takesTouches && window.isOverlay && places.any { place ->
                listOf(window.frame.left - place.left, window.frame.top - place.top, window.frame.right - place.right, window.frame.bottom - place.bottom).all { abs(it) <= SAME_PLACE_PX }
            }
        }
    }

    /** Vùng [area] của màn hình đang cầm trên tấm nền thật, theo những gì `dumpsys input` ghi trong [input]. */
    private fun onPanel(area: RectPx, input: String): RectPx = panel(input)?.place(area) ?: area

    /**
     * Điểm [at] của màn hình đang cầm nằm ở phần nào của tấm nền thật, từ 0 tới 1 theo chiều ngang rồi chiều dọc của hướng tự nhiên.
     * Màn hình cảm ứng thật báo tọa độ theo cách này.
     */
    fun onPanel(at: PointPx): PointPx {
        val panel = checkNotNull(panel(shell("dumpsys input"))) { "Không rõ màn hình nằm ở đâu trên tấm nền" }
        val spot = panel.place(RectPx(at.x.roundToInt(), at.y.roundToInt(), at.x.roundToInt(), at.y.roundToInt()))
        return PointPx(spot.left / panel.width, spot.top / panel.height)
    }

    /** Thiết bị chạm không gắn với màn hình nào, như trên Android Emulator, có một dòng riêng toàn số 0 với displayId=-1. */
    private fun panel(input: String): Panel? = input.lines().firstOrNull { "Viewport INTERNAL" in it && "displayId=0," in it }?.let(::Panel)

    /**
     * Tấm nền thật theo hướng tự nhiên. Android 13 trở lên ghi vị trí cửa sổ bằng pixel của nó; màn hình đổi cỡ bằng "wm size" chỉ
     * chiếm một phần của nó.
     */
    private class Panel(private val viewport: String) {
        private val screen = numbers("logicalFrame")
        private val used = numbers("physicalFrame")
        private val turnedWidth = numbers("deviceSize")[0]
        private val turnedHeight = numbers("deviceSize")[1]
        private val rotation = viewport.substringAfter("orientation=").substringBefore(',').toInt()
        private val sideways = rotation == Surface.ROTATION_90 || rotation == Surface.ROTATION_270
        val width = if (sideways) turnedHeight else turnedWidth
        val height = if (sideways) turnedWidth else turnedHeight

        private fun numbers(name: String) = Regex("""$name=\[([^]]+)]""").find(viewport)!!.groupValues[1].split(',').map { it.trim().toFloat() }

        fun place(area: RectPx): RectPx {
            fun x(at: Int) = used[0] + (at - screen[0]) * (used[2] - used[0]) / (screen[2] - screen[0])
            fun y(at: Int) = used[1] + (at - screen[1]) * (used[3] - used[1]) / (screen[3] - screen[1])
            val left = x(area.left); val top = y(area.top); val right = x(area.right); val bottom = y(area.bottom)
            fun rect(l: Float, t: Float, r: Float, b: Float) = RectPx(l.roundToInt(), t.roundToInt(), r.roundToInt(), b.roundToInt())
            return when (rotation) {
                Surface.ROTATION_90 -> rect(width - bottom, left, width - top, right)
                Surface.ROTATION_180 -> rect(width - right, height - bottom, width - left, height - top)
                Surface.ROTATION_270 -> rect(top, height - right, bottom, height - left)
                else -> rect(left, top, right, bottom)
            }
        }
    }

    /** Màn hình vừa đổi hướng hay đổi cỡ thì Android phủ một lớp chuyển cảnh lên trên và bỏ mọi cú chạm rơi vào lúc đó. */
    fun isChangingScenes(): Boolean = inputWindows().any { it.isShown && "{transition" in it.name }

    private fun systemDialogTakesTouches(): Boolean = !isChangingScenes() && inputWindows().any { it.takesTouches && it.isSystemDialog }

    /** Cú chạm ở cửa sổ nổi không có tác dụng thì tại đâu. */
    fun topWindows(): String = inputWindows().take(8).joinToString("; ")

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
        // Compose coi lệnh trên là một lần cuộn, kể cả khi mục đã nằm sẵn trong màn hình. Cú chạm rơi vào lúc đang cuộn chỉ làm danh
        // sách dừng lại chứ không bấm vào mục nào.
        awaitFrames(SCROLL_FRAMES)
        settle()
        return await("mục \"$label\" sau khi cuộn") { find(label) }
    }

    /** Chờ app vẽ thêm [count] khung hình. Máy càng chậm thì khung hình càng lâu, nên không phải đoán số giây. */
    private fun awaitFrames(count: Int) {
        val drawn = CountDownLatch(count)
        val each = object : Choreographer.FrameCallback {
            override fun doFrame(now: Long) {
                drawn.countDown()
                if (drawn.count > 0) Choreographer.getInstance().postFrameCallback(this)
            }
        }
        onMain { Choreographer.getInstance().postFrameCallback(each) }
        check(drawn.await(20L * patience, TimeUnit.SECONDS)) { "App không vẽ nổi $count khung hình" }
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

    /** Một ngón đang tì ở [resting] thì ngón thứ hai nhấn ở [at], giữ nguyên cả hai cho tới khi [Finger.lift]. */
    fun pressWhileResting(resting: PointPx, at: PointPx): Finger {
        val down = SystemClock.uptimeMillis(); val second = 1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT
        check(send(down, MotionEvent.ACTION_DOWN, resting)) { "Hệ thống không nhận ngón thứ nhất" }
        check(send(down, MotionEvent.ACTION_POINTER_DOWN or second, resting, at)) { "Hệ thống không nhận ngón thứ hai" }
        return Finger(down) {
            send(down, MotionEvent.ACTION_POINTER_UP or second, resting, at)
            send(down, MotionEvent.ACTION_UP, resting)
        }
    }

    /** Như [tap] nhưng không báo lỗi khi hệ thống chưa nhận cú chạm, để hỏi xem nó đã nhận chưa. */
    fun touch(at: PointPx) {
        val down = SystemClock.uptimeMillis()
        send(down, MotionEvent.ACTION_DOWN, at)
        SystemClock.sleep(50)
        send(down, MotionEvent.ACTION_UP, at)
    }

    /**
     * Đặt một ngón tay ở [at] và giữ nguyên cho tới khi [Finger.lift]. Ngón tay phần mềm mang cùng mã thiết bị với cử chỉ của app,
     * nên từ Android 16 hệ thống từ chối nó chừng nào app còn đặt tay; khi đó bấm lại như người dùng. Ngón tay thật thì không bị
     * vậy, xem [TouchPanel].
     */
    fun press(at: PointPx): Finger {
        var finger = pressIfAccepted(at)
        if (finger == null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) within(5) { finger = pressIfAccepted(at); finger != null }
        return checkNotNull(finger) { "Hệ thống không nhận thao tác chạm" }
    }

    /** Như [press], nhưng chỉ thử một lần và trả về `null` khi hệ thống từ chối ngón tay này. */
    fun pressIfAccepted(at: PointPx): Finger? {
        val down = SystemClock.uptimeMillis()
        return if (send(down, MotionEvent.ACTION_DOWN, at)) Finger(down) { send(down, MotionEvent.ACTION_UP, at) } else null
    }

    /** Ngón tay đặt xuống lúc [since] ([SystemClock.uptimeMillis]). Hệ thống có thể đã hủy nó trước khi nó nhấc, nên nhấc lên không báo lỗi. */
    class Finger(val since: Long, private val up: () -> Unit) {
        fun lift() = up()
    }

    private fun send(down: Long, action: Int, vararg fingers: PointPx): Boolean {
        val names = Array(fingers.size) { MotionEvent.PointerProperties().apply { id = it; toolType = MotionEvent.TOOL_TYPE_FINGER } }
        val places = Array(fingers.size) { MotionEvent.PointerCoords().apply { x = fingers[it].x; y = fingers[it].y; pressure = 1f; size = 1f } }
        val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, fingers.size, names, places, 0, 0, 1f, 1f, TOUCH_SCREEN, 0, InputDevice.SOURCE_TOUCHSCREEN, 0)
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

    /**
     * Đặt một ngón tay ở [from], kéo tới [to] rồi nhấc lên. Lúc nhấc thì không báo lỗi: nút dừng khẩn cấp có tác dụng ngay khi
     * chạm xuống, nên cửa sổ của nó có thể đã đóng trước khi ngón tay nhấc và không còn ai nhận.
     */
    fun drag(from: PointPx, to: PointPx, steps: Int = 20) {
        val down = press(from).since
        for (i in 1..steps) {
            SystemClock.sleep(16)
            val at = PointPx(from.x + (to.x - from.x) * i / steps, from.y + (to.y - from.y) * i / steps)
            check(send(down, MotionEvent.ACTION_MOVE, at)) { "Hệ thống không nhận thao tác chạm" }
        }
        if (steps == 0) SystemClock.sleep(50)
        send(down, MotionEvent.ACTION_UP, to)
    }

    fun describe(): String = automation.windows.joinToString(" / ") { window ->
        val root = window.root
        "${root?.packageName ?: window.title}: ${root?.let(::tree)?.filter { !it.label.isNullOrBlank() }?.take(25)?.joinToString("; ") { "${it.label}${if (it.isVisibleToUser) "" else " (khuất)"}" }}"
    }.take(1_500)

    private const val SCREEN_ON_MS = 1_800_000
    private const val QUIET_MS = 5_000L

    /** Một lần cuộn có hiệu ứng của Compose xong trong chừng này khung hình ở 60 Hz. */
    private const val SCROLL_FRAMES = 20
    private const val SAME_PLACE_PX = 8
    private const val OVERLAY = "RR2 Auto Farmer"

    /**
     * Trùng với mã thiết bị của cử chỉ do dịch vụ Trợ năng gửi. Đây là trường hợp khó nhất: ngón tay này không làm Android hủy cử chỉ
     * đang chạy của app, và Android còn chuyển cử chỉ đó tới cửa sổ mà nó đang nhấn. Ngón tay thật thì khác, xem [TouchPanel].
     */
    private const val TOUCH_SCREEN = 0
}
