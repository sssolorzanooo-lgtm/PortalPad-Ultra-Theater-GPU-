package com.portalpad.app

import android.app.Application
import android.graphics.RectF
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import com.portalpad.app.presentation.ReconnectOverlayCard
import com.portalpad.app.ui.common.ReconnectModeDialog
import com.portalpad.app.ui.common.ReconnectModeTopBanner
import com.portalpad.app.ui.theme.PortalPadTheme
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
class ReconnectModePromptTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun reconnectPromptState_highlightsInputOnlyFirstByDefault() {
        val state = PortalPadApp.ReconnectPromptState(displayId = 7)
        assertTrue(state.highlightedInputOnly)
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun externalOverlay_supportsDpadHighlightRemoteOkAndCursorClick() {
        var promptState by mutableStateOf(
            PortalPadApp.ReconnectPromptState(displayId = 7, remainingSeconds = 25, totalSeconds = 30),
        )
        var resolvedChoice: Boolean? = null
        var inputOnlyRect = RectF()
        var portalPadRect = RectF()

        composeRule.setContent {
            PortalPadTheme(phoneTheme = false) {
                ReconnectOverlayCard(
                    state = promptState,
                    onChooseInputOnly = { resolvedChoice = true },
                    onChoosePortalPad = { resolvedChoice = false },
                    onHighlightChange = { inputOnly ->
                        promptState = promptState.copy(highlightedInputOnly = inputOnly)
                    },
                    onConfirmHighlighted = {
                        resolvedChoice = promptState.highlightedInputOnly
                    },
                    onInputOnlyBoundsChanged = { inputOnlyRect = it },
                    onPortalPadBoundsChanged = { portalPadRect = it },
                )
            }
        }

        val inputOnlyBtn = composeRule.onNodeWithTag("external_reconnect_input_only_button")
        val portalPadBtn = composeRule.onNodeWithTag("external_reconnect_portalpad_button")

        // Input-Only is highlighted first
        inputOnlyBtn.assertIsDisplayed().assertIsSelected()
        portalPadBtn.assertIsDisplayed().assertIsNotSelected()
        assertTrue(inputOnlyRect.width() > 0f && inputOnlyRect.height() > 0f)
        assertTrue(portalPadRect.width() > 0f && portalPadRect.height() > 0f)

        // Pressing Remote D-pad Right moves highlight to PortalPad
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.waitForIdle()
        assertFalse(promptState.highlightedInputOnly)
        inputOnlyBtn.assertIsNotSelected()
        portalPadBtn.assertIsSelected()

        // Pressing Remote OK confirms the highlighted PortalPad option
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitForIdle()
        assertEquals(false, resolvedChoice)

        // Reset highlight to Input-Only via D-pad Left and confirm with Enter / OK
        resolvedChoice = null
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionLeft) }
        composeRule.waitForIdle()
        assertTrue(promptState.highlightedInputOnly)
        inputOnlyBtn.assertIsSelected()

        composeRule.onRoot().performKeyInput { pressKey(Key.Enter) }
        composeRule.waitForIdle()
        assertEquals(true, resolvedChoice)

        // Direct mouse/tap clicks also resolve immediately
        resolvedChoice = null
        portalPadBtn.performClick()
        composeRule.waitForIdle()
        assertEquals(false, resolvedChoice)

        inputOnlyBtn.performClick()
        composeRule.waitForIdle()
        assertEquals(true, resolvedChoice)
    }

    @Test
    fun phoneDialogAndTrackpadBanner_syncHighlightAndResolveOnTap() {
        var promptState by mutableStateOf(
            PortalPadApp.ReconnectPromptState(
                displayId = 5,
                remainingSeconds = 18,
                totalSeconds = 30,
                highlightedInputOnly = true,
            ),
        )
        var dialogChoice: Boolean? = null
        var bannerChoice: Boolean? = null

        composeRule.setContent {
            PortalPadTheme {
                ReconnectModeDialog(
                    state = promptState,
                    onChooseInputOnly = { dialogChoice = true },
                    onChoosePortalPad = { dialogChoice = false },
                )
                ReconnectModeTopBanner(
                    state = promptState,
                    onChooseInputOnly = { bannerChoice = true },
                    onChoosePortalPad = { bannerChoice = false },
                )
            }
        }

        val dialogInputOnly = composeRule.onNodeWithTag("phone_reconnect_input_only_button")
        val dialogPortalPad = composeRule.onNodeWithTag("phone_reconnect_portalpad_button")
        val bannerInputOnly = composeRule.onNodeWithTag("trackpad_reconnect_input_only_button")
        val bannerPortalPad = composeRule.onNodeWithTag("trackpad_reconnect_portalpad_button")

        dialogInputOnly.assertIsSelected()
        dialogPortalPad.assertIsNotSelected()
        bannerInputOnly.assertIsSelected()
        bannerPortalPad.assertIsNotSelected()

        promptState = promptState.copy(highlightedInputOnly = false)
        composeRule.waitForIdle()

        dialogInputOnly.assertIsNotSelected()
        dialogPortalPad.assertIsSelected()
        bannerInputOnly.assertIsNotSelected()
        bannerPortalPad.assertIsSelected()

        dialogInputOnly.performClick()
        bannerPortalPad.performClick()
        composeRule.waitForIdle()

        assertEquals(true, dialogChoice)
        assertEquals(false, bannerChoice)
    }
}
