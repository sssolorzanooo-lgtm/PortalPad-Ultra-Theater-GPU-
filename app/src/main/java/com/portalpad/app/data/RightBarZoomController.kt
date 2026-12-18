package com.portalpad.app.data

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Pure zoom-step and state-transition logic for the Right Bar's Side Mode buttons
 * and scroll-to-zoom controls, plus 5-minute disconnect retention evaluation.
 */
object RightBarZoomController {

    const val ZOOM_STEP_PCT = 2
    const val MIN_GLOBAL_ZOOM_PCT = 50
    const val MIN_SIDE_MODE_ZOOM_PCT = 40
    const val MAX_ZOOM_PCT = 100
    const val ZOOM_DISCONNECT_RETENTION_MS = 5L * 60L * 1000L

    data class ZoomMutation(
        val screenSizePct: Int,
        val sideModeConfig: SideModeConfig,
        val perAppSizeConfig: PerAppSizeConfig,
        val activeCorner: SideCorner?,
        val resultingZoomPct: Int,
        val changed: Boolean,
    )

    /**
     * Resolves the effective display zoom percentage (`40..100`) and active Side Mode corner
     * for display badges on the Right Bar.
     */
    fun currentZoomSummary(
        screenSizePct: Int,
        sideModeConfig: SideModeConfig,
        activeSideInterface: SideInterface,
        perAppSizeConfig: PerAppSizeConfig,
        activeExternalPackage: String?,
        isFullscreenMediaPlaying: Boolean = false,
    ): Pair<SideCorner?, Int> {
        val activeSide = sideModeConfig.activeInterfaceState(activeSideInterface)
        if (activeSide != null) {
            return activeSide.corner to activeSide.sizeFor(activeSide.corner).coerceIn(MIN_SIDE_MODE_ZOOM_PCT, 99)
        }
        val perApp = perAppSizeConfig.zoomFor(activeExternalPackage)
        if (perApp != null) {
            val eff = if (isFullscreenMediaPlaying) MAX_ZOOM_PCT else perApp.coerceIn(MIN_PER_APP_ZOOM_PCT, MAX_PER_APP_ZOOM_PCT)
            return null to eff
        }
        return null to screenSizePct.coerceIn(MIN_GLOBAL_ZOOM_PCT, MAX_ZOOM_PCT)
    }

