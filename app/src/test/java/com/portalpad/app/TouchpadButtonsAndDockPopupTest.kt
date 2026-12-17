package com.portalpad.app

import android.app.Application
import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.portalpad.app.data.DockItem
import com.portalpad.app.data.DockPosition
import com.portalpad.app.data.PreferencesRepository
import com.portalpad.app.data.RunningTask
import com.portalpad.app.data.TheaterModeConfig
import com.portalpad.app.data.TheaterRoom
import com.portalpad.app.service.ElevatedAccess
import com.portalpad.app.service.InputInjector
import com.portalpad.app.ui.common.AttachedDropdownBox
import com.portalpad.app.ui.common.CompactMenuRow
import com.portalpad.app.ui.dock.CloseTaskConfirmOverlay
import com.portalpad.app.ui.dock.DockAddClickGate
import com.portalpad.app.ui.dock.DockAddClickResult
import com.portalpad.app.ui.dock.DockModalState
import com.portalpad.app.ui.dock.DockModeBannerLayer
import com.portalpad.app.ui.dock.ItemEditTarget
import com.portalpad.app.ui.dock.SmoothFadeDropdownPopup
import com.portalpad.app.ui.dock.rememberPopupRevealAlpha
import com.portalpad.app.ui.theme.PortalPadTheme
import com.portalpad.app.ui.trackpad.TheaterModeQuickMenuPopup
import com.portalpad.app.ui.trackpad.TrackpadClickButtons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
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
class TouchpadButtonsAndDockPopupTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun dockAddClickGate_showsNoticeOnFirstClickAndOpensPickerOnQuickDoubleClick() {
        val gate = DockAddClickGate(doubleClickWindowMs = 1_600L)

        // First click warns user that a double-click is required.
        assertEquals(DockAddClickResult.SHOW_DOUBLE_CLICK_NOTICE, gate.onClick(1_000L))
        // Second click within the window launches the picker and clears the gate.
        assertEquals(DockAddClickResult.OPEN_PICKER, gate.onClick(2_100L))
        // Next click starts a fresh cycle.
        assertEquals(DockAddClickResult.SHOW_DOUBLE_CLICK_NOTICE, gate.onClick(2_300L))
        // Clicking after the window expires re-shows the notice instead of opening.
        assertEquals(DockAddClickResult.SHOW_DOUBLE_CLICK_NOTICE, gate.onClick(4_000L))
        // Clicking promptly after that opens the picker.
        assertEquals(DockAddClickResult.OPEN_PICKER, gate.onClick(4_400L))

