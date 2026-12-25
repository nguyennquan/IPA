package com.nguyennquan.rr2autofarmer.core

import org.junit.Assert.assertEquals
import org.junit.Test

/** Công thức lấy từ keen::Application::updateResolution của game 12.11.0 (canvas gốc 960x640). */
class GameUiScaleTest {
    private fun pxPerUnit(w: Int, h: Int) = GameUiScale.pixelsPerUnit(FrameSize(w, h))

    @Test fun `720p is drawn one to one`() = assertEquals(1.0f, pxPerUnit(1280, 720), 1e-4f)

    @Test fun `1080p scales by height over 640`() = assertEquals(1.6875f, pxPerUnit(1920, 1080), 1e-4f)

    @Test fun `wide phones use the height not the width`() {
        assertEquals(1.6875f, pxPerUnit(2400, 1080), 1e-4f)
        assertEquals(1.6875f, pxPerUnit(2340, 1080), 1e-4f)
    }

    @Test fun `900p and 1440p`() {
        assertEquals(900f / 640f, pxPerUnit(1600, 900), 1e-4f)
        assertEquals(2.25f, pxPerUnit(2560, 1440), 1e-4f)
    }

    @Test fun `screens smaller than the base canvas shrink the UI`() = assertEquals(0.75f, pxPerUnit(854, 480), 1e-4f)

    @Test fun `very large screens stop at the engine limit`() = assertEquals(1f / 0.3f, pxPerUnit(3840, 2160), 1e-3f)
}
