package com.portalpad.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.view.InputDevice
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.portalpad.app.data.ClockTimeFormat
import com.portalpad.app.data.DockConfig
import com.portalpad.app.data.PreferencesRepository
import com.portalpad.app.data.Wallpaper
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Full-screen "home backdrop" shown on the EXTERNAL DISPLAY when it would
 * otherwise be empty (no home app assigned, or all apps closed). Launched onto
 * the virtual display via `am start --display <vdId>` so it behaves like the
 * display's home/launcher — real apps launched later simply cover it.
 *
 * This is a normal PortalPad activity drawing a PortalPad-owned image; it does
 * NOT touch the Android system wallpaper in any way.
 */
class WallpaperActivity : ComponentActivity() {
    private var lastMouseX = Float.NaN
    private var lastMouseY = Float.NaN
    private var mouseHoldTracker: com.portalpad.app.service.MouseLeftHoldTracker? = null

    private fun getOrCreateMouseHoldTracker(app: PortalPadApp): com.portalpad.app.service.MouseLeftHoldTracker {
        mouseHoldTracker?.let { return it }
        return com.portalpad.app.service.MouseLeftHoldTracker(
            actions = object : com.portalpad.app.service.MouseLeftHoldTracker.Actions {
                override fun onPointerMove(dx: Float, dy: Float) {
                    if (!lastMouseX.isNaN() && !lastMouseY.isNaN()) {
                        app.injector.syncExternalCursorPositionQuietly(lastMouseX, lastMouseY)
                        app.injector.notifyExternalMouseMoving()
                    }
                }

                override fun onLeftClick() {
                    app.injector.leftClick()
                }

                override fun onRightClick() {
                    app.injector.rightClick()
                }

                override fun onLongPressStart() {
                    app.injector.kbSeekHoldStart()
                }

                override fun onLongPressEnd() {
                    app.injector.kbSeekHoldEnd()
                }

                override fun onDragStart(captionMove: Boolean) {
                    app.injector.dragStart(captionMove)
                }

                override fun onDragMove(dx: Float, dy: Float) {
                    app.injector.dragMove(dx, dy)
                }

                override fun onDragEnd() {
                    app.injector.dragEnd()
                }
            },
        ).also { mouseHoldTracker = it }
    }

    private fun handleUncapturedLeftDown(app: PortalPadApp, ev: MotionEvent) {
        val tracker = getOrCreateMouseHoldTracker(app)
        if (tracker.isLeftHeld()) return
        app.injector.syncExternalCursorPositionQuietly(ev.x, ev.y)
        lastMouseX = ev.x
        lastMouseY = ev.y
        val curType = app.injector.cursorType.value
        val onEdge = curType != com.portalpad.app.service.CursorType.ARROW &&
            curType != com.portalpad.app.service.CursorType.MOVE
        tracker.onLeftDown(
            onResizeEdge = onEdge,
            onCaption = app.injector.cursorOnCaption.value,
            onHandle = app.injector.pressOnHandleNow(),
            onButton = app.injector.pressOnButtonNow(),
        )
    }

