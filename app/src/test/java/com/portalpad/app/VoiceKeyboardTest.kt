package com.portalpad.app

import com.portalpad.app.presentation.VoiceCommandParser
import com.portalpad.app.ui.common.KeyboardMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceKeyboardTest {

    @Test
    fun trailingEnterCommandIsStrippedAndTriggersSubmit() {
        val result = VoiceCommandParser.parse("weather forecast today enter")
        assertEquals("weather forecast today", result.text)
        assertTrue(result.shouldSubmit)
    }

    @Test
    fun trailingSendCommandWithPunctuationIsStrippedAndTriggersSubmit() {
        val result = VoiceCommandParser.parse("hello there, Send.")
        assertEquals("hello there", result.text)
        assertTrue(result.shouldSubmit)
    }

    @Test
    fun standaloneEnterOrSendTriggersSubmitWithEmptyText() {
        val enterOnly = VoiceCommandParser.parse("Enter!")
        assertEquals("", enterOnly.text)
        assertTrue(enterOnly.shouldSubmit)

        val sendOnly = VoiceCommandParser.parse("  send  ")
        assertEquals("", sendOnly.text)
        assertTrue(sendOnly.shouldSubmit)
    }

    @Test
    fun midSentenceSendOrEnterIsPreservedWithoutSubmit() {
        val sendMid = VoiceCommandParser.parse("send me the meeting link")
        assertEquals("send me the meeting link", sendMid.text)
        assertFalse(sendMid.shouldSubmit)

        val enterMid = VoiceCommandParser.parse("enter the password now")
        assertEquals("enter the password now", enterMid.text)
        assertFalse(enterMid.shouldSubmit)

        val sentMid = VoiceCommandParser.parse("message sent yesterday")
        assertEquals("message sent yesterday", sentMid.text)
        assertFalse(sentMid.shouldSubmit)
    }

    @Test
    fun trailingSentCommandMatchesSendAliasAndTriggersSubmit() {
        val trailing = VoiceCommandParser.parse("on my way sent")
        assertEquals("on my way", trailing.text)
        assertTrue(trailing.shouldSubmit)

        val punctuated = VoiceCommandParser.parse("check this out, Sent.")
        assertEquals("check this out", punctuated.text)
        assertTrue(punctuated.shouldSubmit)

        val standalone = VoiceCommandParser.parse("  Sent! ")
        assertEquals("", standalone.text)
        assertTrue(standalone.shouldSubmit)
    }

    @Test
    fun notificationFilterHidesServiceDisplayAndUsbChargingAlerts() {
        assertTrue(
            com.portalpad.app.service.PortalPadNotificationListenerService.shouldHideNotification(
                ownPackageName = "com.aistudio.portalpad.ocdpqb",
                notifPackageName = "com.aistudio.portalpad.ocdpqb",
                channelId = "portalpad_service",
                title = "PortalPad Ultra",
                text = "Watching for external display",
            ),
        )
        assertTrue(
            com.portalpad.app.service.PortalPadNotificationListenerService.shouldHideNotification(
                ownPackageName = "com.aistudio.portalpad.ocdpqb",
                notifPackageName = "android",
                channelId = "USB",
                title = "Android System",
                text = "Charging connected device via USB",
            ),
        )
        assertTrue(
            com.portalpad.app.service.PortalPadNotificationListenerService.shouldHideNotification(
                ownPackageName = "com.aistudio.portalpad.ocdpqb",
                notifPackageName = "com.android.systemui",
                channelId = "ALERTS",
                title = "External display connected",
                text = "Tap to manage display settings",
            ),
        )
        assertFalse(
            com.portalpad.app.service.PortalPadNotificationListenerService.shouldHideNotification(
                ownPackageName = "com.aistudio.portalpad.ocdpqb",
                notifPackageName = "com.google.android.gm",
                channelId = "mail",
                title = "New message",
                text = "External display shipment arrived",
            ),
        )
    }

    @Test
    fun combinePreviewPreservesExistingTextWhenCommandOnlyIsSpoken() {
        assertEquals("funny cats", VoiceCommandParser.combinePreview("funny cats", ""))
        assertEquals("funny cats", VoiceCommandParser.combinePreview("", "funny cats"))
        assertEquals("funny cats videos", VoiceCommandParser.combinePreview("funny cats", "videos"))
    }

    @Test
    fun keyboardModeResolvesVoiceInPortalPadFamily() {
        assertTrue(KeyboardMode.isPortalPad(KeyboardMode.VOICE))
        assertEquals(
            KeyboardMode.VOICE,
            KeyboardMode.of(
                onExternal = false,
                autoOpen = false,
                androidTab = false,
                ppOnDisplay = false,
                ppFloating = false,
                ppVoice = true,
            ),
        )
    }

    @Test
    fun backConsumesAndDismissesVoiceKeyboardThenAllowsNextBack() {
        var voiceVisible = true
        var onDisplayVisible = false
        var voiceDismissCount = 0
        var onDisplayDismissCount = 0

        val firstConsumed = com.portalpad.app.presentation.DisplayKeyboardBackHandler
            .consumeBackIfKeyboardOpen(
                isVoiceVisible = { voiceVisible },
                dismissVoice = {
                    voiceVisible = false
                    voiceDismissCount++
                },
                isOnDisplayVisible = { onDisplayVisible },
                dismissOnDisplay = {
                    onDisplayVisible = false
                    onDisplayDismissCount++
                },
                postToMain = { it() },
            )
        assertTrue(firstConsumed)
        assertFalse(voiceVisible)
        assertEquals(1, voiceDismissCount)
        assertEquals(0, onDisplayDismissCount)

        val secondConsumed = com.portalpad.app.presentation.DisplayKeyboardBackHandler
            .consumeBackIfKeyboardOpen(
                isVoiceVisible = { voiceVisible },
                dismissVoice = { voiceDismissCount++ },
                isOnDisplayVisible = { onDisplayVisible },
                dismissOnDisplay = { onDisplayDismissCount++ },
                postToMain = { it() },
            )
        assertFalse(secondConsumed)
        assertEquals(1, voiceDismissCount)
    }

    @Test
    fun backConsumesAndDismissesOnDisplayKeyboardAndPassesThroughWhenBothClosed() {
        var voiceVisible = false
        var onDisplayVisible = true
        var onDisplayDismissCount = 0

        val consumed = com.portalpad.app.presentation.DisplayKeyboardBackHandler
            .consumeBackIfKeyboardOpen(
                isVoiceVisible = { voiceVisible },
                dismissVoice = {},
                isOnDisplayVisible = { onDisplayVisible },
                dismissOnDisplay = {
                    onDisplayVisible = false
                    onDisplayDismissCount++
                },
                postToMain = { it() },
            )
        assertTrue(consumed)
        assertFalse(onDisplayVisible)
        assertEquals(1, onDisplayDismissCount)

        val afterClose = com.portalpad.app.presentation.DisplayKeyboardBackHandler
            .consumeBackIfKeyboardOpen(
                isVoiceVisible = { voiceVisible },
                dismissVoice = {},
                isOnDisplayVisible = { onDisplayVisible },
                dismissOnDisplay = { onDisplayDismissCount++ },
                postToMain = { it() },
            )
        assertFalse(afterClose)
    }
}
