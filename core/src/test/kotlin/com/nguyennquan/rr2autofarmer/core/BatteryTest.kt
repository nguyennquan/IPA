package com.nguyennquan.rr2autofarmer.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BatteryTest {
    @Test fun `máy không có pin được coi là luôn đầy và đang cắm điện`() {
        val battery = Battery.read(present = false, level = 0, scale = 100, pluggedIn = false, tenthsOfDegree = 0)
        assertFalse(battery.present)
        assertEquals(100, battery.percent)
        assertTrue(battery.pluggedIn)
    }

    @Test fun `phần trăm tính theo thang đo của máy`() {
        assertEquals(25, Battery.read(true, 50, 200, false, 310).percent)
        assertEquals(31f, Battery.read(true, 50, 200, false, 310).temperatureC, 0f)
    }

    @Test fun `máy không báo mức pin thì không đoán là pin yếu`() {
        assertEquals(100, Battery.read(true, -1, 100, false, 250).percent)
        assertEquals(100, Battery.read(true, 40, 0, false, 250).percent)
    }

    @Test fun `giữ nguyên trạng thái cắm điện khi máy có pin`() {
        assertTrue(Battery.read(true, 80, 100, true, 250).pluggedIn)
        assertFalse(Battery.read(true, 80, 100, false, 250).pluggedIn)
    }
}