        // Reset clears any pending first-click arming.
        assertEquals(DockAddClickResult.SHOW_DOUBLE_CLICK_NOTICE, gate.onClick(5_000L))
        gate.reset()
        assertEquals(DockAddClickResult.SHOW_DOUBLE_CLICK_NOTICE, gate.onClick(5_200L))
    }

    @Test
    fun preferences_showClickButtonsDefaultsFalseAndPersists() = runBlocking {
        val context: Context = ApplicationProvider.getApplicationContext()
        val repo = PreferencesRepository(context)

        repo.setBool(PreferencesRepository.Keys.SHOW_CLICK_BUTTONS, false)
        assertFalse(repo.bool(PreferencesRepository.Keys.SHOW_CLICK_BUTTONS, default = false).first())

        repo.setBool(PreferencesRepository.Keys.SHOW_CLICK_BUTTONS, true)
        assertTrue(repo.bool(PreferencesRepository.Keys.SHOW_CLICK_BUTTONS, default = false).first())

        repo.setBool(PreferencesRepository.Keys.SHOW_CLICK_BUTTONS, false)
        assertFalse(repo.bool(PreferencesRepository.Keys.SHOW_CLICK_BUTTONS, default = false).first())
    }

    @Test
    fun trackpadClickButtons_hiddenByDefaultWhileKeepingArrangeInDesktopMode() {
        var arrangeClicks = 0
        composeRule.setContent {
            PortalPadTheme {
                TrackpadClickButtons(
                    onLeftClick = {},
                    onRightClick = {},
                    onArrange = { arrangeClicks++ },
                    onArrangeLongPress = {},
                    showArrange = true,
                    showClickButtons = false,
                )
            }
        }

        composeRule.onNodeWithTag("left_click_button").assertDoesNotExist()
        composeRule.onNodeWithTag("right_click_button").assertDoesNotExist()
        composeRule.onNodeWithTag("arrange_windows_button").assertIsDisplayed().performClick()
        assertEquals(1, arrangeClicks)
    }

    @Test
    fun trackpadClickButtons_showsLeftRightAndArrangeWhenToggledOn() {
        var leftClicks = 0
        var rightClicks = 0
        composeRule.setContent {
            PortalPadTheme {
                TrackpadClickButtons(
                    onLeftClick = { leftClicks++ },
                    onRightClick = { rightClicks++ },
                    onArrange = {},
                    onArrangeLongPress = {},
                    showArrange = true,
                    showClickButtons = true,
                )
            }
        }

        composeRule.onNodeWithTag("left_click_button").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("right_click_button").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("arrange_windows_button").assertIsDisplayed()
        assertEquals(1, leftClicks)
        assertEquals(1, rightClicks)
    }

    @Test
    fun trackpadClickButtons_rendersNothingWhenBothButtonsAndArrangeDisabled() {
        composeRule.setContent {
            PortalPadTheme {
                TrackpadClickButtons(
                    onLeftClick = {},
                    onRightClick = {},
                    onArrange = {},
                    onArrangeLongPress = {},
                    showArrange = false,
                    showClickButtons = false,
                )
            }
        }

        composeRule.onNodeWithTag("left_click_button").assertDoesNotExist()
        composeRule.onNodeWithTag("right_click_button").assertDoesNotExist()
        composeRule.onNodeWithTag("arrange_windows_button").assertDoesNotExist()
    }

    @Test
    fun dockModalState_tracksFullscreenModalVisibilityAndClearsImmediately() {
        val state = DockModalState()
        assertFalse(state.hasFullscreenModal())

        state.openFolderStack = listOf("folder-1")
        assertTrue(state.hasFullscreenModal())
        state.openFolderStack = emptyList()
        assertFalse(state.hasFullscreenModal())

        val folder = DockItem.Folder(id = "folder-1", label = "Tools", contents = emptyList())
        state.editingItem = ItemEditTarget(folder, index = 0)
        assertTrue(state.hasFullscreenModal())
        state.editingItem = null
        assertFalse(state.hasFullscreenModal())

        state.closingTask = RunningTask(taskId = 42, packageName = "com.example.app", displayId = 2)
        assertTrue(state.hasFullscreenModal())
        state.closingTask = null
        assertFalse(state.hasFullscreenModal())

        state.openMenuExpanded = true
        assertTrue(state.hasFullscreenModal())
        state.openMenuExpanded = false
        assertFalse(state.hasFullscreenModal())

        state.minMenuExpanded = true
        assertTrue(state.hasFullscreenModal())
        state.minMenuExpanded = false
        assertFalse(state.hasFullscreenModal())
    }

    @Test
    fun rememberPopupRevealAlpha_fadesFromZeroToOneOver160Ms() {
        composeRule.mainClock.autoAdvance = false
        var ready by mutableStateOf(false)
        var observedAlpha = -1f

        composeRule.setContent {
            observedAlpha = rememberPopupRevealAlpha(ready = ready, label = "testReveal")
        }

        assertEquals(0f, observedAlpha, 0.001f)
        composeRule.mainClock.advanceTimeBy(300L)
        composeRule.waitForIdle()
        assertEquals(0f, observedAlpha, 0.001f)

        ready = true
        composeRule.waitForIdle()
        assertEquals(0f, observedAlpha, 0.001f)

        composeRule.mainClock.advanceTimeBy(80L)
        composeRule.waitForIdle()
        assertTrue("Expected mid-fade alpha in (0, 1), was $observedAlpha", observedAlpha in 0.05f..0.95f)

        composeRule.mainClock.advanceTimeBy(120L)
        composeRule.waitForIdle()
        assertEquals(1f, observedAlpha, 0.001f)
    }

    @Test
    fun smoothFadeDropdownPopup_and_attachedDropdownBox_renderAndDismissImmediately() {
        var smoothExpanded by mutableStateOf(true)
        var attachedExpanded by mutableStateOf(true)
        var selectedSmooth = 0
        var selectedAttached = 0

        composeRule.setContent {
            PortalPadTheme {
                androidx.compose.foundation.layout.Column {
                    androidx.compose.foundation.layout.Box {
                        Text("Anchor", modifier = Modifier.testTag("smooth_anchor"))
                        SmoothFadeDropdownPopup(
                            expanded = smoothExpanded,
                            onDismissRequest = { smoothExpanded = false },
                        ) {
                            Text(
                                "Smooth Option",
                                modifier = Modifier
                                    .testTag("smooth_option")
                                    .clickable {
                                        selectedSmooth++
                                        smoothExpanded = false
                                    },
                            )
                        }
                    }
                    AttachedDropdownBox(
                        expanded = attachedExpanded,
                        onDismiss = { attachedExpanded = false },
                        anchor = {
                            Text("Attached Anchor")
                        },
                    ) {
                        CompactMenuRow(
                            label = "Attached Option",
                            selected = false,
                            onClick = {
                                selectedAttached++
                                attachedExpanded = false
                            },
                        )
                    }
                }
            }
        }

        composeRule.onNodeWithText("Smooth Option").assertIsDisplayed().performClick()
        assertEquals(1, selectedSmooth)
        composeRule.onNodeWithText("Smooth Option").assertDoesNotExist()

        composeRule.onNodeWithText("Attached Option").assertIsDisplayed().performClick()
        assertEquals(1, selectedAttached)
        composeRule.onNodeWithText("Attached Option").assertDoesNotExist()
    }

    @Test
    fun dockModeBannerLayer_exitsReorderAndRemoveImmediatelyOnDoneTap() {
        var reorderMode by mutableStateOf(true)
        var removeMode by mutableStateOf(false)

        composeRule.setContent {
            PortalPadTheme {
                androidx.compose.foundation.layout.Box {
                    DockModeBannerLayer(
                        reorderMode = reorderMode,
                        pickedUpId = null,
                        removeMode = removeMode,
                        position = DockPosition.BOTTOM,
                        dockBandPx = 90f,
                        windowReady = true,
                        inline = false,
                        onExitReorder = { reorderMode = false },
                        onExitRemove = { removeMode = false },
                    )
                }
            }
        }

        composeRule.onNodeWithText("Reorder mode — tap an app to pick it up").assertIsDisplayed()
        composeRule.onNodeWithText("Done").performClick()
        assertFalse(reorderMode)
        composeRule.onNodeWithText("Reorder mode — tap an app to pick it up").assertDoesNotExist()

        removeMode = true
        composeRule.onNodeWithText("Remove mode — tap an app to remove it").assertIsDisplayed()
        composeRule.onNodeWithText("Done").performClick()
        assertFalse(removeMode)
        composeRule.onNodeWithText("Remove mode — tap an app to remove it").assertDoesNotExist()
    }

    @Test
    fun closeTaskConfirmOverlay_and_theaterQuickMenu_renderAndInvokeDismissCallbacks() {
        var canceled = 0
        var confirmed = 0
        var theaterDismissed = 0
        var showConfirm by mutableStateOf(true)
        var showTheater by mutableStateOf(true)

        composeRule.setContent {
            PortalPadTheme {
                if (showConfirm) {
                    CloseTaskConfirmOverlay(
                        task = RunningTask(
                            taskId = 7,
                            packageName = "com.example.browser",
                            displayId = 2,
                        ),
                        windowReady = true,
                        onCancel = {
                            canceled++
                            showConfirm = false
                        },
                        onConfirm = {
                            confirmed++
                            showConfirm = false
                        },
                    )
                }
                if (showTheater) {
                    TheaterModeQuickMenuPopup(
                        config = TheaterModeConfig(featureEnabled = true),
                        onDismiss = {
                            theaterDismissed++
                            showTheater = false
                        },
                        onSelectOff = { showTheater = false },
                        onSelectRoom = { showTheater = false },
                        onChangeZoom = {},
                    )
                }
            }
        }

        composeRule.onNodeWithTag("theater_mode_quick_menu").assertIsDisplayed()
        composeRule.onNodeWithText("Cancel").assertIsDisplayed().performClick()
        assertEquals(1, canceled)
        assertEquals(0, confirmed)
        composeRule.onNodeWithText("Cancel").assertDoesNotExist()
    }

    @Test
    fun dockAddButtonBounds_protectsButtonPressAndClearsCleanly() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val fakeAccess = object : ElevatedAccess {
            override val mode: ElevatedAccess.Mode = ElevatedAccess.Mode.SHIZUKU
            override val isReady: Boolean = false
            override val canInjectInProcess: Boolean = false
            override fun execShell(command: String): String = ""
            override fun startActivityOnDisplay(componentName: String, displayId: Int): Boolean = false
            override fun resizeTask(taskId: Int, left: Int, top: Int, right: Int, bottom: Int) {}
        }
        val injector = InputInjector({ fakeAccess }, context)

        injector.pointerMove(100f, 100f)
        val (cx, cy) = injector.cursorPosition.value
        injector.setDockAddButtonBounds(android.graphics.RectF(cx - 20f, cy - 20f, cx + 20f, cy + 20f))
        assertTrue(injector.isDockAddButtonAt(cx, cy))
        assertTrue(injector.pressOnButtonNow())
        assertFalse(injector.isDockAddButtonAt(cx + 100f, cy + 100f))

        injector.dockModalOpen = true
        assertFalse(injector.isDockAddButtonAt(cx, cy))
        assertFalse(injector.pressOnButtonNow())
        injector.dockModalOpen = false
        assertTrue(injector.isDockAddButtonAt(cx, cy))
        assertTrue(injector.pressOnButtonNow())

        runBlocking {
            val events = mutableListOf<Long>()
            val job = launch(Dispatchers.Unconfined) {
                injector.dockAddClickTick.collect { events.add(it) }
            }
            injector.leftClick()
            injector.leftClick()
            assertEquals(2, events.size)
            job.cancel()
        }

        injector.setDockAddButtonBounds(null)
        assertFalse(injector.isDockAddButtonAt(cx, cy))
        assertFalse(injector.pressOnButtonNow())

        val defaultGate = DockAddClickGate()
        assertEquals(DockAddClickResult.SHOW_DOUBLE_CLICK_NOTICE, defaultGate.onClick(1_000L))
        assertEquals(DockAddClickResult.OPEN_PICKER, defaultGate.onClick(2_900L))
    }
}
