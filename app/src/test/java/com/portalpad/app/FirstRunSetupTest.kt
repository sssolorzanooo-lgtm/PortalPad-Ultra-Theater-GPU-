package com.portalpad.app

import android.app.Application
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.portalpad.app.data.AccessMode
import com.portalpad.app.data.PreferencesRepository
import com.portalpad.app.shizuku.ShizukuManager
import com.portalpad.app.ui.common.FitScreenDialogBox
import com.portalpad.app.ui.setup.BackupRestoreState
import com.portalpad.app.ui.setup.FirstRunPermissionsCallbacks
import com.portalpad.app.ui.setup.FirstRunPermissionsUiState
import com.portalpad.app.ui.setup.FirstRunSetupContent
import com.portalpad.app.ui.setup.FirstRunStep
import com.portalpad.app.ui.theme.PortalPadTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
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
class FirstRunSetupTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun firstRunSetupCompleted_defaultsFalsePersistsTrueAndClearsOnFactoryReset() = runBlocking {
        val context: Context = ApplicationProvider.getApplicationContext()
        val prefs = PreferencesRepository(context)
        prefs.clearAllForFactoryReset()

        assertFalse(prefs.firstRunSetupCompleted.first())

        prefs.setFirstRunSetupCompleted(true)
        assertTrue(prefs.firstRunSetupCompleted.first())

