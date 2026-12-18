package com.portalpad.app.data

import com.portalpad.app.R
import kotlinx.serialization.Serializable

const val MIN_THEATER_ZOOM_PCT = 40
const val MAX_THEATER_ZOOM_PCT = 100
const val DEFAULT_THEATER_ZOOM_PCT = 65

/**
 * Seven pre-bundled 8K UHD (7680x4320) dark rooms ordered with home theater rooms
 * (`HOME_LIVING_DEN`, `HOME_BASEMENT_MEDIA`, `HOME_COZY_DEN`) first, followed by classic
 * cinema halls (`RED_CARPET`, `VIP_LOUNGE`, `IMAX_STARLIGHT`), and `HOME_LIVING_SETUP`
 * last as the 7th option.
 * Each room declares the exact 16:9 (`rw == rh`) normalized [0..1] bounding box of its
 * pure pitch-black screen opening so the live display locks cleanly with zero white outline.
 */
@Serializable
enum class TheaterRoom(
    val id: String,
    val title: String,
    val subtitle: String,
    val drawableRes: Int,
    val screenLeft: Float,
    val screenTop: Float,
    val screenRight: Float,
    val screenBottom: Float,
) {
    HOME_LIVING_DEN(
        id = "home_living_den",
        title = "Living Room",
        subtitle = "Home lights off",
        drawableRes = R.drawable.img_theater_home_living_den,
        screenLeft = 0.3420f,
        screenTop = 0.2560f,
        screenRight = 0.6600f,
        screenBottom = 0.5740f,
    ),
    HOME_BASEMENT_MEDIA(
        id = "home_basement_media",
        title = "Media Room",
        subtitle = "Home loveseat",
        drawableRes = R.drawable.img_theater_home_basement_media,
        screenLeft = 0.3440f,
        screenTop = 0.2660f,
        screenRight = 0.6520f,
        screenBottom = 0.5740f,
    ),
    HOME_COZY_DEN(
        id = "home_cozy_den",
        title = "Cozy Den",
        subtitle = "Loft lounge",
        drawableRes = R.drawable.img_theater_home_cozy_den,
        screenLeft = 0.3310f,
        screenTop = 0.2070f,
        screenRight = 0.6650f,
        screenBottom = 0.5410f,
    ),
    RED_CARPET(
        id = "red_carpet",
        title = "Red Carpet",
        subtitle = "Classic multiplex",
        drawableRes = R.drawable.img_theater_red_carpet,
        screenLeft = 0.3870f,
        screenTop = 0.2600f,
        screenRight = 0.6130f,
        screenBottom = 0.4860f,
    ),
    VIP_LOUNGE(
        id = "vip_lounge",
        title = "VIP Lounge",
        subtitle = "Leather recliners",
        drawableRes = R.drawable.img_theater_vip_lounge,
        screenLeft = 0.3820f,
        screenTop = 0.2120f,
        screenRight = 0.6180f,
        screenBottom = 0.4480f,
    ),
    IMAX_STARLIGHT(
        id = "imax_starlight",
        title = "IMAX Dome",
        subtitle = "Starlight stadium",
        drawableRes = R.drawable.img_theater_imax_starlight,
        screenLeft = 0.3530f,
        screenTop = 0.2460f,
        screenRight = 0.6490f,
        screenBottom = 0.5420f,
    ),
    HOME_LIVING_SETUP(
        id = "home_living_setup",
        title = "Home Setup",
        subtitle = "Surround TV",
        drawableRes = R.drawable.img_theater_home_living_setup,
        screenLeft = 0.2892f,
        screenTop = 0.1727f,
        screenRight = 0.7112f,
        screenBottom = 0.5947f,
    ),
    ;

    /**
     * Fitted 16:9 normalized target rectangle `(left, top, right, bottom)` centered
     * inside the room's cinema screen opening so 16:9 content renders unstretched.
     */
    fun fittedVideoTargetRect(): FloatArray {
        val rw = (screenRight - screenLeft).coerceAtLeast(0.05f)
        val rh = (screenBottom - screenTop).coerceAtLeast(0.05f)
        val size = minOf(rw, rh)
        val cx = (screenLeft + screenRight) / 2f
        val cy = (screenTop + screenBottom) / 2f
        return floatArrayOf(
            (cx - size / 2f).coerceIn(0f, 1f),
            (cy - size / 2f).coerceIn(0f, 1f),
            (cx + size / 2f).coerceIn(0f, 1f),
            (cy + size / 2f).coerceIn(0f, 1f),
        )
    }

    /**
     * Computes the visible crop window of this 8K theater backdrop and the
     * matching OpenGL NDC quad bounds for the live virtual display screen at [zoomPct].
     *
     * - `zoomPct == 40`: full 8K room (`[0,0,1,1]`) is visible around the screen.
     * - `zoomPct == 65`: mid-room view (~60% screen with seats, walls & ceiling).
     * - `zoomPct == 100`: camera zoomed completely into the screen (`[-1,1]x[-1,1]`).
     */
    fun computeZoomFrame(zoomPct: Int): TheaterZoomFrame {
        val clampedZoom = zoomPct.coerceIn(MIN_THEATER_ZOOM_PCT, MAX_THEATER_ZOOM_PCT)
        val target = fittedVideoTargetRect()
        val vtL = target[0]
        val vtT = target[1]
        val vtR = target[2]
        val vtB = target[3]
        val minScale = (vtR - vtL).coerceIn(0.05f, 0.95f)

        val sliderT = (clampedZoom - MIN_THEATER_ZOOM_PCT).toFloat() /
            (MAX_THEATER_ZOOM_PCT - MIN_THEATER_ZOOM_PCT).toFloat()
        val effectiveScale = (minScale + (1f - minScale) * sliderT).coerceIn(minScale, 1f)
        val cropSize = (minScale / effectiveScale).coerceIn(minScale, 1f)
        val zoomInFraction = ((1f - cropSize) / (1f - minScale)).coerceIn(0f, 1f)

        val cropL = (vtL * zoomInFraction).coerceIn(0f, 1f)
        val cropR = (1f - (1f - vtR) * zoomInFraction).coerceIn(0f, 1f)
        val cropT = (vtT * zoomInFraction).coerceIn(0f, 1f)
        val cropB = (1f - (1f - vtB) * zoomInFraction).coerceIn(0f, 1f)

        val cropW = (cropR - cropL).coerceAtLeast(1e-4f)
        val cropH = (cropB - cropT).coerceAtLeast(1e-4f)

        val uFracL = ((vtL - cropL) / cropW).coerceIn(0f, 1f)
        val uFracR = ((vtR - cropL) / cropW).coerceIn(0f, 1f)
        val vFracT = ((vtT - cropT) / cropH).coerceIn(0f, 1f)
        val vFracB = ((vtB - cropT) / cropH).coerceIn(0f, 1f)

        return TheaterZoomFrame(
            roomUvLeft = cropL,
            roomUvTop = cropT,
            roomUvRight = cropR,
            roomUvBottom = cropB,
            screenNdcLeft = -1f + 2f * uFracL,
            screenNdcRight = -1f + 2f * uFracR,
            screenNdcTop = 1f - 2f * vFracT,
            screenNdcBottom = 1f - 2f * vFracB,
            screenScale = effectiveScale,
        )
    }

    companion object {
        fun fromId(id: String?): TheaterRoom =
            entries.firstOrNull { it.id == id } ?: HOME_LIVING_DEN
    }
}

