package com.portalpad.app.presentation

import android.os.Handler
import android.os.Looper

/**
 * Intercepts Back dispatches when either the Voice-to-Text keyboard
 * ([VoiceKeyboardOverlay]) or On-Display keyboard ([ExternalKeyboardProbe])
 * is visible so Back behaves like a standard phone keyboard: dismisses the
 * open keyboard first without navigating the underlying app back.
 * [FloatingKeyboardOverlay] is intentionally excluded.
 */
object DisplayKeyboardBackHandler {
    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }

    fun consumeBackIfKeyboardOpen(
        isVoiceVisible: () -> Boolean = { VoiceKeyboardOverlay.isVisible() },
        dismissVoice: () -> Unit = { VoiceKeyboardOverlay.dismiss() },
        isOnDisplayVisible: () -> Boolean = { ExternalKeyboardProbe.isVisible() },
        dismissOnDisplay: () -> Unit = { ExternalKeyboardProbe.dismiss() },
        postToMain: (() -> Unit) -> Unit = { action ->
            if (Looper.myLooper() == Looper.getMainLooper()) {
                action()
            } else {
                mainHandler.post(action)
            }
        },
    ): Boolean {
        val voiceOpen = isVoiceVisible()
        val onDisplayOpen = isOnDisplayVisible()
        if (!voiceOpen && !onDisplayOpen) return false
        postToMain {
            if (voiceOpen) dismissVoice()
            if (onDisplayOpen) dismissOnDisplay()
        }
        return true
    }
}
