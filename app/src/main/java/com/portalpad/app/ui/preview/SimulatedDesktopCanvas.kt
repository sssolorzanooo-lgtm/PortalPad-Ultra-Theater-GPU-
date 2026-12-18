package com.portalpad.app.ui.preview

import android.graphics.BitmapFactory
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.BatteryStd
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.portalpad.app.PortalPadApp
import com.portalpad.app.R
import com.portalpad.app.data.ClockDateFormat
import com.portalpad.app.data.ClockTimeFormat
import com.portalpad.app.data.DockConfig
import com.portalpad.app.data.DockItem
import com.portalpad.app.data.DockPosition
import com.portalpad.app.data.FolderGridAlign
import com.portalpad.app.data.FolderWindowConfig
import com.portalpad.app.data.FolderWindowPosition
import com.portalpad.app.data.FolderWindowVPosition
import com.portalpad.app.data.LeftBarConfig
import com.portalpad.app.data.LeftBarPosition
import com.portalpad.app.data.LeftBarZoomController
import com.portalpad.app.data.NotificationStore
import com.portalpad.app.data.PerAppSizeConfig
import com.portalpad.app.data.PreferencesRepository
import com.portalpad.app.data.RightBarConfig
import com.portalpad.app.data.RightBarPosition
import com.portalpad.app.data.RightBarZoomController
import com.portalpad.app.data.SideCorner
import com.portalpad.app.data.SideInterface
import com.portalpad.app.data.SideModeConfig
import com.portalpad.app.data.TheaterModeConfig
import com.portalpad.app.data.TheaterRoom
import com.portalpad.app.data.TopBarConfig
import com.portalpad.app.data.TopBarPosition
import com.portalpad.app.data.Wallpaper
import com.portalpad.app.data.WidgetOverlayConfig
import com.portalpad.app.data.clampDockBottomOffsetDp
import com.portalpad.app.data.clampLeftBarOffsetDp
import com.portalpad.app.data.clampRightBarOffsetDp
import com.portalpad.app.data.clampTopBarOffsetDp
import com.portalpad.app.ui.common.toComposeBrush
import com.portalpad.app.ui.dock.AppIcon
import com.portalpad.app.ui.dock.FolderIcon
import com.portalpad.app.ui.dock.computeDockChromeMetrics
import com.portalpad.app.ui.theme.PhoneAccent
import com.portalpad.app.ui.theme.PhonePrimary
import com.portalpad.app.ui.theme.PhonePrimaryBright
import com.portalpad.app.ui.theme.PhonePrimaryDim
import com.portalpad.app.ui.trackpad.SideModeCornerGlyph
import com.portalpad.app.ui.trackpad.SideModeFullscreenGlyph
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val TOPBAR_TO_DOCK_RATIO = 2.25f / PreviewCursorState.BASELINE_DENSITY

/**
 * Virtual 16:9 simulated external display canvas bound directly to PortalPad preferences.
 * Renders at true 1920x1080 proportions using a scaled [LocalDensity] inside [BoxWithConstraints]
 * without touching external-display overlays or window manager singletons.
 */
