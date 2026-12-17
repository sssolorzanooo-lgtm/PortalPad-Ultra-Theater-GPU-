package com.portalpad.app

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.portalpad.app.data.MirrorKeepAwakeMode
import com.portalpad.app.data.PreferencesRepository
import com.portalpad.app.service.InputInjector
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class PixelDisplayAndInputFixesTest {

    @Test
    fun mirrorKeepAwakeMode_roundTripsAllIdsAndDefaultsToDimScreen() {
        for (mode in MirrorKeepAwakeMode.entries) {
            assertEquals(mode, MirrorKeepAwakeMode.fromId(mode.id))
        }
        assertEquals(MirrorKeepAwakeMode.DIM_SCREEN, MirrorKeepAwakeMode.fromId(null))
        assertEquals(MirrorKeepAwakeMode.DIM_SCREEN, MirrorKeepAwakeMode.fromId(""))
        assertEquals(MirrorKeepAwakeMode.DIM_SCREEN, MirrorKeepAwakeMode.fromId("unknown_mode"))
    }

    @Test
    fun preferencesRepository_persistsKeepAwakeModeAndForceSeparateDisplay() = runBlocking {
        val context: Context = ApplicationProvider.getApplicationContext()
        val prefs = PreferencesRepository(context)
        prefs.clearAllForFactoryReset()

        assertEquals(MirrorKeepAwakeMode.DIM_SCREEN, prefs.mirrorKeepAwakeMode.first())
        assertFalse(prefs.forceSeparateDisplay.first())

        prefs.setMirrorKeepAwakeMode(MirrorKeepAwakeMode.OLED_BLACK_OVERLAY)
        prefs.setForceSeparateDisplay(true)

        assertEquals(MirrorKeepAwakeMode.OLED_BLACK_OVERLAY, prefs.mirrorKeepAwakeMode.first())
        assertTrue(prefs.forceSeparateDisplay.first())

        prefs.setMirrorKeepAwakeMode(MirrorKeepAwakeMode.DIM_SCREEN)
        assertEquals(MirrorKeepAwakeMode.DIM_SCREEN, prefs.mirrorKeepAwakeMode.first())

        prefs.setMirrorKeepAwakeMode(MirrorKeepAwakeMode.KEEP_SCREEN_ON)
        assertEquals(MirrorKeepAwakeMode.KEEP_SCREEN_ON, prefs.mirrorKeepAwakeMode.first())

        prefs.setForceSeparateDisplay(false)
        prefs.setMirrorKeepAwakeMode(MirrorKeepAwakeMode.OFF)
        assertFalse(prefs.forceSeparateDisplay.first())
        assertEquals(MirrorKeepAwakeMode.OFF, prefs.mirrorKeepAwakeMode.first())
    }

    @Test
    fun scaleCoordsForMirror_scalesAndClampsAcrossMismatchedDisplays() {
        val (midX, midY) = InputInjector.scaleCoordsForMirror(
            x = 960f,
            y = 540f,
            srcW = 1920,
            srcH = 1080,
            dstW = 1080,
            dstH = 2400,
        )
        assertEquals(540f, midX, 0.01f)
        assertEquals(1200f, midY, 0.01f)

        val (clampedMinX, clampedMinY) = InputInjector.scaleCoordsForMirror(
            x = -50f,
            y = -20f,
            srcW = 1920,
            srcH = 1080,
            dstW = 1080,
            dstH = 2400,
        )
        assertEquals(0f, clampedMinX, 0.01f)
        assertEquals(0f, clampedMinY, 0.01f)

        val (clampedMaxX, clampedMaxY) = InputInjector.scaleCoordsForMirror(
            x = 3000f,
            y = 2000f,
            srcW = 1920,
            srcH = 1080,
            dstW = 1080,
            dstH = 2400,
        )
        assertEquals(1079f, clampedMaxX, 0.01f)
        assertEquals(2399f, clampedMaxY, 0.01f)

        val (fallbackX, fallbackY) = InputInjector.scaleCoordsForMirror(
            x = 412f,
            y = 289f,
            srcW = 0,
            srcH = 1080,
            dstW = 1080,
            dstH = 2400,
        )
        assertEquals(412f, fallbackX, 0.01f)
        assertEquals(289f, fallbackY, 0.01f)
    }

    @Test
    fun computeScrollSwipePlan_preservesScrollAtTopAndBottomScreenEdges() {
        // Cursor parked at the very top edge (y = 0): scrolling down produces a
        // negative swipe delta (finger swiping up) that must NOT be discarded.
        val topPlan = InputInjector.computeScrollSwipePlan(
            cursorX = 960f,
            cursorY = 0f,
            rawDeltaX = 0f,
            rawDeltaY = -48f,
            displayWidth = 1920,
            displayHeight = 1080,
            minTravel = 24.0,
        )!!
        assertEquals(-48f, topPlan.pageScrollDeltaY, 0.01f)
        assertEquals(0f, topPlan.endY, 0.01f)
        assertEquals(48f, topPlan.startY, 0.01f)

        // Cursor parked on the bottom dock (y = 1079): scrolling up produces a
        // positive swipe delta (finger swiping down) that must retain full travel.
        val bottomPlan = InputInjector.computeScrollSwipePlan(
            cursorX = 960f,
            cursorY = 1079f,
            rawDeltaX = 0f,
            rawDeltaY = 48f,
            displayWidth = 1920,
            displayHeight = 1080,
            minTravel = 24.0,
        )!!
        assertEquals(48f, bottomPlan.pageScrollDeltaY, 0.01f)
        assertEquals(1079f, bottomPlan.endY, 0.01f)
        assertEquals(1031f, bottomPlan.startY, 0.01f)
    }

    @Test
    fun dockScrollHideTracker_hidesOnScrollDownAndRestoresOnScrollUp() {
        val tracker = com.portalpad.app.ui.dock.DockScrollHideTracker()
        assertFalse(tracker.isHidden)

        // Sub-threshold jitter keeps dock visible.
        assertFalse(tracker.onPageScroll(-10f, enabled = true))
        // Crossing -24px hides dock.
        assertTrue(tracker.onPageScroll(-16f, enabled = true))
        // Scrolling back up (+16px) restores dock.
        assertTrue(tracker.onPageScroll(8f, enabled = true))
        assertFalse(tracker.onPageScroll(10f, enabled = true))

        // Disabled toggle resets and leaves dock visible.
        assertTrue(tracker.onPageScroll(-40f, enabled = true))
        assertFalse(tracker.onPageScroll(-40f, enabled = false))
    }

    @Test
    fun dockConfig_defaultsHideOnScrollToTrueWhenMissingFromLegacyJson() {
        val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
        val legacy = json.decodeFromString<com.portalpad.app.data.DockConfig>("{}")
        assertTrue(legacy.hideOnScroll)
    }

    @Test
    fun inputOnlyReconnectPrompt_respectsTenMinuteWindowAndActiveFlag() {
        val now = 1_700_000_000_000L
        assertTrue(
            PortalPadApp.shouldOfferInputOnlyReconnectPrompt(
                inputOnlyModeCurrentlyEnabled = false,
                disconnectedAtMs = now - 5L * 60_000L,
                nowMs = now,
            ),
        )
        assertTrue(
            PortalPadApp.shouldOfferInputOnlyReconnectPrompt(
                inputOnlyModeCurrentlyEnabled = false,
                disconnectedAtMs = now - PortalPadApp.INPUT_ONLY_RECONNECT_WINDOW_MS,
                nowMs = now,
            ),
        )
        assertFalse(
            PortalPadApp.shouldOfferInputOnlyReconnectPrompt(
                inputOnlyModeCurrentlyEnabled = false,
                disconnectedAtMs = now - (PortalPadApp.INPUT_ONLY_RECONNECT_WINDOW_MS + 1L),
                nowMs = now,
            ),
        )
        assertFalse(
            PortalPadApp.shouldOfferInputOnlyReconnectPrompt(
                inputOnlyModeCurrentlyEnabled = true,
                disconnectedAtMs = now - 60_000L,
                nowMs = now,
            ),
        )
        assertFalse(
            PortalPadApp.shouldOfferInputOnlyReconnectPrompt(
                inputOnlyModeCurrentlyEnabled = false,
                disconnectedAtMs = 0L,
                nowMs = now,
            ),
        )
    }

    @Test
    fun inputInjector_shouldUseA11yRouting_handlesInputOnlyTier1AndTier2() {
        // Tier 1 active with ready backend suppresses Accessibility routing.
        assertFalse(
            InputInjector.shouldUseA11yRouting(
                displayId = 2,
                usingVd = false,
                mirrorTargetDisplayZero = false,
                backendReady = true,
                inputOnlyMode = true,
                a11yAvailable = true,
                inputOnlyNativePointerActive = true,
            ),
        )
        // Tier 2 fallback uses Accessibility when native pointer is inactive on external display.
        assertTrue(
            InputInjector.shouldUseA11yRouting(
                displayId = 2,
                usingVd = false,
                mirrorTargetDisplayZero = false,
                backendReady = false,
                inputOnlyMode = true,
                a11yAvailable = true,
                inputOnlyNativePointerActive = false,
            ),
        )
        // Never use A11y routing on default display or when Accessibility is off.
        assertFalse(
            InputInjector.shouldUseA11yRouting(
                displayId = 0,
                usingVd = false,
                mirrorTargetDisplayZero = false,
                backendReady = false,
                inputOnlyMode = true,
                a11yAvailable = true,
                inputOnlyNativePointerActive = false,
            ),
        )
        assertFalse(
            InputInjector.shouldUseA11yRouting(
                displayId = 2,
                usingVd = false,
                mirrorTargetDisplayZero = false,
                backendReady = false,
                inputOnlyMode = true,
                a11yAvailable = false,
                inputOnlyNativePointerActive = false,
            ),
        )
    }

    @Test
    fun wallpaperActivity_canRunBackdrop_blocksInputOnlyAndReconnectPrompt() {
        assertTrue(
            WallpaperActivity.canRunBackdrop(
                onDefaultDisplay = false,
                inputOnlyMode = false,
                reconnectPromptActive = false,
            ),
        )
        assertFalse(
            WallpaperActivity.canRunBackdrop(
                onDefaultDisplay = true,
                inputOnlyMode = false,
                reconnectPromptActive = false,
            ),
        )
        assertFalse(
            WallpaperActivity.canRunBackdrop(
                onDefaultDisplay = false,
                inputOnlyMode = true,
                reconnectPromptActive = false,
            ),
        )
        assertFalse(
            WallpaperActivity.canRunBackdrop(
                onDefaultDisplay = false,
                inputOnlyMode = false,
                reconnectPromptActive = true,
            ),
        )
    }

    @Test
    fun wallpaperCatalog_obsidianRubyCosmosIsDefault_andAllBlackIsAvailable() {
        assertEquals(
            com.portalpad.app.data.Wallpaper.OBSIDIAN_RUBY_COSMOS,
            com.portalpad.app.data.Wallpaper.DEFAULT,
        )
        assertEquals(
            com.portalpad.app.data.Wallpaper.OBSIDIAN_RUBY_COSMOS,
            com.portalpad.app.data.Wallpaper.effectiveDefault(ultrawide = false),
        )
        assertEquals(
            com.portalpad.app.data.Wallpaper.ALL_BLACK,
            com.portalpad.app.data.Wallpaper.byKey("all_black"),
        )
        assertEquals(
            com.portalpad.app.data.WallpaperCategory.UNIVERSAL,
            com.portalpad.app.data.Wallpaper.ALL_BLACK.category,
        )
        assertEquals(null, com.portalpad.app.data.Wallpaper.ALL_BLACK.drawableRes)
    }

    @Test
    fun wallpaperActivity_formatClockTimeAndDate_formats12hAnd24hCleanly() {
        val cal = java.util.Calendar.getInstance(java.util.Locale.US).apply {
            set(2026, java.util.Calendar.DECEMBER, 2, 15, 7, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }
        val ts = cal.timeInMillis
        assertEquals("3:07 PM", WallpaperActivity.formatClockTime(ts, is24Hour = false, locale = java.util.Locale.US))
        assertEquals("15:07", WallpaperActivity.formatClockTime(ts, is24Hour = true, locale = java.util.Locale.US))
        assertEquals("Wed, Dec 2", WallpaperActivity.formatClockDate(ts, locale = java.util.Locale.US))
    }

    @Test
    fun inputInjector_computeMouseWheelNotches_scalesAndFiltersDeadband() {
        assertEquals(1f, InputInjector.computeMouseWheelNotches(36f), 0.001f)
        assertEquals(-2f, InputInjector.computeMouseWheelNotches(-72f), 0.001f)
        assertEquals(0.5f, InputInjector.computeMouseWheelNotches(18f), 0.001f)
        assertEquals(0f, InputInjector.computeMouseWheelNotches(0f), 0.001f)
        assertEquals(0f, InputInjector.computeMouseWheelNotches(1f), 0.001f)
    }

    @Test
    fun preferencesRepository_persistsInputOnlyModeAndDisconnectTimestamp() = runBlocking {
        val context: Context = ApplicationProvider.getApplicationContext()
        val prefs = PreferencesRepository(context)

        assertFalse(prefs.inputOnlyMode.first())
        assertEquals(0L, prefs.inputOnlyDisconnectedAtMs.first())

        prefs.setInputOnlyMode(true)
        prefs.setInputOnlyDisconnectedAtMs(123456789L)
        assertTrue(prefs.inputOnlyMode.first())
        assertEquals(123456789L, prefs.inputOnlyDisconnectedAtMs.first())

        prefs.setInputOnlyMode(false)
        prefs.setInputOnlyDisconnectedAtMs(0L)
        assertFalse(prefs.inputOnlyMode.first())
        assertEquals(0L, prefs.inputOnlyDisconnectedAtMs.first())
    }
}
