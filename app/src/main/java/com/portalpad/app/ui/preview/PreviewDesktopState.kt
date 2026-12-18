package com.portalpad.app.ui.preview

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.portalpad.app.data.OverlayWidget
import com.portalpad.app.data.Placement
import com.portalpad.app.data.WidgetOverlayConfig

/** Which desktop customization surface or interactive view the 16:9 canvas emphasizes. */
enum class DesktopPreviewFocus {
    DOCK,
    TOP_BAR,
    LEFT_BAR,
    RIGHT_BAR,
    FOLDER_WINDOW,
    WIDGET_OVERLAY,
    FULL_INTERACTIVE,
}

/**
 * In-memory simulated cursor & inline feedback state used when previewing controls
 * offline (Trackpad / Air Mouse / Remote) or interacting inside the expanded
 * full-screen 16:9 desktop modal.
 */
@Stable
class PreviewCursorState(
    initialX: Float = 0.5f,
    initialY: Float = 0.5f,
) {
    var x by mutableFloatStateOf(initialX.coerceIn(0.01f, 0.99f))
        private set
    var y by mutableFloatStateOf(initialY.coerceIn(0.01f, 0.99f))
        private set

    var clickPulseId by mutableIntStateOf(0)
        private set
    var lastClickKind by mutableStateOf("Left")
        private set
    var feedbackMessage by mutableStateOf<String?>(null)
        private set
    var scrollAccumulator by mutableFloatStateOf(0f)
        private set

    fun moveByVirtualDelta(dx: Float, dy: Float) {
        if (dx == 0f && dy == 0f) return
        x = (x + dx / VIRTUAL_WIDTH_PX).coerceIn(0.01f, 0.99f)
        y = (y + dy / VIRTUAL_HEIGHT_PX).coerceIn(0.01f, 0.99f)
    }

    fun setNormalized(nx: Float, ny: Float) {
        x = nx.coerceIn(0.01f, 0.99f)
        y = ny.coerceIn(0.01f, 0.99f)
    }

    fun recenter() {
        x = 0.5f
        y = 0.5f
        feedbackMessage = "Cursor recentered (960, 540)"
    }

    fun triggerLeftClick(label: String? = null) {
        lastClickKind = "Left"
        clickPulseId++
        val px = (x * VIRTUAL_WIDTH_PX).toInt()
        val py = (y * VIRTUAL_HEIGHT_PX).toInt()
        feedbackMessage = label ?: "Left click at ($px, $py)"
    }

    fun triggerRightClick(label: String? = null) {
        lastClickKind = "Right"
        clickPulseId++
        val px = (x * VIRTUAL_WIDTH_PX).toInt()
        val py = (y * VIRTUAL_HEIGHT_PX).toInt()
        feedbackMessage = label ?: "Right click at ($px, $py)"
    }

    fun triggerDoubleClick(label: String? = null) {
        lastClickKind = "Double"
        clickPulseId++
        val px = (x * VIRTUAL_WIDTH_PX).toInt()
        val py = (y * VIRTUAL_HEIGHT_PX).toInt()
        feedbackMessage = label ?: "Double-tap at ($px, $py)"
    }

    fun triggerScroll(dx: Float, dy: Float) {
        scrollAccumulator = (scrollAccumulator + dy).coerceIn(-2000f, 2000f)
        val dir = when {
            kotlin.math.abs(dy) >= kotlin.math.abs(dx) -> if (dy > 0f) "Scroll down" else "Scroll up"
            dx > 0f -> "Scroll right"
            else -> "Scroll left"
        }
        feedbackMessage = dir
    }

    fun showAction(message: String) {
        feedbackMessage = message
    }

    companion object {
        const val VIRTUAL_WIDTH_PX = 1920f
        const val VIRTUAL_HEIGHT_PX = 1080f
        const val BASELINE_DENSITY = 1.33f
    }
}

/** Resolved geometry (in virtual 1.33-density dp) for rendering a widget slot in the preview. */
data class PreviewResolvedWidget(
    val widget: OverlayWidget,
    val col: Int,
    val row: Int,
    val spanW: Int,
    val spanH: Int,
    val leftDp: Float,
    val topDp: Float,
    val widthDp: Float,
    val heightDp: Float,
)

