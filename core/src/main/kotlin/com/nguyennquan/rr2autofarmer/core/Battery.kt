package com.nguyennquan.rr2autofarmer.core

/** Tình trạng pin. Máy không có pin (emulator, hộp TV) hoạt động như máy luôn cắm điện. */
data class Battery(val present: Boolean, val percent: Int, val pluggedIn: Boolean, val temperatureC: Float) {
    companion object {
        /** Hệ thống có thể không báo [level] hoặc [scale]; khi đó không được suy ra là pin yếu. */
        fun read(present: Boolean, level: Int, scale: Int, pluggedIn: Boolean, tenthsOfDegree: Int): Battery {
            val known = present && level >= 0 && scale > 0
            return Battery(present, if (known) level * 100 / scale else 100, pluggedIn || !present, tenthsOfDegree / 10f)
        }
    }
}
