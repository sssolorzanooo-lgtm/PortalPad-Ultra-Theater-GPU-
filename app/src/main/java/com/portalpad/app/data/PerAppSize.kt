package com.portalpad.app.data

import kotlinx.serialization.Serializable

const val MIN_PER_APP_ZOOM_PCT = 70
const val MAX_PER_APP_ZOOM_PCT = 100
const val DEFAULT_PER_APP_ZOOM_PCT = 92

/**
 * Single saved per-app external display zoom rule (`70%–100%`).
 */
@Serializable
data class PerAppSizeEntry(
    val packageName: String,
    val label: String = "",
    val zoomPct: Int = DEFAULT_PER_APP_ZOOM_PCT,
) {
    fun clamped(): PerAppSizeEntry = copy(
        packageName = packageName.trim(),
        label = label.trim(),
        zoomPct = zoomPct.coerceIn(MIN_PER_APP_ZOOM_PCT, MAX_PER_APP_ZOOM_PCT),
    )

    fun displayLabel(): String = label.ifBlank { packageName }
}

/**
 * Package-keyed map of per-app zoom overrides (`70%–100%`), persisted as JSON in
 * [PreferencesRepository] and automatically included in JSON backups.
 */
@Serializable
data class PerAppSizeConfig(
    val entries: Map<String, PerAppSizeEntry> = emptyMap(),
) {
    fun entryFor(packageName: String?): PerAppSizeEntry? {
        val norm = packageName?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return entries[norm]
            ?: entries.entries.firstOrNull { it.key.equals(norm, ignoreCase = true) }?.value
    }

    fun zoomFor(packageName: String?): Int? =
        entryFor(packageName)?.zoomPct?.coerceIn(MIN_PER_APP_ZOOM_PCT, MAX_PER_APP_ZOOM_PCT)

    fun contains(packageName: String?): Boolean = entryFor(packageName) != null

    fun withApp(
        packageName: String,
        label: String,
        zoomPct: Int = DEFAULT_PER_APP_ZOOM_PCT,
    ): PerAppSizeConfig {
        val norm = packageName.trim()
        if (norm.isEmpty()) return this
        val existingKey = entries.keys.firstOrNull { it.equals(norm, ignoreCase = true) } ?: norm
        val cleanEntry = PerAppSizeEntry(
            packageName = norm,
            label = label.ifBlank { norm },
            zoomPct = zoomPct.coerceIn(MIN_PER_APP_ZOOM_PCT, MAX_PER_APP_ZOOM_PCT),
        ).clamped()
        return copy(entries = entries + (existingKey to cleanEntry))
    }

    fun withZoom(packageName: String, zoomPct: Int): PerAppSizeConfig {
        val existing = entryFor(packageName) ?: return this
        val existingKey = entries.keys.firstOrNull { it.equals(existing.packageName, ignoreCase = true) }
            ?: existing.packageName
        val updated = existing.copy(
            zoomPct = zoomPct.coerceIn(MIN_PER_APP_ZOOM_PCT, MAX_PER_APP_ZOOM_PCT),
        )
        return copy(entries = entries + (existingKey to updated))
    }

    fun withoutApp(packageName: String): PerAppSizeConfig {
        val norm = packageName.trim()
        if (norm.isEmpty()) return this
        val filtered = entries.filterKeys { !it.equals(norm, ignoreCase = true) }
        return if (filtered.size == entries.size) this else copy(entries = filtered)
    }

    fun sortedEntries(): List<PerAppSizeEntry> = entries.values
        .map { it.clamped() }
        .sortedWith(
            compareBy<PerAppSizeEntry> { it.displayLabel().lowercase() }
                .thenBy { it.packageName.lowercase() },
        )
}

enum class ScaleReason {
    GLOBAL_DEFAULT,
    PER_APP_SAVED,
    FULLSCREEN_PLAYING_VIDEO,
}

sealed class DisplayTransformTarget {
    data class Theater(val config: TheaterModeConfig) : DisplayTransformTarget()
    data class SideMode(val scale: Float, val offsetX: Float, val offsetY: Float) : DisplayTransformTarget()
    data class Scaled(val scale: Float, val pct: Int, val reason: ScaleReason) : DisplayTransformTarget()
}

/**
 * Accessibility + window signals captured from the external display to determine
 * whether the foreground app is in fullscreen/immersive state.
 */
