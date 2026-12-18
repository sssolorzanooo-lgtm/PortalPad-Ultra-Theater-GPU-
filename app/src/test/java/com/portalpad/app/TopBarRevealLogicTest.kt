package com.portalpad.app

import android.app.Application
import com.portalpad.app.data.TopBarConfig
import com.portalpad.app.data.TopBarPosition
import com.portalpad.app.presentation.TopWindowBarOverlay
import com.portalpad.app.presentation.TopWindowBarOverlay.RevealStepAction
import com.portalpad.app.presentation.TopWindowBarOverlay.TopInteractionOwner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class TopBarRevealLogicTest {

    @Test
    fun evaluateTopRevealZone_respectsPositionWidthAndHeight() {
        val centerCfg = TopBarConfig(
            position = TopBarPosition.CENTER,
            revealZoneWidthPct = 40,
            revealZoneHeightPx = 12,
        )
        // Display width 1000 -> band = 400 -> [300..700], height = 12
        val centerIn = TopWindowBarOverlay.evaluateTopRevealZone(500f, 10f, 1000, centerCfg)
        assertTrue(centerIn.inBand)
        assertTrue(centerIn.inRevealZone)
        assertEquals(12f, centerIn.zoneHeightPx)

        val centerBelow = TopWindowBarOverlay.evaluateTopRevealZone(500f, 13f, 1000, centerCfg)
        assertTrue(centerBelow.inBand)
        assertFalse(centerBelow.inRevealZone)

        val centerOutOfBand = TopWindowBarOverlay.evaluateTopRevealZone(299f, 2f, 1000, centerCfg)
        assertFalse(centerOutOfBand.inBand)
        assertFalse(centerOutOfBand.inRevealZone)

        val leftCfg = centerCfg.copy(position = TopBarPosition.LEFT)
        assertTrue(TopWindowBarOverlay.evaluateTopRevealZone(0f, 0f, 1000, leftCfg).inRevealZone)
        assertTrue(TopWindowBarOverlay.evaluateTopRevealZone(400f, 12f, 1000, leftCfg).inRevealZone)
        assertFalse(TopWindowBarOverlay.evaluateTopRevealZone(401f, 0f, 1000, leftCfg).inBand)

        val rightCfg = centerCfg.copy(position = TopBarPosition.RIGHT)
        assertFalse(TopWindowBarOverlay.evaluateTopRevealZone(599f, 0f, 1000, rightCfg).inBand)
        assertTrue(TopWindowBarOverlay.evaluateTopRevealZone(600f, 0f, 1000, rightCfg).inRevealZone)
        assertTrue(TopWindowBarOverlay.evaluateTopRevealZone(1000f, 12f, 1000, rightCfg).inRevealZone)
    }

    @Test
    fun evaluateRevealStep_passiveNativeCaptionAtTopDoesNotBlockRevealZone() {
        val result = TopWindowBarOverlay.evaluateRevealStep(
            y = 1f,
            zoneH = 12f,
            exitY = 12f,
            inBand = true,
            inRevealZone = true,
            shown = false,
            cursorOverBar = false,
            nativeCaptionAtPoint = true,
            nativeCaptionDrag = false,
            autoHideAfterSec = 2,
            currentOwner = TopInteractionOwner.NONE,
            suppressRevealUntilExit = false,
            layoutActionYieldUntilExit = false,
        )

        assertEquals(RevealStepAction.START_OR_KEEP_DWELL, result.action)
        assertEquals(TopInteractionOwner.NONE, result.nextOwner)
        assertFalse(result.nextSuppressRevealUntilExit)
    }

    @Test
    fun evaluateRevealStep_enteringRevealZoneClearsStalePassiveNativeCaptionLock() {
        val result = TopWindowBarOverlay.evaluateRevealStep(
            y = 2f,
            zoneH = 12f,
            exitY = 12f,
            inBand = true,
            inRevealZone = true,
            shown = false,
            cursorOverBar = false,
            nativeCaptionAtPoint = true,
            nativeCaptionDrag = false,
            autoHideAfterSec = 2,
            currentOwner = TopInteractionOwner.NATIVE_CAPTION,
            suppressRevealUntilExit = false,
            layoutActionYieldUntilExit = false,
        )

        assertEquals(RevealStepAction.START_OR_KEEP_DWELL, result.action)
        assertEquals(TopInteractionOwner.NONE, result.nextOwner)
    }

    @Test
    fun evaluateRevealStep_activeNativeCaptionDragYieldsAndHides() {
        val result = TopWindowBarOverlay.evaluateRevealStep(
            y = 2f,
            zoneH = 12f,
            exitY = 80f,
            inBand = true,
            inRevealZone = true,
            shown = true,
            cursorOverBar = true,
            nativeCaptionAtPoint = true,
            nativeCaptionDrag = true,
            autoHideAfterSec = 2,
            currentOwner = TopInteractionOwner.PORTALPAD,
            suppressRevealUntilExit = false,
            layoutActionYieldUntilExit = false,
        )

        assertEquals(RevealStepAction.HIDE_NOW, result.action)
        assertEquals(TopInteractionOwner.NATIVE_CAPTION, result.nextOwner)
        assertTrue(result.nextSuppressRevealUntilExit)
    }

    @Test
    fun evaluateRevealStep_alwaysVisibleStaysShownDespitePassiveNativeCaption() {
        val passiveCaption = TopWindowBarOverlay.evaluateRevealStep(
            y = 4f,
            zoneH = 12f,
            exitY = 80f,
            inBand = true,
            inRevealZone = true,
            shown = false,
            cursorOverBar = false,
            nativeCaptionAtPoint = true,
            nativeCaptionDrag = false,
            autoHideAfterSec = 0,
            currentOwner = TopInteractionOwner.NATIVE_CAPTION,
            suppressRevealUntilExit = true,
            layoutActionYieldUntilExit = false,
        )

        assertEquals(RevealStepAction.KEEP_OR_SHOW_NOW, passiveCaption.action)
        assertEquals(TopInteractionOwner.NONE, passiveCaption.nextOwner)
        assertFalse(passiveCaption.nextSuppressRevealUntilExit)

        val activeDrag = TopWindowBarOverlay.evaluateRevealStep(
            y = 4f,
            zoneH = 12f,
            exitY = 80f,
            inBand = true,
            inRevealZone = true,
            shown = true,
            cursorOverBar = true,
            nativeCaptionAtPoint = true,
            nativeCaptionDrag = true,
            autoHideAfterSec = 0,
            currentOwner = TopInteractionOwner.PORTALPAD,
            suppressRevealUntilExit = false,
            layoutActionYieldUntilExit = false,
        )

        assertEquals(RevealStepAction.HIDE_NOW, activeDrag.action)
        assertEquals(TopInteractionOwner.NATIVE_CAPTION, activeDrag.nextOwner)
    }

    @Test
    fun evaluateRevealStep_suppressRevealClearsOutsideZoneAndRearms() {
        // Still inside zone after auto-hide -> stays suppressed.
        val suppressed = TopWindowBarOverlay.evaluateRevealStep(
            y = 2f,
            zoneH = 12f,
            exitY = 12f,
            inBand = true,
            inRevealZone = true,
            shown = false,
            cursorOverBar = false,
            nativeCaptionAtPoint = false,
            nativeCaptionDrag = false,
            autoHideAfterSec = 2,
            currentOwner = TopInteractionOwner.NONE,
            suppressRevealUntilExit = true,
            layoutActionYieldUntilExit = false,
        )
        assertEquals(RevealStepAction.NONE, suppressed.action)
        assertTrue(suppressed.nextSuppressRevealUntilExit)

        // Move below zoneH -> suppression clears.
        val exited = TopWindowBarOverlay.evaluateRevealStep(
            y = 20f,
            zoneH = 12f,
            exitY = 12f,
            inBand = true,
            inRevealZone = false,
            shown = false,
            cursorOverBar = false,
            nativeCaptionAtPoint = false,
            nativeCaptionDrag = false,
            autoHideAfterSec = 2,
            currentOwner = TopInteractionOwner.NONE,
            suppressRevealUntilExit = suppressed.nextSuppressRevealUntilExit,
            layoutActionYieldUntilExit = false,
        )
        assertEquals(RevealStepAction.NONE, exited.action)
        assertFalse(exited.nextSuppressRevealUntilExit)

        // Re-enter zone -> dwell starts cleanly.
        val reentered = TopWindowBarOverlay.evaluateRevealStep(
            y = 2f,
            zoneH = 12f,
            exitY = 12f,
            inBand = true,
            inRevealZone = true,
            shown = false,
            cursorOverBar = false,
            nativeCaptionAtPoint = false,
            nativeCaptionDrag = false,
            autoHideAfterSec = 2,
            currentOwner = TopInteractionOwner.NONE,
            suppressRevealUntilExit = exited.nextSuppressRevealUntilExit,
            layoutActionYieldUntilExit = false,
        )
        assertEquals(RevealStepAction.START_OR_KEEP_DWELL, reentered.action)
        assertFalse(reentered.nextSuppressRevealUntilExit)
    }

    @Test
    fun evaluateRevealStep_passiveNativeCaptionOutsideRevealZoneDoesNotLockHiddenBar() {
        val belowBand = TopWindowBarOverlay.evaluateRevealStep(
            y = 24f,
            zoneH = 12f,
            exitY = 12f,
            inBand = true,
            inRevealZone = false,
            shown = false,
            cursorOverBar = false,
            nativeCaptionAtPoint = true,
            nativeCaptionDrag = false,
            autoHideAfterSec = 2,
            currentOwner = TopInteractionOwner.NONE,
            suppressRevealUntilExit = false,
            layoutActionYieldUntilExit = false,
        )

        assertEquals(RevealStepAction.HIDE_NOW, belowBand.action)
        assertEquals(TopInteractionOwner.NONE, belowBand.nextOwner)
    }
}
