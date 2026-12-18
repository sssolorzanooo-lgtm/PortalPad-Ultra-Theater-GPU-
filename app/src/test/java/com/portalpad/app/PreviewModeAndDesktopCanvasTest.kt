package com.portalpad.app

import android.app.Application
import android.content.Intent
import com.portalpad.app.data.OverlayWidget
import com.portalpad.app.data.Placement
import com.portalpad.app.data.WidgetOverlayConfig
import com.portalpad.app.ui.preview.DesktopPreviewFocus
import com.portalpad.app.ui.preview.PreviewCursorState
import com.portalpad.app.ui.preview.resolvePreviewWidgets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.portalpad.app.ui.preview.FullscreenDesktopPreviewHeader
import com.portalpad.app.ui.preview.FullscreenInteractivePreviewScaffold
import com.portalpad.app.ui.preview.PinnedDesktopPreviewHeader
import com.portalpad.app.ui.theme.PortalPadTheme
import com.portalpad.app.ui.trackpad.DisplaySelectorPill
import org.junit.Assert.assertFalse
import org.junit.Rule

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class PreviewModeAndDesktopCanvasTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun previewCursorState_movesClampsClicksAndRecentersCleanly() {
        val state = PreviewCursorState()
        assertEquals(0.5f, state.x, 0.0001f)
        assertEquals(0.5f, state.y, 0.0001f)

        // Move right by half the virtual 1920px canvas -> x becomes ~1.0 clamped to 0.99f.
        state.moveByVirtualDelta(dx = 1200f, dy = -600f)
        assertEquals(0.99f, state.x, 0.0001f)
        assertEquals(0.01f, state.y, 0.0001f)

        // Left, right, double click advance pulse counter and update action feedback.
        state.triggerLeftClick()
        assertEquals(1, state.clickPulseId)
        assertEquals("Left", state.lastClickKind)
        assertTrue(state.feedbackMessage?.startsWith("Left click") == true)

        state.triggerRightClick()
        assertEquals(2, state.clickPulseId)
        assertEquals("Right", state.lastClickKind)
        assertTrue(state.feedbackMessage?.startsWith("Right click") == true)

        state.triggerDoubleClick("Double-tap test")
        assertEquals(3, state.clickPulseId)
        assertEquals("Double", state.lastClickKind)
        assertEquals("Double-tap test", state.feedbackMessage)

        // Scroll feedback
        state.triggerScroll(dx = 0f, dy = 48f)
        assertEquals("Scroll down", state.feedbackMessage)

        // Recenter returns cursor to (0.5, 0.5)
        state.recenter()
        assertEquals(0.5f, state.x, 0.0001f)
        assertEquals(0.5f, state.y, 0.0001f)
    }

    @Test
    fun resolvePreviewWidgets_honors1920x1080PlacementsSkipsHiddenAndAvoidsConflicts() {
        val wPlaced = OverlayWidget(
            id = "w1",
            provider = "com.example/.WidgetA",
            label = "Weather",
            appWidgetId = 101,
            col = 0,
            row = 0,
            spanW = 4,
            spanH = 2,
            placements = mapOf(
                "1920x1080" to Placement(col = 1, row = 1, spanW = 4, spanH = 2),
            ),
        )
        val wHidden = OverlayWidget(
            id = "w2",
            provider = "com.example/.WidgetB",
            label = "HiddenWidget",
            appWidgetId = 102,
            col = 0,
            row = 0,
            spanW = 2,
            spanH = 2,
            placements = mapOf(
                "1920x1080" to Placement(col = 0, row = 0, spanW = 2, spanH = 2, hidden = true),
            ),
        )
        val wNoFit = OverlayWidget(
            id = "w3",
            provider = "com.example/.WidgetC",
            label = "NoFitWidget",
            appWidgetId = 103,
            col = 0,
            row = 0,
            spanW = 2,
            spanH = 2,
            placements = mapOf(
                "1920x1080" to Placement(col = Placement.NO_FIT, row = 0, spanW = 2, spanH = 2),
            ),
        )
        // Unplaced at 1920x1080 with overlapping seed (1,1) should shift to free cell cleanly.
        val wSeedOverlap = OverlayWidget(
            id = "w4",
            provider = "com.example/.WidgetD",
            label = "Calendar",
            appWidgetId = 104,
            col = 1,
            row = 1,
            spanW = 3,
            spanH = 2,
        )

        val resolved = resolvePreviewWidgets(
            config = WidgetOverlayConfig(widgets = listOf(wPlaced, wHidden, wNoFit, wSeedOverlap)),
            resKey = "1920x1080",
            cols = 18,
            rows = 9,
        )

        assertEquals(2, resolved.size)
        val first = resolved[0]
        val second = resolved[1]
        assertEquals("Weather", first.widget.label)
        assertEquals(1, first.col)
        assertEquals(1, first.row)

        assertEquals("Calendar", second.widget.label)
        val overlaps = first.col < second.col + second.spanW &&
            first.col + first.spanW > second.col &&
            first.row < second.row + second.spanH &&
            first.row + first.spanH > second.row
        assertTrue("Expected resolved widgets not to overlap", !overlaps)
    }

    @Test
    fun trackpadActivityPreviewExtra_andDesktopPreviewFocusValuesExist() {
        val intent = Intent().putExtra(TrackpadActivity.EXTRA_PREVIEW_MODE, true)
        assertTrue(intent.getBooleanExtra(TrackpadActivity.EXTRA_PREVIEW_MODE, false))
        assertEquals(7, DesktopPreviewFocus.entries.size)
        assertTrue(DesktopPreviewFocus.entries.contains(DesktopPreviewFocus.LEFT_BAR))
        assertTrue(DesktopPreviewFocus.entries.contains(DesktopPreviewFocus.RIGHT_BAR))
    }

    @Test
    fun previewModeHelpers_exposePreviewDisplayLabelAndKeepOverlaysOpenOffline() {
        assertEquals(
            "Preview Display (1920\u00d71080)",
            resolveEffectiveDisplayLabel(displayLabel = null, previewMode = true),
        )
        assertEquals(
            "HDMI (1920\u00d71080)",
            resolveEffectiveDisplayLabel(displayLabel = "HDMI (1920\u00d71080)", previewMode = true),
        )
        assertEquals(
            null,
            resolveEffectiveDisplayLabel(displayLabel = null, previewMode = false),
        )

        assertFalse(shouldAutoDismissExternalOverlays(previewMode = true, displayId = null))
        assertTrue(shouldAutoDismissExternalOverlays(previewMode = false, displayId = null))
        assertFalse(shouldAutoDismissExternalOverlays(previewMode = false, displayId = 2))
    }

    @Test
    fun displaySelectorPill_showsPreviewLabelAndHandlesClick() {
        var clicks = 0
        composeRule.setContent {
            PortalPadTheme {
                DisplaySelectorPill(
                    label = "Preview Display (1920\u00d71080)",
                    onClick = { clicks++ },
                    modifier = Modifier.testTag("display_selector_pill"),
                )
            }
        }
        composeRule.onNodeWithText("Preview Display (1920\u00d71080)").assertIsDisplayed()
        composeRule.onNodeWithTag("display_selector_pill").performClick()
        assertEquals(1, clicks)
    }

    @Test
    fun pinnedDesktopPreviewHeader_displaysJustPreviewWithoutLiveCaptionText() {
        composeRule.setContent {
            PortalPadTheme {
                PinnedDesktopPreviewHeader(
                    externalDisplayConnected = false,
                    captionHint = null,
                    collapsed = false,
                    onToggleCollapse = {},
                    onExpand = {},
                )
            }
        }
        composeRule.onNodeWithText("PREVIEW").assertIsDisplayed()
        composeRule.onNodeWithText("Live 16:9 preview", substring = true).assertDoesNotExist()
        composeRule.onNodeWithTag("preview_collapse_toggle").assertIsDisplayed()
        composeRule.onNodeWithTag("expand_desktop_preview_button").assertIsDisplayed()
    }

    @Test
    fun fullscreenDesktopPreviewHeader_displaysJustDisplayPreview() {
        var dismissed = 0
        composeRule.setContent {
            PortalPadTheme {
                FullscreenDesktopPreviewHeader(onDismiss = { dismissed++ })
            }
        }
        composeRule.onNodeWithText("Display Preview").assertIsDisplayed()
        composeRule.onNodeWithText("Interactive Display Preview").assertDoesNotExist()
        composeRule.onNodeWithText("Tap dock icons", substring = true).assertDoesNotExist()
        composeRule.onNodeWithTag("close_fullscreen_preview_button").performClick()
        assertEquals(1, dismissed)
    }

    @Test
    @Config(qualifiers = "w527dp-h1173dp-306dpi")
    fun fullscreenInteractivePreviewScaffold_fitsWithinPinnedViewportOnWidePixelConfig() {
        composeRule.setContent {
            PortalPadTheme {
                FullscreenInteractivePreviewScaffold(
                    showTopBar = true,
                    onToggleTopBar = {},
                    showWidgets = false,
                    onToggleWidgets = {},
                    onRecenterCursor = {},
                    onDismiss = {},
                    feedbackMessage = null,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f)
                            .testTag("simulated_canvas_slot"),
                    )
                }
            }
        }

        composeRule.onNodeWithText("Display Preview").assertIsDisplayed()
        composeRule.onNodeWithText("Top Bar").assertIsDisplayed()
        composeRule.onNodeWithText("Widgets").assertIsDisplayed()
        composeRule.onNodeWithText("Center Cursor").assertIsDisplayed()

        val rootBounds = composeRule.onNodeWithTag("fullscreen_interactive_preview_dialog").getUnclippedBoundsInRoot()
        val closeBounds = composeRule.onNodeWithTag("close_fullscreen_preview_button").getUnclippedBoundsInRoot()
        val canvasBounds = composeRule.onNodeWithTag("simulated_canvas_slot").getUnclippedBoundsInRoot()
        assertTrue("Expected Close button right edge (${closeBounds.right}) inside root (${rootBounds.right})", closeBounds.right <= rootBounds.right)
        assertTrue("Expected 16:9 canvas right edge (${canvasBounds.right}) inside root (${rootBounds.right})", canvasBounds.right <= rootBounds.right)
        assertTrue("Expected root width (${rootBounds.right - rootBounds.left}) <= 420.dp", (rootBounds.right - rootBounds.left) <= 420.dp)
    }
}