@Composable
fun SimulatedDesktopCanvas(
    focus: DesktopPreviewFocus,
    modifier: Modifier = Modifier,
    cursorState: PreviewCursorState? = null,
    openFolderStack: List<DockItem.Folder> = emptyList(),
    showTopBarOverride: Boolean? = null,
    showWidgetOverlayOverride: Boolean = false,
    showNotificationsDrawer: Boolean = false,
    showQuickSettings: Boolean = false,
    onDockShortcutClick: ((DockItem.Shortcut) -> Unit)? = null,
    onDockFolderClick: ((DockItem.Folder) -> Unit)? = null,
    onDismissFolder: (() -> Unit)? = null,
    onNavigateFolderBack: (() -> Unit)? = null,
    onToggleNotifications: (() -> Unit)? = null,
    onToggleQuickSettings: (() -> Unit)? = null,
    onTopBarActionClick: ((String) -> Unit)? = null,
    onWidgetCardClick: ((PreviewResolvedWidget) -> Unit)? = null,
    onCanvasEmptyTap: (() -> Unit)? = null,
) {
    val app = PortalPadApp.instance
    val prefs = app.prefs

    val dockCfg by prefs.dockConfig.collectAsState(initial = DockConfig())
    val topBarCfg by prefs.topBarConfig.collectAsState(initial = TopBarConfig())
    val rightBarCfg by prefs.rightBarConfig.collectAsState(initial = RightBarConfig())
    val leftBarCfg by prefs.leftBarConfig.collectAsState(initial = LeftBarConfig())
    val sideModeCfg by prefs.sideModeConfig.collectAsState(initial = SideModeConfig())
    val theaterModeCfg by prefs.theaterModeConfig.collectAsState(initial = TheaterModeConfig())
    val activeSideIface by prefs.activeSideInterface.collectAsState(initial = SideInterface.TRACKPAD)
    val screenSizePct by prefs.screenSizePct.collectAsState(initial = 100)
    val fwCfg by prefs.folderWindowConfig.collectAsState(initial = FolderWindowConfig())
    val widgetCfg by prefs.widgetOverlayConfig.collectAsState(initial = WidgetOverlayConfig())
    val desktopMode by prefs.bool(PreferencesRepository.Keys.DESKTOP_MODE_ENABLED, false)
        .collectAsState(initial = false)
    val wallpaper by prefs.homeWallpaperFor(ultrawide = false)
        .collectAsState(initial = Wallpaper.DEFAULT)
    val customWallpaperPath by prefs.customWallpaperPath.collectAsState(initial = null)
    val wallpaperClockEnabled by prefs.bool(PreferencesRepository.Keys.WALLPAPER_CLOCK_ENABLED, true)
        .collectAsState(initial = true)
    val notifications by NotificationStore.items.collectAsState()

    val (rightBarActiveCorner, rightBarZoomPct) = remember(sideModeCfg, activeSideIface, screenSizePct) {
        RightBarZoomController.currentZoomSummary(
            screenSizePct = screenSizePct,
            sideModeConfig = sideModeCfg,
            activeSideInterface = activeSideIface,
            perAppSizeConfig = PerAppSizeConfig(),
            activeExternalPackage = null,
        )
    }

    val (leftBarActiveRoom, leftBarZoomPct) = remember(theaterModeCfg) {
        LeftBarZoomController.currentTheaterZoomSummary(theaterModeCfg)
    }

    val firstDockFolder = remember(dockCfg.items) {
        dockCfg.items.filterIsInstance<DockItem.Folder>().firstOrNull()
    }
    val activeFolder: DockItem.Folder? = when (focus) {
        DesktopPreviewFocus.FOLDER_WINDOW -> firstDockFolder
        DesktopPreviewFocus.FULL_INTERACTIVE -> openFolderStack.lastOrNull()
        else -> null
    }
    val showTopBar = showTopBarOverride ?: (focus == DesktopPreviewFocus.TOP_BAR ||
        focus == DesktopPreviewFocus.FULL_INTERACTIVE)
    val showRightBar = focus == DesktopPreviewFocus.RIGHT_BAR ||
        focus == DesktopPreviewFocus.FULL_INTERACTIVE
    val showLeftBar = focus == DesktopPreviewFocus.LEFT_BAR ||
        focus == DesktopPreviewFocus.FULL_INTERACTIVE
    val showWidgetLayer = focus == DesktopPreviewFocus.WIDGET_OVERLAY || showWidgetOverlayOverride
    val showFolderLayer = focus == DesktopPreviewFocus.FOLDER_WINDOW ||
        (focus == DesktopPreviewFocus.FULL_INTERACTIVE && openFolderStack.isNotEmpty())

    BoxWithConstraints(
        modifier = modifier
            .aspectRatio(16f / 9f)
            .clipToBounds()
            .background(Color.Black),
    ) {
        val virtualScale = (constraints.maxWidth / PreviewCursorState.VIRTUAL_WIDTH_PX).coerceAtLeast(0.05f)
        val virtualDensity = Density(
            density = PreviewCursorState.BASELINE_DENSITY * virtualScale,
            fontScale = 1f,
        )

        CompositionLocalProvider(LocalDensity provides virtualDensity) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (onCanvasEmptyTap != null) Modifier.clickable(onClick = onCanvasEmptyTap)
                        else Modifier,
                    ),
            ) {
                // 1. Real user wallpaper + optional top-left clock
                SimulatedWallpaperLayer(
                    wallpaper = wallpaper,
                    customPath = customWallpaperPath,
                    clockEnabled = wallpaperClockEnabled,
                )

                // 2. Top Window Bar & reveal zone
                if (showTopBar || focus == DesktopPreviewFocus.TOP_BAR) {
                    if (focus == DesktopPreviewFocus.TOP_BAR) {
                        SimulatedTopBarRevealZone(topBarCfg)
                    }
                    if (showTopBar) {
                        SimulatedTopWindowBar(
                            config = topBarCfg,
                            desktopMode = desktopMode,
                            onAction = onTopBarActionClick,
                            modifier = Modifier
                                .align(
                                    when (topBarCfg.position) {
                                        TopBarPosition.LEFT -> Alignment.TopStart
                                        TopBarPosition.CENTER -> Alignment.TopCenter
                                        TopBarPosition.RIGHT -> Alignment.TopEnd
                                    },
                                )
                                .padding(
                                    top = clampTopBarOffsetDp(topBarCfg.topOffsetDp).dp,
                                    start = 16.dp,
                                    end = 16.dp,
                                ),
                        )
                    }
                }

                // 2b. Right Side Mode Bar & reveal zone
                if (showRightBar || focus == DesktopPreviewFocus.RIGHT_BAR) {
                    if (focus == DesktopPreviewFocus.RIGHT_BAR) {
                        SimulatedRightBarRevealZone(rightBarCfg)
                    }
                    if (showRightBar) {
                        SimulatedRightBarStrip(
                            config = rightBarCfg,
                            activeCorner = rightBarActiveCorner,
                            zoomPct = rightBarZoomPct,
                            modifier = Modifier
                                .align(
                                    when (rightBarCfg.position) {
                                        RightBarPosition.TOP -> Alignment.TopEnd
                                        RightBarPosition.BOTTOM -> Alignment.BottomEnd
                                        RightBarPosition.CENTER -> Alignment.CenterEnd
                                    },
                                )
                                .padding(
                                    end = clampRightBarOffsetDp(rightBarCfg.rightOffsetDp).dp,
                                    top = 16.dp,
                                    bottom = 16.dp,
                                ),
                        )
                    }
                }

                // 2c. Left Theater Mode Bar & reveal zone
                if (showLeftBar || focus == DesktopPreviewFocus.LEFT_BAR) {
                    if (focus == DesktopPreviewFocus.LEFT_BAR) {
                        SimulatedLeftBarRevealZone(leftBarCfg)
                    }
                    if (showLeftBar) {
                        SimulatedLeftBarStrip(
                            config = leftBarCfg,
                            activeRoom = leftBarActiveRoom,
                            zoomPct = leftBarZoomPct,
                            modifier = Modifier
                                .align(
                                    when (leftBarCfg.position) {
                                        LeftBarPosition.TOP -> Alignment.TopStart
                                        LeftBarPosition.BOTTOM -> Alignment.BottomStart
                                        LeftBarPosition.CENTER -> Alignment.CenterStart
                                    },
                                )
                                .padding(
                                    start = clampLeftBarOffsetDp(leftBarCfg.leftOffsetDp).dp,
                                    top = 16.dp,
                                    bottom = 16.dp,
                                ),
                        )
                    }
                }

                // 3. Widget Overlay Layer (scrim + real 1920x1080 widget lattice)
                if (showWidgetLayer) {
                    SimulatedWidgetOverlayLayer(
                        config = widgetCfg,
                        onWidgetClick = onWidgetCardClick,
                    )
                }

                // 4. Dock Reveal Zone highlight (when tuning Dock) + Dock Strip
                if (focus == DesktopPreviewFocus.DOCK) {
                    SimulatedDockRevealZone(dockCfg)
                }
                SimulatedDockStrip(
                    config = dockCfg,
                    desktopMode = desktopMode,
                    notificationCount = notifications.size,
                    activeFolderId = activeFolder?.id,
                    onShortcutClick = onDockShortcutClick,
                    onFolderClick = onDockFolderClick,
                    onNotificationsClick = onToggleNotifications,
                    onQuickSettingsClick = onToggleQuickSettings,
                    modifier = Modifier.align(dockAlignmentFor(dockCfg.position)),
                )

                // 5. Folder Window Layer (or empty-folder hint frame on Folder Window page)
                if (showFolderLayer) {
                    SimulatedFolderPopupLayer(
                        folder = activeFolder,
                        depth = openFolderStack.size.coerceAtLeast(1),
                        fwConfig = fwCfg,
                        isEmptyLibraryHint = focus == DesktopPreviewFocus.FOLDER_WINDOW && activeFolder == null,
                        onDismiss = onDismissFolder,
                        onBack = onNavigateFolderBack,
                        onShortcutClick = onDockShortcutClick,
                        onSubFolderClick = onDockFolderClick,
                    )
                }

                // 6. Notification shade & Quick Settings flyout (interactive modal)
                if (showNotificationsDrawer) {
                    SimulatedNotificationDrawer(
                        notifications = notifications,
                        dockConfig = dockCfg,
                        onDismiss = { onToggleNotifications?.invoke() },
                    )
                }
                if (showQuickSettings) {
                    SimulatedQuickSettingsFlyout(
                        dockConfig = dockCfg,
                        onDismiss = { onToggleQuickSettings?.invoke() },
                    )
                }

                // 7. Simulated Cursor & animated click pulse overlay
                if (cursorState != null) {
                    SimulatedCursorOverlay(cursorState)
                }
            }
        }
    }
}

