package com.portalpad.app.presentation

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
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
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.graphics.toColorInt
import com.portalpad.app.PortalPadApp
import com.portalpad.app.data.BAR_EDGE_OFFSET_BASELINE_DENSITY
import com.portalpad.app.data.LeftBarConfig
import com.portalpad.app.data.LeftBarPosition
import com.portalpad.app.data.LeftBarZoomController
import com.portalpad.app.data.TheaterRoom
import com.portalpad.app.data.clampLeftBarOffsetDp
import com.portalpad.app.data.snapRevealDelayMs
import com.portalpad.app.data.toGradientDrawableType
import com.portalpad.app.service.InputInjector
import com.portalpad.app.service.PortalPadForegroundService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first

/**
 * Left-edge floating Theater Mode & Zoom bar overlay for the external display.
 *
 * Mirrors [RightBarOverlay]'s Crimson Red theme, proportions (~38% height),
 * auto-hide/reveal dwell logic, and customization hooks, while presenting:
 * - "Off" (Regular Fullscreen) wide card
 * - 7 Theater room cards with downsampled room photo thumbnails and crimson highlights
 * - Click always applies the default 65% Theater zoom
 * - Scroll-to-zoom ONLY when a Theater room is currently selected (`active && zoom < 100`)
 * - Mutual exclusion: revealing Left Bar immediately closes Right Bar (and vice versa)
 */
