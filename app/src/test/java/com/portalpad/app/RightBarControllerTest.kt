package com.portalpad.app

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.portalpad.app.data.BarStyle
import com.portalpad.app.data.DEFAULT_RIGHT_BAR_OFFSET_DP
import com.portalpad.app.data.DEFAULT_SIDE_MODE_ZOOM_PCT
import com.portalpad.app.data.MAX_RIGHT_BAR_OFFSET_DP
import com.portalpad.app.data.MIN_PER_APP_ZOOM_PCT
import com.portalpad.app.data.MIN_RIGHT_BAR_OFFSET_DP
import com.portalpad.app.data.PerAppSizeConfig
import com.portalpad.app.data.PreferencesRepository
import com.portalpad.app.data.RightBarConfig
import com.portalpad.app.data.RightBarPosition
import com.portalpad.app.data.RightBarZoomController
import com.portalpad.app.data.SideCorner
import com.portalpad.app.data.SideInterface
import com.portalpad.app.data.SideModeConfig
import com.portalpad.app.data.clampRightBarOffsetDp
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
class RightBarControllerTest {

    @Test
    fun rightBarConfig_defaultsMatchTopBarPatternAndClampOffset() {
        val cfg = RightBarConfig()
        assertEquals(RightBarPosition.CENTER, cfg.position)
        assertEquals(30, cfg.heightPct)
        assertEquals(60, cfg.sizePct)
        assertEquals(2, cfg.autoHideAfterSec)
        assertEquals(1, cfg.revealZoneWidthPx)
        assertEquals(35, cfg.revealZoneHeightPct)
        assertEquals(0x66FFC83AL, cfg.zoneHighlightColor)
        assertEquals(BarStyle(), cfg.style)
        assertEquals(DEFAULT_RIGHT_BAR_OFFSET_DP, cfg.rightOffsetDp)

        assertEquals(MIN_RIGHT_BAR_OFFSET_DP, clampRightBarOffsetDp(-15))
        assertEquals(MAX_RIGHT_BAR_OFFSET_DP, clampRightBarOffsetDp(250))
        assertEquals(42, clampRightBarOffsetDp(42))
    }

    @Test
    fun sideModeConfig_withCornerDefaultZoom_appliesDefaultZoomForEveryPosition() {
        SideCorner.entries.forEach { corner ->
            val updated = SideModeConfig().withCornerDefaultZoom(corner)
            assertTrue(updated.anyEnabled())
            assertEquals(corner, updated.trackpad.corner)
            assertEquals(corner, updated.airMouse.corner)
            assertEquals(corner, updated.remote.corner)
            assertEquals(DEFAULT_SIDE_MODE_ZOOM_PCT, updated.trackpad.sizeFor(corner))
            assertEquals(DEFAULT_SIDE_MODE_ZOOM_PCT, updated.airMouse.sizeFor(corner))
            assertEquals(DEFAULT_SIDE_MODE_ZOOM_PCT, updated.remote.sizeFor(corner))
        }
    }

    @Test
    fun scrollZoom_upZoomsInDownZoomsOutAndSnapsToFullscreenAt100() {
        val initialSide = SideModeConfig().withCornerDefaultZoom(SideCorner.TL)

        // Scroll down (negative stepCount) zooms out by 2%
        val zoomedOut = RightBarZoomController.applyScrollZoomSteps(
            stepCount = -1,
            screenSizePct = 100,
            sideModeConfig = initialSide,
            activeSideInterface = SideInterface.TRACKPAD,
            perAppSizeConfig = PerAppSizeConfig(),
            activeExternalPackage = null,
        )
        assertTrue(zoomedOut.changed)
        assertEquals(SideCorner.TL, zoomedOut.activeCorner)
        assertEquals(58, zoomedOut.resultingZoomPct)
        assertTrue(zoomedOut.sideModeConfig.anyEnabled())

        // Scroll down past minimum clamps to 40%
        val clampedLow = RightBarZoomController.applyScrollZoomSteps(
            stepCount = -20,
            screenSizePct = 100,
            sideModeConfig = zoomedOut.sideModeConfig,
            activeSideInterface = SideInterface.TRACKPAD,
            perAppSizeConfig = PerAppSizeConfig(),
            activeExternalPackage = null,
        )
        assertEquals(RightBarZoomController.MIN_SIDE_MODE_ZOOM_PCT, clampedLow.resultingZoomPct)

        // Scroll up from 98% crosses 100% -> exits Side Mode to Fullscreen 100%
        val nearTopSide = SideModeConfig().withAllSize(SideCorner.BR, 98, enable = true)
        val snappedFullscreen = RightBarZoomController.applyScrollZoomSteps(
            stepCount = 1,
            screenSizePct = 100,
            sideModeConfig = nearTopSide,
            activeSideInterface = SideInterface.TRACKPAD,
            perAppSizeConfig = PerAppSizeConfig(),
            activeExternalPackage = null,
        )
        assertTrue(snappedFullscreen.changed)
        assertNull(snappedFullscreen.activeCorner)
        assertEquals(100, snappedFullscreen.resultingZoomPct)
        assertEquals(100, snappedFullscreen.screenSizePct)
        assertFalse(snappedFullscreen.sideModeConfig.anyEnabled())
    }