/**
 * Paired viewport framing output from [TheaterRoom.computeZoomFrame]:
 * - [roomUvLeft]..[roomUvBottom]: sub-rectangle `[0..1]` of the 8K theater photo visible.
 * - [screenNdcLeft]..[screenNdcBottom]: OpenGL clip-space bounds `[-1..1]` where the live
 *   screen draws (`y = +1` top, `y = -1` bottom).
 */
data class TheaterZoomFrame(
    val roomUvLeft: Float,
    val roomUvTop: Float,
    val roomUvRight: Float,
    val roomUvBottom: Float,
    val screenNdcLeft: Float,
    val screenNdcTop: Float,
    val screenNdcRight: Float,
    val screenNdcBottom: Float,
    val screenScale: Float,
) {
    /** Converts the live screen NDC bounds into pixel coordinates on a panel of size [widthPx]×[heightPx]. */
    fun toScreenPixelRect(widthPx: Int, heightPx: Int): IntArray {
        val w = widthPx.coerceAtLeast(1)
        val h = heightPx.coerceAtLeast(1)
        val left = (((screenNdcLeft + 1f) / 2f) * w).toInt().coerceIn(0, w - 1)
        val right = (((screenNdcRight + 1f) / 2f) * w).toInt().coerceIn(left + 1, w)
        val top = (((1f - screenNdcTop) / 2f) * h).toInt().coerceIn(0, h - 1)
        val bottom = (((1f - screenNdcBottom) / 2f) * h).toInt().coerceIn(top + 1, h)
        return intArrayOf(left, top, right, bottom)
    }
}

