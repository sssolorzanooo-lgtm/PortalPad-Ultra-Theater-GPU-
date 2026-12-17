package com.portalpad.app.service

import android.graphics.Rect
import com.portalpad.app.data.RunningTask
import kotlin.math.roundToInt

/**
 * Pure decision, parsing, windowing, and player-UI-inspection logic for
 * "Forward playing video on connect". Keeping this separate from
 * [PortalPadForegroundService] makes the rules deterministic and fast to test.
 */
object VideoForwardingHelper {

    const val CANDIDATE_MAX_AGE_MS = 12_000L
    const val PRE_START_PROTECT_MS = 5_000L
    const val RECENT_PLAYBACK_WINDOW_MS = 45_000L

    data class VideoForwardCandidate(
        val capturedAtElapsedMs: Long,
        val isMusicActive: Boolean,
        val hasMovieAudio: Boolean,
        val playingSessionPackages: List<String>,
        val foregroundPhonePackage: String?,
        val pipPackages: List<String> = emptyList(),
        val fromPreStartHook: Boolean = false,
        val recentlyPlayedPackage: String? = null,
        val recentlyPlayedElapsedMs: Long = 0L,
        val recentlyPlayedWasPip: Boolean = false,
        val recentlyPlayedMovieAudio: Boolean = false,
    )

    data class RecentPlaybackRecord(
        val packageName: String,
        val lastActiveElapsedMs: Long,
        val isMovieAudio: Boolean = false,
        val wasPip: Boolean = false,
    )

    data class VideoForwardResult(
        val packageName: String,
        val fromPip: Boolean,
        val resumePausedPlayback: Boolean = false,
    )

    data class VideoTargetChoice(
        val packageName: String,
        val fromPip: Boolean,
        val resumePausedPlayback: Boolean = false,
    )

    enum class PlaybackResumeStage {
        NONE,
        TARGETED_PLAY,
        ESCALATED_MEDIA_KEY,
    }

    data class PlayerNodeSnapshot(
        val nodeIndex: Int,
        val viewId: String?,
        val text: String?,
        val contentDescription: String?,
        val className: String?,
        val bounds: Rect,
        val clickable: Boolean,
        val visibleToUser: Boolean,
    )

    sealed class PlayerFullscreenScan {
        data object AlreadyFullscreen : PlayerFullscreenScan()
        data class ClickEnterNode(val nodeIndex: Int, val bounds: Rect) : PlayerFullscreenScan()
        data class RevealControlsTap(val x: Float, val y: Float) : PlayerFullscreenScan()
        data object NotFound : PlayerFullscreenScan()
    }

    enum class PlayerFullscreenAttempt {
        ALREADY_FULLSCREEN,
        CLICKED_FULLSCREEN,
        TAPPED_TO_REVEAL,
        NOT_FOUND,
    }

    val AUDIO_ONLY_PACKAGES = setOf(
        "com.spotify.music",
        "com.google.android.apps.youtube.music",
        "com.apple.android.music",
        "com.amazon.mp3",
        "com.aspiro.tidal",
        "com.pandora.android",
        "com.soundcloud.android",
        "au.com.shiftyjelly.pocketcasts",
        "com.audible.application",
        "com.deezer.android.app",
        "com.sec.android.app.music",
        "com.miui.player",
        "com.bambuna.podcastaddict",
        "com.google.android.apps.podcasts",
        "tunein.player",
        "com.sirius",
    )

    val KNOWN_VIDEO_OR_BROWSER_PREFIXES = listOf(
        "com.google.android.youtube",
        "com.netflix.mediaclient",
        "com.amazon.avod",
        "com.disney.disneyplus",
        "com.hulu.plus",
        "com.hbo.hbonow",
        "com.wbd.stream",
        "com.cbs.app",
        "com.peacocktv",
        "com.plexapp.android",
        "org.jellyfin",
        "tv.twitch.android",
        "org.videolan.vlc",
        "com.mxtech.videoplayer",
        "org.xbmc.kodi",
        "com.teamsmart.videomanager.tv",
        "com.liskovsoft.smarttubetv",
        "org.schabi.newpipe",
        "com.stremio",
        "com.zhiliaoapp.musically",
        "com.ss.android.ugc.trill",
        "com.vimeo.android.videoapp",
        "com.crunchyroll",
        "com.tubitv",
        "tv.pluto.android",
        "com.android.chrome",
        "com.chrome.",
        "org.mozilla.firefox",
        "com.brave.browser",
        "com.sec.android.app.sbrowser",
        "com.microsoft.emmx",
        "com.opera.browser",
    )