@Composable
private fun SimulatedWallpaperLayer(
    wallpaper: Wallpaper,
    customPath: String?,
    clockEnabled: Boolean,
) {
    val customBitmap by produceState<ImageBitmap?>(initialValue = null, wallpaper, customPath) {
        value = if (wallpaper == Wallpaper.CUSTOM && !customPath.isNullOrBlank()) {
            withContext(Dispatchers.IO) {
                runCatching {
                    val file = File(customPath)
                    if (!file.exists()) return@runCatching null
                    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(customPath, opts)
                    val sample = maxOf(1, opts.outWidth / 1280)
                    BitmapFactory.decodeFile(
                        customPath,
                        BitmapFactory.Options().apply { inSampleSize = sample },
                    )?.asImageBitmap()
                }.getOrNull()
            }
        } else {
            null
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        when {
            wallpaper == Wallpaper.CUSTOM && customBitmap != null -> {
                Image(
                    bitmap = customBitmap!!,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            wallpaper.drawableRes != null -> {
                Image(
                    painter = painterResource(wallpaper.drawableRes),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        if (clockEnabled && wallpaper != Wallpaper.ALL_BLACK) {
            val now = remember { Date() }
            val timeStr = remember(now) { SimpleDateFormat("h:mm", Locale.getDefault()).format(now) }
            val dateStr = remember(now) { SimpleDateFormat("EEE, MMM d", Locale.getDefault()).format(now) }
            Column(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = 32.dp, top = 28.dp),
            ) {
                Text(
                    text = timeStr,
                    color = Color.White.copy(alpha = 0.88f),
                    style = TextStyle(
                        fontSize = 54.sp,
                        fontWeight = FontWeight.Light,
                        fontFamily = FontFamily.SansSerif,
                        shadow = Shadow(Color.Black.copy(alpha = 0.45f), Offset(0f, 2f), 8f),
                    ),
                )
                Text(
                    text = dateStr,
                    color = Color.White.copy(alpha = 0.72f),
                    style = TextStyle(
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Normal,
                        shadow = Shadow(Color.Black.copy(alpha = 0.4f), Offset(0f, 1f), 4f),
                    ),
                )
            }
        }
    }
}

private fun dockAlignmentFor(pos: DockPosition): Alignment = when (pos) {
    DockPosition.BOTTOM -> Alignment.BottomCenter
    DockPosition.TOP -> Alignment.TopCenter
    DockPosition.LEFT -> Alignment.CenterStart
    DockPosition.RIGHT -> Alignment.CenterEnd
}

@Composable
private fun BoxScope.SimulatedDockRevealZone(config: DockConfig) {
    val spanFrac = config.revealZoneWidthPct.coerceIn(10, 100) / 100f
    val thicknessDp = (config.revealZoneHeightPx.coerceIn(1, 120) / PreviewCursorState.BASELINE_DENSITY)
        .coerceAtLeast(3f)
        .dp
    val zoneColor = Color(config.zoneHighlightColor.toInt())
    val borderColor = zoneColor.copy(alpha = (zoneColor.alpha * 1.4f).coerceIn(0.35f, 0.95f))
    val zoneMod = when (config.position) {
        DockPosition.BOTTOM, DockPosition.TOP -> Modifier
            .fillMaxWidth(spanFrac)
            .height(thicknessDp)
            .align(dockAlignmentFor(config.position))
        DockPosition.LEFT, DockPosition.RIGHT -> Modifier
            .fillMaxHeight(spanFrac)
            .width(thicknessDp)
            .align(dockAlignmentFor(config.position))
    }
    Box(
        zoneMod
            .background(zoneColor)
            .border(1.dp, borderColor),
    )
}

@Composable
private fun BoxScope.SimulatedTopBarRevealZone(config: TopBarConfig) {
    val spanFrac = config.revealZoneWidthPct.coerceIn(10, 100) / 100f
    val thicknessDp = (config.revealZoneHeightPx.coerceIn(1, 120) / PreviewCursorState.BASELINE_DENSITY)
        .coerceAtLeast(3f)
        .dp
    val zoneColor = Color(config.zoneHighlightColor.toInt())
    val borderColor = zoneColor.copy(alpha = (zoneColor.alpha * 1.4f).coerceIn(0.35f, 0.95f))
    val align = when (config.position) {
        TopBarPosition.LEFT -> Alignment.TopStart
        TopBarPosition.CENTER -> Alignment.TopCenter
        TopBarPosition.RIGHT -> Alignment.TopEnd
    }
    Box(
        Modifier
            .align(align)
            .fillMaxWidth(spanFrac)
            .height(thicknessDp)
            .background(zoneColor)
            .border(1.dp, borderColor),
    )
}

@Composable
private fun SimulatedTopWindowBar(
    config: TopBarConfig,
    desktopMode: Boolean,
    onAction: ((String) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val scale = TOPBAR_TO_DOCK_RATIO * (config.sizePct.coerceIn(60, 160) / 100f)
    val brush = remember(config.style) { toComposeBrush(config.style) }
    val shape = RoundedCornerShape((config.style.cornerRadiusDp * scale).dp)
    val widthFrac = config.widthPct.coerceIn(30, 100) / 100f
    val iconSize = (18f * scale).dp
    val btnPadH = (8f * scale).dp
    val btnPadV = (4f * scale).dp

    val groups: List<List<Pair<String, String>>> = if (desktopMode) {
        listOf(
            listOf("M" to "Mode"),
            listOf("\u2212" to "Minimize", "\u26F6" to "Maximize", "\u2750" to "Unmaximize", "\u25AD" to "Title bar"),
            listOf("\u2637" to "Arrange evenly", "\u229E" to "Arrange order", "\u29C9" to "Stack"),
            listOf("\u21BB" to "Restore"),
            listOf("\u2715" to "Close all"),
        )
    } else {
        listOf(
            listOf("M" to "Mode"),
            listOf("\u2699" to "Gestures"),
            listOf("\u2190" to "Back", "\u2302" to "Home"),
            listOf("\u2715" to "Close all"),
        )
    }

    Row(
        modifier = modifier
            .widthIn(min = 240.dp, max = 1200.dp)
            .fillMaxWidth(widthFrac)
            .clip(shape)
            .background(brush)
            .border((1f * scale).dp, Color.White.copy(alpha = 0.15f), shape)
            .padding(horizontal = (14f * scale).dp, vertical = (4f * scale).dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        groups.forEachIndexed { gi, group ->
            if (gi > 0) {
                Box(
                    Modifier
                        .padding(horizontal = (6f * scale).dp)
                        .width((1f * scale).dp)
                        .height((16f * scale).dp)
                        .background(Color.White.copy(alpha = 0.2f)),
                )
            }
            group.forEach { (glyph, name) ->
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape((8f * scale).dp))
                        .then(
                            if (onAction != null) Modifier.clickable { onAction(name) }
                            else Modifier,
                        )
                        .padding(horizontal = btnPadH, vertical = btnPadV),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = glyph,
                        color = Color.White.copy(alpha = 0.92f),
                        fontSize = (14f * scale).sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 2.dp),
                    )
                }
            }
        }
        Spacer(Modifier.size(iconSize * 0.1f))
    }
}

@Composable
private fun BoxScope.SimulatedRightBarRevealZone(config: RightBarConfig) {
    val spanFrac = config.revealZoneHeightPct.coerceIn(10, 100) / 100f
    val thicknessDp = (config.revealZoneWidthPx.coerceIn(1, 120) / PreviewCursorState.BASELINE_DENSITY)
        .coerceAtLeast(3f)
        .dp
    val zoneColor = Color(config.zoneHighlightColor.toInt())
    val borderColor = zoneColor.copy(alpha = (zoneColor.alpha * 1.4f).coerceIn(0.35f, 0.95f))
    val align = when (config.position) {
        RightBarPosition.TOP -> Alignment.TopEnd
        RightBarPosition.BOTTOM -> Alignment.BottomEnd
        RightBarPosition.CENTER -> Alignment.CenterEnd
    }
    Box(
        Modifier
            .align(align)
            .fillMaxHeight(spanFrac)
            .width(thicknessDp)
            .background(zoneColor)
            .border(1.dp, borderColor),
    )
}

@Composable
private fun SimulatedRightBarStrip(
    config: RightBarConfig,
    activeCorner: SideCorner?,
    zoomPct: Int,
    modifier: Modifier = Modifier,
) {
    val scale = TOPBAR_TO_DOCK_RATIO * (config.sizePct.coerceIn(60, 160) / 100f)
    val brush = remember(config.style) { toComposeBrush(config.style) }
    val shape = RoundedCornerShape((config.style.cornerRadiusDp * scale).dp)
    val heightFrac = (config.heightPct.coerceIn(30, 100) / 100f).coerceIn(0.36f, 0.92f)
    val accentActive = PhoneAccent
    val accentBright = PhonePrimaryBright
    val accentFill = PhonePrimary.copy(alpha = 0.22f)
    val tileInactive = Color.White.copy(alpha = 0.72f)

    Column(
        modifier = modifier
            .width((146f * scale).dp)
            .fillMaxHeight(heightFrac)
            .clip(shape)
            .background(brush)
            .border((1f * scale).dp, PhonePrimaryDim.copy(alpha = 0.7f), shape)
            .padding(horizontal = (10f * scale).dp, vertical = (13f * scale).dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = (8f * scale).dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Side Mode",
                color = Color.White.copy(alpha = 0.92f),
                fontSize = (11f * scale).sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape((6f * scale).dp))
                    .background(if (activeCorner != null || zoomPct < 100) accentFill else Color.White.copy(alpha = 0.1f))
                    .border(
                        width = (1f * scale).dp,
                        color = if (activeCorner != null || zoomPct < 100) accentActive else Color.White.copy(alpha = 0.2f),
                        shape = RoundedCornerShape((6f * scale).dp),
                    )
                    .padding(horizontal = (5f * scale).dp, vertical = (2f * scale).dp),
            ) {
                Text(
                    text = "$zoomPct%",
                    color = if (activeCorner != null || zoomPct < 100) accentBright else Color.White,
                    fontSize = (10f * scale).sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }

        // Fullscreen tile
        val fullSelected = activeCorner == null
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape((8f * scale).dp))
                .background(if (fullSelected) accentFill else Color.White.copy(alpha = 0.08f))
                .border(
                    width = (1f * scale).dp,
                    color = if (fullSelected) accentBright else Color.White.copy(alpha = 0.18f),
                    shape = RoundedCornerShape((8f * scale).dp),
                )
                .padding(horizontal = (8f * scale).dp, vertical = (7.5f * scale).dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            SideModeFullscreenGlyph(
                selected = fullSelected,
                activeColor = accentBright,
                modifier = Modifier.size((24f * scale).dp, (18f * scale).dp),
            )
            Spacer(Modifier.width((6f * scale).dp))
            Text(
                text = "Fullscreen",
                color = if (fullSelected) Color.White else tileInactive,
                fontSize = (10.5f * scale).sp,
                fontWeight = if (fullSelected) FontWeight.Bold else FontWeight.Medium,
            )
        }

        Spacer(Modifier.height((7f * scale).dp))

        val rows = listOf(
            SideCorner.TL to SideCorner.TR,
            SideCorner.TC to SideCorner.CENTER,
            SideCorner.BL to SideCorner.BR,
        )
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy((7.5f * scale).dp),
        ) {
            rows.forEach { (leftCorner, rightCorner) ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy((5f * scale).dp),
                ) {
                    listOf(leftCorner, rightCorner).forEach { corner ->
                        val selected = activeCorner == corner
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape((8f * scale).dp))
                                .background(if (selected) accentFill else Color.White.copy(alpha = 0.08f))
                                .border(
                                    width = (1f * scale).dp,
                                    color = if (selected) accentActive else Color.White.copy(alpha = 0.18f),
                                    shape = RoundedCornerShape((8f * scale).dp),
                                )
                                .padding(horizontal = (4f * scale).dp, vertical = (6.5f * scale).dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            SideModeCornerGlyph(
                                corner = corner,
                                selected = selected,
                                activeColor = accentActive,
                                modifier = Modifier.size((24f * scale).dp, (18f * scale).dp),
                            )
                            Spacer(Modifier.height((3.5f * scale).dp))
                            Text(
                                text = when (corner) {
                                    SideCorner.TL -> "TL"
                                    SideCorner.TC -> "TC"
                                    SideCorner.TR -> "TR"
                                    SideCorner.CENTER -> "Center"
                                    SideCorner.BL -> "BL"
                                    SideCorner.BR -> "BR"
                                },
                                color = if (selected) Color.White else tileInactive,
                                fontSize = (9f * scale).sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height((7f * scale).dp))
        Text(
            text = "Scroll \u2195 Zoom",
            color = Color.White.copy(alpha = 0.65f),
            fontSize = (9f * scale).sp,
        )
    }
}

@Composable
private fun BoxScope.SimulatedLeftBarRevealZone(config: LeftBarConfig) {
    val spanFrac = config.revealZoneHeightPct.coerceIn(10, 100) / 100f
    val thicknessDp = (config.revealZoneWidthPx.coerceIn(1, 120) / PreviewCursorState.BASELINE_DENSITY)
        .coerceAtLeast(3f)
        .dp
    val zoneColor = Color(config.zoneHighlightColor.toInt())
    val borderColor = zoneColor.copy(alpha = (zoneColor.alpha * 1.4f).coerceIn(0.35f, 0.95f))
    val align = when (config.position) {
        LeftBarPosition.TOP -> Alignment.TopStart
        LeftBarPosition.BOTTOM -> Alignment.BottomStart
        LeftBarPosition.CENTER -> Alignment.CenterStart
    }
    Box(
        Modifier
            .align(align)
            .fillMaxHeight(spanFrac)
            .width(thicknessDp)
            .background(zoneColor)
            .border(1.dp, borderColor),
    )
}

@Composable
private fun SimulatedLeftBarStrip(
    config: LeftBarConfig,
    activeRoom: TheaterRoom?,
    zoomPct: Int,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scale = TOPBAR_TO_DOCK_RATIO * (config.sizePct.coerceIn(60, 160) / 100f)
    val brush = remember(config.style) { toComposeBrush(config.style) }
    val shape = RoundedCornerShape((config.style.cornerRadiusDp * scale).dp)
    val heightFrac = (config.heightPct.coerceIn(30, 100) / 100f).coerceIn(0.36f, 0.92f)
    val accentActive = PhoneAccent
    val accentBright = PhonePrimaryBright
    val accentFill = PhonePrimary.copy(alpha = 0.22f)
    val tileInactive = Color.White.copy(alpha = 0.72f)

    Column(
        modifier = modifier
            .width((146f * scale).dp)
            .fillMaxHeight(heightFrac)
            .clip(shape)
            .background(brush)
            .border((1f * scale).dp, PhonePrimaryDim.copy(alpha = 0.7f), shape)
            .padding(horizontal = (10f * scale).dp, vertical = (13f * scale).dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = (8f * scale).dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Theater",
                color = Color.White.copy(alpha = 0.92f),
                fontSize = (11f * scale).sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape((6f * scale).dp))
                    .background(if (activeRoom != null) accentFill else Color.White.copy(alpha = 0.1f))
                    .border(
                        width = (1f * scale).dp,
                        color = if (activeRoom != null) accentActive else Color.White.copy(alpha = 0.2f),
                        shape = RoundedCornerShape((6f * scale).dp),
                    )
                    .padding(horizontal = (5f * scale).dp, vertical = (2f * scale).dp),
            ) {
                Text(
                    text = "$zoomPct%",
                    color = if (activeRoom != null) accentBright else Color.White,
                    fontSize = (10f * scale).sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }

        // Off (Fullscreen) tile
        val offSelected = activeRoom == null
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape((8f * scale).dp))
                .background(if (offSelected) accentFill else Color.White.copy(alpha = 0.08f))
                .border(
                    width = (1f * scale).dp,
                    color = if (offSelected) accentBright else Color.White.copy(alpha = 0.18f),
                    shape = RoundedCornerShape((8f * scale).dp),
                )
                .padding(horizontal = (8f * scale).dp, vertical = (7f * scale).dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            SideModeFullscreenGlyph(
                selected = offSelected,
                activeColor = accentBright,
                modifier = Modifier.size((24f * scale).dp, (18f * scale).dp),
            )
            Spacer(Modifier.width((6f * scale).dp))
            Text(
                text = "Off",
                color = if (offSelected) Color.White else tileInactive,
                fontSize = (10.5f * scale).sp,
                fontWeight = if (offSelected) FontWeight.Bold else FontWeight.Medium,
            )
        }

        Spacer(Modifier.height((6f * scale).dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false),
            verticalArrangement = Arrangement.spacedBy((5f * scale).dp),
        ) {
            TheaterRoom.entries.chunked(2).forEach { rowRooms ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy((5f * scale).dp),
                ) {
                    rowRooms.forEach { room ->
                        val selected = activeRoom == room
                        val thumbBitmap = remember(room.drawableRes) {
                            runCatching {
                                val opts = BitmapFactory.Options().apply {
                                    inSampleSize = 32
                                    inPreferredConfig = android.graphics.Bitmap.Config.RGB_565
                                }
                                BitmapFactory.decodeResource(context.resources, room.drawableRes, opts)?.asImageBitmap()
                            }.getOrNull()
                        }
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape((8f * scale).dp))
                                .background(if (selected) accentFill else Color.White.copy(alpha = 0.08f))
                                .border(
                                    width = (1f * scale).dp,
                                    color = if (selected) accentActive else Color.White.copy(alpha = 0.18f),
                                    shape = RoundedCornerShape((8f * scale).dp),
                                )
                                .padding(horizontal = (3.5f * scale).dp, vertical = (4f * scale).dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(16f / 9f)
                                    .clip(RoundedCornerShape((4f * scale).dp))
                                    .background(Color.Black),
                            ) {
                                if (thumbBitmap != null) {
                                    Image(
                                        bitmap = thumbBitmap,
                                        contentDescription = room.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                                if (selected) {
                                    Canvas(modifier = Modifier.fillMaxSize()) {
                                        drawRoundRect(
                                            color = accentActive.copy(alpha = 0.9f),
                                            topLeft = Offset(room.screenLeft * size.width, room.screenTop * size.height),
                                            size = Size(
                                                (room.screenRight - room.screenLeft) * size.width,
                                                (room.screenBottom - room.screenTop) * size.height,
                                            ),
                                            cornerRadius = CornerRadius(1.5f, 1.5f),
                                            style = Stroke(width = 1.5f),
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height((2.5f * scale).dp))
                            Text(
                                text = when (room) {
                                    TheaterRoom.HOME_LIVING_DEN -> "Living"
                                    TheaterRoom.HOME_BASEMENT_MEDIA -> "Media"
                                    TheaterRoom.HOME_COZY_DEN -> "Cozy Den"
                                    TheaterRoom.RED_CARPET -> "Carpet"
                                    TheaterRoom.VIP_LOUNGE -> "VIP"
                                    TheaterRoom.IMAX_STARLIGHT -> "IMAX"
                                    TheaterRoom.HOME_LIVING_SETUP -> "Setup"
                                },
                                color = if (selected) Color.White else tileInactive,
                                fontSize = (8.5f * scale).sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                maxLines = 1,
                            )
                        }
                    }
                    if (rowRooms.size == 1) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }

        Spacer(Modifier.height((6f * scale).dp))
        Text(
            text = "Scroll \u2195 Zoom",
            color = Color.White.copy(alpha = 0.65f),
            fontSize = (9f * scale).sp,
        )
    }
}

@Composable
private fun SimulatedDockStrip(
    config: DockConfig,
    desktopMode: Boolean,
    notificationCount: Int,
    activeFolderId: String?,
    onShortcutClick: ((DockItem.Shortcut) -> Unit)?,
    onFolderClick: ((DockItem.Folder) -> Unit)?,
    onNotificationsClick: (() -> Unit)?,
    onQuickSettingsClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val scale = config.scalePct.coerceIn(50, 160) / 100f
    val metrics = remember(config, scale) { computeDockChromeMetrics(config, scale) }
    val brush = remember(config.style) { toComposeBrush(config.style) }
    val shape = RoundedCornerShape(config.style.cornerRadiusDp.dp)
    val verticalDock = config.position == DockPosition.LEFT || config.position == DockPosition.RIGHT
    val widthFrac = config.dockWidthPct.coerceIn(40, 100) / 100f
    val tilePx = metrics.iconSizeDp.toInt().coerceIn(24, 200)
    val now = remember { Date() }
    val clockPattern = when (config.clockTimeFormat) {
        ClockTimeFormat.H12 -> "h:mm a"
        ClockTimeFormat.H24, ClockTimeFormat.AUTO -> "HH:mm"
    }
    val datePattern = when (config.clockDateFormat) {
        ClockDateFormat.MDY -> "M/d"
        ClockDateFormat.DMY -> "d/M"
        ClockDateFormat.YMD -> "y-M-d"
        ClockDateFormat.AUTO -> "EEE M/d"
    }
    val timeText = remember(clockPattern) { SimpleDateFormat(clockPattern, Locale.getDefault()).format(now) }
    val dateText = remember(datePattern) { SimpleDateFormat(datePattern, Locale.getDefault()).format(now) }

    val edgePad = if (verticalDock) {
        Modifier.padding(16.dp)
    } else {
        Modifier.padding(
            start = 16.dp,
            end = 16.dp,
            top = 16.dp,
            bottom = clampDockBottomOffsetDp(config.bottomOffsetDp).dp,
        )
    }
    if (verticalDock) {
        Column(
            modifier = modifier
                .then(edgePad)
                .clip(shape)
                .background(brush)
                .border(1.dp, Color.White.copy(alpha = 0.14f), shape)
                .padding(horizontal = 10.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(Icons.Default.Search, contentDescription = null, tint = Color.White, modifier = Modifier.size((tilePx * 0.45f).dp))
            config.items.take(config.maxVisibleItems.coerceIn(3, 12)).forEach { item ->
                SimulatedDockTile(
                    item = item,
                    iconSizeDp = tilePx,
                    showTitle = metrics.showTileTitles,
                    titleSp = metrics.tileLabelSizeSp,
                    isActive = item.id == activeFolderId,
                    onShortcutClick = onShortcutClick,
                    onFolderClick = onFolderClick,
                )
            }
            if (config.items.isEmpty()) {
                Icon(Icons.Default.Add, contentDescription = null, tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size((tilePx * 0.5f).dp))
            }
            HorizontalDivider(Modifier.width(36.dp), color = Color.White.copy(alpha = 0.18f))
            Text(timeText, color = Color.White, fontSize = metrics.statusLabelSp.sp, fontWeight = FontWeight.SemiBold)
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .then(if (onNotificationsClick != null) Modifier.clickable { onNotificationsClick() } else Modifier)
                    .padding(4.dp),
            ) {
                Icon(Icons.Default.Notifications, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
            }
        }
        return
    }

    Row(
        modifier = modifier
            .then(edgePad)
            .widthIn(min = 320.dp)
            .fillMaxWidth(widthFrac)
            .clip(shape)
            .background(brush)
            .border(1.dp, Color.White.copy(alpha = 0.14f), shape)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Left cluster: Search, Mic, Home, Recents (desktop)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            DockCircleGlyph(Icons.Default.Search, (metrics.statusIconSizeDp * 0.55f).dp)
            DockCircleGlyph(Icons.Default.Mic, (metrics.statusIconSizeDp * 0.55f).dp)
            DockCircleGlyph(Icons.Default.Home, (metrics.statusIconSizeDp * 0.55f).dp)
            if (desktopMode && config.showRecentAppsButton) {
                DockCircleGlyph(Icons.Default.Apps, (metrics.statusIconSizeDp * 0.55f).dp)
            }
        }

        // Center app & folder items
        Row(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        ) {
            if (config.items.isEmpty()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White.copy(alpha = 0.08f))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, tint = Color.White.copy(alpha = 0.78f), modifier = Modifier.size(18.dp))
                    Text(
                        "Add apps in Manage Dock",
                        color = Color.White.copy(alpha = 0.78f),
                        fontSize = 12.sp,
                    )
                }
            } else {
                config.items.forEach { item ->
                    SimulatedDockTile(
                        item = item,
                        iconSizeDp = tilePx,
                        showTitle = metrics.showTileTitles,
                        titleSp = metrics.tileLabelSizeSp,
                        isActive = item.id == activeFolderId,
                        onShortcutClick = onShortcutClick,
                        onFolderClick = onFolderClick,
                    )
                }
            }
        }

        // Right cluster: Hide, +, Quick Settings (Wifi/BT/Battery), Bell, Clock
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            DockCircleGlyph(Icons.Default.Add, (metrics.statusIconSizeDp * 0.5f).dp)
            DockCircleGlyph(Icons.Default.VisibilityOff, (metrics.statusIconSizeDp * 0.5f).dp)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .then(if (onQuickSettingsClick != null) Modifier.clickable { onQuickSettingsClick() } else Modifier)
                    .padding(horizontal = 6.dp, vertical = 4.dp),
            ) {
                Icon(Icons.Default.Wifi, contentDescription = null, tint = Color.White.copy(alpha = 0.9f), modifier = Modifier.size(18.dp))
                Icon(Icons.Default.Bluetooth, contentDescription = null, tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(18.dp))
                Icon(Icons.Default.BatteryStd, contentDescription = null, tint = Color.White.copy(alpha = 0.9f), modifier = Modifier.size(18.dp))
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .then(if (onNotificationsClick != null) Modifier.clickable { onNotificationsClick() } else Modifier)
                    .padding(6.dp),
            ) {
                Icon(Icons.Default.Notifications, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                if (notificationCount > 0) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFFFB547)),
                    )
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    timeText,
                    color = Color.White,
                    fontSize = metrics.statusLabelSp.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    dateText,
                    color = Color.White.copy(alpha = 0.72f),
                    fontSize = (metrics.statusLabelSp * 0.78f).sp,
                )
            }
        }
    }
}