data class ExternalFullscreenSignal(
    val windowBounds: WindowBounds?,
    val displayWidth: Int,
    val displayHeight: Int,
    val hasVisibleSystemBars: Boolean,
    val hasVisibleDesktopCaption: Boolean,
    val hasExitFullscreenControl: Boolean,
    val hasEnterFullscreenControl: Boolean,
    val hasBrowserToolbarOrEditableChrome: Boolean,
    val displayHasSystemBarsNormally: Boolean = true,
    val isSystemImmersiveConfirmed: Boolean? = null,
)

/**
 * Pure precedence, dual-signal fullscreen detection, and debounced stabilization
 * logic for Per-App Size.
 */
object PerAppSizeResolver {

    const val ENTER_CONFIRM_MS = 200L
    const val EXIT_DEBOUNCE_MS = 1800L

    /**
     * Resolves the active external display framing transform according to precedence:
     * `Theater Mode > Side Mode > Fullscreen Playing Video (100%) > Per-App Saved Size (70–100%) > Global Screen Size (50–100%)`.
     */
    fun resolveDisplayTransform(
        screenSizePct: Int,
        sideModeConfig: SideModeConfig,
        activeSideInterface: SideInterface,
        theaterModeConfig: TheaterModeConfig,
        perAppSizeConfig: PerAppSizeConfig,
        activeExternalPackage: String?,
        isFullscreenMediaPlaying: Boolean,
    ): DisplayTransformTarget {
        if (theaterModeConfig.isFramingDisplay()) {
            return DisplayTransformTarget.Theater(theaterModeConfig)
        }
        val sideInterface = sideModeConfig.forInterface(activeSideInterface)
        if (sideInterface.enabled) {
            val (s, ox, oy) = sideInterface.computeScreenTransform()
            return DisplayTransformTarget.SideMode(s, ox, oy)
        }
        val savedZoom = perAppSizeConfig.zoomFor(activeExternalPackage)
        if (savedZoom != null) {
            return if (isFullscreenMediaPlaying) {
                DisplayTransformTarget.Scaled(
                    scale = 1.0f,
                    pct = MAX_PER_APP_ZOOM_PCT,
                    reason = ScaleReason.FULLSCREEN_PLAYING_VIDEO,
                )
            } else {
                val clamped = savedZoom.coerceIn(MIN_PER_APP_ZOOM_PCT, MAX_PER_APP_ZOOM_PCT)
                DisplayTransformTarget.Scaled(
                    scale = clamped / 100f,
                    pct = clamped,
                    reason = ScaleReason.PER_APP_SAVED,
                )
            }
        }
        val globalPct = screenSizePct.coerceIn(50, 100)
        return DisplayTransformTarget.Scaled(
            scale = globalPct / 100f,
            pct = globalPct,
            reason = ScaleReason.GLOBAL_DEFAULT,
        )
    }

    /**
     * Returns a user-facing status notice when Theater Seating or Side Mode is
     * currently overriding Per-App Size rules, or `null` when Per-App Size is active.
     */
    fun activeOverrideNotice(
        sideModeConfig: SideModeConfig,
        activeSideInterface: SideInterface,
        theaterModeConfig: TheaterModeConfig,
    ): String? {
        val theaterOverriding = theaterModeConfig.isFramingDisplay()
        val sideOverriding = sideModeConfig.forInterface(activeSideInterface).enabled
        return when {
            theaterOverriding && sideOverriding ->
                "Theater Seating and Side Mode are currently active and override Per-App Size."
            theaterOverriding ->
                "Theater Seating is currently active and overrides Per-App Size."
            sideOverriding ->
                "Side Mode is currently active and overrides Per-App Size."
            else -> null
        }
    }

    /**
     * Evaluates signal 1 of the dual-signal fullscreen video check:
     * is the active app's window on the external display in a fullscreen/immersive state?
     */
    fun isWindowInFullscreenState(signal: ExternalFullscreenSignal): Boolean {
        if (signal.hasExitFullscreenControl) return true
        if (signal.hasEnterFullscreenControl) return false
        if (signal.hasBrowserToolbarOrEditableChrome) return false
        if (signal.hasVisibleDesktopCaption) return false
        if (signal.hasVisibleSystemBars) return false

        val bounds = signal.windowBounds ?: return false
        val dw = signal.displayWidth
        val dh = signal.displayHeight
        if (dw <= 1 || dh <= 1) return false

        val fillsDisplay = bounds.left <= 8 &&
            bounds.top <= 8 &&
            bounds.right >= dw - 8 &&
            bounds.bottom >= dh - 8
        if (!fillsDisplay) return false

        return when {
            signal.isSystemImmersiveConfirmed != null -> signal.isSystemImmersiveConfirmed
            signal.displayHasSystemBarsNormally -> true
            else -> false
        }
    }

