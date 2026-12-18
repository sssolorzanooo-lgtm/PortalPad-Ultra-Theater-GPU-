package com.portalpad.app.presentation

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.DisplayMetrics
import android.util.Log
import android.util.TypedValue
import android.view.Display
import android.view.Gravity
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.toColorInt
import com.portalpad.app.PortalPadApp
import com.portalpad.app.data.BAR_EDGE_OFFSET_BASELINE_DENSITY
import com.portalpad.app.data.RightBarConfig
import com.portalpad.app.data.RightBarPosition
import com.portalpad.app.data.RightBarZoomController
import com.portalpad.app.data.SideCorner
import com.portalpad.app.data.SideInterface
import com.portalpad.app.data.SideModeConfig
import com.portalpad.app.data.clampRightBarOffsetDp
import com.portalpad.app.data.snapRevealDelayMs
import com.portalpad.app.data.toGradientDrawableType
import com.portalpad.app.service.InputInjector
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Right-edge floating Side Mode & Zoom bar overlay for the external display.
 *
 * Reveals when the cursor dwells in the configured right-edge detection zone,
 * shows all Side Mode positions (`Off` / Fullscreen plus the 6 anchor positions)
 * with miniature screen-frame graphics, clicks directly into each position's default
 * zoom (`60%`), and reflects live zoom changes while the user scrolls up/down.
 */