@Composable
private fun DockCircleGlyph(icon: androidx.compose.ui.graphics.vector.ImageVector, iconSize: Dp) {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.12f))
            .padding(8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = Color.White.copy(alpha = 0.9f), modifier = Modifier.size(iconSize))
    }
}

@Composable
private fun SimulatedDockTile(
    item: DockItem,
    iconSizeDp: Int,
    showTitle: Boolean,
    titleSp: Float,
    isActive: Boolean,
    onShortcutClick: ((DockItem.Shortcut) -> Unit)?,
    onFolderClick: ((DockItem.Folder) -> Unit)?,
) {
    val clickableMod = when (item) {
        is DockItem.Shortcut -> if (onShortcutClick != null) Modifier.clickable { onShortcutClick(item) } else Modifier
        is DockItem.Folder -> if (onFolderClick != null) Modifier.clickable { onFolderClick(item) } else Modifier
    }
    Column(
        modifier = Modifier
            .width((iconSizeDp + 16).dp)
            .clip(RoundedCornerShape(12.dp))
            .then(
                if (isActive) Modifier.background(Color.White.copy(alpha = 0.18f))
                else Modifier,
            )
            .then(clickableMod)
            .padding(horizontal = 4.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        when (item) {
            is DockItem.Shortcut -> AppIcon(packageName = item.app.packageName, sizeDp = iconSizeDp)
            is DockItem.Folder -> FolderIcon(folder = item, sizeDp = iconSizeDp)
        }
        if (showTitle && titleSp > 0f) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = item.label,
                color = Color.White.copy(alpha = 0.92f),
                fontSize = titleSp.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SimulatedFolderPopupLayer(
    folder: DockItem.Folder?,
    depth: Int,
    fwConfig: FolderWindowConfig,
    isEmptyLibraryHint: Boolean,
    onDismiss: (() -> Unit)?,
    onBack: (() -> Unit)?,
    onShortcutClick: ((DockItem.Shortcut) -> Unit)?,
    onSubFolderClick: ((DockItem.Folder) -> Unit)?,
) {
    var revealed by remember(folder?.id, isEmptyLibraryHint) { mutableStateOf(false) }
    LaunchedEffect(folder?.id, isEmptyLibraryHint) { revealed = true }
    val revealAlpha by animateFloatAsState(
        targetValue = if (revealed) 1f else 0f,
        animationSpec = tween(durationMillis = 160, easing = FastOutSlowInEasing),
        label = "previewFolderReveal",
    )
    val fwStyle = fwConfig.background
    val fwBrush = remember(fwStyle) { toComposeBrush(fwStyle) }
    val fwLabelColor = Color(fwConfig.labelColor.toInt())
    val cols = fwConfig.columns.coerceIn(1, 12)
    val maxRows = fwConfig.maxRows.coerceIn(1, 12)
    val tileDp = fwConfig.tileSizeDp.coerceIn(40, 120)
    val tileCellDp = tileDp + 22
    val spacingDp = 14
    val labelBandDp = if (fwConfig.showLabels) 22 else 4
    val popupWidthDp = (cols * tileCellDp + (cols - 1) * spacingDp).coerceIn(300, 1100)
    val gridMaxHeightDp = (maxRows * (tileDp + labelBandDp) + (maxRows - 1) * spacingDp).coerceAtMost(560)
    val labelSizeSp = fwConfig.labelSizeSp.coerceIn(8, 20)

    val lumA = Color(fwStyle.colorAInt()).run { 0.299f * red + 0.587f * green + 0.114f * blue }
    val lumB = Color(fwStyle.colorBInt()).run { 0.299f * red + 0.587f * green + 0.114f * blue }
    val headerTextColor = if ((lumA + lumB) / 2f < 0.5f) Color(0xFFF4F4F6) else Color(0xFF15131A)

    val align = when (fwConfig.vPosition) {
        FolderWindowVPosition.TOP -> when (fwConfig.position) {
            FolderWindowPosition.LEFT -> Alignment.TopStart
            FolderWindowPosition.CENTER -> Alignment.TopCenter
            FolderWindowPosition.RIGHT -> Alignment.TopEnd
        }
        FolderWindowVPosition.CENTER -> when (fwConfig.position) {
            FolderWindowPosition.LEFT -> Alignment.CenterStart
            FolderWindowPosition.CENTER -> Alignment.Center
            FolderWindowPosition.RIGHT -> Alignment.CenterEnd
        }
        FolderWindowVPosition.BOTTOM -> when (fwConfig.position) {
            FolderWindowPosition.LEFT -> Alignment.BottomStart
            FolderWindowPosition.CENTER -> Alignment.BottomCenter
            FolderWindowPosition.RIGHT -> Alignment.BottomEnd
        }
    }
    val gridAlign = when (fwConfig.gridAlign) {
        FolderGridAlign.LEFT -> Alignment.Start
        FolderGridAlign.CENTER -> Alignment.CenterHorizontally
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .testTag("preview_folder_popup_layer")
            .background(Color.Black.copy(alpha = 0.66f * revealAlpha))
            .then(
                if (onDismiss != null) {
                    Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss,
                    )
                } else {
                    Modifier
                },
            ),
        contentAlignment = align,
    ) {
        Surface(
            color = Color.Transparent,
            shape = RoundedCornerShape(fwStyle.cornerRadiusDp.dp),
            modifier = Modifier
                .padding(24.dp)
                .graphicsLayer { alpha = revealAlpha }
                .clip(RoundedCornerShape(fwStyle.cornerRadiusDp.dp))
                .background(fwBrush)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                ),
        ) {
            Column(
                modifier = Modifier
                    .padding(20.dp)
                    .width(popupWidthDp.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    if (depth > 1 && onBack != null) {
                        Icon(
                            Icons.Default.KeyboardArrowLeft,
                            contentDescription = "Back",
                            tint = headerTextColor,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClick = onBack)
                                .padding(4.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                    }
                    if (folder != null) {
                        FolderIcon(folder = folder, sizeDp = 26)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            folder.label,
                            color = headerTextColor,
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        Text(
                            "Folder Window",
                            color = headerTextColor,
                            style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (onDismiss != null) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = "Close folder",
                            tint = headerTextColor.copy(alpha = 0.8f),
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClick = onDismiss)
                                .padding(4.dp),
                        )
                    }
                }

                when {
                    isEmptyLibraryHint -> {
                        Text(
                            "Create a dock folder in Manage Dock to preview your own apps and folders here.",
                            color = headerTextColor.copy(alpha = 0.8f),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    folder == null || folder.contents.isEmpty() -> {
                        Text(
                            "Empty folder. Add apps or subfolders in Manage Dock.",
                            color = headerTextColor.copy(alpha = 0.8f),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    else -> {
                        val subFolders = folder.contents.filterIsInstance<DockItem.Folder>()
                        val shortcuts = folder.contents.filterIsInstance<DockItem.Shortcut>()
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = gridMaxHeightDp.dp)
                                .verticalScroll(rememberScrollState()),
                            horizontalAlignment = gridAlign,
                            verticalArrangement = Arrangement.spacedBy(spacingDp.dp),
                        ) {
                            if (subFolders.isNotEmpty()) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(
                                        spacingDp.dp,
                                        if (fwConfig.gridAlign == FolderGridAlign.CENTER) Alignment.CenterHorizontally else Alignment.Start,
                                    ),
                                    verticalArrangement = Arrangement.spacedBy(spacingDp.dp),
                                    maxItemsInEachRow = cols,
                                ) {
                                    subFolders.forEach { sf ->
                                        Column(
                                            modifier = Modifier
                                                .width(tileCellDp.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .then(
                                                    if (onSubFolderClick != null) Modifier.clickable { onSubFolderClick(sf) }
                                                    else Modifier,
                                                )
                                                .padding(4.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                        ) {
                                            FolderIcon(folder = sf, sizeDp = tileDp)
                                            if (fwConfig.showLabels) {
                                                Spacer(Modifier.height(4.dp))
                                                Text(
                                                    sf.label,
                                                    color = fwLabelColor,
                                                    fontSize = labelSizeSp.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    textAlign = TextAlign.Center,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            if (subFolders.isNotEmpty() && shortcuts.isNotEmpty()) {
                                HorizontalDivider(color = headerTextColor.copy(alpha = 0.16f))
                            }
                            if (shortcuts.isNotEmpty()) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(
                                        spacingDp.dp,
                                        if (fwConfig.gridAlign == FolderGridAlign.CENTER) Alignment.CenterHorizontally else Alignment.Start,
                                    ),
                                    verticalArrangement = Arrangement.spacedBy(spacingDp.dp),
                                    maxItemsInEachRow = cols,
                                ) {
                                    shortcuts.forEach { sc ->
                                        Column(
                                            modifier = Modifier
                                                .width(tileCellDp.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .then(
                                                    if (onShortcutClick != null) Modifier.clickable { onShortcutClick(sc) }
                                                    else Modifier,
                                                )
                                                .padding(4.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                        ) {
                                            AppIcon(packageName = sc.app.packageName, sizeDp = tileDp)
                                            if (fwConfig.showLabels) {
                                                Spacer(Modifier.height(4.dp))
                                                Text(
                                                    sc.label,
                                                    color = fwLabelColor,
                                                    fontSize = labelSizeSp.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    textAlign = TextAlign.Center,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SimulatedWidgetOverlayLayer(
    config: WidgetOverlayConfig,
    onWidgetClick: ((PreviewResolvedWidget) -> Unit)?,
) {
    val bgBrush = remember(config.background) { toComposeBrush(config.background) }
    val resolved = remember(config) { resolvePreviewWidgets(config, resKey = "1920x1080", cols = 18, rows = 9) }

    Box(Modifier.fillMaxSize().background(bgBrush)) {
        if (resolved.isEmpty()) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color(0xD91A1F2B))
                    .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(20.dp))
                    .padding(horizontal = 28.dp, vertical = 20.dp),
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Default.Widgets, contentDescription = null, tint = Color(0xFFFFB547), modifier = Modifier.size(34.dp))
                    Text("Widget Overlay Backdrop", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        "Add widgets on your external display with + Add to preview slots here.",
                        color = Color.White.copy(alpha = 0.72f),
                        fontSize = 13.sp,
                    )
                }
            }
        } else {
            resolved.forEach { item ->
                val pkg = item.widget.provider.substringBefore("/")
                Surface(
                    color = Color(0xE01C212E),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .offset(x = item.leftDp.dp, y = item.topDp.dp)
                        .size(width = item.widthDp.dp, height = item.heightDp.dp)
                        .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(16.dp))
                        .then(
                            if (onWidgetClick != null) Modifier.clickable { onWidgetClick(item) }
                            else Modifier,
                        ),
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(12.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            AppIcon(packageName = pkg, sizeDp = 28)
                            Text(
                                item.widget.label,
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Text(
                            "${item.spanW}×${item.spanH} grid cells",
                            color = Color.White.copy(alpha = 0.65f),
                            fontSize = 11.sp,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SimulatedNotificationDrawer(
    notifications: List<com.portalpad.app.data.NotificationItem>,
    dockConfig: DockConfig,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var revealed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { revealed = true }
    val revealAlpha by animateFloatAsState(
        targetValue = if (revealed) 1f else 0f,
        animationSpec = tween(durationMillis = 160, easing = FastOutSlowInEasing),
        label = "previewNotificationDrawerReveal",
    )
    val brush = remember(dockConfig.style) { toComposeBrush(dockConfig.style, opaque = true) }
    val shape = RoundedCornerShape(18.dp)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .testTag("preview_notification_drawer")
            .background(Color.Black.copy(alpha = 0.50f * revealAlpha))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            ),
    ) {
        Column(
            modifier = modifier
                .align(Alignment.BottomEnd)
                .padding(
                    end = 28.dp,
                    bottom = (118 + clampDockBottomOffsetDp(dockConfig.bottomOffsetDp)).dp,
                )
                .graphicsLayer { alpha = revealAlpha }
                .width(360.dp)
                .heightIn(max = 320.dp)
                .clip(shape)
                .background(brush)
                .border(1.dp, Color.White.copy(alpha = 0.16f), shape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text("Notifications", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, modifier = Modifier.weight(1f))
                Icon(
                    Icons.Default.Close,
                    contentDescription = "Close notifications",
                    tint = Color.White.copy(alpha = 0.78f),
                    modifier = Modifier.size(18.dp).clickable(onClick = onDismiss),
                )
            }
            if (notifications.isEmpty()) {
                Text("No active notifications", color = Color.White.copy(alpha = 0.68f), fontSize = 13.sp)
            } else {
                notifications.take(4).forEach { n ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.White.copy(alpha = 0.08f))
                            .padding(10.dp),
                    ) {
                        Text(n.appLabel, color = Color.White.copy(alpha = 0.7f), fontSize = 11.sp)
                        if (n.title.isNotBlank()) {
                            Text(n.title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                        }
                        if (n.text.isNotBlank()) {
                            Text(n.text, color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SimulatedQuickSettingsFlyout(
    dockConfig: DockConfig,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var revealed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { revealed = true }
    val revealAlpha by animateFloatAsState(
        targetValue = if (revealed) 1f else 0f,
        animationSpec = tween(durationMillis = 160, easing = FastOutSlowInEasing),
        label = "previewQuickSettingsReveal",
    )
    val ctx = LocalContext.current
    val cm = remember {
        runCatching { ctx.getSystemService(android.content.Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager }.getOrNull()
    }
    val caps = remember(cm) { runCatching { cm?.getNetworkCapabilities(cm.activeNetwork) }.getOrNull() }
    val wifiOn = caps?.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) == true
    val brush = remember(dockConfig.style) { toComposeBrush(dockConfig.style, opaque = true) }
    val shape = RoundedCornerShape(18.dp)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .testTag("preview_quick_settings_flyout")
            .background(Color.Black.copy(alpha = 0.50f * revealAlpha))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            ),
    ) {
        Column(
            modifier = modifier
                .align(Alignment.BottomEnd)
                .padding(
                    end = 28.dp,
                    bottom = (118 + clampDockBottomOffsetDp(dockConfig.bottomOffsetDp)).dp,
                )
                .graphicsLayer { alpha = revealAlpha }
                .width(300.dp)
                .clip(shape)
                .background(brush)
                .border(1.dp, Color.White.copy(alpha = 0.16f), shape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text("Quick Settings", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, modifier = Modifier.weight(1f))
                Icon(
                    Icons.Default.Close,
                    contentDescription = "Close quick settings",
                    tint = Color.White.copy(alpha = 0.78f),
                    modifier = Modifier.size(18.dp).clickable(onClick = onDismiss),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                QsStatusChip(
                    icon = Icons.Default.Wifi,
                    label = if (wifiOn) "Wi-Fi On" else "Wi-Fi",
                    active = wifiOn,
                    modifier = Modifier.weight(1f),
                )
                QsStatusChip(
                    icon = Icons.Default.Bluetooth,
                    label = "Bluetooth",
                    active = false,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun QsStatusChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (active) Color(0x44FFB547) else Color.White.copy(alpha = 0.08f))
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(icon, contentDescription = null, tint = if (active) Color(0xFFFFB547) else Color.White, modifier = Modifier.size(18.dp))
        Text(label, color = Color.White, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun SimulatedCursorOverlay(cursorState: PreviewCursorState) {
    val ripple = remember { Animatable(0f) }
    LaunchedEffect(cursorState.clickPulseId) {
        if (cursorState.clickPulseId > 0) {
            ripple.snapTo(0f)
            ripple.animateTo(1f, tween(durationMillis = 360, easing = FastOutSlowInEasing))
        }
    }

    Canvas(Modifier.fillMaxSize()) {
        val cx = cursorState.x * size.width
        val cy = cursorState.y * size.height
        val baseRadius = (size.minDimension * 0.018f).coerceIn(5f, 16f)

        if (cursorState.clickPulseId > 0 && ripple.value < 0.99f) {
            val ringColor = if (cursorState.lastClickKind == "Right") Color(0xFF9E8CFF) else Color(0xFFFFB547)
            drawCircle(
                color = ringColor.copy(alpha = (1f - ripple.value) * 0.85f),
                radius = baseRadius * (1.2f + ripple.value * 3.2f),
                center = Offset(cx, cy),
                style = Stroke(width = (baseRadius * 0.35f).coerceAtLeast(2f)),
            )
        }

        drawCircle(
            color = Color.Black.copy(alpha = 0.55f),
            radius = baseRadius * 1.35f,
            center = Offset(cx, cy),
        )
        drawCircle(
            color = Color(0xFFFFB547),
            radius = baseRadius,
            center = Offset(cx, cy),
        )
        drawCircle(
            color = Color.White,
            radius = baseRadius,
            center = Offset(cx, cy),
            style = Stroke(width = (baseRadius * 0.28f).coerceAtLeast(1.5f)),
        )
    }
}
