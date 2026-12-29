package com.nguyennquan.rr2autofarmer.ui

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.os.SystemClock
import android.view.KeyEvent
import com.nguyennquan.rr2autofarmer.app.container
import com.nguyennquan.rr2autofarmer.settings.FarmSettings
import com.nguyennquan.rr2autofarmer.testing.Evidence
import com.nguyennquan.rr2autofarmer.testing.Phone
import com.nguyennquan.rr2autofarmer.testing.Phone.isChosen
import com.nguyennquan.rr2autofarmer.testing.awaitTrue
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.lang.ref.WeakReference
import java.util.concurrent.CopyOnWriteArrayList

/** Tám màn hình của app, cầm dọc và cầm ngang. */
class AppScreensTest {
    private val app get() = Phone.context.container
    private lateinit var before: FarmSettings

    /** Mỗi lần Android dựng màn hình của app, kể cả dựng lại vì cấu hình đổi. */
    private val built = CopyOnWriteArrayList<WeakReference<Activity>>()
    private val watcher = object : Application.ActivityLifecycleCallbacks {
        override fun onActivityCreated(activity: Activity, state: Bundle?) { if (activity is MainActivity) built += WeakReference(activity) }
        override fun onActivityStarted(activity: Activity) = Unit
        override fun onActivityResumed(activity: Activity) = Unit
        override fun onActivityPaused(activity: Activity) = Unit
        override fun onActivityStopped(activity: Activity) = Unit
        override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
        override fun onActivityDestroyed(activity: Activity) = Unit
    }

    @Before fun open() {
        (Phone.context as Application).registerActivityLifecycleCallbacks(watcher)
        Phone.wake()
        before = runBlocking { app.settings.current() }
        Phone.open(Phone.context.packageName)
    }

    @After fun leave() {
        (Phone.context as Application).unregisterActivityLifecycleCallbacks(watcher)
        runBlocking { app.settings.update { before } }
        Phone.restoreDisplay()
        Phone.home()
    }

    private fun isOpen(place: Place) = Phone.nodes().any { it.text?.toString() == place.title && it.isChosen }

    /**
     * Nếu cấu hình máy đổi và Android dựng lại màn hình đúng lúc bấm thì cú chạm rơi vào màn hình cũ, người dùng sẽ bấm lại. Chỉ khi
     * đó test mới được bấm lại, và phải ghi lại nguyên nhân.
     */
    private fun go(place: Place) {
        Phone.awaitSteadyDisplay()
        val screens = built.size
        Phone.press(place.title)
        try {
            awaitTrue("mục ${place.title} được mở") { isOpen(place) || built.size > screens }
            if (isOpen(place)) return
            Evidence.write("cham-muc-${place.name.lowercase()}-khi-man-hinh-duoc-dung-lai.txt", Phone.systemStory("MainActivity"))
            Phone.press(place.title)
            awaitTrue("mục ${place.title} được mở sau khi màn hình được dựng lại") { isOpen(place) }
        } catch (e: AssertionError) {
            throw AssertionError("${e.message}\n${Phone.systemStory("MainActivity")}\n${Phone.touchSystem()}", e)
        }
    }

    @Test fun everyScreenOpensUprightAndSideways() {
        for (upright in listOf(true, false)) {
            Phone.hold(upright)
            for (place in Place.entries) {
                go(place)
                SystemClock.sleep(300)
                Evidence.picture("app-${place.name.lowercase()}-${if (upright) "doc" else "ngang"}")
            }
        }
    }

    @Test fun turningThePhoneKeepsThePlace() {
        Phone.hold(upright = true)
        go(Place.STATISTICS)
        Phone.hold(upright = false)
        awaitTrue("vẫn ở Thống kê sau khi xoay") { isOpen(Place.STATISTICS) }
    }

    @Test fun aSwitchIsSavedAtOnce() {
        go(Place.SETTINGS)
        Phone.press("Tự mở rương miễn phí")
        awaitTrue("cài đặt được lưu") { runBlocking { app.settings.current().autoOpenFreeChests } != before.autoOpenFreeChests }
        Phone.press("Tự mở rương miễn phí")
        awaitTrue("cài đặt được lưu lại") { runBlocking { app.settings.current().autoOpenFreeChests } == before.autoOpenFreeChests }
    }

    @Test fun backLeadsToTheDashboardFirst() {
        // Trên điện thoại cầm dọc, hàng tab dài hơn màn hình nên tab đang mở phải tự hiện ra.
        Phone.resize(2400, 1080)
        Phone.hold(upright = true)
        go(Place.PERMISSIONS)
        Phone.shell("input keyevent ${KeyEvent.KEYCODE_BACK}")
        awaitTrue("về Bảng chính") { isOpen(Place.DASHBOARD) }
        assertEquals(Phone.context.packageName, Phone.frontPackage())
    }

    @Test fun oldScreensAreFreed() {
        built.clear()
        repeat(4) {
            for (upright in listOf(true, false)) {
                Phone.hold(upright)
                SystemClock.sleep(500)
            }
        }
        assertTrue("Activity phải được tạo lại khi xoay: ${built.size}", built.size >= 6)
        awaitTrue("chỉ còn Activity đang mở và nhiều nhất một cái cũ", 20) {
            Runtime.getRuntime().gc()
            built.count { it.get() != null } <= 2
        }
    }
}