    private val DUMPSYS_PKG_REGEX = Regex("""\b(?:package|packageName)=([a-zA-Z0-9_.]+)""")
    private val DUMPSYS_PLAYING_STATE_REGEX = Regex(
        """\bstate\s*=\s*(?:PLAYING|BUFFERING|3|6)(?:\b|[(),])""",
        RegexOption.IGNORE_CASE,
    )
    private val DUMPSYS_PAUSED_OR_STOPPED_STATE_REGEX = Regex(
        """\bstate\s*=\s*(?:PAUSED|STOPPED|1|2)(?:\b|[(),])""",
        RegexOption.IGNORE_CASE,
    )
    private val DUMPSYS_POSITION_REGEX = Regex("""\bposition\s*=\s*(\d+)""")
    private val DUMPSYS_UPDATED_MS_REGEX = Regex("""\b(?:updated|updateTime)\s*=\s*(\d+)""")

    fun isExcludedSystemPackage(pkg: String): Boolean =
        pkg.startsWith("com.portalpad") ||
            pkg.contains("launcher", ignoreCase = true) ||
            pkg.contains("nexuslauncher", ignoreCase = true) ||
            pkg == "com.android.systemui" ||
            pkg == "com.android.settings"

    fun isEligibleVideoPackage(pkg: String, hasMovieAudio: Boolean): Boolean =
        !isExcludedSystemPackage(pkg) &&
            (hasMovieAudio || pkg !in AUDIO_ONLY_PACKAGES)

    /**
     * Strictly true when active playback signals are observed right now.
     */
    fun hasActivePlaybackSignals(
        isMusicActive: Boolean,
        hasMovieAudio: Boolean,
        playingSessionPackages: List<String>,
    ): Boolean = playingSessionPackages.isNotEmpty() || isMusicActive || hasMovieAudio

    fun hasActiveOrRecentCandidate(
        candidate: VideoForwardCandidate,
        allowRecentPaused: Boolean,
        nowElapsedMs: Long = candidate.capturedAtElapsedMs,
    ): Boolean {
        if (hasActivePlaybackSignals(
                isMusicActive = candidate.isMusicActive,
                hasMovieAudio = candidate.hasMovieAudio,
                playingSessionPackages = candidate.playingSessionPackages,
            )
        ) {
            return true
        }
        if (!allowRecentPaused) return false
        val pkg = candidate.recentlyPlayedPackage ?: return false
        if (!isEligibleVideoPackage(pkg, candidate.recentlyPlayedMovieAudio)) return false
        return candidate.recentlyPlayedElapsedMs > 0L &&
            (nowElapsedMs - candidate.recentlyPlayedElapsedMs) in 0L..RECENT_PLAYBACK_WINDOW_MS
    }

    /**
     * Retain a fresh pre-Start-Service active (or eligible recent) snapshot if focus/overlay
     * disruption changes state milliseconds before service startup or VD attach finishes.
     */
    fun mergeOrSelectCandidate(
        existing: VideoForwardCandidate?,
        fresh: VideoForwardCandidate?,
        nowElapsedMs: Long,
    ): VideoForwardCandidate? {
        if (fresh != null) {
            if (existing == null || existing.fromPreStartHook.not()) return fresh
            val withinWindow = nowElapsedMs - existing.capturedAtElapsedMs in 0L..PRE_START_PROTECT_MS
            if (!withinWindow) return fresh

            val mergedSessions = (fresh.playingSessionPackages + existing.playingSessionPackages).distinct()
            val mergedPip = (fresh.pipPackages + existing.pipPackages).distinct()
            val keepExistingRecent = fresh.recentlyPlayedPackage == null ||
                existing.recentlyPlayedElapsedMs > fresh.recentlyPlayedElapsedMs
            val recentPkg = if (keepExistingRecent) existing.recentlyPlayedPackage else fresh.recentlyPlayedPackage
            val recentTs = if (keepExistingRecent) existing.recentlyPlayedElapsedMs else fresh.recentlyPlayedElapsedMs
            val recentPip = if (keepExistingRecent) existing.recentlyPlayedWasPip else fresh.recentlyPlayedWasPip
            val recentMovie = if (keepExistingRecent) existing.recentlyPlayedMovieAudio else fresh.recentlyPlayedMovieAudio
            return fresh.copy(
                playingSessionPackages = mergedSessions,
                pipPackages = mergedPip,
                isMusicActive = fresh.isMusicActive || existing.isMusicActive,
                hasMovieAudio = fresh.hasMovieAudio || existing.hasMovieAudio,
                foregroundPhonePackage = fresh.foregroundPhonePackage ?: existing.foregroundPhonePackage,
                recentlyPlayedPackage = recentPkg,
                recentlyPlayedElapsedMs = recentTs,
                recentlyPlayedWasPip = recentPip,
                recentlyPlayedMovieAudio = recentMovie,
            )
        }
        if (existing != null &&
            existing.fromPreStartHook &&
            nowElapsedMs - existing.capturedAtElapsedMs in 0L..PRE_START_PROTECT_MS
        ) {
            return existing
        }
        return null
    }