    private fun handleUncapturedMouseMove(app: PortalPadApp, ev: MotionEvent) {
        val tracker = getOrCreateMouseHoldTracker(app)
        if (tracker.isLeftHeld()) {
            val dx = if (lastMouseX.isNaN()) 0f else ev.x - lastMouseX
            val dy = if (lastMouseY.isNaN()) 0f else ev.y - lastMouseY
            lastMouseX = ev.x
            lastMouseY = ev.y
            tracker.onMove(dx, dy)
        } else if (!app.injector.isLikelyOwnInjectedHover(ev.x, ev.y)) {
            lastMouseX = ev.x
            lastMouseY = ev.y
            app.injector.syncExternalCursorPositionQuietly(ev.x, ev.y)
            app.injector.notifyExternalMouseMoving()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        instance = this
        val app = applicationContext as PortalPadApp
        // Safety guard: this backdrop is only meant for the EXTERNAL display in
        // standard PortalPad mode. If Android relocates it to the phone's default
        // display or launches it while Input-Only / reconnect prompt is active,
        // refuse to run and finish cleanly without triggering respawn.
        if (!canRunBackdropNow(app)) {
            intentionalFinish = true
            finish()
            return
        }
        // This backdrop has no text fields and must NEVER summon a keyboard.
        //
        // EVIDENCE (kb1.txt, 2026-07-19): with no soft-input mode declared, this
        // window reached IMMS as softInputMode=STATE_UNSPECIFIED|ADJUST_PAN, and
        // Samsung decided for itself — "startInputOrWindowGainedFocus ...
        // mSelfReportedDisplayId=44" from our own uid, then "IME window vis: 3",
        // i.e. a keyboard on screen with no text field anywhere. It fired every
        // time this window took focus: at session start, and again each time the
        // typing page closed and focus returned here.
        runCatching {
            window.setSoftInputMode(
                android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN,
            )
            window.decorView.pointerIcon =
                android.view.PointerIcon.getSystemIcon(this, android.view.PointerIcon.TYPE_NULL)
        }
        // Read the selected wallpaper + custom path SYNCHRONOUSLY up front so the
        // very first composition already knows what to draw. Without this, the two
        // prefs flows resolve independently and there's a startup window where
        // `wallpaper` is CUSTOM but `customPath` is still null — and because CUSTOM
        // has no drawable fallback (unlike the presets), it falls through to black
        // and may not repaint on the VD until something re-launches it. Seeding the
        // initial values removes that race. (Presets never hit it: their drawable
        // paints immediately.) One-shot DataStore reads, same pattern the service
        // uses for homeAction.
        // Canvas-aware default: on an ultrawide canvas a fresh setup (no explicit
        // pick) should open on a native ultrawide image, not the cropped standard
        // default. Classify the canvas from the display's real size.
        val canvasUltrawide = runCatching {
            val m = android.util.DisplayMetrics().also { @Suppress("DEPRECATION") display?.getRealMetrics(it) }
            Wallpaper.isUltrawideCanvas(m.widthPixels, m.heightPixels)
        }.getOrDefault(false)
        val initialRaw: Wallpaper? = runCatching {
            kotlinx.coroutines.runBlocking { app.prefs.homeWallpaperRaw(canvasUltrawide).first() }
        }.getOrNull()
        val initialCustomPath = runCatching {
            kotlinx.coroutines.runBlocking { app.prefs.customWallpaperPath.first() }
        }.getOrNull()
        val initialClockEnabled = runCatching {
            kotlinx.coroutines.runBlocking {
                app.prefs.bool(PreferencesRepository.Keys.WALLPAPER_CLOCK_ENABLED, default = true).first()
            }
        }.getOrDefault(true)
        val initialDockConfig = runCatching {
            kotlinx.coroutines.runBlocking { app.prefs.dockConfig.first() }
        }.getOrDefault(DockConfig())
        setContent {
            // LIVE canvas classification, keyed on the configuration: a
            // resolution switch resizes the VD IN PLACE and (per the manifest's
            // configChanges=screenSize) does NOT recreate this activity — so the
            // onCreate-time classification went stale and the STANDARD wallpaper
            // stuck on an ultrawide canvas (log: scheduleConfigurationChanged
            // delivered to the live record at the 3840x1080 resize, no restart).
            // Compose updates LocalConfiguration on exactly that delivery, so
            // keying the re-read on it re-classifies at every resize, both
            // directions. The onCreate-time value stays as the seed/fallback.
            val cfg = androidx.compose.ui.platform.LocalConfiguration.current
            val canvasUltrawideLive = remember(cfg.screenWidthDp, cfg.screenHeightDp) {
                runCatching {
                    val m = android.util.DisplayMetrics().also {
                        @Suppress("DEPRECATION") display?.getRealMetrics(it)
                    }
                    Wallpaper.isUltrawideCanvas(m.widthPixels, m.heightPixels)
                }.getOrDefault(canvasUltrawide)
            }
            val raw by remember(canvasUltrawideLive) {
                app.prefs.homeWallpaperRaw(canvasUltrawideLive)
            }.collectAsState(initial = initialRaw)
            val customPath by app.prefs.customWallpaperPath.collectAsState(initial = initialCustomPath)
            val clockEnabled by app.prefs.bool(
                PreferencesRepository.Keys.WALLPAPER_CLOCK_ENABLED,
                default = true,
            ).collectAsState(initial = initialClockEnabled)
            val dockConfig by app.prefs.dockConfig.collectAsState(initial = initialDockConfig)
            val wallpaper = raw ?: Wallpaper.effectiveDefault(canvasUltrawideLive)
            // GREY-BACKDROP FIX: on a freshly (re)created VD (e.g. replug) the first
            // presented frame can be the grey window background before the wallpaper
            // Image composes/draws, and the follow-up frame doesn't reliably fire on
            // its own on the VD — leaving a grey backdrop until something relaunches
            // it. Nudge a few extra recomposition+draw passes shortly after launch so
            // the content is guaranteed to paint, with no relaunch/flicker. Harmless
            // once it's already painted (redraws the same content).
            val repaintKick = remember { androidx.compose.runtime.mutableStateOf(0) }
            androidx.compose.runtime.LaunchedEffect(Unit) {
                repeat(4) { kotlinx.coroutines.delay(200); repaintKick.value++ }
            }
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .pointerInput(Unit) {
                        detectVerticalDragGestures { _, dragAmount ->
                            if (dragAmount != 0f) {
                                app.injector.notifyPageScroll(dragAmount)
                            }
                        }
                    },
            ) {
                androidx.compose.runtime.key(repaintKick.value) {
                    val res = wallpaper.drawableRes
                    when {
                    wallpaper == Wallpaper.CUSTOM && customPath != null -> {
                        val bmp = remember(customPath) {
                            runCatching { android.graphics.BitmapFactory.decodeFile(customPath) }.getOrNull()
                        }
                        if (bmp != null) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = null,
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop,
                            )
                        }
                    }
                    res != null -> {
                        Image(
                            painter = painterResource(res),
                            contentDescription = null,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop,
                        )
                    }
                    // NONE / ALL_BLACK (or CUSTOM with no path) → black background above.
                }
                }
                WallpaperClockOverlay(
                    visible = clockEnabled,
                    timeFormat = dockConfig.clockTimeFormat,
                    modifier = Modifier.align(Alignment.TopStart),
                )
            }
        }
    }

    @Composable
    private fun WallpaperClockOverlay(
        visible: Boolean,
        timeFormat: ClockTimeFormat,
        modifier: Modifier = Modifier,
    ) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(220)),
            exit = fadeOut(tween(180)),
            modifier = modifier,
        ) {
            val ctx = LocalContext.current
            var nowMillis by remember { mutableStateOf(System.currentTimeMillis()) }

            LaunchedEffect(Unit) {
                while (true) {
                    val current = System.currentTimeMillis()
                    nowMillis = current
                    val msToNextMinute = 60_000L - (current % 60_000L)
                    delay(msToNextMinute.coerceAtLeast(1_000L))
                }
            }

            DisposableEffect(ctx) {
                val filter = IntentFilter().apply {
                    addAction(Intent.ACTION_TIME_TICK)
                    addAction(Intent.ACTION_TIME_CHANGED)
                    addAction(Intent.ACTION_TIMEZONE_CHANGED)
                }
                val receiver = object : BroadcastReceiver() {
                    override fun onReceive(context: Context?, intent: Intent?) {
                        nowMillis = System.currentTimeMillis()
                    }
                }
                runCatching {
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                        ctx.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
                    } else {
                        @Suppress("DEPRECATION")
                        ctx.registerReceiver(receiver, filter)
                    }
                }
                onDispose {
                    runCatching { ctx.unregisterReceiver(receiver) }
                }
            }

            val is24Hour = when (timeFormat) {
                ClockTimeFormat.H24 -> true
                ClockTimeFormat.H12 -> false
                ClockTimeFormat.AUTO -> android.text.format.DateFormat.is24HourFormat(ctx)
            }
            val timeText = remember(nowMillis / 60_000L, is24Hour) {
                formatClockTime(nowMillis, is24Hour)
            }
            val dateText = remember(nowMillis / 60_000L) {
                formatClockDate(nowMillis)
            }

            Column(
                modifier = Modifier.padding(start = 32.dp, top = 28.dp),
            ) {
                Text(
                    text = timeText,
                    color = Color.White.copy(alpha = 0.72f),
                    fontSize = 54.sp,
                    fontWeight = FontWeight.Light,
                    fontFamily = FontFamily.SansSerif,
                    letterSpacing = (-1.2).sp,
                    style = TextStyle(
                        fontFeatureSettings = "tnum",
                        shadow = Shadow(
                            color = Color.Black.copy(alpha = 0.36f),
                            offset = Offset(0f, 2f),
                            blurRadius = 14f,
                        ),
                    ),
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = dateText,
                    color = Color.White.copy(alpha = 0.56f),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    fontFamily = FontFamily.SansSerif,
                    letterSpacing = 0.5.sp,
                    style = TextStyle(
                        shadow = Shadow(
                            color = Color.Black.copy(alpha = 0.32f),
                            offset = Offset(0f, 1.5f),
                            blurRadius = 10f,
                        ),
                    ),
                )
            }
        }
    }

    override fun dispatchGenericMotionEvent(ev: MotionEvent): Boolean {
        val app = applicationContext as? PortalPadApp
        if (app != null &&
            (ev.source and InputDevice.SOURCE_MOUSE) == InputDevice.SOURCE_MOUSE
        ) {
            if (ev.actionMasked == MotionEvent.ACTION_SCROLL) {
                val v = ev.getAxisValue(MotionEvent.AXIS_VSCROLL)
                if (!app.injector.isLikelyOwnInjectedScroll()) {
                    if (com.portalpad.app.service.PortalPadForegroundService.isRightBarVisible()) {
                        if (v != 0f) {
                            app.injector.tryHandleRightBarZoomWheel(v)
                        }
                        return true
                    }
                    if (app.injector.tryHandleLeftBarZoomWheel(v)) {
                        return true
                    }
                    if (v != 0f) {
                        app.injector.notifyPageScroll(v * 40f)
                    }
                }
            }
            if (!app.btMouse.running && app.btMouse.isUserEnabled) {
                val dev = InputDevice.getDevice(ev.deviceId)
                val isRealExternal = dev != null && !dev.isVirtual
                if (isRealExternal) {
                    when (ev.actionMasked) {
                        MotionEvent.ACTION_HOVER_MOVE,
                        MotionEvent.ACTION_MOVE,
                        -> {
                            handleUncapturedMouseMove(app, ev)
                        }
                        MotionEvent.ACTION_BUTTON_PRESS -> {
                            when (ev.actionButton) {
                                MotionEvent.BUTTON_PRIMARY -> {
                                    handleUncapturedLeftDown(app, ev)
                                    return true
                                }
                                MotionEvent.BUTTON_SECONDARY -> {
                                    app.injector.syncExternalCursorPositionQuietly(ev.x, ev.y)
                                    app.injector.rightClick()
                                    return true
                                }
                            }
                        }
                        MotionEvent.ACTION_BUTTON_RELEASE -> {
                            if (ev.actionButton == MotionEvent.BUTTON_PRIMARY) {
                                getOrCreateMouseHoldTracker(app).onLeftUp()
                                return true
                            }
                        }
                    }
                }
            }
        }
        return super.dispatchGenericMotionEvent(ev)
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        val app = applicationContext as? PortalPadApp
        if (app != null &&
            (ev.source and InputDevice.SOURCE_MOUSE) == InputDevice.SOURCE_MOUSE &&
            !app.btMouse.running && app.btMouse.isUserEnabled
        ) {
            val dev = InputDevice.getDevice(ev.deviceId)
            val isRealExternal = dev != null && !dev.isVirtual
            if (isRealExternal) {
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        if ((ev.buttonState and MotionEvent.BUTTON_SECONDARY) != 0 ||
                            ev.actionButton == MotionEvent.BUTTON_SECONDARY
                        ) {
                            app.injector.syncExternalCursorPositionQuietly(ev.x, ev.y)
                            app.injector.rightClick()
                            return true
                        }
                        if ((ev.buttonState and MotionEvent.BUTTON_PRIMARY) != 0 ||
                            ev.actionButton == MotionEvent.BUTTON_PRIMARY ||
                            ev.buttonState == 0
                        ) {
                            handleUncapturedLeftDown(app, ev)
                            return true
                        }
                    }
                    MotionEvent.ACTION_MOVE -> {
                        if (mouseHoldTracker?.isLeftHeld() == true) {
                            handleUncapturedMouseMove(app, ev)
                            return true
                        }
                    }
                    MotionEvent.ACTION_UP -> {
                        if (mouseHoldTracker?.isLeftHeld() == true) {
                            handleUncapturedMouseMove(app, ev)
                            mouseHoldTracker?.onLeftUp()
                            return true
                        }
                    }
                    MotionEvent.ACTION_CANCEL -> {
                        if (mouseHoldTracker?.isLeftHeld() == true) {
                            mouseHoldTracker?.cancel()
                            return true
                        }
                    }
                }
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    override fun onPause() {
        mouseHoldTracker?.cancel()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        val app = applicationContext as? PortalPadApp
        // Re-check on resume: if migrated to phone or Input-Only / reconnect prompt became active, bail cleanly.
        if (app != null && !canRunBackdropNow(app)) {
            intentionalFinish = true
            finish()
            return
        }
        if (app != null && !app.launchedRecently(1500L)) {
            app.clearActiveExternalAppState()
        }
    }

    override fun onDestroy() {
        mouseHoldTracker?.cancel()
        mouseHoldTracker = null
        super.onDestroy()
        val wasIntentional = intentionalFinish
        intentionalFinish = false
        if (instance === this) instance = null
        val app = applicationContext as? PortalPadApp
        val allowed = app != null && canRunBackdropNow(app)
        if (!wasIntentional && allowed) {
            com.portalpad.app.service.PortalPadForegroundService.onBackdropDestroyedUnexpectedly()
        }
    }

    private fun isOnDefaultDisplay(): Boolean {
        val displayId = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            runCatching { display?.displayId }.getOrNull()
        } else {
            @Suppress("DEPRECATION")
            runCatching { windowManager.defaultDisplay?.displayId }.getOrNull()
        }
        return displayId == android.view.Display.DEFAULT_DISPLAY
    }

    private fun canRunBackdropNow(app: PortalPadApp): Boolean = canRunBackdrop(
        onDefaultDisplay = isOnDefaultDisplay(),
        inputOnlyMode = app.isInputOnlyMode(),
        reconnectPromptActive = app.reconnectModePrompt.value != null,
    )

    companion object {
        @Volatile private var instance: WallpaperActivity? = null

        /** Set by [finishIfShowing] so onDestroy can distinguish OUR finish
         *  (external unplug) from an external task removal (recents swipe /
         *  trim). Only the latter triggers a self-heal relaunch. */
        @Volatile private var intentionalFinish = false

        internal fun canRunBackdrop(
            onDefaultDisplay: Boolean,
            inputOnlyMode: Boolean,
            reconnectPromptActive: Boolean,
        ): Boolean = !onDefaultDisplay && !inputOnlyMode && !reconnectPromptActive

        internal fun formatClockTime(
            nowMillis: Long,
            is24Hour: Boolean,
            locale: Locale = Locale.getDefault(),
        ): String = SimpleDateFormat(if (is24Hour) "HH:mm" else "h:mm a", locale)
            .format(Date(nowMillis))

        internal fun formatClockDate(
            nowMillis: Long,
            locale: Locale = Locale.getDefault(),
        ): String = SimpleDateFormat("EEE, MMM d", locale)
            .format(Date(nowMillis))

        /** Finish the backdrop activity if it's currently showing. Called on
         *  external-display disconnect so the orphaned task can't migrate to the
         *  phone screen. */
        fun finishIfShowing() {
            intentionalFinish = true
            instance?.let { act -> act.runOnUiThread { runCatching { act.finish() } } }
            instance = null
        }

    }
}
