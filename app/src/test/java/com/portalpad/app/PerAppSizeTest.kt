package com.portalpad.app

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.portalpad.app.data.BackupManager
import com.portalpad.app.data.DEFAULT_PER_APP_ZOOM_PCT
import com.portalpad.app.data.DisplayTransformTarget
import com.portalpad.app.data.ExternalFullscreenSignal
import com.portalpad.app.data.FullscreenMediaStabilizer
import com.portalpad.app.data.MAX_PER_APP_ZOOM_PCT
import com.portalpad.app.data.MIN_PER_APP_ZOOM_PCT
import com.portalpad.app.data.PerAppSizeConfig
import com.portalpad.app.data.PerAppSizeEntry
import com.portalpad.app.data.PerAppSizeResolver
import com.portalpad.app.data.PreferencesRepository
import com.portalpad.app.data.ScaleReason
import com.portalpad.app.data.SideCorner
import com.portalpad.app.data.SideInterface
import com.portalpad.app.data.SideModeConfig
import com.portalpad.app.data.SideModeInterface
import com.portalpad.app.data.TheaterModeConfig
import com.portalpad.app.data.TheaterRoom
import com.portalpad.app.data.WindowBounds
import com.portalpad.app.ui.settings.LaunchableAppInfo
import com.portalpad.app.ui.settings.PerAppSizeCollapsibleCard
import com.portalpad.app.ui.theme.PortalPadTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class PerAppSizeTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun perAppSizeConfig_clampsZoom70To100AndDefaultsNewAppTo92() {
        assertEquals(70, MIN_PER_APP_ZOOM_PCT)
        assertEquals(100, MAX_PER_APP_ZOOM_PCT)
        assertEquals(92, DEFAULT_PER_APP_ZOOM_PCT)

        var config = PerAppSizeConfig()
            .withApp("  com.example.youtube  ", "  YouTube  ")
        assertTrue(config.contains("COM.EXAMPLE.YOUTUBE"))
        assertEquals(92, config.zoomFor("com.example.youtube"))
        assertEquals("YouTube", config.entryFor("com.example.youtube")?.displayLabel())

        // Below-min and above-max clamping
        config = config.withZoom("com.example.youtube", 40)
        assertEquals(70, config.zoomFor("com.example.youtube"))

        config = config.withZoom("com.example.youtube", 125)
        assertEquals(100, config.zoomFor("com.example.youtube"))

        val lowEntry = PerAppSizeEntry("com.example.netflix", "Netflix", 50).clamped()
        assertEquals(70, lowEntry.zoomPct)

        // Blank label falls back to package name, sorted alphabetically by display label
        config = config.withApp("com.example.alpha", "")
            .withApp("com.example.browser", "Browser")
        assertEquals(
            listOf("Browser", "com.example.alpha", "YouTube"),
            config.sortedEntries().map { it.displayLabel() },
        )

        // Removal is case-insensitive
        config = config.withoutApp("COM.EXAMPLE.YOUTUBE")
        assertFalse(config.contains("com.example.youtube"))
        assertEquals(2, config.sortedEntries().size)
    }

    @Test
    fun preferencesRepository_andBackupRestorePreservePerAppSizeConfig() = runBlocking {
        val context: Context = ApplicationProvider.getApplicationContext()
        val prefs = PreferencesRepository(context)
        prefs.clearAllForFactoryReset()

        assertTrue(prefs.perAppSizeConfig.first().entries.isEmpty())

        prefs.addOrUpdatePerAppSize("com.google.android.youtube", "YouTube")
        var stored = prefs.perAppSizeConfig.first()
        assertEquals(92, stored.zoomFor("com.google.android.youtube"))

        prefs.updatePerAppSizeZoom("com.google.android.youtube", 65)
        stored = prefs.perAppSizeConfig.first()
        assertEquals(70, stored.zoomFor("com.google.android.youtube"))

        prefs.addOrUpdatePerAppSize("com.netflix.mediaclient", "Netflix", zoomPct = 86)
        stored = prefs.perAppSizeConfig.first()
        assertEquals(86, stored.zoomFor("com.netflix.mediaclient"))

        // Export JSON payload via BackupManager (back-up to Documents/app-private fallback) and
        // verify per_app_size_config restores cleanly after factory reset.
        val json = Json { encodeDefaults = true }
        val encodedConfig = json.encodeToString(stored)
        val backupPayload = BackupManager.BackupPayload(
            version = BackupManager.BACKUP_FORMAT_VERSION,
            createdAtMs = 1_700_000_000_000L,
            appVersion = "1.0",
            values = mapOf(
                PreferencesRepository.Keys.PER_APP_SIZE_CONFIG.name to BackupManager.BackupEntry(
                    type = "string",
                    stringValue = encodedConfig,
                ),
            ),
        )
        val backupFile = File(context.cacheDir, "per-app-size-backup.json")
        backupFile.writeText(json.encodeToString(backupPayload))

        prefs.removePerAppSize("com.netflix.mediaclient")
        assertFalse(prefs.perAppSizeConfig.first().contains("com.netflix.mediaclient"))

        prefs.clearAllForFactoryReset()
        assertTrue(prefs.perAppSizeConfig.first().entries.isEmpty())

        val restored = BackupManager(context).restoreFrom(Uri.fromFile(backupFile))
        assertTrue(restored)
        val afterRestore = prefs.perAppSizeConfig.first()
        assertEquals(70, afterRestore.zoomFor("com.google.android.youtube"))
        assertEquals(86, afterRestore.zoomFor("com.netflix.mediaclient"))
    }

    @Test
    fun resolver_enforcesPrecedenceAndOverrideNotice() {
        val perApp = PerAppSizeConfig()
            .withApp("com.example.video", "Video", 84)
        val sideOff = SideModeConfig()
        val sideOn = SideModeConfig(
            trackpad = SideModeInterface(
                enabled = true,
                corner = SideCorner.TR,
                sizeTR = 65,
            ),
        )
        val theaterOff = TheaterModeConfig(featureEnabled = true, active = false)
        val theaterOn = TheaterModeConfig(
            featureEnabled = true,
            active = true,
            roomId = TheaterRoom.VIP_LOUNGE.id,
            zoomPct = 65,
        )

        // 1. Theater beats Side Mode, Fullscreen Video, Per-App, and Global
        val rTheater = PerAppSizeResolver.resolveDisplayTransform(
            screenSizePct = 78,
            sideModeConfig = sideOn,
            activeSideInterface = SideInterface.TRACKPAD,
            theaterModeConfig = theaterOn,
            perAppSizeConfig = perApp,
            activeExternalPackage = "com.example.video",
            isFullscreenMediaPlaying = true,
        )
        assertTrue(rTheater is DisplayTransformTarget.Theater)

        // 2. Side Mode beats Fullscreen Video, Per-App, and Global
        val rSide = PerAppSizeResolver.resolveDisplayTransform(
            screenSizePct = 78,
            sideModeConfig = sideOn,
            activeSideInterface = SideInterface.TRACKPAD,
            theaterModeConfig = theaterOff,
            perAppSizeConfig = perApp,
            activeExternalPackage = "com.example.video",
            isFullscreenMediaPlaying = true,
        )
        assertTrue(rSide is DisplayTransformTarget.SideMode)

        // 3. Fullscreen playing video in a configured app expands to 100%
        val rFsPlaying = PerAppSizeResolver.resolveDisplayTransform(
            screenSizePct = 78,
            sideModeConfig = sideOff,
            activeSideInterface = SideInterface.TRACKPAD,
            theaterModeConfig = theaterOff,
            perAppSizeConfig = perApp,
            activeExternalPackage = "com.example.video",
            isFullscreenMediaPlaying = true,
        ) as DisplayTransformTarget.Scaled
        assertEquals(100, rFsPlaying.pct)
        assertEquals(1.0f, rFsPlaying.scale, 0.0001f)
        assertEquals(ScaleReason.FULLSCREEN_PLAYING_VIDEO, rFsPlaying.reason)

        // 4. Configured app outside fullscreen playing video uses saved per-app zoom
        val rPerApp = PerAppSizeResolver.resolveDisplayTransform(
            screenSizePct = 78,
            sideModeConfig = sideOff,
            activeSideInterface = SideInterface.TRACKPAD,
            theaterModeConfig = theaterOff,
            perAppSizeConfig = perApp,
            activeExternalPackage = "com.example.video",
            isFullscreenMediaPlaying = false,
        ) as DisplayTransformTarget.Scaled
        assertEquals(84, rPerApp.pct)
        assertEquals(0.84f, rPerApp.scale, 0.0001f)
        assertEquals(ScaleReason.PER_APP_SAVED, rPerApp.reason)

        // 5. Unconfigured app or null (Wallpaper / empty workspace) falls back to global screen size
        val rOtherApp = PerAppSizeResolver.resolveDisplayTransform(
            screenSizePct = 78,
            sideModeConfig = sideOff,
            activeSideInterface = SideInterface.TRACKPAD,
            theaterModeConfig = theaterOff,
            perAppSizeConfig = perApp,
            activeExternalPackage = "com.example.other",
            isFullscreenMediaPlaying = true,
        ) as DisplayTransformTarget.Scaled
        assertEquals(78, rOtherApp.pct)
        assertEquals(ScaleReason.GLOBAL_DEFAULT, rOtherApp.reason)

        val rNullPkg = PerAppSizeResolver.resolveDisplayTransform(
            screenSizePct = 78,
            sideModeConfig = sideOff,
            activeSideInterface = SideInterface.TRACKPAD,
            theaterModeConfig = theaterOff,
            perAppSizeConfig = perApp,
            activeExternalPackage = null,
            isFullscreenMediaPlaying = false,
        ) as DisplayTransformTarget.Scaled
        assertEquals(78, rNullPkg.pct)
        assertEquals(ScaleReason.GLOBAL_DEFAULT, rNullPkg.reason)

        // Override notices reflect Theater / Side Mode state accurately
        assertNull(PerAppSizeResolver.activeOverrideNotice(sideOff, SideInterface.TRACKPAD, theaterOff))
        assertNotNull(PerAppSizeResolver.activeOverrideNotice(sideOn, SideInterface.TRACKPAD, theaterOff))
        assertNotNull(PerAppSizeResolver.activeOverrideNotice(sideOff, SideInterface.TRACKPAD, theaterOn))
        assertTrue(
            PerAppSizeResolver.activeOverrideNotice(sideOn, SideInterface.TRACKPAD, theaterOn)
                ?.contains("Theater") == true,
        )
    }

    @Test
    fun fullscreenSignal_andDumpsysParser_andStabilizerBehaveCorrectly() {
        val fullBounds = WindowBounds(0, 0, 1920, 1080)
        val baseSignal = ExternalFullscreenSignal(
            windowBounds = fullBounds,
            displayWidth = 1920,
            displayHeight = 1080,
            hasVisibleSystemBars = false,
            hasVisibleDesktopCaption = false,
            hasExitFullscreenControl = false,
            hasEnterFullscreenControl = false,
            hasBrowserToolbarOrEditableChrome = false,
            displayHasSystemBarsNormally = true,
        )

        assertTrue(PerAppSizeResolver.isWindowInFullscreenState(baseSignal))
        assertFalse(PerAppSizeResolver.isWindowInFullscreenState(baseSignal.copy(hasVisibleSystemBars = true)))
        assertFalse(PerAppSizeResolver.isWindowInFullscreenState(baseSignal.copy(hasVisibleDesktopCaption = true)))
        assertFalse(PerAppSizeResolver.isWindowInFullscreenState(baseSignal.copy(hasBrowserToolbarOrEditableChrome = true)))
        assertFalse(PerAppSizeResolver.isWindowInFullscreenState(baseSignal.copy(hasEnterFullscreenControl = true)))
        assertFalse(
            PerAppSizeResolver.isWindowInFullscreenState(
                baseSignal.copy(windowBounds = WindowBounds(40, 40, 1600, 960)),
            ),
        )
        assertTrue(
            PerAppSizeResolver.isWindowInFullscreenState(
                baseSignal.copy(hasVisibleSystemBars = true, hasExitFullscreenControl = true),
            ),
        )

        val immersiveDump = """
            Window #1 Window{1234 u0 com.google.android.youtube/com.google.android.youtube.HomeActivity}:
              mOwnerUid=10123 package=com.google.android.youtube
              requestedVisibleTypes: navigationBars statusBars
            Window #2 Window{5678 u0 com.example.player/com.example.player.VideoActivity}:
              mOwnerUid=10124 package=com.example.player
              requestedVisibleTypes:
        """.trimIndent()
        assertEquals(false, PerAppSizeResolver.parseDumpsysWindowImmersive(immersiveDump, "com.google.android.youtube"))
        assertEquals(true, PerAppSizeResolver.parseDumpsysWindowImmersive(immersiveDump, "com.example.player"))

        val legacyDump = """
            Window #0 Window{abcd u0 com.legacy.app/MainActivity}:
              mSystemUiVisibility=0x1006
        """.trimIndent()
        assertEquals(true, PerAppSizeResolver.parseDumpsysWindowImmersive(legacyDump, "com.legacy.app"))

        // Stabilizer: brief enter confirmation, holds through <1800ms exit dip, exits after >=1800ms, resets on app switch
        val stabilizer = FullscreenMediaStabilizer(enterConfirmMs = 200L, exitDebounceMs = 1800L)
        assertFalse(stabilizer.update("com.example.player", true, nowMs = 1000L))
        assertTrue(stabilizer.update("com.example.player", true, nowMs = 1250L))

        // Brief pause/seek (< 1800ms) keeps fullscreen 100% stable
        assertTrue(stabilizer.update("com.example.player", false, nowMs = 2000L))
        assertTrue(stabilizer.update("com.example.player", false, nowMs = 3200L))
        // Resuming playback clears exit timer
        assertTrue(stabilizer.update("com.example.player", true, nowMs = 3400L))

        // Sustained exit (>= 1800ms) restores per-app zoom
        assertTrue(stabilizer.update("com.example.player", false, nowMs = 4000L))
        assertFalse(stabilizer.update("com.example.player", false, nowMs = 5850L))

        // App switch resets immediately
        assertFalse(stabilizer.update("com.example.player", true, nowMs = 6000L))
        assertTrue(stabilizer.update("com.example.player", true, nowMs = 6250L))
        assertFalse(stabilizer.update("com.other.app", false, nowMs = 6300L))
        assertFalse(stabilizer.update(null, false, nowMs = 6350L))
    }

    @Test
    fun perAppSizeCard_supportsExpandSearchAddAdjustRemoveAndOverrideNotice() {
        val sampleApps = listOf(
            LaunchableAppInfo("com.example.youtube", "YouTube"),
            LaunchableAppInfo("com.example.netflix", "Netflix"),
            LaunchableAppInfo("com.example.chrome", "Chrome"),
        )
        var config by mutableStateOf(PerAppSizeConfig())
        var overrideNotice by mutableStateOf<String?>("Side Mode is currently active and overrides Per-App Size.")

        composeRule.setContent {
            PortalPadTheme {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    PerAppSizeCollapsibleCard(
                        config = config,
                        overrideNotice = overrideNotice,
                        defaultExpanded = false,
                        loadApps = { sampleApps },
                        onAddApp = { app ->
                            config = config.withApp(app.packageName, app.label, DEFAULT_PER_APP_ZOOM_PCT)
                        },
                        onZoomChange = { pkg, pct ->
                            config = config.withZoom(pkg, pct)
                        },
                        onRemoveApp = { pkg ->
                            config = config.withoutApp(pkg)
                        },
                    )
                }
            }
        }

        // Starts collapsed with card header visible
        composeRule.onNodeWithTag("per_app_size_card").assertIsDisplayed()
        composeRule.onNodeWithTag("per_app_size_card_header").performClick()
        composeRule.waitForIdle()

        // Shows empty state and override notice
        composeRule.onNodeWithTag("per_app_size_override_notice").assertIsDisplayed()
        composeRule.onNodeWithTag("per_app_size_empty_state").assertIsDisplayed()

        // Clear override notice and verify it disappears
        overrideNotice = null
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("per_app_size_override_notice").assertDoesNotExist()

        // Open picker, search for YouTube, pick it -> adds at 92% and closes picker
        composeRule.onNodeWithTag("per_app_size_add_app_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("per_app_size_picker_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("per_app_size_picker_search").performTextInput("YouTube")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("per_app_size_picker_item_com.example.netflix").assertDoesNotExist()
        composeRule.onNodeWithTag("per_app_size_picker_item_com.example.youtube").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("per_app_size_picker_dialog").assertDoesNotExist()
        composeRule.onNodeWithTag("per_app_size_row_com.example.youtube").assertIsDisplayed()
        composeRule.onNodeWithTag("per_app_size_badge_com.example.youtube").assertIsDisplayed()
        composeRule.onNodeWithText("92%").assertIsDisplayed()

        // Reopen picker -> YouTube now displays "Added · 92%"
        composeRule.onNodeWithTag("per_app_size_add_app_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("per_app_size_picker_added_com.example.youtube").assertIsDisplayed()
        composeRule.onNodeWithTag("per_app_size_picker_close").performClick()
        composeRule.waitForIdle()

        // Adjust slider to 80%
        composeRule.onNodeWithTag("per_app_size_slider_com.example.youtube")
            .performScrollTo()
            .performSemanticsAction(SemanticsActions.SetProgress) { it(80f) }
        composeRule.waitForIdle()
        assertEquals(80, config.zoomFor("com.example.youtube"))
        composeRule.onNodeWithText("80%").assertIsDisplayed()

        // Remove app -> returns to empty state
        composeRule.onNodeWithTag("per_app_size_remove_com.example.youtube").performClick()
        composeRule.waitForIdle()
        assertTrue(config.entries.isEmpty())
        composeRule.onNodeWithTag("per_app_size_empty_state").assertIsDisplayed()
    }
}
