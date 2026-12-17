package com.portalpad.app.data

import android.view.Display
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * User-selectable external display refresh rate cap / mode.
 *
 * - [AUTO]: requests the panel's highest supported refresh rate at the active
 *   resolution (default behavior).
 * - [HZ_60], [HZ_90], [HZ_120]: locks/requests the matching mode (or the
 *   highest supported rate at or below the requested cap when the panel does
 *   not advertise that exact frequency).
 */
enum class ExternalRefreshRate(
    val id: String,
    val targetHz: Int?,
    val label: String,
) {
    AUTO("auto", null, "Auto"),
    HZ_60("60", 60, "60 Hz"),
    HZ_90("90", 90, "90 Hz"),
    HZ_120("120", 120, "120 Hz"),
    ;

    companion object {
        fun fromId(id: String?): ExternalRefreshRate =
            entries.firstOrNull { it.id == id } ?: AUTO
    }
}

data class DisplayRefreshMode(
    val modeId: Int,
    val physicalWidth: Int,
    val physicalHeight: Int,
    val refreshRate: Float,
)

data class RefreshModeSelection(
    val mode: DisplayRefreshMode,
    val isExactMatch: Boolean,
    val shouldVoteWindowMode: Boolean,
    val supportedRatesHz: List<Int>,
)

object ExternalRefreshRateResolver {

    private const val RATE_TOLERANCE_HZ = 2.5f

    fun resolve(
        modes: List<DisplayRefreshMode>,
        currentMode: DisplayRefreshMode,
        preference: ExternalRefreshRate,
    ): RefreshModeSelection {
        val sameRes = modes.filter {
            it.physicalWidth == currentMode.physicalWidth &&
                it.physicalHeight == currentMode.physicalHeight
        }.ifEmpty { modes.ifEmpty { listOf(currentMode) } }

        val supportedRatesHz = sameRes
            .map { it.refreshRate.roundToInt() }
            .distinct()
            .sorted()

        val targetHz = preference.targetHz
        if (targetHz == null) {
            val best = sameRes.maxByOrNull { it.refreshRate } ?: currentMode
            return RefreshModeSelection(
                mode = best,
                isExactMatch = true,
                shouldVoteWindowMode = best.refreshRate > currentMode.refreshRate + 0.5f,
                supportedRatesHz = supportedRatesHz,
            )
        }

        val target = targetHz.toFloat()
        val exactMatches = sameRes.filter { abs(it.refreshRate - target) <= RATE_TOLERANCE_HZ }
        val chosen = if (exactMatches.isNotEmpty()) {
            exactMatches.minByOrNull { abs(it.refreshRate - target) } ?: currentMode
        } else {
            sameRes
                .filter { it.refreshRate <= target + RATE_TOLERANCE_HZ }
                .maxByOrNull { it.refreshRate }
                ?: sameRes.minByOrNull { it.refreshRate }
                ?: currentMode
        }

        return RefreshModeSelection(
            mode = chosen,
            isExactMatch = exactMatches.isNotEmpty(),
            shouldVoteWindowMode = true,
            supportedRatesHz = supportedRatesHz,
        )
    }

    fun resolveForDisplay(
        display: Display,
        preference: ExternalRefreshRate,
    ): RefreshModeSelection? = runCatching {
        val cur = display.mode.toRefreshMode()
        val supported = display.supportedModes.map { it.toRefreshMode() }
        resolve(supported, cur, preference)
    }.getOrNull()

    private fun Display.Mode.toRefreshMode(): DisplayRefreshMode = DisplayRefreshMode(
        modeId = modeId,
        physicalWidth = physicalWidth,
        physicalHeight = physicalHeight,
        refreshRate = refreshRate,
    )
}