    @Test
    fun scrollZoom_handlesGlobalAndPerAppZoomWhenSideModeOff() {
        val globalOut = RightBarZoomController.applyScrollZoomSteps(
            stepCount = -5,
            screenSizePct = 100,
            sideModeConfig = SideModeConfig(),
            activeSideInterface = SideInterface.TRACKPAD,
            perAppSizeConfig = PerAppSizeConfig(),
            activeExternalPackage = null,
        )
        assertTrue(globalOut.changed)
        assertNull(globalOut.activeCorner)
        assertEquals(90, globalOut.screenSizePct)
        assertEquals(90, globalOut.resultingZoomPct)

        val pkg = "com.example.video"
        val perAppCfg = PerAppSizeConfig().withApp(pkg, "Video", 84)
        val perAppOut = RightBarZoomController.applyScrollZoomSteps(
            stepCount = -10,
            screenSizePct = 100,
            sideModeConfig = SideModeConfig(),
            activeSideInterface = SideInterface.TRACKPAD,
            perAppSizeConfig = perAppCfg,
            activeExternalPackage = pkg,
        )
        assertEquals(MIN_PER_APP_ZOOM_PCT, perAppOut.resultingZoomPct)
        assertEquals(MIN_PER_APP_ZOOM_PCT, perAppOut.perAppSizeConfig.zoomFor(pkg))
    }

    @Test
    fun extractWheelSteps_accumulatesFractionalAndDiscreteScrolls() {
        val (s0, rem0) = RightBarZoomController.extractWheelSteps(0.4f)
        assertEquals(0, s0)
        assertEquals(0.4f, rem0, 0.0001f)

        val (s1, rem1) = RightBarZoomController.extractWheelSteps(rem0 + 0.4f)
        assertEquals(1, s1)
        assertEquals(0f, rem1, 0.0001f)

        val (sNeg, remNeg) = RightBarZoomController.extractWheelSteps(-2.0f)
        assertEquals(-2, sNeg)
        assertEquals(0f, remNeg, 0.0001f)
    }

    @Test
    fun disconnectRetention_evaluatesSideModeZoomOutAndFiveMinuteDeadline() = runBlocking {
        assertFalse(RightBarZoomController.shouldRetainZoomOnDisconnect(100, SideModeConfig()))
        assertTrue(RightBarZoomController.shouldRetainZoomOnDisconnect(82, SideModeConfig()))
        assertTrue(
            RightBarZoomController.shouldRetainZoomOnDisconnect(
                100,
                SideModeConfig().withCornerDefaultZoom(SideCorner.TR),
            ),
        )

        val t0 = 1_700_000_000_000L
        val deadline = t0 + RightBarZoomController.ZOOM_DISCONNECT_RETENTION_MS
        assertFalse(RightBarZoomController.isRetentionDeadlineExpired(deadline, t0 + 299_999L))
        assertTrue(RightBarZoomController.isRetentionDeadlineExpired(deadline, t0 + 300_000L))
        assertFalse(RightBarZoomController.isRetentionDeadlineExpired(0L, t0 + 999_999L))

        val context: Context = ApplicationProvider.getApplicationContext()
        val prefs = PreferencesRepository(context)
        prefs.clearAllForFactoryReset()

        val customRightBar = RightBarConfig(position = RightBarPosition.BOTTOM, sizePct = 90)
        prefs.setRightBarConfig(customRightBar)
        prefs.setScreenSizePct(76)
        prefs.setSideModeConfig(SideModeConfig().withCornerDefaultZoom(SideCorner.BL))
        prefs.setZoomRetentionDeadlineMs(deadline)

        prefs.resetZoomAndSideModeToFullscreen()

        assertEquals(100, prefs.screenSizePct.first())
        assertFalse(prefs.sideModeConfig.first().anyEnabled())
        assertEquals(0L, prefs.getZoomRetentionDeadlineMs())
        // Preserves Right Bar customization & remembered Side Corner across zoom reset.
        assertEquals(customRightBar, prefs.rightBarConfig.first())
        assertEquals(SideCorner.BL, prefs.sideModeConfig.first().trackpad.corner)
    }
}
