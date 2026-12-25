package com.nguyennquan.rr2autofarmer.testing

import android.app.Application
import android.content.Context
import androidx.test.runner.AndroidJUnitRunner
import com.nguyennquan.rr2autofarmer.app.AppContainer
import com.nguyennquan.rr2autofarmer.app.AutoFarmerApp

/** Chạy app thật, chỉ đổi game cần tự động hóa thành trình mô phỏng ở module `:simulator`. */
class SimulationTestRunner : AndroidJUnitRunner() {
    override fun newApplication(cl: ClassLoader, className: String, context: Context): Application =
        super.newApplication(cl, SimulationApp::class.java.name, context)
}

class SimulationApp : AutoFarmerApp() {
    override fun createContainer() = AppContainer(this, Simulator.PACKAGE) { SimulatorAssets.load(this) }
}