class RightBarOverlay(
    serviceContext: Context,
    private val display: Display,
    private val injector: InputInjector,
) {
    private val overlayHost = OverlayHost.forDisplay(display, serviceContext)
    private val displayContext = overlayHost.context
    private val windowManager = overlayHost.windowManager

    private data class TileHolder(
        val corner: SideCorner?, // null == Fullscreen (Side Mode Off)
        val tileLayout: LinearLayout,
        val graphicView: SidePositionGraphicView,
        val labelView: TextView,
        val contentDescription: String,
    )

    private var container: LinearLayout? = null
    private var barParams: WindowManager.LayoutParams? = null
    private var barContentMinH: Int = 0
    private var zoomBadgeView: TextView? = null
    private var headerTitleView: TextView? = null
    private var footerHintView: TextView? = null
    private var tiles: List<TileHolder> = emptyList()
    private var hoveredTile: LinearLayout? = null

    private var zoneHighlightView: View? = null
    private var zoneHighlightParams: WindowManager.LayoutParams? = null
    @Volatile private var zonePreviewActive = false
    @Volatile private var suppressRevealUntilExit = false
    @Volatile private var suppressedByOppositeBar = false

    private var scope: CoroutineScope? = null
    private var configObserverScope: CoroutineScope? = null
    private var revealJob: Job? = null
    private var rightEdgeDwellJob: Job? = null
    private var autoHideJob: Job? = null
    private var clickJob: Job? = null
    private var hoverJob: Job? = null
    private var zoomStateJob: Job? = null

    @Volatile private var shown = false
    @Volatile private var displayW = 0
    @Volatile private var displayH = 0
    @Volatile private var density = 1f
    @Volatile private var rightBarCfg = RightBarConfig()
    @Volatile private var activeCorner: SideCorner? = null
    @Volatile private var activeZoomPct: Int = 100

    private val uiHandler = Handler(Looper.getMainLooper())
    private var attachRetries = 0
    private var pendingAttachRetry: Runnable? = null
    private var pendingSizeRecreate: Runnable? = null
    private var lastClickAt = 0L

    val isAttached: Boolean get() = container != null
    fun isShownNow(): Boolean = shown && container?.visibility == View.VISIBLE

    fun show() {
        if (container != null) return
        val app = PortalPadApp.instance
        rightBarCfg = runCatching {
            kotlinx.coroutines.runBlocking { app.prefs.rightBarConfig.first() }
        }.getOrDefault(RightBarConfig())

        val sizeScale = rightBarCfg.sizePct.coerceIn(60, 160) / 100f
        density = (360f / 160f) * sizeScale

        @Suppress("DEPRECATION")
        val metrics = DisplayMetrics().also { display.getRealMetrics(it) }
        displayW = metrics.widthPixels.coerceAtLeast(1)
        displayH = metrics.heightPixels.coerceAtLeast(1)

        val panel = LinearLayout(displayContext).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = buildBarBackground()
            elevation = 16f * density
            val padH = (10 * density).toInt()
            val padV = (14 * density).toInt()
            setPadding(padH, padV, padH, padV)
            visibility = View.GONE
            setOnGenericMotionListener { _, ev ->
                if (isShownNow() &&
                    (ev.source and InputDevice.SOURCE_MOUSE) == InputDevice.SOURCE_MOUSE &&
                    ev.actionMasked == MotionEvent.ACTION_SCROLL
                ) {
                    val v = ev.getAxisValue(MotionEvent.AXIS_VSCROLL)
                    if (v != 0f && !injector.isLikelyOwnInjectedScroll()) {
                        injector.tryHandleRightBarZoomWheel(v)
                        return@setOnGenericMotionListener true
                    }
                }
                false
            }
        }

        // Top flexible spacer (mirrors TopWindowBarOverlay's horizontal centering spacers).
        panel.addView(View(displayContext).apply {
            layoutParams = LinearLayout.LayoutParams(1, 0, 1f)
        })

        // Header row: "Side Mode" + live Zoom % badge.
        val headerRow = LinearLayout(displayContext).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).also { it.bottomMargin = (9 * density).toInt() }
        }
        val title = TextView(displayContext).apply {
            text = "Side Mode"
            setTextSize(TypedValue.COMPLEX_UNIT_PX, 11f * density)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        headerTitleView = title
        val badge = TextView(displayContext).apply {
            text = "100%"
            setTextSize(TypedValue.COMPLEX_UNIT_PX, 10f * density)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setPadding((6 * density).toInt(), (2 * density).toInt(), (6 * density).toInt(), (2 * density).toInt())
        }
        zoomBadgeView = badge
        headerRow.addView(title)
        headerRow.addView(badge)
        panel.addView(headerRow)

        val builtTiles = mutableListOf<TileHolder>()

        // Fullscreen ("Off") wide pill card at top
        val offTile = createTile(
            corner = null,
            label = "Fullscreen",
            contentDesc = "Fullscreen (Side Mode Off)",
            wide = true,
        )
        builtTiles.add(offTile)
        panel.addView(offTile.tileLayout)

        // 2x3 spatial corner grid:
        //   [TL]  [TR]
        //   [TC]  [Center]
        //   [BL]  [BR]
        val rows = listOf(
            SideCorner.TL to SideCorner.TR,
            SideCorner.TC to SideCorner.CENTER,
            SideCorner.BL to SideCorner.BR,
        )
        val colGap = (6 * density).toInt()
        val rowGap = (9 * density).toInt()
        rows.forEach { (leftCorner, rightCorner) ->
            val row = LinearLayout(displayContext).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).also { it.topMargin = rowGap }
            }
            val leftTile = createTile(
                corner = leftCorner,
                label = cornerShortLabel(leftCorner),
                contentDesc = "Side Mode ${cornerShortLabel(leftCorner)}",
                wide = false,
            ).also {
                it.tileLayout.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).also { lp ->
                    lp.rightMargin = colGap / 2
                }
            }
            val rightTile = createTile(
                corner = rightCorner,
                label = cornerShortLabel(rightCorner),
                contentDesc = "Side Mode ${cornerShortLabel(rightCorner)}",
                wide = false,
            ).also {
                it.tileLayout.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).also { lp ->
                    lp.leftMargin = colGap / 2
                }
            }
            builtTiles.add(leftTile)
            builtTiles.add(rightTile)
            row.addView(leftTile.tileLayout)
            row.addView(rightTile.tileLayout)
            panel.addView(row)
        }
        tiles = builtTiles

        // Subtle footer scroll hint
        val footer = TextView(displayContext).apply {
            text = "Scroll \u2195 Zoom"
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.5f * density)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).also { it.topMargin = (10 * density).toInt() }
        }
        footerHintView = footer
        panel.addView(footer)

        // Bottom flexible spacer
        panel.addView(View(displayContext).apply {
            layoutParams = LinearLayout.LayoutParams(1, 0, 1f)
        })

        val panelWidthPx = (146 * density).toInt().coerceAtLeast(180)
        panel.measure(
            View.MeasureSpec.makeMeasureSpec(panelWidthPx, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
        )
        barContentMinH = panel.measuredHeight
        val maxCapH = (displayH * 0.92f).toInt().coerceAtLeast(barContentMinH)
        val targetH = (displayH * (rightBarCfg.heightPct.coerceIn(30, 100) / 100f)).toInt()
            .coerceAtLeast(barContentMinH)
            .coerceAtMost(maxCapH)

        val lp = WindowManager.LayoutParams(
            panelWidthPx,
            targetH,
            overlayHost.windowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = verticalGravityFor(rightBarCfg.position) or Gravity.END
            x = (clampRightBarOffsetDp(rightBarCfg.rightOffsetDp) * BAR_EDGE_OFFSET_BASELINE_DENSITY).toInt()
            y = 0
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN
        }

        try {
            windowManager.addView(panel, lp)
            container = panel
            barParams = lp
            attachRetries = 0
            Log.d(TAG, "Right bar attached on display ${display.displayId}")
        } catch (t: Throwable) {
            Log.e(TAG, "Could not attach right bar (attempt ${attachRetries + 1}/6)", t)
            if (attachRetries < 5) {
                attachRetries++
                val r = Runnable { pendingAttachRetry = null; show() }
                pendingAttachRetry = r
                uiHandler.postDelayed(r, 400L)
            }
            return
        }

        if (rightBarCfg.autoHideAfterSec <= 0 &&
            !com.portalpad.app.service.PortalPadForegroundService.isLeftBarVisible()
        ) {
            setShown(true)
        }

        val s = CoroutineScope(Dispatchers.Main)
        scope = s

        startConfigObservers()
        startZoomStateObserver(s)
        startInteractionCollectors(s)
        refreshTileVisuals()
    }

    private fun createTile(
        corner: SideCorner?,
        label: String,
        contentDesc: String,
        wide: Boolean,
    ): TileHolder {
        val tile = LinearLayout(displayContext).apply {
            orientation = if (wide) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            val padH = (if (wide) 8 else 4) * density
            val padV = (if (wide) 9 else 8) * density
            setPadding(padH.toInt(), padV.toInt(), padH.toInt(), padV.toInt())
            contentDescription = contentDesc
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            )
            setOnClickListener { onTileClicked(corner) }
        }
        val graphic = SidePositionGraphicView(displayContext, corner).apply {
            val gw = ((if (wide) 28 else 26) * density).toInt()
            val gh = ((if (wide) 21 else 19) * density).toInt()
            layoutParams = LinearLayout.LayoutParams(gw, gh).also { lp ->
                if (wide) lp.rightMargin = (6 * density).toInt()
                else lp.bottomMargin = (5 * density).toInt()
            }
        }
        val lbl = TextView(displayContext).apply {
            text = label
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_PX, (if (wide) 11f else 9.5f) * density)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            maxLines = 1
        }
        tile.addView(graphic)
        tile.addView(lbl)
        return TileHolder(corner, tile, graphic, lbl, contentDesc)
    }

    private fun onTileClicked(corner: SideCorner?) {
        val now = SystemClock.uptimeMillis()
        if (now - lastClickAt < CLICK_DEBOUNCE_MS) return
        lastClickAt = now

        notifyInteraction()
        val s = scope ?: return
        val app = PortalPadApp.instance
        s.launch {
            runCatching {
                app.prefs.disableActiveTheaterRoom()
                val sideCfg = app.prefs.sideModeConfig.first()
                if (corner == null) {
                    app.prefs.setSideModeConfig(sideCfg.withAllDisabled())
                    app.prefs.setScreenSizePct(100)
                } else {
                    // Clicking a Side Mode position on the Right Bar applies that position's default zoom (60%).
                    app.prefs.setSideModeConfig(sideCfg.withCornerDefaultZoom(corner))
                }
            }.onFailure {
                Log.w(TAG, "Right bar tile click update failed for corner=$corner", it)
            }
        }
    }

    /** Called by [InputInjector] when a scroll-to-zoom event happens while the Right Bar is visible. */
    fun notifyScrollInteraction() {
        notifyInteraction()
    }

    private fun notifyInteraction() {
        if (shown) scheduleAutoHide()
    }

    private fun startConfigObservers() {
        val app = PortalPadApp.instance
        configObserverScope?.cancel()
        configObserverScope = CoroutineScope(Dispatchers.Main).also { obs ->
            obs.launch {
                app.prefs.rightBarConfig.collect { cfg ->
                    val sizeChanged = cfg.sizePct != rightBarCfg.sizePct
                    val delayChanged = cfg.revealDelayMs != rightBarCfg.revealDelayMs
                    val hideChanged = cfg.autoHideAfterSec != rightBarCfg.autoHideAfterSec
                    rightBarCfg = cfg
                    if (delayChanged) {
                        rightEdgeDwellJob?.cancel()
                        rightEdgeDwellJob = null
                    }
                    if (hideChanged && cfg.autoHideAfterSec <= 0) {
                        suppressedByOppositeBar = false
                    }
                    if (cfg.autoHideAfterSec <= 0 && !shown && container != null && !sizeChanged && !suppressedByOppositeBar) {
                        setShown(true)
                    } else if (hideChanged && shown && !sizeChanged) {
                        scheduleAutoHide()
                    }
                    if (sizeChanged && container != null) {
                        pendingSizeRecreate?.let { uiHandler.removeCallbacks(it) }
                        val r = Runnable { dismiss(); show() }
                        pendingSizeRecreate = r
                        uiHandler.postDelayed(r, 150L)
                    } else {
                        restyleInPlace()
                        updateZoneHighlight()
                    }
                }
            }
            obs.launch {
                app.rightBarZonePreviewActive.collect { active ->
                    zonePreviewActive = active
                    if (active) suppressedByOppositeBar = false
                    updateZoneHighlight()
                    if (active) setShown(true) else if (rightBarCfg.autoHideAfterSec > 0) setShown(false)
                }
            }
        }
    }

    private fun startZoomStateObserver(s: CoroutineScope) {
        val app = PortalPadApp.instance
        zoomStateJob?.cancel()
        zoomStateJob = s.launch {
            val prefsFlow = combine(
                app.prefs.screenSizePct,
                app.prefs.sideModeConfig,
                app.prefs.activeSideInterface,
                app.prefs.perAppSizeConfig,
            ) { pct, sideCfg, iface, perApp ->
                Quad(pct, sideCfg, iface, perApp)
            }
            combine(
                prefsFlow,
                app.activeExternalPackage,
                app.isFullscreenMediaPlaying,
            ) { q, pkg, fsPlaying ->
                RightBarZoomController.currentZoomSummary(
                    screenSizePct = q.pct,
                    sideModeConfig = q.sideCfg,
                    activeSideInterface = q.iface,
                    perAppSizeConfig = q.perApp,
                    activeExternalPackage = pkg,
                    isFullscreenMediaPlaying = fsPlaying,
                )
            }.collect { (corner, pct) ->
                activeCorner = corner
                activeZoomPct = pct
                refreshTileVisuals()
            }
        }
    }

    private data class Quad(
        val pct: Int,
        val sideCfg: SideModeConfig,
        val iface: SideInterface,
        val perApp: com.portalpad.app.data.PerAppSizeConfig,
    )

    private fun startInteractionCollectors(s: CoroutineScope) {
        revealJob = s.launch {
            injector.cursorPosition.collect { (x, y) ->
                if (PortalPadApp.instance.widgetOverlayOpen.value) {
                    rightEdgeDwellJob?.cancel()
                    rightEdgeDwellJob = null
                    if (shown) setShown(false)
                    return@collect
                }
                val zoneW = rightBarCfg.revealZoneWidthPx.coerceIn(2, 200).toFloat()
                val bandH = displayH * (rightBarCfg.revealZoneHeightPct.coerceIn(10, 100) / 100f)
                val yLo = when (rightBarCfg.position) {
                    RightBarPosition.TOP -> 0f
                    RightBarPosition.BOTTOM -> displayH - bandH
                    RightBarPosition.CENTER -> (displayH - bandH) / 2f
                }
                val inBand = y >= yLo && y <= yLo + bandH
                val inEdgeZone = x >= displayW - zoneW && inBand

                if (inEdgeZone) {
                    suppressedByOppositeBar = false
                }
                if (shown && cursorOverBarAt(x, y)) {
                    return@collect
                }
                if (!inEdgeZone) {
                    suppressRevealUntilExit = false
                    rightEdgeDwellJob?.cancel()
                    rightEdgeDwellJob = null
                }
                if (rightBarCfg.autoHideAfterSec <= 0) {
                    if (!shown && !suppressedByOppositeBar) setShown(true)
                    return@collect
                }
                if (zonePreviewActive) {
                    if (!shown) setShown(true)
                    return@collect
                }
                val dwellMs = snapRevealDelayMs(rightBarCfg.revealDelayMs).toLong()
                if (inEdgeZone && !shown && !suppressRevealUntilExit) {
                    if (dwellMs <= 0L) {
                        rightEdgeDwellJob?.cancel()
                        rightEdgeDwellJob = null
                        setShown(true)
                    } else if (rightEdgeDwellJob?.isActive != true) {
                        rightEdgeDwellJob = s.launch {
                            delay(dwellMs)
                            rightEdgeDwellJob = null
                            if (!shown && !suppressRevealUntilExit &&
                                !PortalPadApp.instance.widgetOverlayOpen.value
                            ) {
                                setShown(true)
                            }
                        }
                    }
                }
            }
        }

        clickJob = s.launch {
            injector.clickEvents.collect { (x, y) ->
                if (!isShownNow()) return@collect
                val loc = IntArray(2)
                for (tile in tiles) {
                    tile.tileLayout.getLocationOnScreen(loc)
                    val left = loc[0]
                    val top = loc[1]
                    if (x >= left && x <= left + tile.tileLayout.width &&
                        y >= top && y <= top + tile.tileLayout.height
                    ) {
                        flashTile(tile.tileLayout)
                        tile.tileLayout.performClick()
                        break
                    }
                }
            }
        }

        hoverJob = s.launch {
            injector.cursorPosition.collect { (x, y) ->
                if (!isShownNow()) {
                    setHovered(null)
                    return@collect
                }
                val loc = IntArray(2)
                var over: LinearLayout? = null
                for (tile in tiles) {
                    tile.tileLayout.getLocationOnScreen(loc)
                    if (x >= loc[0] && x <= loc[0] + tile.tileLayout.width &&
                        y >= loc[1] && y <= loc[1] + tile.tileLayout.height
                    ) {
                        over = tile.tileLayout
                        break
                    }
                }
                setHovered(over)
            }
        }
    }

    private fun refreshTileVisuals() {
        val gc = barGlyphColor()
        val muted = (gc and 0x00FFFFFF) or 0xA8000000.toInt()
        val isLight = Color.luminance(rightBarCfg.style.colorAInt()) +
            Color.luminance(rightBarCfg.style.colorBInt()) >= 1f
        val accentActive = "#EF4444".toColorInt()
        val accentBright = "#F87171".toColorInt()
        val borderDefault = if (isLight) "#2E000000".toColorInt() else "#2EFFFFFF".toColorInt()
        val fillDefault = if (isLight) "#14000000".toColorInt() else "#14FFFFFF".toColorInt()
        val fillSelected = "#38DC2626".toColorInt()

        headerTitleView?.setTextColor(gc)
        footerHintView?.setTextColor(muted)
        zoomBadgeView?.apply {
            text = "${activeZoomPct}%"
            val zoomedOrSide = activeCorner != null || activeZoomPct < 100
            setTextColor(if (zoomedOrSide) accentBright else gc)
            background = GradientDrawable().apply {
                cornerRadius = 7f * density
                setColor(if (zoomedOrSide) "#38DC2626".toColorInt() else fillDefault)
                setStroke((1 * density).toInt().coerceAtLeast(1), if (zoomedOrSide) accentActive else borderDefault)
            }
        }

        for (t in tiles) {
            val selected = t.corner == activeCorner
            val hovered = t.tileLayout === hoveredTile
            val tileAccent = if (t.corner == null) accentBright else accentActive
            t.graphicView.setVisualState(selected = selected, activeColor = tileAccent, inactiveColor = muted)
            t.labelView.setTextColor(if (selected) gc else muted)
            t.labelView.typeface = Typeface.create(Typeface.DEFAULT, if (selected) Typeface.BOLD else Typeface.NORMAL)
            t.tileLayout.background = GradientDrawable().apply {
                cornerRadius = 9f * density
                val bg = when {
                    selected -> fillSelected
                    hovered -> if (isLight) "#22DC2626".toColorInt() else "#24EF4444".toColorInt()
                    else -> fillDefault
                }
                setColor(bg)
                val stroke = when {
                    selected -> tileAccent
                    hovered -> accentBright
                    else -> borderDefault
                }
                setStroke((1 * density).toInt().coerceAtLeast(1), stroke)
            }
        }
    }

    private fun setHovered(tile: LinearLayout?) {
        if (hoveredTile === tile) return
        hoveredTile = tile
        refreshTileVisuals()
    }

    private fun flashTile(tile: LinearLayout) {
        tile.animate()?.cancel()
        tile.scaleX = 0.94f
        tile.scaleY = 0.94f
        tile.animate()?.scaleX(1f)?.scaleY(1f)?.setDuration(120L)?.start()
    }

    /** Immediately hides this bar because the Left Bar was opened (single-bar mutual exclusion). */
    fun hideForExclusiveSideBar() {
        rightEdgeDwellJob?.cancel()
        rightEdgeDwellJob = null
        suppressedByOppositeBar = true
        setShown(false, notifyService = false)
    }

    private fun setShown(visible: Boolean, notifyService: Boolean = true) {
        val becameVisible = visible && !shown
        shown = visible
        container?.visibility = if (visible) View.VISIBLE else View.GONE
        if (visible) {
            if (becameVisible && notifyService) {
                com.portalpad.app.service.PortalPadForegroundService.onRightBarShown()
            }
            scheduleAutoHide()
        } else {
            autoHideJob?.cancel()
            autoHideJob = null
            setHovered(null)
        }
    }

    private fun scheduleAutoHide() {
        autoHideJob?.cancel()
        autoHideJob = null
        if (zonePreviewActive) return
        val secs = rightBarCfg.autoHideAfterSec
        if (secs <= 0) return
        val s = scope ?: return
        autoHideJob = s.launch {
            while (true) {
                delay(secs * 1000L)
                if (!shown) return@launch
                if (cursorOverBar()) continue
                suppressRevealUntilExit = true
                setShown(false)
                return@launch
            }
        }
    }

    private fun cursorOverBar(): Boolean = runCatching {
        val (x, y) = injector.cursorPosition.value
        cursorOverBarAt(x, y)
    }.getOrDefault(false)

    private fun cursorOverBarAt(x: Float, y: Float, pad: Float = 12f): Boolean = runCatching {
        val c = container ?: return@runCatching false
        if (c.visibility != View.VISIBLE || c.width == 0) return@runCatching false
        val loc = IntArray(2)
        c.getLocationOnScreen(loc)
        x >= loc[0] - pad && x <= loc[0] + c.width + pad &&
            y >= loc[1] - pad && y <= loc[1] + c.height + pad
    }.getOrDefault(false)

    fun isVisibleControlAt(x: Float, y: Float): Boolean = runCatching {
        if (!isShownNow()) return@runCatching false
        val loc = IntArray(2)
        tiles.any { t ->
            t.tileLayout.getLocationOnScreen(loc)
            x >= loc[0] && x <= loc[0] + t.tileLayout.width &&
                y >= loc[1] && y <= loc[1] + t.tileLayout.height
        }
    }.getOrDefault(false)

    fun isVisibleBarAt(x: Float, y: Float): Boolean =
        isShownNow() && cursorOverBarAt(x, y, pad = 0f)

    private fun updateZoneHighlight() {
        if (!zonePreviewActive) {
            zoneHighlightView?.let { runCatching { windowManager.removeView(it) } }
            zoneHighlightView = null
            zoneHighlightParams = null
            return
        }
        val zoneW = rightBarCfg.revealZoneWidthPx.coerceIn(2, 200)
        val bandH = (displayH * (rightBarCfg.revealZoneHeightPct.coerceIn(10, 100) / 100f)).toInt()
            .coerceAtLeast(1)
        val gravityY = verticalGravityFor(rightBarCfg.position)
        runCatching {
            val existing = zoneHighlightView
            if (existing == null) {
                val v = View(displayContext).apply {
                    setBackgroundColor(rightBarCfg.zoneHighlightColor.toInt())
                }
                val lp = WindowManager.LayoutParams(
                    zoneW,
                    bandH,
                    overlayHost.windowType,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                    PixelFormat.TRANSLUCENT,
                ).apply {
                    gravity = gravityY or Gravity.END
                    x = 0
                    y = 0
                }
                windowManager.addView(v, lp)
                zoneHighlightView = v
                zoneHighlightParams = lp
            } else {
                existing.setBackgroundColor(rightBarCfg.zoneHighlightColor.toInt())
                zoneHighlightParams?.let { p ->
                    p.width = zoneW
                    p.height = bandH
                    p.gravity = gravityY or Gravity.END
                    windowManager.updateViewLayout(existing, p)
                }
            }
        }.onFailure { Log.w(TAG, "RightBar updateZoneHighlight failed", it) }
    }

    private fun restyleInPlace() {
        val bar = container ?: return
        runCatching {
            bar.background = buildBarBackground()
            refreshTileVisuals()
            barParams?.let { p ->
                val maxCapH = (displayH * 0.92f).toInt().coerceAtLeast(barContentMinH)
                p.height = (displayH * (rightBarCfg.heightPct.coerceIn(30, 100) / 100f)).toInt()
                    .coerceAtLeast(barContentMinH)
                    .coerceAtMost(maxCapH)
                p.gravity = verticalGravityFor(rightBarCfg.position) or Gravity.END
                p.x = (clampRightBarOffsetDp(rightBarCfg.rightOffsetDp) * BAR_EDGE_OFFSET_BASELINE_DENSITY).toInt()
                runCatching { windowManager.updateViewLayout(bar, p) }
            }
        }.onFailure { Log.w(TAG, "RightBar restyleInPlace failed", it) }
    }

    private fun buildBarBackground(): GradientDrawable = GradientDrawable(
        rightBarCfg.style.drawableOrientation(),
        rightBarCfg.style.drawableColors(),
    ).apply {
        gradientType = rightBarCfg.style.gradientType.toGradientDrawableType()
        if (gradientType != GradientDrawable.LINEAR_GRADIENT) {
            setGradientCenter(rightBarCfg.style.centerXFrac(), rightBarCfg.style.centerYFrac())
            gradientRadius = rightBarCfg.style.radiusFrac() * displayH
        }
        rightBarCfg.style.drawableOffsets()?.let { setColors(rightBarCfg.style.drawableColors(), it) }
        cornerRadius = rightBarCfg.style.cornerRadiusDp * density
        setStroke((1 * density).toInt().coerceAtLeast(1), "#997F1D1D".toColorInt())
    }

    private fun barGlyphColor(): Int {
        val lum = (Color.luminance(rightBarCfg.style.colorAInt()) +
            Color.luminance(rightBarCfg.style.colorBInt())) / 2f
        return if (lum < 0.5f) "#F2F2F5".toColorInt() else "#15131A".toColorInt()
    }

    private fun verticalGravityFor(pos: RightBarPosition): Int = when (pos) {
        RightBarPosition.TOP -> Gravity.TOP
        RightBarPosition.BOTTOM -> Gravity.BOTTOM
        RightBarPosition.CENTER -> Gravity.CENTER_VERTICAL
    }

    private fun cornerShortLabel(c: SideCorner): String = when (c) {
        SideCorner.TL -> "TL"
        SideCorner.CENTER -> "Center"
        SideCorner.TC -> "TC"
        SideCorner.TR -> "TR"
        SideCorner.BL -> "BL"
        SideCorner.BR -> "BR"
    }

    fun dismiss() {
        pendingAttachRetry?.let { uiHandler.removeCallbacks(it) }; pendingAttachRetry = null
        attachRetries = 0
        pendingSizeRecreate?.let { uiHandler.removeCallbacks(it) }; pendingSizeRecreate = null
        rightEdgeDwellJob?.cancel(); rightEdgeDwellJob = null
        revealJob?.cancel(); revealJob = null
        autoHideJob?.cancel(); autoHideJob = null
        clickJob?.cancel(); clickJob = null
        hoverJob?.cancel(); hoverJob = null
        zoomStateJob?.cancel(); zoomStateJob = null
        configObserverScope?.cancel(); configObserverScope = null
        zoneHighlightView?.let { runCatching { windowManager.removeView(it) } }
        zoneHighlightView = null
        zoneHighlightParams = null
        scope?.cancel()
        scope = null
        shown = false
        suppressedByOppositeBar = false
        hoveredTile = null
        tiles = emptyList()
        container?.let { runCatching { windowManager.removeView(it) } }
        container = null
        barParams = null
        zoomBadgeView = null
        headerTitleView = null
        footerHintView = null
    }

    /**
     * Custom-drawn miniature 16:9 screen frame graphic mirroring the touchpad Side Mode
     * corner/fullscreen icons (`SideModeCornerGlyph` / `SideModeFullscreenGlyph`).
     */
    private class SidePositionGraphicView(
        context: Context,
        private val corner: SideCorner?,
    ) : View(context) {
        private var selected = false
        private var activeColor = "#EF4444".toColorInt()
        private var inactiveColor = "#B0B4C0".toColorInt()
        private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        private val rect = RectF()

        fun setVisualState(selected: Boolean, activeColor: Int, inactiveColor: Int) {
            this.selected = selected
            this.activeColor = activeColor
            this.inactiveColor = inactiveColor
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 2f || h <= 2f) return
            val baseColor = if (selected) activeColor else inactiveColor
            val sw = (h * 0.09f).coerceAtLeast(1.5f)
            val strokeAlpha = if (corner == null) {
                if (selected) 216 else 140
            } else {
                if (selected) 170 else 115
            }
            strokePaint.strokeWidth = sw
            strokePaint.color = (baseColor and 0x00FFFFFF) or (strokeAlpha shl 24)
            rect.set(sw / 2f, sw / 2f, w - sw / 2f, h - sw / 2f)
            canvas.drawRoundRect(rect, h * 0.22f, h * 0.22f, strokePaint)

            if (corner == null) {
                val insetX = w * 0.13f
                val insetY = h * 0.16f
                val fillAlpha = if (selected) 230 else 110
                fillPaint.color = (baseColor and 0x00FFFFFF) or (fillAlpha shl 24)
                rect.set(
                    insetX,
                    insetY,
                    (w - insetX).coerceAtLeast(insetX + 1f),
                    (h - insetY).coerceAtLeast(insetY + 1f),
                )
                canvas.drawRoundRect(rect, h * 0.12f, h * 0.12f, fillPaint)
            } else {
                val bw = w * 0.40f
                val bh = h * 0.42f
                val pad = w * 0.12f
                val left = when (corner) {
                    SideCorner.TL, SideCorner.BL -> pad
                    SideCorner.CENTER, SideCorner.TC -> (w - bw) / 2f
                    SideCorner.TR, SideCorner.BR -> w - pad - bw
                }
                val top = when (corner) {
                    SideCorner.TL, SideCorner.TC, SideCorner.TR -> pad * 0.7f
                    SideCorner.CENTER -> (h - bh) / 2f
                    SideCorner.BL, SideCorner.BR -> h - pad * 0.7f - bh
                }
                fillPaint.color = baseColor
                rect.set(left, top, left + bw, top + bh)
                canvas.drawRoundRect(rect, h * 0.12f, h * 0.12f, fillPaint)
            }
        }
    }

    companion object {
        private const val TAG = "RightBarOverlay"
        private const val CLICK_DEBOUNCE_MS = 280L
    }
}