/**
 * Persisted Theater Seating mode state (experimental). Stored as JSON in [PreferencesRepository].
 *
 * The Theater quick-menu button is permanently available in the Trackpad / Air Mouse / Remote
 * top bar.
 * - [active]: true once the user selects one of the 7 rooms in the quick menu; false when
 *   "Regular Fullscreen (Off)" is selected.
 * - [roomId]: selected [TheaterRoom.id].
 * - [zoomPct]: zoom slider percentage in `[40..100]`, defaulting to `65` when picking a room.
 */
@Serializable
data class TheaterModeConfig(
    val featureEnabled: Boolean = true,
    val active: Boolean = false,
    val roomId: String = TheaterRoom.HOME_LIVING_DEN.id,
    val zoomPct: Int = DEFAULT_THEATER_ZOOM_PCT,
) {
    val room: TheaterRoom get() = TheaterRoom.fromId(roomId)

    fun isFramingDisplay(): Boolean = active && zoomPct < MAX_THEATER_ZOOM_PCT

    fun computeZoomFrame(): TheaterZoomFrame = room.computeZoomFrame(zoomPct)

    fun withRoomSelected(selectedRoom: TheaterRoom): TheaterModeConfig {
        val nextZoom = if (!active || zoomPct >= MAX_THEATER_ZOOM_PCT) {
            DEFAULT_THEATER_ZOOM_PCT
        } else {
            zoomPct.coerceIn(MIN_THEATER_ZOOM_PCT, MAX_THEATER_ZOOM_PCT)
        }
        return copy(
            featureEnabled = true,
            active = true,
            roomId = selectedRoom.id,
            zoomPct = nextZoom,
        )
    }

    /**
     * Left Bar room selection always starts cleanly at [DEFAULT_THEATER_ZOOM_PCT] (65%),
     * matching Right Bar's click-to-default-zoom rule.
     */
    fun withRoomSelectedDefaultZoom(selectedRoom: TheaterRoom): TheaterModeConfig = copy(
        featureEnabled = true,
        active = true,
        roomId = selectedRoom.id,
        zoomPct = DEFAULT_THEATER_ZOOM_PCT,
    )

    fun withOff(): TheaterModeConfig = copy(featureEnabled = true, active = false)

    fun withZoom(pct: Int): TheaterModeConfig = copy(
        featureEnabled = true,
        active = true,
        zoomPct = pct.coerceIn(MIN_THEATER_ZOOM_PCT, MAX_THEATER_ZOOM_PCT),
    )
}
