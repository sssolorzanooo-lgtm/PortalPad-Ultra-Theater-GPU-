package com.portalpad.app.data

/**
 * Pure zoom-step and state-transition logic for the Left Bar's Theater Mode room tiles
 * and scroll-to-zoom controls.
 */
object LeftBarZoomController {

    const val ZOOM_STEP_PCT = RightBarZoomController.ZOOM_STEP_PCT

    data class TheaterZoomMutation(
        val theaterModeConfig: TheaterModeConfig,
        val resultingZoomPct: Int,
        val exitedToFullscreen: Boolean,
        val changed: Boolean,
    )

    /**
     * Resolves the effective Theater room (or null when Fullscreen / Off) and
     * display zoom percentage (`40..100`) for badges on the Left Bar.
     */
    fun currentTheaterZoomSummary(theaterModeConfig: TheaterModeConfig): Pair<TheaterRoom?, Int> {
        if (theaterModeConfig.isFramingDisplay()) {
            return theaterModeConfig.room to theaterModeConfig.zoomPct.coerceIn(MIN_THEATER_ZOOM_PCT, 99)
        }
        return null to MAX_THEATER_ZOOM_PCT
    }

    /**
     * Applies [stepCount] discrete zoom steps (positive = scroll up = zoom in,
     * negative = scroll down = zoom out) ONLY when a Theater room is already active.
     *
     * When Theater Mode is Off (Fullscreen), scroll events pass through untouched
     * (`changed = false`) so normal page scrolling is preserved.
     * Scrolling all the way up to `100%` cleanly switches Theater Mode Off.
     */
    fun applyTheaterScrollZoomSteps(
        stepCount: Int,
        theaterModeConfig: TheaterModeConfig,
    ): TheaterZoomMutation {
        if (!theaterModeConfig.isFramingDisplay()) {
            return TheaterZoomMutation(
                theaterModeConfig = theaterModeConfig,
                resultingZoomPct = MAX_THEATER_ZOOM_PCT,
                exitedToFullscreen = false,
                changed = false,
            )
        }
        val currentPct = theaterModeConfig.zoomPct.coerceIn(MIN_THEATER_ZOOM_PCT, 99)
        if (stepCount == 0) {
            return TheaterZoomMutation(
                theaterModeConfig = theaterModeConfig,
                resultingZoomPct = currentPct,
                exitedToFullscreen = false,
                changed = false,
            )
        }

        val deltaPct = stepCount * ZOOM_STEP_PCT
        val nextRaw = currentPct + deltaPct
        if (nextRaw >= MAX_THEATER_ZOOM_PCT) {
            val turnedOff = theaterModeConfig.withOff().copy(zoomPct = DEFAULT_THEATER_ZOOM_PCT)
            return TheaterZoomMutation(
                theaterModeConfig = turnedOff,
                resultingZoomPct = MAX_THEATER_ZOOM_PCT,
                exitedToFullscreen = true,
                changed = true,
            )
        }

        val clamped = nextRaw.coerceIn(MIN_THEATER_ZOOM_PCT, 99)
        return TheaterZoomMutation(
            theaterModeConfig = theaterModeConfig.withZoom(clamped),
            resultingZoomPct = clamped,
            exitedToFullscreen = false,
            changed = clamped != currentPct,
        )
    }
}