internal const val PREVIEW_WIDGET_CELL_DP = 70f
internal const val PREVIEW_WIDGET_GAP_DP = 8f
internal const val PREVIEW_WIDGET_MARGIN_DP = 24f

/**
 * Pure deterministic grid placement matching WidgetOverlay's 70dp cell + 8dp gap lattice
 * for a virtual canvas of [cols] × [rows] cells (default 18×9 for 1920×1080 at 1.33 density).
 */
fun resolvePreviewWidgets(
    config: WidgetOverlayConfig,
    resKey: String = "1920x1080",
    cols: Int = 18,
    rows: Int = 9,
): List<PreviewResolvedWidget> {
    if (cols <= 0 || rows <= 0 || config.widgets.isEmpty()) return emptyList()
    val step = PREVIEW_WIDGET_CELL_DP + PREVIEW_WIDGET_GAP_DP
    val placed = mutableListOf<PreviewResolvedWidget>()

    fun spanDp(span: Int): Float =
        PREVIEW_WIDGET_CELL_DP * span + PREVIEW_WIDGET_GAP_DP * (span - 1)

    fun fitsGrid(c: Int, r: Int, sw: Int, sh: Int): Boolean =
        c >= 0 && r >= 0 && c + sw <= cols && r + sh <= rows

    fun conflicts(c: Int, r: Int, sw: Int, sh: Int): Boolean =
        placed.any { p ->
            c < p.col + p.spanW &&
                c + sw > p.col &&
                r < p.row + p.spanH &&
                r + sh > p.row
        }

    for (w in config.widgets) {
        val pl = w.placements[resKey]
        if (pl != null) {
            if (pl.hidden || pl.col == Placement.NO_FIT) continue
            val sw = pl.spanW.coerceIn(1, cols)
            val sh = pl.spanH.coerceIn(1, rows)
            val c = pl.col.coerceIn(0, (cols - sw).coerceAtLeast(0))
            val r = pl.row.coerceIn(0, (rows - sh).coerceAtLeast(0))
            val left = PREVIEW_WIDGET_MARGIN_DP + c * step + pl.offsetXDp.coerceIn(0f, step - 1f)
            val top = PREVIEW_WIDGET_MARGIN_DP + r * step + pl.offsetYDp.coerceIn(0f, step - 1f)
            val width = (spanDp(sw) + pl.extraWDp).coerceAtLeast(44f)
            val height = (spanDp(sh) + pl.extraHDp).coerceAtLeast(44f)
            placed.add(PreviewResolvedWidget(w, c, r, sw, sh, left, top, width, height))
        } else {
            val sw = w.spanW.coerceIn(1, cols)
            val sh = w.spanH.coerceIn(1, rows)
            var foundCol = -1
            var foundRow = -1
            val seedC = w.col.coerceIn(0, (cols - sw).coerceAtLeast(0))
            val seedR = w.row.coerceIn(0, (rows - sh).coerceAtLeast(0))
            if (fitsGrid(seedC, seedR, sw, sh) && !conflicts(seedC, seedR, sw, sh)) {
                foundCol = seedC
                foundRow = seedR
            } else {
                outer@ for (r in 0..(rows - sh)) {
                    for (c in 0..(cols - sw)) {
                        if (!conflicts(c, r, sw, sh)) {
                            foundCol = c
                            foundRow = r
                            break@outer
                        }
                    }
                }
            }
            if (foundCol >= 0 && foundRow >= 0) {
                val left = PREVIEW_WIDGET_MARGIN_DP + foundCol * step + w.offsetXDp.coerceIn(0f, step - 1f)
                val top = PREVIEW_WIDGET_MARGIN_DP + foundRow * step + w.offsetYDp.coerceIn(0f, step - 1f)
                val width = (spanDp(sw) + w.extraWDp).coerceAtLeast(44f)
                val height = (spanDp(sh) + w.extraHDp).coerceAtLeast(44f)
                placed.add(PreviewResolvedWidget(w, foundCol, foundRow, sw, sh, left, top, width, height))
            }
        }
    }
    return placed
}
