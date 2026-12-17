package com.portalpad.app

import android.app.Application
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import com.portalpad.app.data.PreferencesRepository
import com.portalpad.app.data.SideCorner
import com.portalpad.app.data.SideInterface
import com.portalpad.app.data.SideModeConfig
import com.portalpad.app.data.SideModeInterface
import com.portalpad.app.ui.theme.PortalPadTheme
import com.portalpad.app.ui.trackpad.SideModeQuickButton
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class SideModeTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun sideModeConfig_allInterfaceHelpersShareSizeAcrossAllPositionsAndPreserveOnDisable() {
        val initial = SideModeConfig(
            airMouse = SideModeInterface(enabled = false, corner = SideCorner.TL, sizeTL = 55),
            trackpad = SideModeInterface(enabled = false, corner = SideCorner.BR, sizeBR = 75),
            remote = SideModeInterface(enabled = false, corner = SideCorner.BL, sizeBL = 80),
        )

        val dockedCenter = initial.withAllCorner(SideCorner.CENTER)
        assertTrue(dockedCenter.anyEnabled())
        assertEquals(SideCorner.CENTER, dockedCenter.airMouse.corner)
        assertEquals(SideCorner.CENTER, dockedCenter.trackpad.corner)
        assertEquals(SideCorner.CENTER, dockedCenter.remote.corner)
        assertTrue(dockedCenter.airMouse.enabled)
        assertTrue(dockedCenter.trackpad.enabled)
        assertTrue(dockedCenter.remote.enabled)
        // Switching position keeps each interface's previous active size
        assertEquals(55, dockedCenter.airMouse.sizeFor(SideCorner.CENTER))
        assertEquals(75, dockedCenter.trackpad.sizeFor(SideCorner.CENTER))
        assertEquals(80, dockedCenter.remote.sizeFor(SideCorner.CENTER))

        // Resizing shares the same size across all six positions (TL, CENTER, TC, TR, BL, BR)
        val resized = dockedCenter.withAllSize(SideCorner.CENTER, 95)
        SideCorner.entries.forEach { pos ->
            assertEquals(95, resized.airMouse.sizeFor(pos))
            assertEquals(95, resized.trackpad.sizeFor(pos))
            assertEquals(95, resized.remote.sizeFor(pos))
        }

        // Clamps above 99% since 100% belongs to Off (Fullscreen)
        val clampedHigh = dockedCenter.withAllSize(SideCorner.CENTER, 100)
        assertEquals(99, clampedHigh.airMouse.sizeFor(SideCorner.CENTER))

        // Switching to another corner preserves the shared 95% size
        val switchedToTR = resized.withAllCorner(SideCorner.TR)
        assertEquals(95, switchedToTR.airMouse.sizeFor(SideCorner.TR))
        assertEquals(95, switchedToTR.trackpad.sizeFor(SideCorner.TR))
        assertEquals(95, switchedToTR.remote.sizeFor(SideCorner.TR))

        val disabled = switchedToTR.withAllDisabled()
        assertFalse(disabled.anyEnabled())
        assertFalse(disabled.airMouse.enabled)
        assertFalse(disabled.trackpad.enabled)
        assertFalse(disabled.remote.enabled)
        // Preserves position & shared size across all three interfaces
        assertEquals(SideCorner.TR, disabled.airMouse.corner)
        assertEquals(95, disabled.airMouse.sizeFor(SideCorner.CENTER))
        assertEquals(95, disabled.airMouse.sizeFor(SideCorner.TC))
        assertEquals(95, disabled.trackpad.sizeFor(SideCorner.BR))
        assertEquals(95, disabled.remote.sizeFor(SideCorner.TR))
    }

    @Test
    fun sideModeInterface_computeScreenTransform_positionsCenterTopCenterAndCorners() {
        val center = SideModeInterface(enabled = true, corner = SideCorner.CENTER).withSize(SideCorner.CENTER, 65)
        val (sCenter, oxCenter, oyCenter) = center.computeScreenTransform()
        assertEquals(0.65f, sCenter, 0.0001f)
        assertEquals(0.0f, oxCenter, 0.0001f)
        assertEquals(0.0f, oyCenter, 0.0001f)

        val tc = SideModeInterface(enabled = true, corner = SideCorner.TC).withSize(SideCorner.TC, 60)
        val (sTc, oxTc, oyTc) = tc.computeScreenTransform()
        assertEquals(0.60f, sTc, 0.0001f)
        assertEquals(0.0f, oxTc, 0.0001f)
        assertEquals(0.40f, oyTc, 0.0001f)

        val tl = SideModeInterface(enabled = true, corner = SideCorner.TL).withSize(SideCorner.TL, 60)
        val (_, oxTl, oyTl) = tl.computeScreenTransform()
        assertEquals(-0.40f, oxTl, 0.0001f)
        assertEquals(0.40f, oyTl, 0.0001f)

        val br = SideModeInterface(enabled = true, corner = SideCorner.BR).withSize(SideCorner.BR, 60)
        val (_, oxBr, oyBr) = br.computeScreenTransform()
        assertEquals(0.40f, oxBr, 0.0001f)
        assertEquals(-0.40f, oyBr, 0.0001f)
    }

    @Test
    fun sideModeConfig_decodesLegacyJsonWithoutSizeCenterOrSizeTc() {
        val legacyJson = """{"airMouse":{"enabled":true,"corner":"BR","sizeTL":60,"sizeTR":60,"sizeBL":60,"sizeBR":74}}"""
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val decoded = json.decodeFromString<SideModeConfig>(legacyJson)
        assertTrue(decoded.airMouse.enabled)
        assertEquals(SideCorner.BR, decoded.airMouse.corner)
        assertEquals(74, decoded.airMouse.sizeFor(SideCorner.BR))
        assertEquals(60, decoded.airMouse.sizeCenter)
        assertEquals(60, decoded.airMouse.sizeTC)
        // Switching to CENTER propagates the active 74% size
        val switchedCenter = decoded.airMouse.withCorner(SideCorner.CENTER)
        assertEquals(74, switchedCenter.sizeFor(SideCorner.CENTER))
        // Switching to TC propagates the active 74% size
        val switchedTc = decoded.airMouse.withCorner(SideCorner.TC)
        assertEquals(74, switchedTc.sizeFor(SideCorner.TC))
    }

    @Test
    fun preferencesRepository_resetSideModeEnabledForAllInterfaces_disablesAllThreeAndKeepsSavedSizes() =
        runBlocking {
            val context: Context = ApplicationProvider.getApplicationContext()
            val prefs = PreferencesRepository(context)
            prefs.clearAllForFactoryReset()

            val active = SideModeConfig()
                .withAllCorner(SideCorner.TC)
                .withAllSize(SideCorner.TC, 68)
            prefs.setSideModeConfig(active)
            assertTrue(prefs.sideModeConfig.first().anyEnabled())

            prefs.resetSideModeEnabledForAllInterfaces()

            val afterReset = prefs.sideModeConfig.first()
            assertFalse(afterReset.anyEnabled())
            assertFalse(afterReset.airMouse.enabled)
            assertFalse(afterReset.trackpad.enabled)
            assertFalse(afterReset.remote.enabled)
            assertEquals(SideCorner.TC, afterReset.airMouse.corner)
            assertEquals(SideCorner.TC, afterReset.trackpad.corner)
            assertEquals(SideCorner.TC, afterReset.remote.corner)
            assertEquals(68, afterReset.airMouse.sizeFor(SideCorner.TC))
            assertEquals(68, afterReset.trackpad.sizeFor(SideCorner.TC))
            assertEquals(68, afterReset.remote.sizeFor(SideCorner.TC))
        }

    @Test
    fun sideModeQuickButton_gridOrderAndSliderOffToCenterTransitions() {
        var config by mutableStateOf(SideModeConfig().withAllSize(SideCorner.BR, 64, enable = false))
        var expanded by mutableStateOf(false)

        composeRule.setContent {
            PortalPadTheme {
                SideModeQuickButton(
                    config = config,
                    activeInterface = SideInterface.TRACKPAD,
                    expanded = expanded,
                    onToggleMenu = { expanded = !expanded },
                    onDismissMenu = { expanded = false },
                    onSelectOff = {
                        config = config.withAllDisabled()
                        expanded = false
                    },
                    onSliderSelectOff = {
                        config = config.withAllDisabled()
                    },
                    onSelectCorner = { corner ->
                        config = config.withAllCorner(corner)
                    },
                    onChangeSize = { corner, pct ->
                        config = config.withAllSize(corner, pct, enable = true)
                    },
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("side_mode_quick_button").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        // Quick menu reveals Off (Regular fullscreen), all 6 positions, and size slider
        composeRule.onNodeWithTag("side_mode_quick_menu").assertIsDisplayed()
        composeRule.onNodeWithTag("side_mode_off_option").assertIsDisplayed()
        composeRule.onNodeWithTag("side_mode_corner_tl").assertIsDisplayed()
        composeRule.onNodeWithTag("side_mode_corner_center").assertIsDisplayed()
        composeRule.onNodeWithTag("side_mode_corner_tr").assertIsDisplayed()
        composeRule.onNodeWithTag("side_mode_corner_bl").assertIsDisplayed()
        composeRule.onNodeWithTag("side_mode_corner_tc").assertIsDisplayed()
        composeRule.onNodeWithTag("side_mode_corner_br").assertIsDisplayed()
        composeRule.onNodeWithTag("side_mode_size_slider").assertIsDisplayed()

        // Verify 3x2 grid layout order:
        // Row 1: TL -> Center -> TR
        // Row 2: BL -> TC -> BR
        val tlBounds = composeRule.onNodeWithTag("side_mode_corner_tl").getUnclippedBoundsInRoot()
        val centerBounds = composeRule.onNodeWithTag("side_mode_corner_center").getUnclippedBoundsInRoot()
        val trBounds = composeRule.onNodeWithTag("side_mode_corner_tr").getUnclippedBoundsInRoot()
        val blBounds = composeRule.onNodeWithTag("side_mode_corner_bl").getUnclippedBoundsInRoot()
        val tcBounds = composeRule.onNodeWithTag("side_mode_corner_tc").getUnclippedBoundsInRoot()
        val brBounds = composeRule.onNodeWithTag("side_mode_corner_br").getUnclippedBoundsInRoot()

        assertTrue(tlBounds.left < centerBounds.left)
        assertTrue(centerBounds.left < trBounds.left)
        assertTrue(blBounds.left < tcBounds.left)
        assertTrue(tcBounds.left < brBounds.left)
        assertTrue(tlBounds.bottom <= blBounds.top)
        assertTrue(centerBounds.bottom <= tcBounds.top)

        // When Off is active, slider defaults to Center at 100%
        composeRule.onNodeWithText("Size (Center): 100%").assertIsDisplayed()

        // Dragging slider below 100% while Off activates SideCorner.CENTER at that size
        composeRule.onNodeWithTag("side_mode_size_slider")
            .performSemanticsAction(SemanticsActions.SetProgress) { it(75f) }
        composeRule.waitForIdle()
        assertTrue(config.anyEnabled())
        assertEquals(SideCorner.CENTER, config.airMouse.corner)
        assertEquals(SideCorner.CENTER, config.trackpad.corner)
        assertEquals(SideCorner.CENTER, config.remote.corner)
        assertEquals(75, config.trackpad.sizeFor(SideCorner.CENTER))
        composeRule.onNodeWithText("Size (Center): 75%").assertIsDisplayed()
        val centerBadges = composeRule.onAllNodesWithText("Center 75%")
        centerBadges.assertCountEquals(2)
        centerBadges[0].assertIsDisplayed()
        centerBadges[1].assertIsDisplayed()

        // Dragging slider back up to 100% switches to Off without closing the popup menu
        composeRule.onNodeWithTag("side_mode_size_slider")
            .performSemanticsAction(SemanticsActions.SetProgress) { it(100f) }
        composeRule.waitForIdle()
        assertFalse(config.anyEnabled())
        assertTrue(expanded)
        composeRule.onNodeWithText("Size (Center): 100%").assertIsDisplayed()

        // Select Top Center directly -> enables TC across all three interfaces and keeps shared 75% size
        composeRule.onNodeWithTag("side_mode_corner_tc").performClick()
        composeRule.waitForIdle()
        assertTrue(config.airMouse.enabled)
        assertEquals(SideCorner.TC, config.airMouse.corner)
        assertEquals(SideCorner.TC, config.trackpad.corner)
        assertEquals(SideCorner.TC, config.remote.corner)
        assertEquals(75, config.trackpad.sizeFor(SideCorner.TC))
        val tcBadges = composeRule.onAllNodesWithText("TC 75%")
        tcBadges.assertCountEquals(2)

        // Select Off (Regular fullscreen) -> disables all three interfaces and closes menu
        composeRule.onNodeWithTag("side_mode_off_option").performClick()
        composeRule.waitForIdle()
        assertFalse(config.anyEnabled())
        assertFalse(expanded)
    }
}

