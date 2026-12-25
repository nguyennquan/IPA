package com.nguyennquan.rr2autofarmer.statistics

import java.text.DecimalFormat
import java.text.DecimalFormatSymbols

/** Cách viết thời gian và con số, dùng chung cho dashboard, cửa sổ nổi và thông báo. */
object DisplayText {
    private val symbols = DecimalFormatSymbols().apply { groupingSeparator = '.'; decimalSeparator = ',' }

    fun duration(ms: Long): String {
        val seconds = ms.coerceAtLeast(0) / 1_000
        return "%d:%02d:%02d".format(java.util.Locale.ROOT, seconds / 3_600, seconds / 60 % 60, seconds % 60)
    }

    fun number(value: Long?): String = if (value == null) "chưa rõ" else DecimalFormat("#,##0", symbols).format(value)

    fun number(value: Int?): String = number(value?.toLong())

    fun percent(value: Double?): String = if (value == null) "chưa có" else rate(value) + "%"

    fun rate(value: Double): String = DecimalFormat("#,##0.#", symbols).format(value)
}
