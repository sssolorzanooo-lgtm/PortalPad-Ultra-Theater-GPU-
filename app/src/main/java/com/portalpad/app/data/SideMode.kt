package com.portalpad.app.data

import kotlinx.serialization.Serializable

/** Position the screen docks to in Side Mode. */
@Serializable
enum class SideCorner { TL, CENTER, TC, TR, BL, BR }

/** The three input interfaces that each keep their own Side Mode settings. */
enum class SideInterface { AIR_MOUSE, TRACKPAD, REMOTE }

fun SideCorner.offsetMultipliers(): Pair<Float, Float> = when (this) {
    SideCorner.TL -> -1f to 1f
    SideCorner.CENTER -> 0f to 0f
    SideCorner.TC -> 0f to 1f
    SideCorner.TR -> 1f to 1f
    SideCorner.BL -> -1f to -1f
    SideCorner.BR -> 1f to -1f
}

/**
 * Per-interface Side Mode state: whether the screen is docked/scaled, which position
 * (`TL`, `CENTER`, `TC`, `TR`, `BL`, `BR`) is selected, and the scaled size (40–99%).
 * All six positions share the same saved size; legacy per-corner fields are
 * retained for backwards-compatible JSON deserialization.
 */
@Serializable
data class SideModeInterface(
    val enabled: Boolean = false,
    val corner: SideCorner = SideCorner.TR,
    val sizeTL: Int = 60,
    val sizeCenter: Int = 60,
    val sizeTC: Int = 60,
    val sizeTR: Int = 60,
    val sizeBL: Int = 60,
    val sizeBR: Int = 60,
) {
    fun sizeFor(c: SideCorner): Int = when (c) {
        SideCorner.TL -> sizeTL
        SideCorner.CENTER -> sizeCenter
        SideCorner.TC -> sizeTC
        SideCorner.TR -> sizeTR
        SideCorner.BL -> sizeBL
        SideCorner.BR -> sizeBR
    }

    fun withSize(@Suppress("UNUSED_PARAMETER") c: SideCorner, pct: Int): SideModeInterface {
        val clamped = pct.coerceIn(40, 99)
        return copy(
            sizeTL = clamped,
            sizeCenter = clamped,
            sizeTC = clamped,
            sizeTR = clamped,
            sizeBL = clamped,
            sizeBR = clamped,
        )
    }

    fun withCorner(newCorner: SideCorner): SideModeInterface {
        val shared = sizeFor(corner).coerceIn(40, 99)
        return copy(
            corner = newCorner,
            sizeTL = shared,
            sizeCenter = shared,
            sizeTC = shared,
            sizeTR = shared,
            sizeBL = shared,
            sizeBR = shared,
        )
    }

    fun computeScreenTransform(): Triple<Float, Float, Float> {
        val s = sizeFor(corner).coerceIn(40, 99) / 100f
        val (mx, my) = corner.offsetMultipliers()
        return Triple(s, (1f - s) * mx, (1f - s) * my)
    }
}

const val DEFAULT_SIDE_MODE_ZOOM_PCT = 60

/** Side Mode for all three interfaces. Stored as one JSON blob in prefs. */
@Serializable
data class SideModeConfig(
    val airMouse: SideModeInterface = SideModeInterface(),
    val trackpad: SideModeInterface = SideModeInterface(),
    val remote: SideModeInterface = SideModeInterface(),
) {
    fun forInterface(i: SideInterface): SideModeInterface = when (i) {
        SideInterface.AIR_MOUSE -> airMouse
        SideInterface.TRACKPAD -> trackpad
        SideInterface.REMOTE -> remote
    }

    fun withInterface(i: SideInterface, v: SideModeInterface): SideModeConfig = when (i) {
        SideInterface.AIR_MOUSE -> copy(airMouse = v)
        SideInterface.TRACKPAD -> copy(trackpad = v)
        SideInterface.REMOTE -> copy(remote = v)
    }

    fun anyEnabled(): Boolean = airMouse.enabled || trackpad.enabled || remote.enabled

    fun activeInterfaceState(preferred: SideInterface = SideInterface.TRACKPAD): SideModeInterface? {
        val pref = forInterface(preferred)
        if (pref.enabled) return pref
        return listOf(trackpad, airMouse, remote).firstOrNull { it.enabled }
    }

    fun withAllDisabled(): SideModeConfig = copy(
        airMouse = airMouse.copy(enabled = false),
        trackpad = trackpad.copy(enabled = false),
        remote = remote.copy(enabled = false),
    )

    fun withAllCorner(corner: SideCorner): SideModeConfig = copy(
        airMouse = airMouse.withCorner(corner).copy(enabled = true),
        trackpad = trackpad.withCorner(corner).copy(enabled = true),
        remote = remote.withCorner(corner).copy(enabled = true),
    )

    /** Enable Side Mode at [corner] using that position's default zoom (60%). */
    fun withCornerDefaultZoom(corner: SideCorner): SideModeConfig =
        withAllSize(corner, DEFAULT_SIDE_MODE_ZOOM_PCT, enable = true)

    fun withAllSize(corner: SideCorner, pct: Int, enable: Boolean = true): SideModeConfig {
        val clamped = pct.coerceIn(40, 99)
        return copy(
            airMouse = airMouse.withSize(corner, clamped).let {
                if (enable) it.copy(enabled = true, corner = corner) else it
            },
            trackpad = trackpad.withSize(corner, clamped).let {
                if (enable) it.copy(enabled = true, corner = corner) else it
            },
            remote = remote.withSize(corner, clamped).let {
                if (enable) it.copy(enabled = true, corner = corner) else it
            },
        )
    }
}
