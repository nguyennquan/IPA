package com.nguyennquan.rr2autofarmer.automation

import com.nguyennquan.rr2autofarmer.vision.ScreenKind
import com.nguyennquan.rr2autofarmer.vision.UiElement

/** Không nhấn lại cùng một nút khi game chưa kịp phản hồi, và đếm số lần nhấn vô ích. */
internal class TapGate(private val responseMs: Long = 4_000) {
    private var element: UiElement? = null
    private var lastTapMs = 0L
    private var screen: ScreenKind? = null
    var fruitless = 0
        private set

    fun onScreen(kind: ScreenKind) {
        if (kind == screen) return
        screen = kind
        element = null
        fruitless = 0
    }

    fun mayTap(target: UiElement, now: Long): Boolean = target != element || now - lastTapMs >= responseMs

    fun onTapped(target: UiElement, now: Long) {
        fruitless = if (target == element) fruitless + 1 else 0
        element = target
        lastTapMs = now
    }
}