    /**
     * Applies [stepCount] discrete zoom steps (positive = scroll up = zoom in,
     * negative = scroll down = zoom out) cleanly across active Side Mode or Fullscreen modes.
     */
    fun applyScrollZoomSteps(
        stepCount: Int,
        screenSizePct: Int,
        sideModeConfig: SideModeConfig,
        activeSideInterface: SideInterface,
        perAppSizeConfig: PerAppSizeConfig,
        activeExternalPackage: String?,
    ): ZoomMutation {
        if (stepCount == 0) {
            val (corner, pct) = currentZoomSummary(
                screenSizePct = screenSizePct,
                sideModeConfig = sideModeConfig,
                activeSideInterface = activeSideInterface,
                perAppSizeConfig = perAppSizeConfig,
                activeExternalPackage = activeExternalPackage,
            )
            return ZoomMutation(screenSizePct, sideModeConfig, perAppSizeConfig, corner, pct, changed = false)
        }

        val deltaPct = stepCount * ZOOM_STEP_PCT
        val activeSide = sideModeConfig.activeInterfaceState(activeSideInterface)
        if (activeSide != null) {
            val currentPct = activeSide.sizeFor(activeSide.corner).coerceIn(MIN_SIDE_MODE_ZOOM_PCT, 99)
            val nextRaw = currentPct + deltaPct
            return if (nextRaw >= MAX_ZOOM_PCT) {
                // Scrolled all the way up past 99% -> transition cleanly to Fullscreen 100%.
                val updatedPerApp = if (activeExternalPackage != null && perAppSizeConfig.contains(activeExternalPackage)) {
                    perAppSizeConfig.withZoom(activeExternalPackage, MAX_ZOOM_PCT)
                } else {
                    perAppSizeConfig
                }
                ZoomMutation(
                    screenSizePct = MAX_ZOOM_PCT,
                    sideModeConfig = sideModeConfig.withAllDisabled(),
                    perAppSizeConfig = updatedPerApp,
                    activeCorner = null,
                    resultingZoomPct = MAX_ZOOM_PCT,
                    changed = true,
                )
            } else {
                val clamped = nextRaw.coerceIn(MIN_SIDE_MODE_ZOOM_PCT, 99)
                val updatedSide = sideModeConfig.withAllSize(activeSide.corner, clamped, enable = true)
                ZoomMutation(
                    screenSizePct = screenSizePct.coerceIn(MIN_GLOBAL_ZOOM_PCT, MAX_ZOOM_PCT),
                    sideModeConfig = updatedSide,
                    perAppSizeConfig = perAppSizeConfig,
                    activeCorner = activeSide.corner,
                    resultingZoomPct = clamped,
                    changed = clamped != currentPct,
                )
            }
        }

        // Side Mode is Off (Fullscreen / scaled mode).
        val pkgZoom = perAppSizeConfig.zoomFor(activeExternalPackage)
        if (pkgZoom != null && activeExternalPackage != null) {
            val nextPkg = (pkgZoom + deltaPct).coerceIn(MIN_PER_APP_ZOOM_PCT, MAX_PER_APP_ZOOM_PCT)
            val nextGlobal = (screenSizePct.coerceIn(MIN_GLOBAL_ZOOM_PCT, MAX_ZOOM_PCT) + deltaPct)
                .coerceIn(MIN_GLOBAL_ZOOM_PCT, MAX_ZOOM_PCT)
            return ZoomMutation(
                screenSizePct = if (nextPkg >= MAX_ZOOM_PCT) MAX_ZOOM_PCT else nextGlobal,
                sideModeConfig = sideModeConfig,
                perAppSizeConfig = perAppSizeConfig.withZoom(activeExternalPackage, nextPkg),
                activeCorner = null,
                resultingZoomPct = nextPkg,
                changed = nextPkg != pkgZoom,
            )
        }

        val currentGlobal = screenSizePct.coerceIn(MIN_GLOBAL_ZOOM_PCT, MAX_ZOOM_PCT)
        val nextGlobal = (currentGlobal + deltaPct).coerceIn(MIN_GLOBAL_ZOOM_PCT, MAX_ZOOM_PCT)
        return ZoomMutation(
            screenSizePct = nextGlobal,
            sideModeConfig = sideModeConfig,
            perAppSizeConfig = perAppSizeConfig,
            activeCorner = null,
            resultingZoomPct = nextGlobal,
            changed = nextGlobal != currentGlobal,
        )
    }

    /**
     * Converts fractional notch accumulation into whole discrete steps, returning
     * `steps to remainingRemainder`.
     */
    fun extractWheelSteps(accumulatedNotches: Float): Pair<Int, Float> {
        if (abs(accumulatedNotches) < 0.75f) return 0 to accumulatedNotches
        val steps = if (accumulatedNotches > 0f) {
            kotlin.math.max(1, accumulatedNotches.roundToInt())
        } else {
            kotlin.math.min(-1, accumulatedNotches.roundToInt())
        }
        val consumed = if (abs(accumulatedNotches) < 1f) accumulatedNotches else steps.toFloat()
        return steps to (accumulatedNotches - consumed)
    }

    /**
     * True if current zoom, Side Mode, or Theater Mode state deviates from Fullscreen 100%,
     * meaning a 5-minute disconnect retention timer should preserve it across replugs.
     */
    fun shouldRetainZoomOnDisconnect(
        screenSizePct: Int,
        sideModeConfig: SideModeConfig,
        theaterModeConfig: TheaterModeConfig = TheaterModeConfig(),
    ): Boolean =
        sideModeConfig.anyEnabled() ||
            theaterModeConfig.isFramingDisplay() ||
            screenSizePct.coerceIn(MIN_GLOBAL_ZOOM_PCT, MAX_ZOOM_PCT) < MAX_ZOOM_PCT

    /**
     * True if a saved disconnect deadline has expired (or was invalid) relative to [nowMs].
     */
    fun isRetentionDeadlineExpired(deadlineMs: Long, nowMs: Long): Boolean =
        deadlineMs > 0L && nowMs >= deadlineMs
}
