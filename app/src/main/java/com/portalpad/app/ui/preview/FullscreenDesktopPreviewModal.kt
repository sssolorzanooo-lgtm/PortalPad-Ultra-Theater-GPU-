package com.portalpad.app.ui.preview

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.portalpad.app.data.DockItem
import com.portalpad.app.ui.common.FitScreenDialogBox
import com.portalpad.app.ui.theme.PhoneAccent
import com.portalpad.app.ui.theme.PhoneBackground
import com.portalpad.app.ui.theme.PhoneOnSurface
import com.portalpad.app.ui.theme.PhoneOnSurfaceMuted
import com.portalpad.app.ui.theme.PhonePrimary
import com.portalpad.app.ui.theme.PhonePrimaryBright
import com.portalpad.app.ui.theme.PhonePrimaryDim
import com.portalpad.app.ui.theme.PhoneSurface
import com.portalpad.app.ui.theme.PhoneSurfaceElevated
import kotlinx.coroutines.delay

/**
 * Compact pinned 16:9 simulated external-display preview card placed above customization
 * controls in Dock, Top Bar, Folder Window, and Widget Overlay sub-pages.
 */
@Composable
fun PinnedDesktopPreviewCard(
    focus: DesktopPreviewFocus,
    externalDisplayConnected: Boolean,
    modifier: Modifier = Modifier,
    captionHint: String? = null,
) {
    var collapsed by rememberSaveable { mutableStateOf(false) }
    var fullscreenOpen by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(PhoneSurface)
            .border(1.dp, PhonePrimaryDim, RoundedCornerShape(14.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .testTag("pinned_desktop_preview_card"),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        PinnedDesktopPreviewHeader(
            externalDisplayConnected = externalDisplayConnected,
            captionHint = captionHint,
            collapsed = collapsed,
            onToggleCollapse = { collapsed = !collapsed },
            onExpand = { fullscreenOpen = true },
        )

        AnimatedVisibility(
            visible = !collapsed,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .border(1.dp, PhoneOnSurfaceMuted.copy(alpha = 0.18f), RoundedCornerShape(10.dp))
                    .clickable { fullscreenOpen = true },
            ) {
                SimulatedDesktopCanvas(
                    focus = focus,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }

    if (fullscreenOpen) {
        FullscreenInteractivePreviewDialog(
            initialFocus = focus,
            onDismiss = { fullscreenOpen = false },
        )
    }
}

/**
 * Interactive full-screen modal rendering the 16:9 simulated external display with interactive
 * dock tiles, nested folder stack, notification drawer, quick settings, widget overlay toggle,
 * top bar actions, and a simulated amber cursor + feedback toast.
 */
@Composable
fun FullscreenInteractivePreviewDialog(
    initialFocus: DesktopPreviewFocus,
    onDismiss: () -> Unit,
) {
    val cursorState = remember { PreviewCursorState() }
    val openFolders = remember { mutableStateListOf<DockItem.Folder>() }
    var showTopBar by remember { mutableStateOf(true) }
    var showWidgets by remember { mutableStateOf(initialFocus == DesktopPreviewFocus.WIDGET_OVERLAY) }
    var showNotifications by remember { mutableStateOf(false) }
    var showQuickSettings by remember { mutableStateOf(false) }

    LaunchedEffect(cursorState.feedbackMessage, cursorState.clickPulseId) {
        if (cursorState.feedbackMessage != null) {
            delay(2200)
            cursorState.showAction("")
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        BackHandler {
            when {
                openFolders.isNotEmpty() -> openFolders.removeAt(openFolders.lastIndex)
                showNotifications -> showNotifications = false
                showQuickSettings -> showQuickSettings = false
                else -> onDismiss()
            }
        }

        FullscreenInteractivePreviewScaffold(
            showTopBar = showTopBar,
            onToggleTopBar = { showTopBar = !showTopBar },
            showWidgets = showWidgets,
            onToggleWidgets = {
                showWidgets = !showWidgets
                cursorState.showAction(if (showWidgets) "Widget Overlay shown" else "Widget Overlay hidden")
            },
            onRecenterCursor = { cursorState.recenter() },
            onDismiss = onDismiss,
            feedbackMessage = cursorState.feedbackMessage,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .border(1.dp, PhonePrimaryDim, RoundedCornerShape(14.dp))
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                val ev = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                                val pos = ev.changes.firstOrNull()?.position ?: continue
                                val nx = (pos.x / size.width.coerceAtLeast(1)).coerceIn(0.01f, 0.99f)
                                val ny = (pos.y / size.height.coerceAtLeast(1)).coerceIn(0.01f, 0.99f)
                                if (ev.type == PointerEventType.Move ||
                                    ev.type == PointerEventType.Press
                                ) {
                                    cursorState.setNormalized(nx, ny)
                                }
                            }
                        }
                    },
            ) {
                SimulatedDesktopCanvas(
                        focus = DesktopPreviewFocus.FULL_INTERACTIVE,
                        cursorState = cursorState,
                        openFolderStack = openFolders.toList(),
                        showTopBarOverride = showTopBar,
                        showWidgetOverlayOverride = showWidgets,
                        showNotificationsDrawer = showNotifications,
                        showQuickSettings = showQuickSettings,
                        onDockShortcutClick = { sc ->
                            cursorState.triggerLeftClick("Launch: ${sc.label} (preview)")
                        },
                        onDockFolderClick = { folder ->
                            showNotifications = false
                            showQuickSettings = false
                            if (openFolders.lastOrNull()?.id == folder.id) {
                                openFolders.clear()
                            } else {
                                openFolders.add(folder)
                                cursorState.triggerLeftClick("Opened folder: ${folder.label}")
                            }
                        },
                        onDismissFolder = {
                            openFolders.clear()
                            cursorState.triggerLeftClick("Closed folder")
                        },
                        onNavigateFolderBack = {
                            if (openFolders.isNotEmpty()) openFolders.removeAt(openFolders.lastIndex)
                        },
                        onToggleNotifications = {
                            showQuickSettings = false
                            showNotifications = !showNotifications
                            cursorState.triggerLeftClick(
                                if (showNotifications) "Notifications opened" else "Notifications closed",
                            )
                        },
                        onToggleQuickSettings = {
                            showNotifications = false
                            showQuickSettings = !showQuickSettings
                            cursorState.triggerLeftClick(
                                if (showQuickSettings) "Quick Settings opened" else "Quick Settings closed",
                            )
                        },
                        onTopBarActionClick = { actionName ->
                            cursorState.triggerLeftClick("Top bar: $actionName (preview)")
                        },
                        onWidgetCardClick = { rw ->
                            cursorState.triggerLeftClick("Widget: ${rw.widget.label} (${rw.spanW}\u00D7${rw.spanH})")
                        },
                        onCanvasEmptyTap = {
                            showNotifications = false
                            showQuickSettings = false
                            cursorState.triggerLeftClick()
                        },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
internal fun FullscreenInteractivePreviewScaffold(
    showTopBar: Boolean,
    onToggleTopBar: () -> Unit,
    showWidgets: Boolean,
    onToggleWidgets: () -> Unit,
    onRecenterCursor: () -> Unit,
    onDismiss: () -> Unit,
    feedbackMessage: String?,
    canvasContent: @Composable () -> Unit,
) {
    FitScreenDialogBox(
        modifier = Modifier.background(PhoneBackground),
        applySafeDrawingPadding = false,
        contentAlignment = Alignment.TopStart,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 12.dp, vertical = 10.dp)
                .testTag("fullscreen_interactive_preview_dialog"),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            FullscreenDesktopPreviewHeader(onDismiss = onDismiss)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilterChip(
                    selected = showTopBar,
                    onClick = onToggleTopBar,
                    label = { Text("Top Bar") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = PhonePrimary.copy(alpha = 0.3f),
                        selectedLabelColor = PhonePrimaryBright,
                    ),
                )
                FilterChip(
                    selected = showWidgets,
                    onClick = onToggleWidgets,
                    leadingIcon = { Icon(Icons.Default.Widgets, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text("Widgets") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = PhonePrimary.copy(alpha = 0.3f),
                        selectedLabelColor = PhonePrimaryBright,
                    ),
                )
                FilterChip(
                    selected = false,
                    onClick = onRecenterCursor,
                    leadingIcon = { Icon(Icons.Default.TouchApp, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text("Center Cursor") },
                )
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                canvasContent()

                if (!feedbackMessage.isNullOrBlank()) {
                    Surface(
                        color = PhoneSurfaceElevated.copy(alpha = 0.94f),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 14.dp)
                            .border(1.dp, PhonePrimaryDim, RoundedCornerShape(16.dp)),
                    ) {
                        Text(
                            text = feedbackMessage,
                            color = PhoneOnSurface,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun PinnedDesktopPreviewHeader(
    externalDisplayConnected: Boolean,
    captionHint: String?,
    collapsed: Boolean,
    onToggleCollapse: () -> Unit,
    onExpand: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(
                    if (externalDisplayConnected) PhonePrimary.copy(alpha = 0.25f)
                    else Color(0x33FFB547),
                )
                .padding(horizontal = 8.dp, vertical = 3.dp),
        ) {
            Text(
                text = if (externalDisplayConnected) "LIVE \u00B7 GLASSES" else "PREVIEW",
                color = if (externalDisplayConnected) PhonePrimaryBright else Color(0xFFFFB547),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
            )
        }
        if (!captionHint.isNullOrBlank()) {
            Text(
                text = captionHint,
                color = PhoneOnSurfaceMuted,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        } else {
            Spacer(Modifier.weight(1f))
        }
        IconButton(
            onClick = onToggleCollapse,
            modifier = Modifier
                .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                .testTag("preview_collapse_toggle"),
        ) {
            Icon(
                imageVector = if (collapsed) Icons.Default.ExpandMore else Icons.Default.ExpandLess,
                contentDescription = if (collapsed) "Show preview" else "Collapse preview",
                tint = PhoneOnSurfaceMuted,
            )
        }
        IconButton(
            onClick = onExpand,
            modifier = Modifier
                .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                .testTag("expand_desktop_preview_button"),
        ) {
            Icon(
                imageVector = Icons.Default.OpenInFull,
                contentDescription = "Expand interactive preview",
                tint = PhoneAccent,
            )
        }
    }
}

@Composable
internal fun FullscreenDesktopPreviewHeader(onDismiss: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "Display Preview",
            color = PhoneOnSurface,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f),
        )
        IconButton(
            onClick = onDismiss,
            modifier = Modifier
                .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                .testTag("close_fullscreen_preview_button"),
        ) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = "Close interactive preview",
                tint = PhoneOnSurface,
            )
        }
    }
}
