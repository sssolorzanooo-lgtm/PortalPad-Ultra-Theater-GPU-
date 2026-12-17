package com.portalpad.app

import android.app.Application
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.portalpad.app.ui.settings.StartControlDeck
import com.portalpad.app.ui.theme.PortalPadTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class StartControlDeckTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun stoppedState_showsFullWidthCompactModeCardsAboveMatchingStartButton() {
        var serviceRunning by mutableStateOf(false)
        var inputOnly by mutableStateOf(false)
        var startClicks = 0
        var setupLongPresses = 0

        composeRule.setContent {
            PortalPadTheme {
                StartControlDeck(
                    serviceRunning = serviceRunning,
                    inputOnlyMode = inputOnly,
                    externalDisplayConnected = false,
                    launchLabel = "Launch trackpad",
                    onSelectInputOnlyMode = { inputOnly = it },
                    onStartClick = { startClicks++ },
                    onStopClick = {},
                    onLongPressSetup = { setupLongPresses++ },
                    onLaunchTrackpadClick = {},
                    modifier = Modifier.padding(16.dp),
                )
            }
        }

        val standardCard = composeRule.onNodeWithTag("mode_option_standard")
        val inputOnlyCard = composeRule.onNodeWithTag("mode_option_input_only")
        val startButton = composeRule.onNodeWithTag("start_service_button")

        standardCard.assertIsDisplayed().assertIsSelected()
        inputOnlyCard.assertIsDisplayed().assertIsNotSelected()
        startButton.assertIsDisplayed()
        composeRule.onNodeWithText("Start Service").assertIsDisplayed()

        // Verify layout geometry: mode buttons and Start button share full width and slim height
        val standardBounds = standardCard.getBoundsInRoot()
        val inputOnlyBounds = inputOnlyCard.getBoundsInRoot()
        val startBounds = startButton.getBoundsInRoot()

        assertTrue(standardBounds.bottom <= inputOnlyBounds.top)
        assertTrue(startBounds.top >= inputOnlyBounds.bottom)

        val startWidth = startBounds.right - startBounds.left
        val standardWidth = standardBounds.right - standardBounds.left
        val inputOnlyWidth = inputOnlyBounds.right - inputOnlyBounds.left
        assertEquals(startWidth.value, standardWidth.value, 1f)
        assertEquals(startWidth.value, inputOnlyWidth.value, 1f)

        val startHeight = startBounds.bottom - startBounds.top
        val standardHeight = standardBounds.bottom - standardBounds.top
        val inputOnlyHeight = inputOnlyBounds.bottom - inputOnlyBounds.top
        assertEquals(standardHeight.value, startHeight.value, 2f)
        assertEquals(inputOnlyHeight.value, startHeight.value, 2f)

        // Selecting Input-Only selects the mode without immediately starting the service
        inputOnlyCard.performClick()
        composeRule.waitForIdle()
        assertTrue(inputOnly)
        assertEquals(0, startClicks)
        inputOnlyCard.assertIsSelected()
        standardCard.assertIsNotSelected()
        composeRule.onNodeWithText("Start Input-Only").assertIsDisplayed()

        // Switching back to Standard updates label back to Start Service
        standardCard.performClick()
        composeRule.waitForIdle()
        assertEquals(false, inputOnly)
        composeRule.onNodeWithText("Start Service").assertIsDisplayed()

        // Tap starts service; long-press jumps to Setup
        startButton.performClick()
        composeRule.waitForIdle()
        assertEquals(1, startClicks)

        startButton.performTouchInput { longClick() }
        composeRule.waitForIdle()
        assertEquals(1, setupLongPresses)
    }

    @Test
    fun runningState_keepsModeCardsAboveSideBySideStopAndLaunchButtons() {
        var serviceRunning by mutableStateOf(true)
        var inputOnly by mutableStateOf(false)
        var displayConnected by mutableStateOf(false)
        var stopClicks = 0
        var launchClicks = 0
        var setupLongPresses = 0

        composeRule.setContent {
            PortalPadTheme {
                StartControlDeck(
                    serviceRunning = serviceRunning,
                    inputOnlyMode = inputOnly,
                    externalDisplayConnected = displayConnected,
                    launchLabel = "Launch trackpad",
                    onSelectInputOnlyMode = { inputOnly = it },
                    onStartClick = {},
                    onStopClick = { stopClicks++ },
                    onLongPressSetup = { setupLongPresses++ },
                    onLaunchTrackpadClick = { launchClicks++ },
                    modifier = Modifier.padding(16.dp),
                )
            }
        }

        val standardCard = composeRule.onNodeWithTag("mode_option_standard")
        val inputOnlyCard = composeRule.onNodeWithTag("mode_option_input_only")
        val stopButton = composeRule.onNodeWithTag("stop_service_button")
        val launchButton = composeRule.onNodeWithTag("start_launch_trackpad_button")

        standardCard.assertIsDisplayed()
        inputOnlyCard.assertIsDisplayed()
        stopButton.assertIsDisplayed().assertIsEnabled()
        launchButton.assertIsDisplayed().assertIsNotEnabled()
        composeRule.onNodeWithText("(connect a display)").assertIsDisplayed()

        val inputOnlyBounds = inputOnlyCard.getBoundsInRoot()
        val stopBounds = stopButton.getBoundsInRoot()
        val launchBounds = launchButton.getBoundsInRoot()

        // Stop Service and Launch Trackpad are side-by-side below both mode buttons
        assertTrue(stopBounds.top >= inputOnlyBounds.bottom)
        assertTrue(launchBounds.top >= inputOnlyBounds.bottom)
        assertTrue(stopBounds.right <= launchBounds.left)

        // Connecting display enables Launch Trackpad
        displayConnected = true
        composeRule.waitForIdle()
        launchButton.assertIsEnabled()
        composeRule.onNodeWithText("(opens on the display)").assertIsDisplayed()

        launchButton.performClick()
        stopButton.performClick()
        stopButton.performTouchInput { longClick() }
        composeRule.waitForIdle()

        assertEquals(1, launchClicks)
        assertEquals(1, stopClicks)
        assertEquals(1, setupLongPresses)
    }
}