        prefs.clearAllForFactoryReset()
        assertFalse(prefs.firstRunSetupCompleted.first())
    }

    @Test
    fun firstRunWizard_allowsMovingThroughAllThreeStepsAndFinishingWithoutInputs() {
        var completed = 0
        composeRule.setContent {
            PortalPadTheme {
                var step by remember { mutableStateOf(FirstRunStep.WELCOME) }
                FirstRunSetupContent(
                    currentStep = step,
                    onSelectStep = { step = it },
                    permissionsState = FirstRunPermissionsUiState(),
                    permissionsCallbacks = FirstRunPermissionsCallbacks(),
                    restoreState = BackupRestoreState.Idle,
                    onRestoreFromFile = {},
                    onComplete = { completed++ },
                )
            }
        }

        // Page 1: Welcome + app overview (with AR/XR) + DRM & HDCP notice at the bottom
        composeRule.onNodeWithTag("first_run_welcome_overview").assertIsDisplayed()
        composeRule.onNodeWithText("AR/XR glasses", substring = true).assertIsDisplayed()
        composeRule.onNodeWithTag("first_run_welcome_drm_notice").assertExists()
        composeRule.onNodeWithText("DRM & HDCP video notice").assertExists()

        // Move straight to Step 2 without entering anything
        composeRule.onNodeWithTag("first_run_next_button").performClick()
        composeRule.onNodeWithTag("first_run_step_badge").assertIsDisplayed()
        composeRule.onNodeWithText("Step 2 of 3").assertIsDisplayed()
        composeRule.onNodeWithText("Permissions are required to use PortalPad.").assertIsDisplayed()

        // Before privilege mode is authorized, Enable all required settings is hidden
        composeRule.onNodeWithTag("first_run_enable_all_button").assertDoesNotExist()

        // Move straight to Step 3 without granting anything
        composeRule.onNodeWithTag("first_run_next_button").performClick()
        composeRule.onNodeWithText("Step 3 of 3").assertIsDisplayed()
        composeRule.onNodeWithTag("first_run_restore_button").assertIsDisplayed()
        composeRule.onNodeWithTag("first_run_finish_button").assertIsDisplayed().performClick()

        assertEquals(1, completed)
    }

    @Test
    fun permissionsStep_revealsEnableAllButtonOnlyAfterPrivilegeIsAuthorized_andSupportsSkip() {
        var completed = 0
        var authState by mutableStateOf(
            FirstRunPermissionsUiState(
                accessMode = AccessMode.SHIZUKU,
                shizukuStatus = ShizukuManager.Status.NEEDS_PERMISSION,
                privilegeReady = false,
            ),
        )

        composeRule.setContent {
            PortalPadTheme {
                FirstRunSetupContent(
                    currentStep = FirstRunStep.PERMISSIONS,
                    onSelectStep = {},
                    permissionsState = authState,
                    permissionsCallbacks = FirstRunPermissionsCallbacks(
                        onAuthorizeShizuku = {
                            authState = authState.copy(
                                shizukuStatus = ShizukuManager.Status.READY,
                                privilegeReady = true,
                            )
                        },
                    ),
                    restoreState = BackupRestoreState.Idle,
                    onRestoreFromFile = {},
                    onComplete = { completed++ },
                )
            }
        }

        composeRule.onNodeWithText("Permissions are required to use PortalPad.").assertIsDisplayed()
        composeRule.onNodeWithTag("first_run_enable_all_button").assertDoesNotExist()

        composeRule.runOnUiThread {
            authState = authState.copy(
                shizukuStatus = ShizukuManager.Status.READY,
                privilegeReady = true,
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("first_run_enable_all_button").assertExists()

        composeRule.onNodeWithTag("first_run_skip_button").performClick()
        assertEquals(1, completed)
    }

    @Test
    fun restoreStep_showsConfirmationAndKeepsFinishButtonAfterRestoreSuccess() {
        var completed = 0
        var restoreState by mutableStateOf<BackupRestoreState>(BackupRestoreState.Idle)

        composeRule.setContent {
            PortalPadTheme {
                FirstRunSetupContent(
                    currentStep = FirstRunStep.RESTORE,
                    onSelectStep = {},
                    permissionsState = FirstRunPermissionsUiState(),
                    permissionsCallbacks = FirstRunPermissionsCallbacks(),
                    restoreState = restoreState,
                    onRestoreFromFile = {
                        restoreState = BackupRestoreState.Success(
                            "Backup restored successfully. Tap Finish when you're ready to open PortalPad.",
                        )
                    },
                    onComplete = { completed++ },
                )
            }
        }

        composeRule.onNodeWithTag("first_run_restore_button").performClick()
        composeRule.onNodeWithTag("first_run_restore_status").assertIsDisplayed()
        composeRule.onNodeWithText(
            "Backup restored successfully. Tap Finish when you're ready to open PortalPad.",
        ).assertIsDisplayed()

        // Remains on Step 3 until Finish is tapped
        assertEquals(0, completed)
        composeRule.onNodeWithTag("first_run_finish_button")
            .assertIsDisplayed()
            .assertIsEnabled()
            .performClick()
        assertEquals(1, completed)
    }

    @Test
    @Config(qualifiers = "w527dp-h1173dp-306dpi")
    fun fitScreenDialogBox_keepsFirstRunCardCenteredWithMarginsInsideRealDisplayBounds() {
        composeRule.setContent {
            PortalPadTheme {
                FitScreenDialogBox(applySafeDrawingPadding = false) {
                    FirstRunSetupContent(
                        currentStep = FirstRunStep.WELCOME,
                        onSelectStep = {},
                        permissionsState = FirstRunPermissionsUiState(),
                        permissionsCallbacks = FirstRunPermissionsCallbacks(),
                        restoreState = BackupRestoreState.Idle,
                        onRestoreFromFile = {},
                        onComplete = {},
                    )
                }
            }
        }

        val rootBounds = composeRule.onNodeWithTag("first_run_setup_dialog").getUnclippedBoundsInRoot()
        val nextBounds = composeRule.onNodeWithTag("first_run_next_button").getUnclippedBoundsInRoot()
        val skipBounds = composeRule.onNodeWithTag("first_run_skip_button").getUnclippedBoundsInRoot()

        assertTrue("Expected Next button right edge (${nextBounds.right}) inside root (${rootBounds.right})", nextBounds.right <= rootBounds.right - 15.dp)
        assertTrue("Expected Skip button right edge (${skipBounds.right}) inside root (${rootBounds.right})", skipBounds.right <= rootBounds.right - 7.dp)
        assertTrue("Expected root width (${rootBounds.right - rootBounds.left}) <= 420.dp", (rootBounds.right - rootBounds.left) <= 420.dp)
    }
}