    /**
     * Parse `dumpsys media_session` output across Android 11-16 and OEM formats
     * (handles `package=` / `packageName=` and `state=PLAYING` / `state=BUFFERING` /
     * `state=3` / `state=6` with section-header resets).
     */
    fun parsePlayingPackagesFromDumpsys(dump: String, ownPackageName: String): List<String> {
        if (dump.isBlank()) return emptyList()
        val found = linkedSetOf<String>()
        var currentPkg: String? = null
        for (rawLine in dump.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty() ||
                line.startsWith("User Records", ignoreCase = true) ||
                line.startsWith("Sessions Stack", ignoreCase = true) ||
                line.startsWith("MediaSessionService", ignoreCase = true)
            ) {
                currentPkg = null
                continue
            }
            val pkgMatch = DUMPSYS_PKG_REGEX.find(line)
            if (pkgMatch != null) {
                currentPkg = pkgMatch.groupValues[1]
            }
            val pkg = currentPkg ?: continue
            if (DUMPSYS_PLAYING_STATE_REGEX.containsMatchIn(line)) {
                if (pkg != ownPackageName) found += pkg
            }
        }
        return found.toList()
    }

    /**
     * Parse paused/stopped sessions from `dumpsys media_session` that were updated
     * within [maxAgeMs] (using `updated=` / `updateTime=` when present, or paused with
     * positive playback position matching an active/live phone task).
     */
    fun parseRecentPausedPackagesFromDumpsys(
        dump: String,
        ownPackageName: String,
        nowElapsedMs: Long,
        maxAgeMs: Long = RECENT_PLAYBACK_WINDOW_MS,
    ): List<RecentPlaybackRecord> {
        if (dump.isBlank()) return emptyList()
        val found = linkedMapOf<String, RecentPlaybackRecord>()
        var currentPkg: String? = null
        for (rawLine in dump.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty() ||
                line.startsWith("User Records", ignoreCase = true) ||
                line.startsWith("Sessions Stack", ignoreCase = true) ||
                line.startsWith("MediaSessionService", ignoreCase = true)
            ) {
                currentPkg = null
                continue
            }
            val pkgMatch = DUMPSYS_PKG_REGEX.find(line)
            if (pkgMatch != null) {
                currentPkg = pkgMatch.groupValues[1]
            }
            val pkg = currentPkg ?: continue
            if (pkg == ownPackageName || !isEligibleVideoPackage(pkg, hasMovieAudio = false)) continue
            if (DUMPSYS_PAUSED_OR_STOPPED_STATE_REGEX.containsMatchIn(line)) {
                val updated = DUMPSYS_UPDATED_MS_REGEX.find(line)?.groupValues?.get(1)?.toLongOrNull()
                val position = DUMPSYS_POSITION_REGEX.find(line)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
                val withinWindow = updated != null && (nowElapsedMs - updated) in 0L..maxAgeMs
                if (withinWindow) {
                    val prev = found[pkg]
                    if (prev == null || updated!! > prev.lastActiveElapsedMs) {
                        found[pkg] = RecentPlaybackRecord(
                            packageName = pkg,
                            lastActiveElapsedMs = updated!!,
                        )
                    }
                } else if (updated == null && position > 0L && !found.containsKey(pkg)) {
                    // Some OEMs omit updated timestamp on `dumpsys media_session` lines;
                    // record with synthetic bounded recency so caller can still match live tasks if needed.
                    found[pkg] = RecentPlaybackRecord(
                        packageName = pkg,
                        lastActiveElapsedMs = nowElapsedMs - (maxAgeMs / 2),
                    )
                }
            }
        }
        return found.values.sortedByDescending { it.lastActiveElapsedMs }
    }

    /**
     * Decide which actively playing video package (or, when [allowRecentPaused] is true,
     * which video played within [RECENT_PLAYBACK_WINDOW_MS]) should be forwarded onto the
     * external display. Active playback always takes priority over recently paused media.
     */
    fun selectVideoTargetPackage(
        snap: VideoForwardCandidate,
        sessionPackages: List<String>,
        livePipTasks: List<RunningTask>,
        phoneTasks: List<RunningTask>,
        externalTasks: List<RunningTask>,
        allowRecentPaused: Boolean = false,
        dumpsysRecentRecords: List<RecentPlaybackRecord> = emptyList(),
        nowElapsedMs: Long = snap.capturedAtElapsedMs,
    ): VideoTargetChoice? {
        val eligibleSessions = sessionPackages.filter { pkg ->
            isEligibleVideoPackage(pkg, snap.hasMovieAudio)
        }.distinct()

        val allPipPackages = (snap.pipPackages + livePipTasks.map { it.packageName })
            .filter { !isExcludedSystemPackage(it) && it !in AUDIO_ONLY_PACKAGES }
            .distinct()

        // 0) Priority 0: Live actively playing PiP video.
        val activePipPkg = when {
            allPipPackages.isEmpty() -> null
            eligibleSessions.isNotEmpty() -> allPipPackages.firstOrNull { it in eligibleSessions }
            snap.isMusicActive || snap.hasMovieAudio -> allPipPackages.first()
            else -> null
        }
        if (activePipPkg != null) {
            return VideoTargetChoice(
                packageName = activePipPkg,
                fromPip = true,
                resumePausedPlayback = false,
            )
        }

        // 1) Priority 1: Live actively playing MediaSession / foreground or background video/browser.
        val allTasks = phoneTasks + externalTasks
        val liveSessionPkg = eligibleSessions.firstOrNull { pkg ->
            pkg == snap.foregroundPhonePackage && allTasks.any { it.packageName == pkg }
        } ?: eligibleSessions.firstOrNull { pkg ->
            allTasks.any { it.packageName == pkg }
        } ?: eligibleSessions.firstOrNull()

        if (liveSessionPkg != null) {
            return VideoTargetChoice(
                packageName = liveSessionPkg,
                fromPip = false,
                resumePausedPlayback = false,
            )
        }

        // 2) Active audio fallback without Notification Access / stripped dumpsys.
        if (snap.isMusicActive || snap.hasMovieAudio) {
            val fgPkg = snap.foregroundPhonePackage
                ?.takeIf { !isExcludedSystemPackage(it) && it !in AUDIO_ONLY_PACKAGES }
                ?.takeIf { fg -> allTasks.any { it.packageName == fg } }
            if (fgPkg != null) {
                return VideoTargetChoice(packageName = fgPkg, fromPip = false, resumePausedPlayback = false)
            }
            val visibleVideoTask = allTasks.firstOrNull { rt ->
                !isExcludedSystemPackage(rt.packageName) &&
                    rt.packageName !in AUDIO_ONLY_PACKAGES && (
                    snap.hasMovieAudio ||
                        KNOWN_VIDEO_OR_BROWSER_PREFIXES.any { rt.packageName.startsWith(it) } ||
                        rt.packageName.contains("video", ignoreCase = true) ||
                        rt.packageName.contains("player", ignoreCase = true)
                    )
            }
            if (visibleVideoTask != null) {
                return VideoTargetChoice(
                    packageName = visibleVideoTask.packageName,
                    fromPip = false,
                    resumePausedPlayback = false,
                )
            }
        }

        // 3) Priority 2 (when enabled): Recent playback within the last 45 seconds, even if
        //    leaving the app to open PortalPad caused playback to pause or stop.
        if (allowRecentPaused) {
            val recentPkg = snap.recentlyPlayedPackage
            val recentWithinWindow = recentPkg != null &&
                isEligibleVideoPackage(recentPkg, snap.recentlyPlayedMovieAudio) &&
                snap.recentlyPlayedElapsedMs > 0L &&
                (nowElapsedMs - snap.recentlyPlayedElapsedMs) in 0L..RECENT_PLAYBACK_WINDOW_MS
            if (recentWithinWindow && recentPkg != null) {
                val recentIsPip = snap.recentlyPlayedWasPip || recentPkg in allPipPackages
                return VideoTargetChoice(
                    packageName = recentPkg,
                    fromPip = recentIsPip,
                    resumePausedPlayback = true,
                )
            }

            val dumpsysRecent = dumpsysRecentRecords.firstOrNull { rec ->
                isEligibleVideoPackage(rec.packageName, rec.isMovieAudio) &&
                    (nowElapsedMs - rec.lastActiveElapsedMs) in 0L..RECENT_PLAYBACK_WINDOW_MS
            }
            if (dumpsysRecent != null) {
                return VideoTargetChoice(
                    packageName = dumpsysRecent.packageName,
                    fromPip = dumpsysRecent.packageName in allPipPackages,
                    resumePausedPlayback = true,
                )
            }
        }

        return null
    }

    /**
     * Answer #3: Fullscreen window enforcement applies ONLY in Theater mode (`!desktopMode`).
     */
    fun shouldForceFullscreenWindow(desktopMode: Boolean): Boolean = !desktopMode

    /**
     * True if [bounds] appears clipped/pinned relative to the display size (needs
     * fullscreen relaunch in Theater mode or freeform unwrapping in Desktop mode).
     */
    fun isSmallOrPinnedBounds(bounds: com.portalpad.app.data.WindowBounds?, displayW: Int, displayH: Int): Boolean {
        if (bounds == null || displayW <= 1 || displayH <= 1) return false
        return bounds.width < (displayW * 0.72f).roundToInt() ||
            bounds.height < (displayH * 0.72f).roundToInt()
    }

    /**
     * True when [bounds] in Theater mode does NOT match the full [displayW] x [displayH]
     * canvas (e.g., half-screen/left-half clipped windows, shifted bounds, or oversized
     * phone-landscape bounds whose right/bottom extends past the external display).
     */
    fun needsTheaterFullscreenFix(
        bounds: com.portalpad.app.data.WindowBounds?,
        displayW: Int,
        displayH: Int,
    ): Boolean {
        if (bounds == null || displayW <= 10 || displayH <= 10) return false
        return bounds.left > 4 ||
            bounds.top > 4 ||
            bounds.right < displayW - 4 ||
            bounds.bottom < displayH - 4 ||
            bounds.right > displayW + 4 ||
            bounds.bottom > displayH + 4
    }

    /**
     * True when a task moved from display 0 to the external display in Theater mode
     * should have full-display bounds (`[0, 0, displayW, displayH]`) applied in place.
     * Live moved video tasks are never closed/cold-relaunched here so the active player
     * screen and playback state are always preserved.
     */
    fun shouldResizeMovedTheaterTaskInPlace(
        phonePreMoveBounds: com.portalpad.app.data.WindowBounds?,
        movedTaskBounds: com.portalpad.app.data.WindowBounds?,
        a11yWindowBounds: com.portalpad.app.data.WindowBounds?,
        displayW: Int,
        displayH: Int,
        setFullscreenOk: Boolean,
    ): Boolean {
        if (displayW <= 10 || displayH <= 10) return false
        if (needsTheaterFullscreenFix(movedTaskBounds, displayW, displayH)) return true
        if (needsTheaterFullscreenFix(a11yWindowBounds, displayW, displayH)) return true
        if (movedTaskBounds == null &&
            a11yWindowBounds == null &&
            (!setFullscreenOk || needsTheaterFullscreenFix(phonePreMoveBounds, displayW, displayH))
        ) {
            return true
        }
        return false
    }

    const val WINDOWING_MODE_FULLSCREEN = 1
    const val WINDOWING_MODE_FREEFORM = 5

    /**
     * Sanitize an app launch Intent like ExtLaunch so transferring an already-open
     * app onto an external display never resets its backstack or drops out of the
     * active video player (strips RESET_TASK_IF_NEEDED / CLEAR_TOP / CLEAR_TASK
     * while preserving FLAG_ACTIVITY_NEW_TASK).
     */
    fun sanitizeLaunchIntentFlags(flags: Int): Int {
        val stripped = flags and (
            android.content.Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED or
                android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP or
                android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK
            ).inv()
        return stripped or android.content.Intent.FLAG_ACTIVITY_NEW_TASK
    }

    /**
     * Build a clean ExtLaunch-style launch [android.content.Intent] for [packageName]
     * using [android.content.pm.PackageManager.getLaunchIntentForPackage] first and
     * falling back to [fallbackComponent] when needed.
     */
    fun buildCleanLaunchIntent(
        packageManager: android.content.pm.PackageManager,
        packageName: String,
        fallbackComponent: String? = null,
    ): android.content.Intent? {
        val base = runCatching { packageManager.getLaunchIntentForPackage(packageName) }.getOrNull()
            ?: fallbackComponent
                ?.takeIf { it.contains('/') }
                ?.let { comp ->
                    android.content.ComponentName.unflattenFromString(comp)?.let { cn ->
                        android.content.Intent(android.content.Intent.ACTION_MAIN)
                            .addCategory(android.content.Intent.CATEGORY_LAUNCHER)
                            .setComponent(cn)
                    }
                }
            ?: return null
        return android.content.Intent(base).apply {
            flags = sanitizeLaunchIntentFlags(flags)
        }
    }

    /**
     * True when a live Theater-mode task genuinely has wrong/clipped/invisible bounds
     * and needs an in-place fullscreen bounds adjustment (WITHOUT hiding behind
     * WallpaperActivity or sending a destructive ACTION_MAIN relaunch).
     *
     * Native `ActivityOptions.setLaunchDisplayId` / `startActivityFromRecents` transfers
     * already handle display reconfiguration atomically, so `movedFromPhoneDisplay` alone
     * must NOT trigger a backdrop bounce.
     */
    fun shouldRefreshSurfaceOnTheaterMove(
        forceFullscreenWindow: Boolean,
        movedFromPhoneDisplay: Boolean,
        taskBoundsNeedFix: Boolean = false,
        a11yBoundsNeedFix: Boolean = false,
        taskInvisible: Boolean = false,
        fromPip: Boolean = false,
    ): Boolean = forceFullscreenWindow && (
        taskBoundsNeedFix ||
            a11yBoundsNeedFix ||
            taskInvisible ||
            fromPip
        )

    /**
     * Build a non-destructive launcher resume command (`ACTION_MAIN` + `CATEGORY_LAUNCHER`
     * with `--windowingMode 1` and deliberately NO `FLAG_ACTIVITY_RESET_TASK_IF_NEEDED`)
     * for fallback-only cold launches.
     */
    fun buildTheaterBringToFrontShellCommand(displayId: Int, component: String): String =
        "am start --display $displayId --windowingMode 1 " +
            "-a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n '$component'"

    /**
     * Locate a live candidate task for [targetPkg] across unfiltered `am stack list` tasks
     * when display-0 filtering misses an OEM line lacking `displayId=0`, excluding known
     * external display IDs.
     */
    fun findFallbackPhoneTask(
        allTasks: List<RunningTask>,
        targetPkg: String,
        externalDisplayIds: Set<Int>,
    ): RunningTask? = allTasks.firstOrNull { rt ->
        rt.taskId > 0 &&
            rt.packageName.equals(targetPkg, ignoreCase = true) &&
            rt.displayId !in externalDisplayIds
    }

    /**
     * Choose the next recovery action in the multi-stage playback watchdog so we
     * never blindly fire global media key events alongside a transport play call.
     */
    fun decideResumeAction(
        isPlaying: Boolean,
        resumeAttemptsSoFar: Int,
        allowThirdAttempt: Boolean = false,
    ): PlaybackResumeStage {
        if (isPlaying) return PlaybackResumeStage.NONE
        return when (resumeAttemptsSoFar) {
            0 -> PlaybackResumeStage.TARGETED_PLAY
            1 -> PlaybackResumeStage.ESCALATED_MEDIA_KEY
            2 -> if (allowThirdAttempt) PlaybackResumeStage.ESCALATED_MEDIA_KEY else PlaybackResumeStage.NONE
            else -> PlaybackResumeStage.NONE
        }
    }

    /**
     * Inspect flattened window accessibility nodes for a forwarded PiP video app
     * (e.g., YouTube watch screen) and determine whether to click an explicit
     * Enter Fullscreen control, reveal auto-hidden player controls once, or abort
     * because the player is already fullscreen.
     */
    fun analyzePlayerFullscreenNodes(
        nodes: List<PlayerNodeSnapshot>,
        displayBounds: Rect,
        allowRevealTap: Boolean,
    ): PlayerFullscreenScan {
        if (nodes.isEmpty()) return PlayerFullscreenScan.NotFound

        val exitMatch = nodes.firstOrNull { n ->
            n.visibleToUser && isExplicitExitFullscreenNode(n)
        }
        if (exitMatch != null) return PlayerFullscreenScan.AlreadyFullscreen

        val enterMatch = nodes.firstOrNull { n ->
            n.visibleToUser &&
                n.bounds.width() > 0 && n.bounds.height() > 0 &&
                isExplicitEnterFullscreenNode(n)
        }
        if (enterMatch != null) {
            return PlayerFullscreenScan.ClickEnterNode(
                nodeIndex = enterMatch.nodeIndex,
                bounds = Rect(enterMatch.bounds),
            )
        }

        if (allowRevealTap && displayBounds.width() > 0 && displayBounds.height() > 0) {
            val playerSurface = findUpperPlayerSurfaceNode(nodes, displayBounds)
            if (playerSurface != null) {
                return PlayerFullscreenScan.RevealControlsTap(
                    x = playerSurface.bounds.exactCenterX(),
                    y = playerSurface.bounds.exactCenterY(),
                )
            }
        }
        return PlayerFullscreenScan.NotFound
    }

    internal fun isExplicitExitFullscreenNode(n: PlayerNodeSnapshot): Boolean {
        val desc = n.contentDescription?.trim().orEmpty().lowercase()
        val text = n.text?.trim().orEmpty().lowercase()
        val combined = "$desc $text".trim()
        if (combined.contains("exit fullscreen") ||
            combined.contains("exit full screen") ||
            combined.contains("leave fullscreen") ||
            combined.contains("leave full screen")
        ) {
            return true
        }
        val vid = n.viewId?.lowercase().orEmpty()
        return vid.contains("fullscreen") &&
            (combined.contains("exit") || combined.contains("collapse") || combined.contains("minimize"))
    }

    internal fun isExplicitEnterFullscreenNode(n: PlayerNodeSnapshot): Boolean {
        val desc = n.contentDescription?.trim().orEmpty().lowercase()
        val text = n.text?.trim().orEmpty().lowercase()
        val combined = "$desc $text".trim()
        if (combined.contains("exit") || combined.contains("collapse") || combined.contains("minimize")) {
            return false
        }
        if (combined == "fullscreen" ||
            combined == "full screen" ||
            combined.contains("enter fullscreen") ||
            combined.contains("enter full screen") ||
            combined.contains("watch in fullscreen") ||
            combined.contains("switch to full screen")
        ) {
            return true
        }
        val vid = n.viewId?.lowercase().orEmpty()
        return (vid.endsWith(":id/fullscreen_button") ||
            vid.endsWith(":id/player_fullscreen_button") ||
            vid.endsWith(":id/btn_fullscreen")) &&
            (n.clickable || combined.isBlank() || combined.contains("full"))
    }

    private fun findUpperPlayerSurfaceNode(
        nodes: List<PlayerNodeSnapshot>,
        displayBounds: Rect,
    ): PlayerNodeSnapshot? {
        val minW = (displayBounds.width() * 0.45f).roundToInt()
        val minH = (displayBounds.height() * 0.22f).roundToInt()
        val maxBottom = displayBounds.top + (displayBounds.height() * 0.72f).roundToInt()

        val idMatch = nodes.firstOrNull { n ->
            n.visibleToUser &&
                n.bounds.width() >= minW && n.bounds.height() >= minH &&
                n.bounds.top <= displayBounds.top + (displayBounds.height() * 0.25f).roundToInt() &&
                n.bounds.bottom <= maxBottom &&
                isKnownPlayerSurfaceId(n.viewId)
        }
        if (idMatch != null) return idMatch

        return nodes.firstOrNull { n ->
            n.visibleToUser && n.clickable &&
                n.bounds.width() >= minW && n.bounds.height() >= minH &&
                n.bounds.top <= displayBounds.top + (displayBounds.height() * 0.20f).roundToInt() &&
                n.bounds.bottom <= maxBottom
        }
    }

    private fun isKnownPlayerSurfaceId(viewId: String?): Boolean {
        val lower = viewId?.lowercase().orEmpty()
        return lower.contains("watch_player") ||
            lower.contains("player_view") ||
            lower.contains("player_fragment") ||
            lower.contains("video_surface") ||
            lower.contains("youtube_player")
    }
}
