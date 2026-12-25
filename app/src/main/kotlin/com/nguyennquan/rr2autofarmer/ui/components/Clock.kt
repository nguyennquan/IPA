package com.nguyennquan.rr2autofarmer.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import kotlinx.coroutines.delay

/** Thời điểm hiện tại, nhảy mỗi giây khi [running]. */
@Composable
fun rememberNow(clock: () -> Long, running: Boolean): State<Long> = produceState(clock(), running) {
    value = clock()
    while (running) {
        delay(1_000)
        value = clock()
    }
}
