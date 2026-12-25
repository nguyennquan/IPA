package com.nguyennquan.rr2autofarmer.ui

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.nguyennquan.rr2autofarmer.app.container
import com.nguyennquan.rr2autofarmer.overlay.FloatingOverlay
import com.nguyennquan.rr2autofarmer.ui.theme.FarmTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))
        super.onCreate(savedInstanceState)
        setContent { FarmTheme { FarmApp(container) } }
    }

    // App đã có đủ nút và số liệu, để thêm cửa sổ nổi thì nó che mất menu.
    override fun onStart() {
        super.onStart()
        container.overlay.veil(FloatingOverlay.Veil.OWN_APP_IN_FRONT, true)
    }

    override fun onStop() {
        container.overlay.veil(FloatingOverlay.Veil.OWN_APP_IN_FRONT, false)
        super.onStop()
    }
}
