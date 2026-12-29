package com.nguyennquan.rr2autofarmer.capture

import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import com.nguyennquan.rr2autofarmer.app.container

/** Màn hình trong suốt, chỉ để hiện hộp thoại xin quyền ghi màn hình của hệ thống rồi tự đóng. */
class CaptureConsentActivity : ComponentActivity() {
    /** Android đã dựng lại màn hình này trong lúc hộp thoại đang mở, ví dụ vì máy vừa xoay. */
    private var rebuilt = false

    private val consent = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val data = result.data
        when {
            result.resultCode == RESULT_OK && data != null -> {
                FarmForegroundService.start(this, result.resultCode, data)
                finish()
            }
            // Hộp thoại được dựng lại cùng lúc với màn hình này. Hộp thoại của Android 13 khi đó tự đóng và trả lời "không" thay
            // người dùng, nên câu trả lời ấy chưa phải là lời từ chối.
            rebuilt -> {
                rebuilt = false
                container.log.info("Android đã tự đóng hộp thoại xin ghi màn hình nên app hỏi lại")
                ask()
            }
            else -> {
                container.sessions.onCaptureRefused("Bạn chưa cho phép ghi màn hình nên app không thể nhìn thấy game")
                finish()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        rebuilt = savedInstanceState != null
        if (!rebuilt) ask()
    }

    private fun ask() {
        val manager = getSystemService(MediaProjectionManager::class.java)
        // Android 14 trở lên cho chọn "một ứng dụng"; app cần tọa độ của toàn màn hình nên xin đúng loại đó.
        consent.launch(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) manager.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
            else manager.createScreenCaptureIntent(),
        )
    }

    companion object {
        fun open(context: Context) = context.startActivity(Intent(context, CaptureConsentActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