class LeftBarOverlay(
    serviceContext: Context,
    private val display: Display,
    private val injector: InputInjector,
) {
    private val overlayHost = OverlayHost.forDisplay(display, serviceContext)
    private val displayContext = overlayHost.context
    private val windowManager = overlayHost.windowManager

    private data class TileHolder(
        val room: TheaterRoom?, // null == Fullscreen (Theater Mode Off)
        val tileLayout: LinearLayout,
        val fullscreenGraphic: FullscreenGraphicView?,
        val screenHighlightView: TheaterScreenHighlightView?,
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
    private val decodedThumbnails = mutableListOf<Bitmap>()
    private var hoveredTile: LinearLayout? = null

    private var zoneHighlightView: View? = null
    private var zoneHighlightParams: WindowManager.LayoutParams? = null
    @Volatile private var zonePreviewActive = false
    @Volatile private var suppressRevealUntilExit = false
    @Volatile private var suppressedByOppositeBar = false

    private var scope: CoroutineScope? = null
    private var configObserverScope: CoroutineScope? = null
    private var revealJob: Job? = null
    private var leftEdgeDwellJob: Job? = null
    private var autoHideJob: Job? = null
    private var clickJob: Job? = null
    private var hoverJob: Job? = null
    private var theaterStateJob: Job? = null

    @Volatile private var shown = false
    @Volatile private var displayW = 0
    @Volatile private var displayH = 0
    @Volatile private var density = 1f
    @Volatile private var leftBarCfg = LeftBarConfig()
    @Volatile private var activeRoom: TheaterRoom? = null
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
        leftBarCfg = runCatching {
            kotlinx.coroutines.runBlocking { app.prefs.leftBarConfig.first() }
        }.getOrDefault(LeftBarConfig())

        val sizeScale = leftBarCfg.sizePct.coerceIn(60, 160) / 100f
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
                    PortalPadApp.instance.theaterFramingActiveCached &&
                    (ev.source and InputDevice.SOURCE_MOUSE) == InputDevice.SOURCE_MOUSE &&
                    ev.actionMasked == MotionEvent.ACTION_SCROLL
                ) {
                    val v = ev.getAxisValue(MotionEvent.AXIS_VSCROLL)
                    if (v != 0f && !injector.isLikelyOwnInjectedScroll()) {
                        if (injector.tryHandleLeftBarZoomWheel(v)) {
                            return@setOnGenericMotionListener true
                        }
                    }
                }
                false
            }
        }

        // Top flexible spacer
        panel.addView(View(displayContext).apply {
            layoutParams = LinearLayout.LayoutParams(1, 0, 1f)
        })

        // Header row: "Theater" + live Zoom % badge.
        val headerRow = LinearLayout(displayContext).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).also { it.bottomMargin = (9 * density).toInt() }
        }
        val title = TextView(displayContext).apply {
            text = "Theater"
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

        // Fullscreen ("Off") wide pill card pinned above room grid
        val offTile = createOffTile()
        builtTiles.add(offTile)
        panel.addView(offTile.tileLayout)

        // Scrollable 2-column grid of the 7 Theater rooms (fits cleanly without scrolling at default size)
        val gridWrapper = ScrollView(displayContext).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).also { it.topMargin = (7 * density).toInt() }
        }
        val gridContainer = LinearLayout(displayContext).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            )
        }
        val colGap = (6 * density).toInt()
        val rowGap = (6 * density).toInt()
        TheaterRoom.entries.chunked(2).forEachIndexed { rowIdx, rowRooms ->
            val row = LinearLayout(displayContext).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).also { if (rowIdx > 0) it.topMargin = rowGap }
            }
            val firstTile = createRoomTile(rowRooms[0]).also {
                it.tileLayout.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).also { lp ->
                    lp.rightMargin = colGap / 2
                }
            }
            builtTiles.add(firstTile)
            row.addView(firstTile.tileLayout)

            if (rowRooms.size > 1) {
                val secondTile = createRoomTile(rowRooms[1]).also {
                    it.tileLayout.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).also { lp ->
                        lp.leftMargin = colGap / 2
                    }
                }
                builtTiles.add(secondTile)
                row.addView(secondTile.tileLayout)
            } else {
                row.addView(View(displayContext).apply {
                    layoutParams = LinearLayout.LayoutParams(0, 1, 1f).also { lp ->
                        lp.leftMargin = colGap / 2
                    }
                })
            }
            gridContainer.addView(row)
        }
        gridWrapper.addView(gridContainer)
        panel.addView(gridWrapper)
        tiles = builtTiles

        // Subtle footer scroll hint
        val footer = TextView(displayContext).apply {
            text = "Scroll \u2195 Zoom"
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.5f * density)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).also { it.topMargin = (9 * density).toInt() }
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
        val maxCapH = (displayH * 0.92f).toInt().coerceAtLeast(180)
        val effectiveMinH = barContentMinH.coerceAtMost(maxCapH)
        val targetH = (displayH * (leftBarCfg.heightPct.coerceIn(30, 100) / 100f)).toInt()
            .coerceAtLeast(effectiveMinH)
            .coerceAtMost(maxCapH)

        // Cap the ScrollView height when the panel height is constrained by maxCapH or small heightPct
        if (barContentMinH > targetH) {
            val overflow = barContentMinH - targetH
            val scrollTargetH = (gridContainer.measuredHeight - overflow).coerceAtLeast((64 * density).toInt())
            (gridWrapper.layoutParams as? LinearLayout.LayoutParams)?.height = scrollTargetH
        }

        val lp = WindowManager.LayoutParams(
            panelWidthPx,
            targetH,
            overlayHost.windowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = verticalGravityFor(leftBarCfg.position) or Gravity.START
            x = (clampLeftBarOffsetDp(leftBarCfg.leftOffsetDp) * BAR_EDGE_OFFSET_BASELINE_DENSITY).toInt()
            y = 0
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN
        }

        try {
            windowManager.addView(panel, lp)
            container = panel
            barParams = lp
            attachRetries = 0
            Log.d(TAG, "Left bar attached on display ${display.displayId}")
        } catch (t: Throwable) {
            Log.e(TAG, "Could not attach left bar (attempt ${attachRetries + 1}/6)", t)
            if (attachRetries < 5) {
                attachRetries++
                val r = Runnable { pendingAttachRetry = null; show() }
                pendingAttachRetry = r
                uiHandler.postDelayed(r, 400L)
            }
            return
        }

        if (leftBarCfg.autoHideAfterSec <= 0 && !PortalPadForegroundService.isRightBarVisible()) {
            setShown(true)
        }

        val s = CoroutineScope(Dispatchers.Main)
        scope = s

        startConfigObservers()
        startTheaterStateObserver(s)
        startInteractionCollectors(s)
        refreshTileVisuals()
    }

    private fun createOffTile(): TileHolder {
        val tile = LinearLayout(displayContext).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            val padH = (8 * density).toInt()
            val padV = (8 * density).toInt()
            setPadding(padH, padV, padH, padV)
            contentDescription = "Fullscreen (Theater Mode Off)"
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            )
            setOnClickListener { onTileClicked(null) }
        }
        val graphic = FullscreenGraphicView(displayContext).apply {
            val gw = (26 * density).toInt()
            val gh = (19 * density).toInt()
            layoutParams = LinearLayout.LayoutParams(gw, gh).also { lp ->
                lp.rightMargin = (6 * density).toInt()
            }
        }
        val lbl = TextView(displayContext).apply {
            text = "Off"
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_PX, 11f * density)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            maxLines = 1
        }
        tile.addView(graphic)
        tile.addView(lbl)
        return TileHolder(
            room = null,
            tileLayout = tile,
            fullscreenGraphic = graphic,
            screenHighlightView = null,
            labelView = lbl,
            contentDescription = "Fullscreen (Theater Mode Off)",
        )
    }

    private fun createRoomTile(room: TheaterRoom): TileHolder {
        val tile = LinearLayout(displayContext).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            val padH = (4 * density).toInt()
            val padV = (4 * density).toInt()
            setPadding(padH, padV, padH, padV)
            contentDescription = "Theater Mode ${room.title}"
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            )
            setOnClickListener { onTileClicked(room) }
        }

        val thumbW = (54 * density).toInt()
        val thumbH = (thumbW * 9f / 16f).toInt().coerceAtLeast(18)
        val radiusPx = 5f * density
        val thumbFrame = FrameLayout(displayContext).apply {
            layoutParams = LinearLayout.LayoutParams(thumbW, thumbH).also { lp ->
                lp.bottomMargin = (3 * density).toInt()
            }
            setBackgroundColor(Color.BLACK)
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, radiusPx)
                }
            }
            clipToOutline = true
        }

        val bmp = decodeRoomThumbnail(room.drawableRes)
        if (bmp != null) decodedThumbnails.add(bmp)
        val imageView = ImageView(displayContext).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            if (bmp != null) setImageBitmap(bmp)
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            )
        }
        val highlightOverlay = TheaterScreenHighlightView(displayContext, room).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            )
        }
        thumbFrame.addView(imageView)
        thumbFrame.addView(highlightOverlay)

        val lbl = TextView(displayContext).apply {
            text = roomShortLabel(room)
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_PX, 8.5f * density)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            )
        }

        tile.addView(thumbFrame)
        tile.addView(lbl)
        return TileHolder(
            room = room,
            tileLayout = tile,
            fullscreenGraphic = null,
            screenHighlightView = highlightOverlay,
            labelView = lbl,
            contentDescription = "Theater Mode ${room.title}",
        )
    }

    private fun decodeRoomThumbnail(drawableRes: Int): Bitmap? = runCatching {
        val opts = BitmapFactory.Options().apply {
            inSampleSize = 32
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        BitmapFactory.decodeResource(displayContext.resources, drawableRes, opts)
    }.getOrNull()

    private fun onTileClicked(room: TheaterRoom?) {
        val now = SystemClock.uptimeMillis()
        if (now - lastClickAt < CLICK_DEBOUNCE_MS) return
        lastClickAt = now

        notifyInteraction()
        val s = scope ?: return
        val app = PortalPadApp.instance
        s.launch {
            runCatching {
                val theaterCfg = app.prefs.theaterModeConfig.first()
                if (room == null) {
                    val updated = theaterCfg.withOff()
                    app.setTheaterFramingActiveCached(false)
                    app.prefs.setTheaterModeConfig(updated)
                } else {
                    // Selecting any Theater room from the Left Bar always starts at 65% default zoom.
                    app.prefs.resetSideModeEnabledForAllInterfaces()
                    val updated = theaterCfg.withRoomSelectedDefaultZoom(room)
                    app.setTheaterFramingActiveCached(updated.isFramingDisplay())
                    app.prefs.setTheaterModeConfig(updated)
                }
            }.onFailure {
                Log.w(TAG, "Left bar tile click update failed for room=$room", it)
            }
        }
    }

    /** Called by [InputInjector] when a scroll-to-zoom event happens while the Left Bar is visible. */
    fun notifyScrollInteraction() {
        notifyInteraction()
    }

    private fun notifyInteraction() {
        if (shown) scheduleAutoHide()
    }

    /** Immediately hides this bar because the Right Bar was opened (single-bar mutual exclusion). */
    fun hideForExclusiveSideBar() {
        leftEdgeDwellJob?.cancel()
        leftEdgeDwellJob = null
        suppressedByOppositeBar = true
        setShown(false, notifyService = false)
    }

    private fun startConfigObservers() {
        val app = PortalPadApp.instance
        configObserverScope?.cancel()
        configObserverScope = CoroutineScope(Dispatchers.Main).also { obs ->
            obs.launch {
                app.prefs.leftBarConfig.collect { cfg ->
                    val sizeChanged = cfg.sizePct != leftBarCfg.sizePct
                    val delayChanged = cfg.revealDelayMs != leftBarCfg.revealDelayMs
                    val hideChanged = cfg.autoHideAfterSec != leftBarCfg.autoHideAfterSec
                    leftBarCfg = cfg
                    if (delayChanged) {
                        leftEdgeDwellJob?.cancel()
                        leftEdgeDwellJob = null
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
                app.leftBarZonePreviewActive.collect { active ->
                    zonePreviewActive = active
                    if (active) suppressedByOppositeBar = false
                    updateZoneHighlight()
                    if (active) setShown(true) else if (leftBarCfg.autoHideAfterSec > 0) setShown(false)
                }
            }
        }
    }

    private fun startTheaterStateObserver(s: CoroutineScope) {
        val app = PortalPadApp.instance
        theaterStateJob?.cancel()
        theaterStateJob = s.launch {
            app.prefs.theaterModeConfig.collect { theaterCfg ->
                app.setTheaterFramingActiveCached(theaterCfg.isFramingDisplay())
                val (room, pct) = LeftBarZoomController.currentTheaterZoomSummary(theaterCfg)
                activeRoom = room
                activeZoomPct = pct
                refreshTileVisuals()
            }
        }
    }

    private fun startInteractionCollectors(s: CoroutineScope) {
        revealJob = s.launch {
            injector.cursorPosition.collect { (x, y) ->
                if (PortalPadApp.instance.widgetOverlayOpen.value) {
                    leftEdgeDwellJob?.cancel()
                    leftEdgeDwellJob = null
                    if (shown) setShown(false)
                    return@collect
                }
                val zoneW = leftBarCfg.revealZoneWidthPx.coerceIn(2, 200).toFloat()
                val bandH = displayH * (leftBarCfg.revealZoneHeightPct.coerceIn(10, 100) / 100f)
                val yLo = when (leftBarCfg.position) {
                    LeftBarPosition.TOP -> 0f
                    LeftBarPosition.BOTTOM -> displayH - bandH
                    LeftBarPosition.CENTER -> (displayH - bandH) / 2f
                }
                val inBand = y >= yLo && y <= yLo + bandH
                val inEdgeZone = x <= zoneW && inBand

                if (inEdgeZone) {
                    suppressedByOppositeBar = false
                }
                if (shown && cursorOverBarAt(x, y)) {
                    return@collect
                }
                if (!inEdgeZone) {
                    suppressRevealUntilExit = false
                    leftEdgeDwellJob?.cancel()
                    leftEdgeDwellJob = null
                }
                if (leftBarCfg.autoHideAfterSec <= 0) {
                    if (!shown && !suppressedByOppositeBar) setShown(true)
                    return@collect
                }
                if (zonePreviewActive) {
                    if (!shown) setShown(true)
                    return@collect
                }
                val dwellMs = snapRevealDelayMs(leftBarCfg.revealDelayMs).toLong()
                if (inEdgeZone && !shown && !suppressRevealUntilExit) {
                    if (dwellMs <= 0L) {
                        leftEdgeDwellJob?.cancel()
                        leftEdgeDwellJob = null
                        setShown(true)
                    } else if (leftEdgeDwellJob?.isActive != true) {
                        leftEdgeDwellJob = s.launch {
                            delay(dwellMs)
                            leftEdgeDwellJob = null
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
        val isLight = Color.luminance(leftBarCfg.style.colorAInt()) +
            Color.luminance(leftBarCfg.style.colorBInt()) >= 1f
        val accentActive = "#EF4444".toColorInt()
        val accentBright = "#F87171".toColorInt()
        val borderDefault = if (isLight) "#2E000000".toColorInt() else "#2EFFFFFF".toColorInt()
        val fillDefault = if (isLight) "#14000000".toColorInt() else "#14FFFFFF".toColorInt()
        val fillSelected = "#38DC2626".toColorInt()

        headerTitleView?.setTextColor(gc)
        footerHintView?.setTextColor(muted)
        zoomBadgeView?.apply {
            text = "${activeZoomPct}%"
            val theaterOn = activeRoom != null
            setTextColor(if (theaterOn) accentBright else gc)
            background = GradientDrawable().apply {
                cornerRadius = 7f * density
                setColor(if (theaterOn) fillSelected else fillDefault)
                setStroke((1 * density).toInt().coerceAtLeast(1), if (theaterOn) accentActive else borderDefault)
            }
        }

        for (t in tiles) {
            val selected = t.room == activeRoom
            val hovered = t.tileLayout === hoveredTile
            val tileAccent = if (t.room == null) accentBright else accentActive
            t.fullscreenGraphic?.setVisualState(selected = selected, activeColor = tileAccent, inactiveColor = muted)
            t.screenHighlightView?.setVisualState(selected = selected, accentColor = accentActive)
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

    private fun setShown(visible: Boolean, notifyService: Boolean = true) {
        val becameVisible = visible && !shown
        shown = visible
        container?.visibility = if (visible) View.VISIBLE else View.GONE
        if (visible) {
            if (becameVisible && notifyService) {
                PortalPadForegroundService.onLeftBarShown()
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
        val secs = leftBarCfg.autoHideAfterSec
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
        val zoneW = leftBarCfg.revealZoneWidthPx.coerceIn(2, 200)
        val bandH = (displayH * (leftBarCfg.revealZoneHeightPct.coerceIn(10, 100) / 100f)).toInt()
            .coerceAtLeast(1)
        val gravityY = verticalGravityFor(leftBarCfg.position)
        runCatching {
            val existing = zoneHighlightView
            if (existing == null) {
                val v = View(displayContext).apply {
                    setBackgroundColor(leftBarCfg.zoneHighlightColor.toInt())
                }
                val lp = WindowManager.LayoutParams(
                    zoneW,
                    bandH,
                    overlayHost.windowType,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                    PixelFormat.TRANSLUCENT,
                ).apply {
                    gravity = gravityY or Gravity.START
                    x = 0
                    y = 0
                }
                windowManager.addView(v, lp)
                zoneHighlightView = v
                zoneHighlightParams = lp
            } else {
                existing.setBackgroundColor(leftBarCfg.zoneHighlightColor.toInt())
                zoneHighlightParams?.let { p ->
                    p.width = zoneW
                    p.height = bandH
                    p.gravity = gravityY or Gravity.START
                    windowManager.updateViewLayout(existing, p)
                }
            }
        }.onFailure { Log.w(TAG, "LeftBar updateZoneHighlight failed", it) }
    }

    private fun restyleInPlace() {
        val bar = container ?: return
        runCatching {
            bar.background = buildBarBackground()
            refreshTileVisuals()
            barParams?.let { p ->
                val maxCapH = (displayH * 0.92f).toInt().coerceAtLeast(180)
                val effectiveMinH = barContentMinH.coerceAtMost(maxCapH)
                p.height = (displayH * (leftBarCfg.heightPct.coerceIn(30, 100) / 100f)).toInt()
                    .coerceAtLeast(effectiveMinH)
                    .coerceAtMost(maxCapH)
                p.gravity = verticalGravityFor(leftBarCfg.position) or Gravity.START
                p.x = (clampLeftBarOffsetDp(leftBarCfg.leftOffsetDp) * BAR_EDGE_OFFSET_BASELINE_DENSITY).toInt()
                runCatching { windowManager.updateViewLayout(bar, p) }
            }
        }.onFailure { Log.w(TAG, "LeftBar restyleInPlace failed", it) }
    }

    private fun buildBarBackground(): GradientDrawable = GradientDrawable(
        leftBarCfg.style.drawableOrientation(),
        leftBarCfg.style.drawableColors(),
    ).apply {
        gradientType = leftBarCfg.style.gradientType.toGradientDrawableType()
        if (gradientType != GradientDrawable.LINEAR_GRADIENT) {
            setGradientCenter(leftBarCfg.style.centerXFrac(), leftBarCfg.style.centerYFrac())
            gradientRadius = leftBarCfg.style.radiusFrac() * displayH
        }
        leftBarCfg.style.drawableOffsets()?.let { setColors(leftBarCfg.style.drawableColors(), it) }
        cornerRadius = leftBarCfg.style.cornerRadiusDp * density
        setStroke((1 * density).toInt().coerceAtLeast(1), "#997F1D1D".toColorInt())
    }

    private fun barGlyphColor(): Int {
        val lum = (Color.luminance(leftBarCfg.style.colorAInt()) +
            Color.luminance(leftBarCfg.style.colorBInt())) / 2f
        return if (lum < 0.5f) "#F2F2F5".toColorInt() else "#15131A".toColorInt()
    }

    private fun verticalGravityFor(pos: LeftBarPosition): Int = when (pos) {
        LeftBarPosition.TOP -> Gravity.TOP
        LeftBarPosition.BOTTOM -> Gravity.BOTTOM
        LeftBarPosition.CENTER -> Gravity.CENTER_VERTICAL
    }

    private fun roomShortLabel(room: TheaterRoom): String = when (room) {
        TheaterRoom.HOME_LIVING_DEN -> "Living"
        TheaterRoom.HOME_BASEMENT_MEDIA -> "Media"
        TheaterRoom.HOME_COZY_DEN -> "Cozy Den"
        TheaterRoom.RED_CARPET -> "Carpet"
        TheaterRoom.VIP_LOUNGE -> "VIP"
        TheaterRoom.IMAX_STARLIGHT -> "IMAX"
        TheaterRoom.HOME_LIVING_SETUP -> "Setup"
    }

    fun dismiss() {
        pendingAttachRetry?.let { uiHandler.removeCallbacks(it) }; pendingAttachRetry = null
        attachRetries = 0
        pendingSizeRecreate?.let { uiHandler.removeCallbacks(it) }; pendingSizeRecreate = null
        leftEdgeDwellJob?.cancel(); leftEdgeDwellJob = null
        revealJob?.cancel(); revealJob = null
        autoHideJob?.cancel(); autoHideJob = null
        clickJob?.cancel(); clickJob = null
        hoverJob?.cancel(); hoverJob = null
        theaterStateJob?.cancel(); theaterStateJob = null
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
        decodedThumbnails.forEach { runCatching { if (!it.isRecycled) it.recycle() } }
        decodedThumbnails.clear()
        barParams = null
        zoomBadgeView = null
        headerTitleView = null
        footerHintView = null
    }

    /** Crimson-themed miniature Fullscreen frame graphic for the "Off" tile. */
    private class FullscreenGraphicView(context: Context) : View(context) {
        private var selected = false
        private var activeColor = "#F87171".toColorInt()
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
            strokePaint.strokeWidth = sw
            strokePaint.color = (baseColor and 0x00FFFFFF) or ((if (selected) 216 else 140) shl 24)
            rect.set(sw / 2f, sw / 2f, w - sw / 2f, h - sw / 2f)
            canvas.drawRoundRect(rect, h * 0.22f, h * 0.22f, strokePaint)

            val insetX = w * 0.13f
            val insetY = h * 0.16f
            fillPaint.color = (baseColor and 0x00FFFFFF) or ((if (selected) 230 else 110) shl 24)
            rect.set(
                insetX,
                insetY,
                (w - insetX).coerceAtLeast(insetX + 1f),
                (h - insetY).coerceAtLeast(insetY + 1f),
            )
            canvas.drawRoundRect(rect, h * 0.12f, h * 0.12f, fillPaint)
        }
    }

    /** Draws the crimson cinema-screen highlight rect over the selected room thumbnail. */
    private class TheaterScreenHighlightView(
        context: Context,
        private val room: TheaterRoom,
    ) : View(context) {
        private var selected = false
        private var accentColor = "#EF4444".toColorInt()
        private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        private val rect = RectF()

        fun setVisualState(selected: Boolean, accentColor: Int) {
            this.selected = selected
            this.accentColor = accentColor
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            if (!selected) return
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 2f || h <= 2f) return
            strokePaint.strokeWidth = (h * 0.06f).coerceAtLeast(1.5f)
            strokePaint.color = (accentColor and 0x00FFFFFF) or (225 shl 24)
            rect.set(
                room.screenLeft * w,
                room.screenTop * h,
                room.screenRight * w,
                room.screenBottom * h,
            )
            canvas.drawRoundRect(rect, 2f, 2f, strokePaint)
        }
    }

    companion object {
        private const val TAG = "LeftBarOverlay"
        private const val CLICK_DEBOUNCE_MS = 280L
    }
}
