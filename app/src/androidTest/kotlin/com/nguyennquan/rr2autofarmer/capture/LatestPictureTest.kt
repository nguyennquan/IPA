package com.nguyennquan.rr2autofarmer.capture

import android.graphics.Color
import android.os.Handler
import android.os.HandlerThread
import com.nguyennquan.rr2autofarmer.core.FrameSize
import com.nguyennquan.rr2autofarmer.testing.awaitTrue
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.concurrent.thread

/** Ảnh hệ thống vẽ ra phải được giữ ngay từ ảnh đầu tiên, dù lúc đó chưa ai nhìn. */
class LatestPictureTest {
    private val worker = HandlerThread("test-anh").apply { start() }
    private val picture = LatestPicture(FrameSize(64, 32), Handler(worker.looper))

    @After fun close() {
        picture.close()
        worker.quitSafely()
    }

    /** Ảnh không ai lấy ra thì nằm lại trong hàng đợi, và từ đó không ảnh nào tới được nữa. */
    @Test fun keepsPicturesThatCameBeforeAnyoneLooked() {
        // Nhiều hơn số ảnh mà hàng đợi chứa được. Vẽ ở luồng khác vì khi hàng đợi kẹt thì nơi vẽ cũng kẹt theo.
        val drawing = thread(isDaemon = true) { SHADES.forEach(::draw) }
        drawing.join(DRAWING_MS)
        assertFalse("nơi vẽ kẹt lại vì không ai lấy ảnh ra", drawing.isAlive)
        awaitTrue("ảnh vẽ sau cùng") { shade() == SHADES.last }
    }

    @Test fun showsNothingOnceClosed() {
        draw(SHADES.first)
        awaitTrue("ảnh đầu tiên") { shade() == SHADES.first }
        picture.close()
        assertNull(shade())
    }

    private fun draw(shade: Int) {
        val canvas = picture.surface.lockCanvas(null)
        canvas.drawColor(Color.rgb(shade, shade, shade))
        picture.surface.unlockCanvasAndPost(canvas)
    }

    private fun shade(): Int? = picture.read { it.planes[0].buffer.get(0).toInt() and 0xff }

    private companion object {
        val SHADES = 101..112
        const val DRAWING_MS = 20_000L
    }
}
