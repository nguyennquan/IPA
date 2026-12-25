package com.nguyennquan.rr2autofarmer.app

import android.app.Application
import android.content.Context
import com.nguyennquan.rr2autofarmer.vision.OpenCv

/** Lớp mở để bản kiểm thử tự động thay được game bằng màn hình mô phỏng; bản phát hành luôn dùng game thật. */
open class AutoFarmerApp : Application() {
    val container: AppContainer by lazy(::createContainer)

    override fun onCreate() {
        super.onCreate()
        OpenCv.load()
    }

    protected open fun createContainer(): AppContainer = AppContainer(this)
}

val Context.container: AppContainer get() = (applicationContext as AutoFarmerApp).container
