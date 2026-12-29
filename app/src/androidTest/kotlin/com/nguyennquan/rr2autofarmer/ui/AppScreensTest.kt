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

/** Tám màn hình của app, cầm dọc và cầm ngang. */
class AppScreensTest {
    private val app get() = Phone.context.container
    private lateinit var before: FarmSettings

    @Before fun open() {
        Phone.wake()
        before = runBlocking { app.settings.current() }
        Phone.open(Phone.context.packageName)
    }

    @After fun leave() {
        runBlocking { app.settings.update { before } }
        Phone.restoreDisplay()
        Phone.home()
    }

    private fun go(place: Place) {
        // Cấu hình màn hình còn đổi thì Android dựng lại app, và cú chạm rơi đúng lúc đó bị mất.
        Phone.awaitSteadyDisplay()
        Phone.press(place.title)
        awaitTrue("mục ${place.title} được mở") { Phone.nodes().any { it.text?.toString() == place.title && it.isChosen } }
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
        awaitTrue("vẫn ở Thống kê sau khi xoay") { Phone.nodes().any { it.text?.toString() == Place.STATISTICS.title && it.isChosen } }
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
        awaitTrue("về Bảng chính") { Phone.nodes().any { it.text?.toString() == Place.DASHBOARD.title && it.isChosen } }
        assertEquals(Phone.context.packageName, Phone.frontPackage())
    }

    @Test fun oldScreensAreFreed() {
        val made = ArrayList<WeakReference<Activity>>()
        val watcher = object : Application.ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, state: Bundle?) { if (activity is MainActivity) made += WeakReference(activity) }
            override fun onActivityStarted(activity: Activity) = Unit
            override fun onActivityResumed(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivityStopped(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        }
        val application = Phone.context as Application
        application.registerActivityLifecycleCallbacks(watcher)
        try {
            repeat(4) {
                for (upright in listOf(true, false)) {
                    Phone.hold(upright)
                    SystemClock.sleep(500)
                }
            }
            assertTrue("Activity phải được tạo lại khi xoay: ${made.size}", made.size >= 6)
            awaitTrue("chỉ còn Activity đang mở và nhiều nhất một cái cũ", 20) {
                Runtime.getRuntime().gc()
                made.count { it.get() != null } <= 2
            }
        } finally {
            application.unregisterActivityLifecycleCallbacks(watcher)
        }
    }
}