    /**
     * Best-effort parser on `dumpsys window windows` output to determine whether
     * [packageName]'s visible window is currently immersive/hiding system bars.
     * Returns `null` if no conclusive window block is found.
     */
    fun parseDumpsysWindowImmersive(dump: String, packageName: String): Boolean? {
        if (dump.isBlank() || packageName.isBlank()) return null
        val blocks = dump.split(Regex("(?m)^\\s*Window #\\d+ "))
        val matching = blocks.firstOrNull { block ->
            block.contains("$packageName/", ignoreCase = true) ||
                block.contains("package=$packageName", ignoreCase = true)
        } ?: return null

        // Android 13–17 WindowState reports requestedVisibleTypes (e.g., "statusBars navigationBars"
        // vs empty or missing bars when immersive).
        val reqMatch = Regex("requestedVisibleTypes[:=]\\s*([^\\r\\n]*)").find(matching)
        if (reqMatch != null) {
            val types = reqMatch.groupValues[1].lowercase()
            val hasBars = types.contains("statusbars") || types.contains("navigationbars")
            return !hasBars
        }

        // Legacy / OEM SystemUI visibility bitmask (`mSystemUiVisibility=0x...`):
        // SYSTEM_UI_FLAG_FULLSCREEN (0x4) | SYSTEM_UI_FLAG_HIDE_NAVIGATION (0x2) | IMMERSIVE (0x800/0x1000)
        val sysUiMatch = Regex("mSystemUiVisibility=0x([0-9a-fA-F]+)").find(matching)
        if (sysUiMatch != null) {
            val flags = sysUiMatch.groupValues[1].toIntOrNull(16) ?: return null
            val immersiveBits = 0x00000004 or 0x00000002 or 0x00000800 or 0x00001000
            return (flags and immersiveBits) != 0
        }

        return null
    }
}

/**
 * Stabilizes transitions into and out of 100% fullscreen playing video so brief
 * buffering, control taps, or seek scrubs do not flicker zoom size, while app
 * switches or disconnects reset immediately.
 */
class FullscreenMediaStabilizer(
    private val enterConfirmMs: Long = PerAppSizeResolver.ENTER_CONFIRM_MS,
    private val exitDebounceMs: Long = PerAppSizeResolver.EXIT_DEBOUNCE_MS,
) {
    private var currentPkg: String? = null
    private var stabilizedPlayingFullscreen: Boolean = false
    private var pendingEnterSinceMs: Long? = null
    private var pendingExitSinceMs: Long? = null

    fun reset() {
        currentPkg = null
        stabilizedPlayingFullscreen = false
        pendingEnterSinceMs = null
        pendingExitSinceMs = null
    }

    fun update(
        activePackage: String?,
        rawFullscreenPlaying: Boolean,
        nowMs: Long,
    ): Boolean {
        val normPkg = activePackage?.trim()?.takeIf { it.isNotEmpty() }
        if (normPkg == null || !normPkg.equals(currentPkg, ignoreCase = true)) {
            currentPkg = normPkg
            stabilizedPlayingFullscreen = false
            pendingEnterSinceMs = if (normPkg != null && rawFullscreenPlaying) nowMs else null
            pendingExitSinceMs = null
            if (normPkg != null && rawFullscreenPlaying && enterConfirmMs <= 0L) {
                stabilizedPlayingFullscreen = true
                pendingEnterSinceMs = null
            }
            return stabilizedPlayingFullscreen
        }

        if (rawFullscreenPlaying) {
            pendingExitSinceMs = null
            if (!stabilizedPlayingFullscreen) {
                val since = pendingEnterSinceMs ?: nowMs.also { pendingEnterSinceMs = it }
                if (nowMs - since >= enterConfirmMs) {
                    stabilizedPlayingFullscreen = true
                    pendingEnterSinceMs = null
                }
            }
        } else {
            pendingEnterSinceMs = null
            if (stabilizedPlayingFullscreen) {
                val since = pendingExitSinceMs ?: nowMs.also { pendingExitSinceMs = it }
                if (nowMs - since >= exitDebounceMs) {
                    stabilizedPlayingFullscreen = false
                    pendingExitSinceMs = null
                }
            }
        }
        return stabilizedPlayingFullscreen
    }
}
