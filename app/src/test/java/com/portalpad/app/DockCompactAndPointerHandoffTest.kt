package com.portalpad.app

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.portalpad.app.data.DockConfig
import com.portalpad.app.service.CursorStyle
import com.portalpad.app.service.ElevatedAccess
import com.portalpad.app.service.InputInjector
import com.portalpad.app.ui.dock.computeDockChromeMetrics
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class DockCompactAndPointerHandoffTest {

    private class FakeAccess : ElevatedAccess {
        override val mode: ElevatedAccess.Mode = ElevatedAccess.Mode.SHIZUKU
        override val isReady: Boolean = false
        override val canInjectInProcess: Boolean = false
        override fun execShell(command: String): String = ""
        override fun startActivityOnDisplay(componentName: String, displayId: Int): Boolean = false
        override fun resizeTask(taskId: Int, left: Int, top: Int, right: Int, bottom: Int) {}
    }

    @Test
    fun dockConfig_showLabelsDefaultsFalseAndRoundTrips() {
        val json = Json { ignoreUnknownKeys = true }
        val legacy = json.decodeFromString<DockConfig>("{}")
        assertFalse(legacy.showLabels)

        val shown = DockConfig(showLabels = true, labelSizeSp = 13)
        val encoded = json.encodeToString(DockConfig.serializer(), shown)
        val decoded = json.decodeFromString<DockConfig>(encoded)
        assertTrue(decoded.showLabels)
        assertEquals(13, decoded.labelSizeSp)
    }

    @Test
    fun computeDockChromeMetrics_hidingTitlesSlimsDockAndCompactsStatusChrome() {
        val shownCfg = DockConfig(showLabels = true, iconSizeDp = 60, labelSizeSp = 13)
        val hiddenCfg = shownCfg.copy(showLabels = false)

        val shown = computeDockChromeMetrics(shownCfg, dpiComp = 1f)
        val hidden = computeDockChromeMetrics(hiddenCfg, dpiComp = 1f)

        assertTrue(shown.showTileTitles)
        assertEquals(13f, shown.tileLabelSizeSp, 0.01f)
        assertEquals(1f, shown.statusCompactScale, 0.01f)

        assertFalse(hidden.showTileTitles)
        assertEquals(0f, hidden.tileLabelSizeSp, 0.01f)
        assertTrue(hidden.tileBandDp < shown.tileBandDp)
        assertTrue(hidden.approxThicknessDp < shown.approxThicknessDp)
        assertTrue(hidden.labelZoneDp < shown.labelZoneDp)
        assertTrue(hidden.statusIconSizeDp < shown.statusIconSizeDp)
        assertTrue(hidden.statusLabelSp < shown.statusLabelSp)
        assertTrue(hidden.statusLabelSp >= 8.5f)
    }

    @Test
    fun inputInjector_seamlessBlackMouseAndWhiteTouchpadCursorHandoff() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val injector = InputInjector({ FakeAccess() }, context)

        // Default state: crisp white cursor, visible.
        assertEquals(CursorStyle.WHITE, injector.cursorStyle.value)
        assertTrue(injector.cursorVisible.value)

        // External mouse connects on external display: cursor remains visible for touchpad too.
        injector.displayId = 2
        injector.updateExternalMouseConnected(true)
        assertTrue(injector.externalMouseConnected.value)
        assertTrue(injector.cursorVisible.value)

        // External mouse moves: switches style to BLACK and continues from shared cursor coordinate.
        val beforeMouse = injector.cursorPosition.value
        injector.notifyExternalMouseSourceActive(grabbed = true)
        injector.pointerMove(24f, 16f)
        assertEquals(CursorStyle.BLACK, injector.cursorStyle.value)
        assertTrue(injector.cursorVisible.value)
        val afterMouse = injector.cursorPosition.value
        assertEquals(beforeMouse.first + 24f, afterMouse.first, 0.01f)
        assertEquals(beforeMouse.second + 16f, afterMouse.second, 0.01f)

        // Touchpad immediately takes over from the external mouse's exact coordinates and turns WHITE.
        injector.notifyTouchpadOrAirMouseActive()
        injector.pointerMove(-10f, 8f)
        assertEquals(CursorStyle.WHITE, injector.cursorStyle.value)
        assertTrue(injector.cursorVisible.value)
        val afterTouchpad = injector.cursorPosition.value
        assertEquals(afterMouse.first - 10f, afterTouchpad.first, 0.01f)
        assertEquals(afterMouse.second + 8f, afterTouchpad.second, 0.01f)

        // External mouse takes back over seamlessly.
        injector.notifyExternalMouseSourceActive(grabbed = true)
        assertEquals(CursorStyle.BLACK, injector.cursorStyle.value)
        assertTrue(injector.cursorVisible.value)

        // Remote mode resets style back to WHITE.
        injector.setExternalMouseRemoteMode(true)
        assertEquals(CursorStyle.WHITE, injector.cursorStyle.value)
        assertTrue(injector.cursorVisible.value)
        injector.setExternalMouseRemoteMode(false)

        // Un-grabbed fallback briefly hides overlay while updating BLACK style, but touchpad restores it at once.
        injector.notifyExternalMouseMoving(idleRestoreMs = 500L)
        assertEquals(CursorStyle.BLACK, injector.cursorStyle.value)
        assertFalse(injector.cursorVisible.value)
        injector.notifyTouchpadOrAirMouseActive()
        assertEquals(CursorStyle.WHITE, injector.cursorStyle.value)
        assertTrue(injector.cursorVisible.value)

        // Disconnecting resets style to WHITE and leaves touchpad cursor visible.
        injector.notifyExternalMouseSourceActive(grabbed = true)
        assertEquals(CursorStyle.BLACK, injector.cursorStyle.value)
        injector.updateExternalMouseConnected(false)
        assertEquals(CursorStyle.WHITE, injector.cursorStyle.value)
        assertTrue(injector.cursorVisible.value)
    }

    @Test
    fun dockManualHide_staysHiddenUnlessCursorDwellsOnLowerEdgeOver1500Ms() {
        val controller = com.portalpad.app.ui.dock.DockManualHideController()
        assertFalse(controller.isManuallyHidden)

        // Clicking Hide dock locks dock hidden.
        controller.hideManually()
        assertTrue(controller.isManuallyHidden)

        // Away from lower edge: stays hidden indefinitely.
        assertFalse(controller.onEdgeSample(atLowerEdge = false, uptimeMs = 1_000L))
        assertFalse(controller.onEdgeSample(atLowerEdge = false, uptimeMs = 10_000L))
        assertTrue(controller.isManuallyHidden)

        // Brief touch on lower edge (<= 1.5s): stays hidden and resets when cursor leaves.
        assertFalse(controller.onEdgeSample(atLowerEdge = true, uptimeMs = 11_000L))
        assertFalse(controller.onEdgeSample(atLowerEdge = true, uptimeMs = 12_500L)) // exactly 1.5s
        assertTrue(controller.isManuallyHidden)
        assertFalse(controller.onEdgeSample(atLowerEdge = false, uptimeMs = 12_550L))
        assertTrue(controller.isManuallyHidden)

        // Re-entering edge restarts timer; only > 1.5s reveals dock.
        assertFalse(controller.onEdgeSample(atLowerEdge = true, uptimeMs = 13_000L))
        assertFalse(controller.onEdgeSample(atLowerEdge = true, uptimeMs = 14_500L)) // 1.5s exact
        assertTrue(controller.isManuallyHidden)
        assertTrue(controller.onEdgeSample(atLowerEdge = true, uptimeMs = 14_501L)) // > 1.5s
        assertFalse(controller.isManuallyHidden)

        // Lower-edge geometry check rejects off-screen sentinel and accepts bottom strip.
        assertFalse(
            com.portalpad.app.ui.dock.DockManualHideController.isAtLowerEdge(
                x = -1_000_000f,
                y = -1_000_000f,
                displayWidthPx = 1920,
                displayHeightPx = 1080,
                edgeThresholdPx = 3,
            ),
        )
        assertFalse(
            com.portalpad.app.ui.dock.DockManualHideController.isAtLowerEdge(
                x = 960f,
                y = 1070f,
                displayWidthPx = 1920,
                displayHeightPx = 1080,
                edgeThresholdPx = 3,
            ),
        )
        assertTrue(
            com.portalpad.app.ui.dock.DockManualHideController.isAtLowerEdge(
                x = 960f,
                y = 1079f,
                displayWidthPx = 1920,
                displayHeightPx = 1080,
                edgeThresholdPx = 3,
            ),
        )
    }

    @Test
    fun foregroundNotification_hasStopServiceActionForWaitingState() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val notification = com.portalpad.app.service.PortalPadForegroundService.buildWatchNotification(context)

        assertEquals(
            "Watching for external display",
            notification.extras.getCharSequence(android.app.Notification.EXTRA_TEXT)?.toString(),
        )
        val actions = notification.actions
        assertTrue("Expected Stop service notification action", !actions.isNullOrEmpty())
        val stopAction = actions!!.first { it.title?.toString() == "Stop service" }
        val shadowPi = org.robolectric.Shadows.shadowOf(stopAction.actionIntent)
        val savedIntent = shadowPi.savedIntent
        assertEquals(
            com.portalpad.app.service.PortalPadForegroundService.ACTION_STOP_SERVICE,
            savedIntent.action,
        )
        assertEquals(
            com.portalpad.app.service.PortalPadForegroundService::class.java.name,
            savedIntent.component?.className,
        )
    }

    @Test
    fun revealDelayConfig_defaultsTo1000MsAndRoundTrips() {
        val json = Json { ignoreUnknownKeys = true }
        val legacyDock = json.decodeFromString<DockConfig>("{}")
        val legacyTopBar = json.decodeFromString<com.portalpad.app.data.TopBarConfig>("{}")
        assertEquals(1000, legacyDock.revealDelayMs)
        assertEquals(1000, legacyTopBar.revealDelayMs)

        val customDock = DockConfig(revealDelayMs = 250)
        val decodedDock = json.decodeFromString<DockConfig>(
            json.encodeToString(DockConfig.serializer(), customDock),
        )
        assertEquals(250, decodedDock.revealDelayMs)

        val customTopBar = com.portalpad.app.data.TopBarConfig(revealDelayMs = 2750)
        val decodedTopBar = json.decodeFromString<com.portalpad.app.data.TopBarConfig>(
            json.encodeToString(com.portalpad.app.data.TopBarConfig.serializer(), customTopBar),
        )
        assertEquals(2750, decodedTopBar.revealDelayMs)
    }

    @Test
    fun snapAndFormatRevealDelayMs_enforces250MsIncrementsAnd0To3000Range() {
        assertEquals(0, com.portalpad.app.data.snapRevealDelayMs(-200))
        assertEquals(0, com.portalpad.app.data.snapRevealDelayMs(120f))
        assertEquals(250, com.portalpad.app.data.snapRevealDelayMs(130f))
        assertEquals(1000, com.portalpad.app.data.snapRevealDelayMs(980f))
        assertEquals(1750, com.portalpad.app.data.snapRevealDelayMs(1700f))
        assertEquals(3000, com.portalpad.app.data.snapRevealDelayMs(3000f))
        assertEquals(3000, com.portalpad.app.data.snapRevealDelayMs(4500f))

        assertEquals("0ms (instant)", com.portalpad.app.data.formatRevealDelayMs(0))
        assertEquals("250ms (0.25s)", com.portalpad.app.data.formatRevealDelayMs(250))
        assertEquals("1000ms (1.0s)", com.portalpad.app.data.formatRevealDelayMs(1000))
        assertEquals("1500ms (1.5s)", com.portalpad.app.data.formatRevealDelayMs(1500))
        assertEquals("3000ms (3.0s)", com.portalpad.app.data.formatRevealDelayMs(3000))
    }

    @Test
    fun dockRevealZone_detectsCenteredEdgeBandsAcrossAllPositions() {
        val w = 1920
        val h = 1080
        // BOTTOM: centered 50% band => x in [480, 1440], y >= 1070 with thickness 10.
        assertTrue(
            com.portalpad.app.ui.dock.DockManualHideController.isCursorInRevealZone(
                x = 960f,
                y = 1075f,
                displayWidthPx = w,
                displayHeightPx = h,
                position = com.portalpad.app.data.DockPosition.BOTTOM,
                edgeThresholdPx = 10,
                revealZoneWidthPct = 50,
            ),
        )
        assertFalse(
            com.portalpad.app.ui.dock.DockManualHideController.isCursorInRevealZone(
                x = 200f,
                y = 1075f,
                displayWidthPx = w,
                displayHeightPx = h,
                position = com.portalpad.app.data.DockPosition.BOTTOM,
                edgeThresholdPx = 10,
                revealZoneWidthPct = 50,
            ),
        )
        // TOP: y <= 10 inside centered band.
        assertTrue(
            com.portalpad.app.ui.dock.DockManualHideController.isCursorInRevealZone(
                x = 960f,
                y = 5f,
                displayWidthPx = w,
                displayHeightPx = h,
                position = com.portalpad.app.data.DockPosition.TOP,
                edgeThresholdPx = 10,
                revealZoneWidthPct = 50,
            ),
        )
        // LEFT: x <= 10 inside centered Y band [270, 810].
        assertTrue(
            com.portalpad.app.ui.dock.DockManualHideController.isCursorInRevealZone(
                x = 4f,
                y = 540f,
                displayWidthPx = w,
                displayHeightPx = h,
                position = com.portalpad.app.data.DockPosition.LEFT,
                edgeThresholdPx = 10,
                revealZoneWidthPct = 50,
            ),
        )
        // RIGHT: x >= 1910 inside centered Y band.
        assertTrue(
            com.portalpad.app.ui.dock.DockManualHideController.isCursorInRevealZone(
                x = 1915f,
                y = 540f,
                displayWidthPx = w,
                displayHeightPx = h,
                position = com.portalpad.app.data.DockPosition.RIGHT,
                edgeThresholdPx = 10,
                revealZoneWidthPct = 50,
            ),
        )
        // Off-screen sentinel rejected.
        assertFalse(
            com.portalpad.app.ui.dock.DockManualHideController.isCursorInRevealZone(
                x = -1_000_000f,
                y = -1_000_000f,
                displayWidthPx = w,
                displayHeightPx = h,
                position = com.portalpad.app.data.DockPosition.BOTTOM,
                edgeThresholdPx = 10,
                revealZoneWidthPct = 50,
            ),
        )
    }
}
