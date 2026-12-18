package com.portalpad.app

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.portalpad.app.data.BarStyle
import com.portalpad.app.data.DEFAULT_LEFT_BAR_OFFSET_DP
import com.portalpad.app.data.DEFAULT_THEATER_ZOOM_PCT
import com.portalpad.app.data.LeftBarConfig
import com.portalpad.app.data.LeftBarPosition
import com.portalpad.app.data.LeftBarZoomController
import com.portalpad.app.data.MAX_LEFT_BAR_OFFSET_DP
import com.portalpad.app.data.MIN_LEFT_BAR_OFFSET_DP
import com.portalpad.app.data.MIN_THEATER_ZOOM_PCT
import com.portalpad.app.data.PreferencesRepository
import com.portalpad.app.data.RightBarZoomController
import com.portalpad.app.data.SideCorner
import com.portalpad.app.data.SideModeConfig
import com.portalpad.app.data.TheaterModeConfig
import com.portalpad.app.data.TheaterRoom
import com.portalpad.app.data.clampLeftBarOffsetDp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class LeftBarControllerTest {

    @Test
    fun leftBarConfig_defaultsMirrorRightBarAndClampOffset() {
        val cfg = LeftBarConfig()
        assertEquals(LeftBarPosition.CENTER, cfg.position)
        assertEquals(38, cfg.heightPct)
        assertEquals(60, cfg.sizePct)
        assertEquals(2, cfg.autoHideAfterSec)
        assertEquals(1, cfg.revealZoneWidthPx)
        assertEquals(35, cfg.revealZoneHeightPct)
        assertEquals(0x66FFC83AL, cfg.zoneHighlightColor)
        assertEquals(BarStyle(), cfg.style)
        assertEquals(DEFAULT_LEFT_BAR_OFFSET_DP, cfg.leftOffsetDp)

        assertEquals(MIN_LEFT_BAR_OFFSET_DP, clampLeftBarOffsetDp(-20))
        assertEquals(MAX_LEFT_BAR_OFFSET_DP, clampLeftBarOffsetDp(300))
        assertEquals(36, clampLeftBarOffsetDp(36))
    }

    @Test
    fun theaterRoomSelection_fromLeftBarAlwaysAppliesDefault65Zoom() {
        val initial = TheaterModeConfig().withRoomSelectedDefaultZoom(TheaterRoom.HOME_LIVING_DEN)
        assertTrue(initial.isFramingDisplay())
        assertEquals(TheaterRoom.HOME_LIVING_DEN, initial.room)
        assertEquals(DEFAULT_THEATER_ZOOM_PCT, initial.zoomPct)

        // Switching rooms after scrolling away from 65% still resets cleanly to default 65%.
        val zoomed = initial.withZoom(48)
        val switched = zoomed.withRoomSelectedDefaultZoom(TheaterRoom.IMAX_STARLIGHT)
        assertTrue(switched.isFramingDisplay())
        assertEquals(TheaterRoom.IMAX_STARLIGHT, switched.room)
        assertEquals(DEFAULT_THEATER_ZOOM_PCT, switched.zoomPct)
    }

    @Test
    fun scrollZoom_onlyAdjustsWhenTheaterRoomActiveAndExitsCleanlyAt100() {
        // Theater Mode Off -> scrolling does not zoom or enable Theater Mode.
        val offState = TheaterModeConfig(active = false, zoomPct = DEFAULT_THEATER_ZOOM_PCT)
        val offMutation = LeftBarZoomController.applyTheaterScrollZoomSteps(
            stepCount = -2,
            theaterModeConfig = offState,
        )
        assertFalse(offMutation.changed)
        assertFalse(offMutation.exitedToFullscreen)
        assertFalse(offMutation.theaterModeConfig.isFramingDisplay())
        assertEquals(100, offMutation.resultingZoomPct)

        // Active Theater Mode: scroll down zooms out by 2% per step, clamped at 40%.
        val activeState = TheaterModeConfig().withRoomSelectedDefaultZoom(TheaterRoom.RED_CARPET)
        val outOne = LeftBarZoomController.applyTheaterScrollZoomSteps(
            stepCount = -1,
            theaterModeConfig = activeState,
        )
        assertTrue(outOne.changed)
        assertFalse(outOne.exitedToFullscreen)
        assertEquals(63, outOne.resultingZoomPct)

        val clampedMin = LeftBarZoomController.applyTheaterScrollZoomSteps(
            stepCount = -30,
            theaterModeConfig = outOne.theaterModeConfig,
        )
        assertEquals(MIN_THEATER_ZOOM_PCT, clampedMin.resultingZoomPct)
        assertTrue(clampedMin.theaterModeConfig.isFramingDisplay())

        // Scroll up past 99% -> exits cleanly to Fullscreen (Off).
        val nearMax = activeState.withZoom(98)
        val exited = LeftBarZoomController.applyTheaterScrollZoomSteps(
            stepCount = 1,
            theaterModeConfig = nearMax,
        )
        assertTrue(exited.changed)
        assertTrue(exited.exitedToFullscreen)
        assertEquals(100, exited.resultingZoomPct)
        assertFalse(exited.theaterModeConfig.isFramingDisplay())

        val (summaryRoom, summaryZoom) = LeftBarZoomController.currentTheaterZoomSummary(exited.theaterModeConfig)
        assertNull(summaryRoom)
        assertEquals(100, summaryZoom)
    }

    @Test
    fun disconnectRetention_retainsActiveTheaterModeAndResetsAfterExpiryOrStop() = runBlocking {
        val activeTheater = TheaterModeConfig().withRoomSelectedDefaultZoom(TheaterRoom.VIP_LOUNGE)
        assertTrue(
            RightBarZoomController.shouldRetainZoomOnDisconnect(
                screenSizePct = 100,
                sideModeConfig = SideModeConfig(),
                theaterModeConfig = activeTheater,
            ),
        )
        assertFalse(
            RightBarZoomController.shouldRetainZoomOnDisconnect(
                screenSizePct = 100,
                sideModeConfig = SideModeConfig(),
                theaterModeConfig = TheaterModeConfig(),
            ),
        )

        val context: Context = ApplicationProvider.getApplicationContext()
        val prefs = PreferencesRepository(context)
        prefs.clearAllForFactoryReset()

        val customLeftBar = LeftBarConfig(position = LeftBarPosition.TOP, sizePct = 85)
        prefs.setLeftBarConfig(customLeftBar)
        prefs.setTheaterModeConfig(activeTheater.withZoom(52))
        prefs.setScreenSizePct(80)
        prefs.setSideModeConfig(SideModeConfig().withCornerDefaultZoom(SideCorner.TR))
        prefs.setZoomRetentionDeadlineMs(1_700_000_300_000L)

        prefs.resetZoomAndSideModeToFullscreen()

        assertEquals(100, prefs.screenSizePct.first())
        assertFalse(prefs.sideModeConfig.first().anyEnabled())
        assertFalse(prefs.theaterModeConfig.first().isFramingDisplay())
        assertEquals(0L, prefs.getZoomRetentionDeadlineMs())
        // Preserves Left Bar customization & remembered room across fullscreen reset.
        assertEquals(customLeftBar, prefs.leftBarConfig.first())
        assertEquals(TheaterRoom.VIP_LOUNGE, prefs.theaterModeConfig.first().room)
    }
}
