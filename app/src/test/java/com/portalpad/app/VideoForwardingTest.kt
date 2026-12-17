package com.portalpad.app

import android.app.Application
import android.content.Context
import android.graphics.Rect
import androidx.test.core.app.ApplicationProvider
import com.portalpad.app.data.PreferencesRepository
import com.portalpad.app.data.RunningTask
import com.portalpad.app.data.WindowBounds
import com.portalpad.app.service.VideoForwardingHelper
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class VideoForwardingTest {

    @Test
    fun activeOnlyRule_excludesPausedAppsAndPausedPip() {
        assertFalse(
            VideoForwardingHelper.hasActivePlaybackSignals(
                isMusicActive = false,
                hasMovieAudio = false,
                playingSessionPackages = emptyList(),
            ),
        )
        assertTrue(
            VideoForwardingHelper.hasActivePlaybackSignals(
                isMusicActive = true,
                hasMovieAudio = false,
                playingSessionPackages = emptyList(),
            ),
        )
        assertTrue(
            VideoForwardingHelper.hasActivePlaybackSignals(
                isMusicActive = false,
                hasMovieAudio = false,
                playingSessionPackages = listOf("com.google.android.youtube"),
            ),
        )

        // Even if a paused YouTube PiP task exists, when active audio/sessions are false
        // selectVideoTargetPackage must not forward it.
        val pausedSnap = VideoForwardingHelper.VideoForwardCandidate(
            capturedAtElapsedMs = 1_000L,
            isMusicActive = false,
            hasMovieAudio = false,
            playingSessionPackages = emptyList(),
            foregroundPhonePackage = "com.portalpad.app",
            pipPackages = listOf("com.google.android.youtube"),
        )
        val pipTasks = listOf(
            RunningTask(
                taskId = 42,
                packageName = "com.google.android.youtube",
                topActivity = "com.google.android.youtube/.WatchActivity",
                displayId = 0,
            ),
        )
        assertNull(
            VideoForwardingHelper.selectVideoTargetPackage(
                snap = pausedSnap,
                sessionPackages = emptyList(),
                livePipTasks = pipTasks,
                phoneTasks = pipTasks,
                externalTasks = emptyList(),
            ),
        )
    }

    @Test
    fun activePipAndBackgroundVideo_selectsCorrectTargetAndPipOrigin() {
        val activePipSnap = VideoForwardingHelper.VideoForwardCandidate(
            capturedAtElapsedMs = 1_000L,
            isMusicActive = true,
            hasMovieAudio = false,
            playingSessionPackages = listOf("com.google.android.youtube"),
            foregroundPhonePackage = "com.portalpad.app",
            pipPackages = listOf("com.google.android.youtube"),
        )
        val choice = VideoForwardingHelper.selectVideoTargetPackage(
            snap = activePipSnap,
            sessionPackages = activePipSnap.playingSessionPackages,
            livePipTasks = emptyList(),
            phoneTasks = emptyList(),
            externalTasks = emptyList(),
        )
        assertEquals(
            VideoForwardingHelper.VideoTargetChoice("com.google.android.youtube", fromPip = true),
            choice,
        )

        // Background-playing browser video (non-PiP) still selects the active browser.
        val bgBrowserSnap = VideoForwardingHelper.VideoForwardCandidate(
            capturedAtElapsedMs = 1_000L,
            isMusicActive = true,
            hasMovieAudio = true,
            playingSessionPackages = listOf("com.android.chrome"),
            foregroundPhonePackage = "com.portalpad.app",
            pipPackages = emptyList(),
        )
        val bgChoice = VideoForwardingHelper.selectVideoTargetPackage(
            snap = bgBrowserSnap,
            sessionPackages = bgBrowserSnap.playingSessionPackages,
            livePipTasks = emptyList(),
            phoneTasks = listOf(RunningTask(15, "com.android.chrome", null, 0)),
            externalTasks = emptyList(),
        )
        assertEquals(
            VideoForwardingHelper.VideoTargetChoice("com.android.chrome", fromPip = false),
            bgChoice,
        )
    }

    @Test
    fun mergeOrSelectCandidate_preservesFreshPreStartSnapshotAcrossFocusTransition() {
        val preStart = VideoForwardingHelper.VideoForwardCandidate(
            capturedAtElapsedMs = 10_000L,
            isMusicActive = true,
            hasMovieAudio = true,
            playingSessionPackages = listOf("com.google.android.youtube"),
            foregroundPhonePackage = "com.google.android.youtube",
            pipPackages = listOf("com.google.android.youtube"),
            fromPreStartHook = true,
        )

        val preserved = VideoForwardingHelper.mergeOrSelectCandidate(
            existing = preStart,
            fresh = null,
            nowElapsedMs = 11_500L,
        )
        assertNotNull(preserved)
        assertEquals(listOf("com.google.android.youtube"), preserved?.playingSessionPackages)

        val expired = VideoForwardingHelper.mergeOrSelectCandidate(
            existing = preStart,
            fresh = null,
            nowElapsedMs = 16_500L,
        )
        assertNull(expired)
    }

    @Test
    fun parsePlayingPackagesFromDumpsys_handlesModernFormatsAndIgnoresPaused() {
        val dump = """
            MEDIA SESSION SERVICE (dumpsys media_session)
            User Records:
              Record for full user 0
                YouTube MediaSessionRecordImpl{package=com.google.android.youtube, uid=10123}
                  state=PlaybackState {state=PLAYING(3), position=12000}
                Spotify Music packageName=com.spotify.music
                  state=PlaybackState {state=PAUSED(2), position=45000}
            User Records:
                Own package=com.portalpad.app
                  state=PLAYING(3)
                Browser package=org.mozilla.firefox
                  state=BUFFERING(6)
        """.trimIndent()

        val result = VideoForwardingHelper.parsePlayingPackagesFromDumpsys(dump, "com.portalpad.app")
        assertEquals(listOf("com.google.android.youtube", "org.mozilla.firefox"), result)
    }

    @Test
    fun windowingRule_enforcesFullscreenOnlyInTheaterMode() {
        assertTrue(VideoForwardingHelper.shouldForceFullscreenWindow(desktopMode = false))
        assertFalse(VideoForwardingHelper.shouldForceFullscreenWindow(desktopMode = true))

        assertTrue(
            VideoForwardingHelper.isSmallOrPinnedBounds(
                bounds = WindowBounds(1400, 700, 1880, 980),
                displayW = 1920,
                displayH = 1080,
            ),
        )
        assertFalse(
            VideoForwardingHelper.isSmallOrPinnedBounds(
                bounds = WindowBounds(0, 0, 1920, 1080),
                displayW = 1920,
                displayH = 1080,
            ),
        )
    }

    @Test
    fun analyzePlayerFullscreenNodes_handlesEnterExitAndRevealSafely() {
        val displayBounds = Rect(0, 0, 1920, 1080)

        val alreadyFullscreenNodes = listOf(
            VideoForwardingHelper.PlayerNodeSnapshot(
                nodeIndex = 0,
                viewId = "com.google.android.youtube:id/fullscreen_button",
                text = null,
                contentDescription = "Exit fullscreen",
                className = "android.widget.ImageView",
                bounds = Rect(1800, 960, 1900, 1060),
                clickable = true,
                visibleToUser = true,
            ),
        )
        assertEquals(
            VideoForwardingHelper.PlayerFullscreenScan.AlreadyFullscreen,
            VideoForwardingHelper.analyzePlayerFullscreenNodes(alreadyFullscreenNodes, displayBounds, allowRevealTap = true),
        )

        val enterFullscreenNodes = listOf(
            VideoForwardingHelper.PlayerNodeSnapshot(
                nodeIndex = 0,
                viewId = "com.google.android.youtube:id/watch_player",
                text = null,
                contentDescription = "Video player",
                className = "android.widget.FrameLayout",
                bounds = Rect(0, 0, 1920, 620),
                clickable = true,
                visibleToUser = true,
            ),
            VideoForwardingHelper.PlayerNodeSnapshot(
                nodeIndex = 1,
                viewId = "com.google.android.youtube:id/fullscreen_button",
                text = null,
                contentDescription = "Enter fullscreen",
                className = "android.widget.ImageView",
                bounds = Rect(1810, 540, 1900, 610),
                clickable = true,
                visibleToUser = true,
            ),
        )
        val enterScan = VideoForwardingHelper.analyzePlayerFullscreenNodes(
            enterFullscreenNodes,
            displayBounds,
            allowRevealTap = true,
        )
        assertTrue(enterScan is VideoForwardingHelper.PlayerFullscreenScan.ClickEnterNode)
        assertEquals(1, (enterScan as VideoForwardingHelper.PlayerFullscreenScan.ClickEnterNode).nodeIndex)

        val hiddenControlsNodes = listOf(
            VideoForwardingHelper.PlayerNodeSnapshot(
                nodeIndex = 0,
                viewId = "com.google.android.youtube:id/watch_player",
                text = null,
                contentDescription = "Video player",
                className = "android.widget.FrameLayout",
                bounds = Rect(0, 0, 1920, 600),
                clickable = true,
                visibleToUser = true,
            ),
        )
        val revealScan = VideoForwardingHelper.analyzePlayerFullscreenNodes(
            hiddenControlsNodes,
            displayBounds,
            allowRevealTap = true,
        )
        assertTrue(revealScan is VideoForwardingHelper.PlayerFullscreenScan.RevealControlsTap)
        assertEquals(
            VideoForwardingHelper.PlayerFullscreenScan.NotFound,
            VideoForwardingHelper.analyzePlayerFullscreenNodes(hiddenControlsNodes, displayBounds, allowRevealTap = false),
        )
    }

    @Test
    fun decideResumeAction_progressesSafelyWithoutInfiniteToggles() {
        assertEquals(
            VideoForwardingHelper.PlaybackResumeStage.NONE,
            VideoForwardingHelper.decideResumeAction(isPlaying = true, resumeAttemptsSoFar = 0),
        )
        assertEquals(
            VideoForwardingHelper.PlaybackResumeStage.TARGETED_PLAY,
            VideoForwardingHelper.decideResumeAction(isPlaying = false, resumeAttemptsSoFar = 0),
        )
        assertEquals(
            VideoForwardingHelper.PlaybackResumeStage.ESCALATED_MEDIA_KEY,
            VideoForwardingHelper.decideResumeAction(isPlaying = false, resumeAttemptsSoFar = 1),
        )
        assertEquals(
            VideoForwardingHelper.PlaybackResumeStage.NONE,
            VideoForwardingHelper.decideResumeAction(isPlaying = false, resumeAttemptsSoFar = 2),
        )
        assertEquals(
            VideoForwardingHelper.PlaybackResumeStage.ESCALATED_MEDIA_KEY,
            VideoForwardingHelper.decideResumeAction(
                isPlaying = false,
                resumeAttemptsSoFar = 2,
                allowThirdAttempt = true,
            ),
        )
    }

    @Test
    fun forwardRecentVideo45s_defaultsTrueAndPersistsToggle() = runBlocking {
        val context: Context = ApplicationProvider.getApplicationContext()
        val prefs = PreferencesRepository(context)
        prefs.clearAllForFactoryReset()

        assertTrue(prefs.forwardRecentVideo45s.first())
        prefs.setForwardRecentVideo45s(false)
        assertFalse(prefs.forwardRecentVideo45s.first())
        prefs.setForwardRecentVideo45s(true)
        assertTrue(prefs.forwardRecentVideo45s.first())
    }

    @Test
    fun recentPausedVideo45s_selectsWithinWindowAndResumesOnlyWhenToggleEnabled() {
        val recentWithinWindow = VideoForwardingHelper.VideoForwardCandidate(
            capturedAtElapsedMs = 50_000L,
            isMusicActive = false,
            hasMovieAudio = false,
            playingSessionPackages = emptyList(),
            foregroundPhonePackage = "com.portalpad.app",
            pipPackages = emptyList(),
            recentlyPlayedPackage = "org.videolan.vlc",
            recentlyPlayedElapsedMs = 15_000L, // 35s ago -> within 45s window
            recentlyPlayedWasPip = false,
            recentlyPlayedMovieAudio = true,
        )

        // Toggle OFF -> never forwards paused video
        assertFalse(
            VideoForwardingHelper.hasActiveOrRecentCandidate(
                candidate = recentWithinWindow,
                allowRecentPaused = false,
                nowElapsedMs = 50_000L,
            ),
        )
        assertNull(
            VideoForwardingHelper.selectVideoTargetPackage(
                snap = recentWithinWindow,
                sessionPackages = emptyList(),
                livePipTasks = emptyList(),
                phoneTasks = listOf(RunningTask(7, "org.videolan.vlc", null, 0)),
                externalTasks = emptyList(),
                allowRecentPaused = false,
                nowElapsedMs = 50_000L,
            ),
        )

        // Toggle ON -> selects recent paused video with resumePausedPlayback=true
        assertTrue(
            VideoForwardingHelper.hasActiveOrRecentCandidate(
                candidate = recentWithinWindow,
                allowRecentPaused = true,
                nowElapsedMs = 50_000L,
            ),
        )
        assertEquals(
            VideoForwardingHelper.VideoTargetChoice(
                packageName = "org.videolan.vlc",
                fromPip = false,
                resumePausedPlayback = true,
            ),
            VideoForwardingHelper.selectVideoTargetPackage(
                snap = recentWithinWindow,
                sessionPackages = emptyList(),
                livePipTasks = emptyList(),
                phoneTasks = emptyList(), // even if user left/closed app
                externalTasks = emptyList(),
                allowRecentPaused = true,
                nowElapsedMs = 50_000L,
            ),
        )

        // Beyond 45 seconds (46s ago) -> expired
        assertFalse(
            VideoForwardingHelper.hasActiveOrRecentCandidate(
                candidate = recentWithinWindow,
                allowRecentPaused = true,
                nowElapsedMs = 61_000L,
            ),
        )
        assertNull(
            VideoForwardingHelper.selectVideoTargetPackage(
                snap = recentWithinWindow,
                sessionPackages = emptyList(),
                livePipTasks = emptyList(),
                phoneTasks = emptyList(),
                externalTasks = emptyList(),
                allowRecentPaused = true,
                nowElapsedMs = 61_000L,
            ),
        )

        // Active playback always beats recently paused playback
        val activeChoice = VideoForwardingHelper.selectVideoTargetPackage(
            snap = recentWithinWindow.copy(
                isMusicActive = true,
                playingSessionPackages = listOf("com.netflix.mediaclient"),
            ),
            sessionPackages = listOf("com.netflix.mediaclient"),
            livePipTasks = emptyList(),
            phoneTasks = emptyList(),
            externalTasks = emptyList(),
            allowRecentPaused = true,
            nowElapsedMs = 50_000L,
        )
        assertEquals(
            VideoForwardingHelper.VideoTargetChoice(
                packageName = "com.netflix.mediaclient",
                fromPip = false,
                resumePausedPlayback = false,
            ),
            activeChoice,
        )

        // Audio-only package without movie audio is excluded
        val spotifyRecent = recentWithinWindow.copy(
            recentlyPlayedPackage = "com.spotify.music",
            recentlyPlayedMovieAudio = false,
        )
        assertNull(
            VideoForwardingHelper.selectVideoTargetPackage(
                snap = spotifyRecent,
                sessionPackages = emptyList(),
                livePipTasks = emptyList(),
                phoneTasks = emptyList(),
                externalTasks = emptyList(),
                allowRecentPaused = true,
                nowElapsedMs = 50_000L,
            ),
        )
    }

    @Test
    fun parseRecentPausedPackagesFromDumpsys_filtersWindowAudioOnlyAndOwnPackage() {
        val now = 100_000L
        val dump = """
            MEDIA SESSION SERVICE (dumpsys media_session)
            User Records:
              YouTube package=com.google.android.youtube
                state=PlaybackState {state=PAUSED(2), position=34000, updated=82000}
              StaleApp package=org.videolan.vlc
                state=PlaybackState {state=STOPPED(1), position=12000, updated=40000}
              Spotify package=com.spotify.music
                state=PlaybackState {state=PAUSED(2), position=55000, updated=95000}
              Own package=com.portalpad.app
                state=PlaybackState {state=PAUSED(2), position=1000, updated=99000}
              NoTimestampBrowser package=com.android.chrome
                state=PlaybackState {state=PAUSED(2), position=9000}
        """.trimIndent()

        val parsed = VideoForwardingHelper.parseRecentPausedPackagesFromDumpsys(
            dump = dump,
            ownPackageName = "com.portalpad.app",
            nowElapsedMs = now,
        )
        assertEquals(
            listOf("com.google.android.youtube", "com.android.chrome"),
            parsed.map { it.packageName },
        )
        assertEquals(82_000L, parsed.first().lastActiveElapsedMs)
    }

    @Test
    fun mergeOrSelectCandidate_preservesRecentlyPlayedAcrossPreStartTransition() {
        val preStart = VideoForwardingHelper.VideoForwardCandidate(
            capturedAtElapsedMs = 20_000L,
            isMusicActive = false,
            hasMovieAudio = false,
            playingSessionPackages = emptyList(),
            foregroundPhonePackage = "com.google.android.youtube",
            pipPackages = emptyList(),
            fromPreStartHook = true,
            recentlyPlayedPackage = "com.google.android.youtube",
            recentlyPlayedElapsedMs = 15_000L,
            recentlyPlayedWasPip = false,
            recentlyPlayedMovieAudio = true,
        )
        val merged = VideoForwardingHelper.mergeOrSelectCandidate(
            existing = preStart,
            fresh = VideoForwardingHelper.VideoForwardCandidate(
                capturedAtElapsedMs = 21_000L,
                isMusicActive = false,
                hasMovieAudio = false,
                playingSessionPackages = emptyList(),
                foregroundPhonePackage = "com.portalpad.app",
            ),
            nowElapsedMs = 21_000L,
        )
        assertNotNull(merged)
        assertEquals("com.google.android.youtube", merged?.recentlyPlayedPackage)
        assertEquals(15_000L, merged?.recentlyPlayedElapsedMs)
    }

    @Test
    fun portraitDensityDpi_usesShortEdgeRegardlessOfLandscapeConnection() {
        val portraitDpi = PinnedDensityActivity.computePortraitDensityDpi(1080, 2400)
        val landscapeDpi = PinnedDensityActivity.computePortraitDensityDpi(2400, 1080)
        assertNotNull(portraitDpi)
        assertEquals(portraitDpi, landscapeDpi)
        assertEquals(((1080f / 411f) * 160f).toInt(), portraitDpi)

        assertNull(PinnedDensityActivity.computePortraitDensityDpi(240, 240))
    }

    @Test
    fun applyPinnedMetricsToConfiguration_syncsScreenDpTo411OnPixelDimensions() {
        val wideSystemConfig = android.content.res.Configuration().apply {
            densityDpi = 480
            fontScale = 1.3f
            screenWidthDp = 527
            screenHeightDp = 1173
            smallestScreenWidthDp = 527
        }

        val portrait = PinnedDensityActivity.applyPinnedMetricsToConfiguration(
            baseConfig = wideSystemConfig,
            widthPx = 1344,
            heightPx = 2992,
        )!!
        assertEquals(523, portrait.densityDpi)
        assertEquals(1.0f, portrait.fontScale, 0.0001f)
        assertEquals(411, portrait.screenWidthDp)
        assertEquals(915, portrait.screenHeightDp)
        assertEquals(411, portrait.smallestScreenWidthDp)

        val landscape = PinnedDensityActivity.applyPinnedMetricsToConfiguration(
            baseConfig = wideSystemConfig,
            widthPx = 2992,
            heightPx = 1344,
        )!!
        assertEquals(523, landscape.densityDpi)
        assertEquals(915, landscape.screenWidthDp)
        assertEquals(411, landscape.screenHeightDp)
        assertEquals(411, landscape.smallestScreenWidthDp)
    }

    @Test
    fun theaterFullscreenFix_detectsHalfWindowShiftedAndOversizedBounds() {
        assertFalse(
            VideoForwardingHelper.needsTheaterFullscreenFix(
                bounds = WindowBounds(0, 0, 1920, 1080),
                displayW = 1920,
                displayH = 1080,
            ),
        )
        assertFalse(
            VideoForwardingHelper.needsTheaterFullscreenFix(
                bounds = null,
                displayW = 1920,
                displayH = 1080,
            ),
        )
        // Left-half window ("split image in half window where only left half is visible")
        assertTrue(
            VideoForwardingHelper.needsTheaterFullscreenFix(
                bounds = WindowBounds(0, 0, 960, 1080),
                displayW = 1920,
                displayH = 1080,
            ),
        )
        assertTrue(
            VideoForwardingHelper.needsTheaterFullscreenFix(
                bounds = WindowBounds(0, 0, 1080, 1080),
                displayW = 1920,
                displayH = 1080,
            ),
        )
        // Phone landscape bounds oversized past 1920px display edge
        assertTrue(
            VideoForwardingHelper.needsTheaterFullscreenFix(
                bounds = WindowBounds(0, 0, 2400, 1080),
                displayW = 1920,
                displayH = 1080,
            ),
        )
        // Shifted window
        assertTrue(
            VideoForwardingHelper.needsTheaterFullscreenFix(
                bounds = WindowBounds(40, 0, 1920, 1080),
                displayW = 1920,
                displayH = 1080,
            ),
        )
    }

    @Test
    fun shouldResizeMovedTheaterTaskInPlace_handlesClippedOrUnconfirmedLandscapeMigrations() {
        // Clipped `am stack list` bounds -> resize in place (never close/relaunch)
        assertTrue(
            VideoForwardingHelper.shouldResizeMovedTheaterTaskInPlace(
                phonePreMoveBounds = WindowBounds(0, 0, 2400, 1080),
                movedTaskBounds = WindowBounds(0, 0, 960, 1080),
                a11yWindowBounds = null,
                displayW = 1920,
                displayH = 1080,
                setFullscreenOk = false,
            ),
        )
        // Missing task bounds, but accessibility window sees left-half window -> resize in place
        assertTrue(
            VideoForwardingHelper.shouldResizeMovedTheaterTaskInPlace(
                phonePreMoveBounds = WindowBounds(0, 0, 2400, 1080),
                movedTaskBounds = null,
                a11yWindowBounds = WindowBounds(0, 0, 960, 1080),
                displayW = 1920,
                displayH = 1080,
                setFullscreenOk = true,
            ),
        )
        // Both live bounds unavailable and phone pre-move bounds were landscape 2400x1080 -> resize in place
        assertTrue(
            VideoForwardingHelper.shouldResizeMovedTheaterTaskInPlace(
                phonePreMoveBounds = WindowBounds(0, 0, 2400, 1080),
                movedTaskBounds = null,
                a11yWindowBounds = null,
                displayW = 1920,
                displayH = 1080,
                setFullscreenOk = false,
            ),
        )
        // Clean full external bounds -> no resize needed
        assertFalse(
            VideoForwardingHelper.shouldResizeMovedTheaterTaskInPlace(
                phonePreMoveBounds = WindowBounds(0, 0, 2400, 1080),
                movedTaskBounds = WindowBounds(0, 0, 1920, 1080),
                a11yWindowBounds = WindowBounds(0, 0, 1920, 1080),
                displayW = 1920,
                displayH = 1080,
                setFullscreenOk = true,
            ),
        )
    }

    @Test
    fun theaterSurfaceRefresh_coversClippedOrHiddenExternalTasksInTheaterModeWithoutDestructiveBounce() {
        // A clean native ExtLaunch / ActivityOptions move does NOT trigger a backdrop bounce
        assertFalse(
            VideoForwardingHelper.shouldRefreshSurfaceOnTheaterMove(
                forceFullscreenWindow = true,
                movedFromPhoneDisplay = true,
            ),
        )
        assertTrue(
            VideoForwardingHelper.shouldRefreshSurfaceOnTheaterMove(
                forceFullscreenWindow = true,
                movedFromPhoneDisplay = false,
                taskBoundsNeedFix = true,
            ),
        )
        assertTrue(
            VideoForwardingHelper.shouldRefreshSurfaceOnTheaterMove(
                forceFullscreenWindow = true,
                movedFromPhoneDisplay = false,
                a11yBoundsNeedFix = true,
            ),
        )
        assertTrue(
            VideoForwardingHelper.shouldRefreshSurfaceOnTheaterMove(
                forceFullscreenWindow = true,
                movedFromPhoneDisplay = false,
                taskInvisible = true,
            ),
        )
        assertTrue(
            VideoForwardingHelper.shouldRefreshSurfaceOnTheaterMove(
                forceFullscreenWindow = true,
                movedFromPhoneDisplay = false,
                fromPip = true,
            ),
        )
        assertFalse(
            VideoForwardingHelper.shouldRefreshSurfaceOnTheaterMove(
                forceFullscreenWindow = false, // Desktop freeform mode
                movedFromPhoneDisplay = true,
                taskBoundsNeedFix = true,
            ),
        )
        assertFalse(
            VideoForwardingHelper.shouldRefreshSurfaceOnTheaterMove(
                forceFullscreenWindow = true,
                movedFromPhoneDisplay = false, // Already clean, visible, full-bounds on external display
            ),
        )
    }

    @Test
    fun sanitizeLaunchIntentFlags_stripsResetAndClearFlagsPreservingNewTask() {
        val dirtyFlags =
            android.content.Intent.FLAG_ACTIVITY_NEW_TASK or
                android.content.Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED or
                android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP or
                android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK or
                android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP

        val cleanFlags = VideoForwardingHelper.sanitizeLaunchIntentFlags(dirtyFlags)

        assertTrue((cleanFlags and android.content.Intent.FLAG_ACTIVITY_NEW_TASK) != 0)
        assertTrue((cleanFlags and android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP) != 0)
        assertEquals(0, cleanFlags and android.content.Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        assertEquals(0, cleanFlags and android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP)
        assertEquals(0, cleanFlags and android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK)
    }

    @Test
    fun buildCleanLaunchIntent_usesLauncherIntentWithoutResetFlagsAndFallsBackToComponent() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val pm = context.packageManager
        val shadowPm = org.robolectric.Shadows.shadowOf(pm)

        val pkg = "org.videolan.vlc"
        val launcherComp = android.content.ComponentName(pkg, "org.videolan.vlc.StartActivity")
        shadowPm.addActivityIfNotPresent(launcherComp)
        shadowPm.addIntentFilterForActivity(
            launcherComp,
            android.content.IntentFilter(android.content.Intent.ACTION_MAIN).apply {
                addCategory(android.content.Intent.CATEGORY_LAUNCHER)
            },
        )

        val builtFromPm = VideoForwardingHelper.buildCleanLaunchIntent(
            packageManager = pm,
            packageName = pkg,
            fallbackComponent = "$pkg/.FallbackPlayerActivity",
        )
        assertNotNull(builtFromPm)
        assertEquals(launcherComp, builtFromPm?.component)
        assertTrue((builtFromPm!!.flags and android.content.Intent.FLAG_ACTIVITY_NEW_TASK) != 0)
        assertEquals(0, builtFromPm.flags and android.content.Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        assertEquals(0, builtFromPm.flags and android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP)
        assertEquals(0, builtFromPm.flags and android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK)

        // When getLaunchIntentForPackage returns null, falls back cleanly to fallbackComponent
        val missingPkg = "com.example.streamapp"
        val fallbackBuilt = VideoForwardingHelper.buildCleanLaunchIntent(
            packageManager = pm,
            packageName = missingPkg,
            fallbackComponent = "$missingPkg/.PlayerActivity",
        )
        assertNotNull(fallbackBuilt)
        assertEquals(android.content.Intent.ACTION_MAIN, fallbackBuilt?.action)
        assertEquals(
            android.content.ComponentName(missingPkg, "$missingPkg.PlayerActivity"),
            fallbackBuilt?.component,
        )
        assertTrue((fallbackBuilt!!.flags and android.content.Intent.FLAG_ACTIVITY_NEW_TASK) != 0)
        assertEquals(0, fallbackBuilt.flags and android.content.Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
    }

    @Test
    fun buildTheaterBringToFrontShellCommand_usesLauncherResumeWithoutResetFlag() {
        val cmd = VideoForwardingHelper.buildTheaterBringToFrontShellCommand(
            displayId = 7,
            component = "com.google.android.youtube/.Home",
        )
        assertTrue(cmd.contains("--display 7"))
        assertTrue(cmd.contains("--windowingMode 1"))
        assertTrue(cmd.contains("-a android.intent.action.MAIN"))
        assertTrue(cmd.contains("-c android.intent.category.LAUNCHER"))
        assertTrue(cmd.contains("-n 'com.google.android.youtube/.Home'"))
        assertFalse(cmd.contains("0x10200000"))
        assertFalse(cmd.contains("RESET_TASK_IF_NEEDED"))
    }

    @Test
    fun findFallbackPhoneTask_matchesPhoneAndUnspecifiedTasksAndSkipsExternalDisplays() {
        val externalTask = RunningTask(
            taskId = 101,
            packageName = "com.google.android.youtube",
            topActivity = null,
            displayId = 7,
        )
        val phoneTask = RunningTask(
            taskId = 202,
            packageName = "com.google.android.youtube",
            topActivity = null,
            displayId = 0,
        )
        val oemUnspecifiedTask = RunningTask(
            taskId = 303,
            packageName = "org.videolan.vlc",
            topActivity = null,
            displayId = -1,
        )

        val matchedPhone = VideoForwardingHelper.findFallbackPhoneTask(
            allTasks = listOf(externalTask, phoneTask),
            targetPkg = "com.google.android.youtube",
            externalDisplayIds = setOf(7),
        )
        assertEquals(202, matchedPhone?.taskId)

        val matchedUnspecified = VideoForwardingHelper.findFallbackPhoneTask(
            allTasks = listOf(externalTask, oemUnspecifiedTask),
            targetPkg = "org.videolan.vlc",
            externalDisplayIds = setOf(7),
        )
        assertEquals(303, matchedUnspecified?.taskId)

        val noneWhenOnlyExternal = VideoForwardingHelper.findFallbackPhoneTask(
            allTasks = listOf(externalTask),
            targetPkg = "com.google.android.youtube",
            externalDisplayIds = setOf(7),
        )
        assertNull(noneWhenOnlyExternal)
    }
}
