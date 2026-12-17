package com.portalpad.app.ui.trackpad

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.portalpad.app.R
import com.portalpad.app.data.SideCorner
import com.portalpad.app.data.SideInterface
import com.portalpad.app.data.SideModeConfig
import com.portalpad.app.ui.theme.PhoneAccent
import com.portalpad.app.ui.theme.PhoneOnSurface
import com.portalpad.app.ui.theme.PhoneOnSurfaceMuted
import com.portalpad.app.ui.theme.PhonePrimary
import com.portalpad.app.ui.theme.PhonePrimaryBright
import com.portalpad.app.ui.theme.PhonePrimaryDim
import com.portalpad.app.ui.theme.PhoneSurface
import com.portalpad.app.ui.theme.PhoneSurfaceElevated

@Composable
fun SideModeQuickButton(
    config: SideModeConfig,
    activeInterface: SideInterface,
    expanded: Boolean,
    onToggleMenu: () -> Unit,
    onDismissMenu: () -> Unit,
    onSelectOff: () -> Unit,
    onSelectCorner: (SideCorner) -> Unit,
    onChangeSize: (SideCorner, Int) -> Unit,
    modifier: Modifier = Modifier,
    onSliderSelectOff: (() -> Unit)? = null,
) {
    val activeState = config.forInterface(activeInterface)
    val isSideActive = activeState.enabled
    val activeCorner = activeState.corner
    val activeSize = activeState.sizeFor(activeCorner).coerceIn(40, 99)
    val buttonDesc = stringResource(R.string.side_mode_cd)
    val arrowRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = spring(),
        label = "sideModeArrowRotation",
    )

    val borderColor = if (isSideActive || expanded) {
        PhonePrimaryBright.copy(alpha = 0.72f)
    } else {
        PhonePrimaryBright.copy(alpha = 0.22f)
    }
    val bgColor = if (isSideActive) {
        PhonePrimary.copy(alpha = 0.20f)
    } else {
        PhoneSurface
    }
    val fgColor = if (isSideActive || expanded) PhonePrimaryBright else PhoneOnSurface

    val density = LocalDensity.current
    val marginPx = with(density) { 8.dp.roundToPx() }

    Box(modifier = modifier) {
        Row(
            modifier = Modifier
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(bgColor)
                .border(1.dp, borderColor, RoundedCornerShape(24.dp))
                .clickable(onClick = onToggleMenu)
                .semantics { contentDescription = buttonDesc }
                .testTag("side_mode_quick_button")
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (isSideActive) {
                SideModeCornerGlyph(
                    corner = activeCorner,
                    selected = true,
                    activeColor = PhonePrimaryBright,
                    modifier = Modifier.size(width = 24.dp, height = 16.dp),
                )
            } else {
                SideModeFullscreenGlyph(
                    selected = expanded,
                    activeColor = PhonePrimaryBright,
                    modifier = Modifier.size(width = 24.dp, height = 16.dp),
                )
            }
            Text(
                text = if (isSideActive) {
                    "${activeCorner.shortLabel()} $activeSize%"
                } else {
                    stringResource(R.string.side_mode_button_label)
                },
                color = fgColor,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (isSideActive) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
            Icon(
                imageVector = Icons.Default.ArrowDropDown,
                contentDescription = null,
                tint = fgColor,
                modifier = Modifier
                    .size(18.dp)
                    .rotate(arrowRotation),
            )
        }

        if (expanded) {
            val positionProvider = remember(marginPx) {
                object : PopupPositionProvider {
                    override fun calculatePosition(
                        anchorBounds: IntRect,
                        windowSize: IntSize,
                        layoutDirection: LayoutDirection,
                        popupContentSize: IntSize,
                    ): IntOffset {
                        val x = (anchorBounds.right - popupContentSize.width)
                            .coerceAtMost(windowSize.width - popupContentSize.width - marginPx)
                            .coerceAtLeast(marginPx)
                        val belowY = anchorBounds.bottom + marginPx
                        val aboveY = anchorBounds.top - popupContentSize.height - marginPx
                        val y = if (belowY + popupContentSize.height <= windowSize.height - marginPx || aboveY < marginPx) {
                            belowY.coerceAtMost((windowSize.height - popupContentSize.height - marginPx).coerceAtLeast(marginPx))
                        } else {
                            aboveY
                        }
                        return IntOffset(x, y)
                    }
                }
            }

            Popup(
                popupPositionProvider = positionProvider,
                onDismissRequest = onDismissMenu,
                properties = PopupProperties(focusable = true),
            ) {
                com.portalpad.app.ui.common.ClearPopupWindowAnimations()
                val revealAlpha = com.portalpad.app.ui.dock.rememberPopupRevealAlpha(
                    ready = true,
                    label = "sideQuickMenuReveal",
                )
                SideModeQuickMenuCard(
                    isSideActive = isSideActive,
                    activeCorner = activeCorner,
                    cornerSize = activeSize,
                    onSelectOff = onSelectOff,
                    onSliderSelectOff = onSliderSelectOff ?: onSelectOff,
                    onSelectCorner = onSelectCorner,
                    onChangeSize = onChangeSize,
                    modifier = Modifier.graphicsLayer { alpha = revealAlpha },
                )
            }
        }
    }
}

@Composable
private fun SideModeQuickMenuCard(
    isSideActive: Boolean,
    activeCorner: SideCorner,
    cornerSize: Int,
    onSelectOff: () -> Unit,
    onSliderSelectOff: () -> Unit,
    onSelectCorner: (SideCorner) -> Unit,
    onChangeSize: (SideCorner, Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .widthIn(min = 280.dp, max = 336.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(PhoneSurfaceElevated)
            .border(1.dp, PhonePrimaryDim, RoundedCornerShape(20.dp))
            .padding(16.dp)
            .testTag("side_mode_quick_menu"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(R.string.side_mode_menu_title),
                color = PhoneOnSurface,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(
                        if (isSideActive) PhonePrimary.copy(alpha = 0.22f)
                        else Color.White.copy(alpha = 0.08f),
                    )
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            ) {
                Text(
                    text = if (isSideActive) "${activeCorner.shortLabel()} $cornerSize%" else "Fullscreen",
                    color = if (isSideActive) PhonePrimaryBright else PhoneOnSurfaceMuted,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }

        // Regular Fullscreen (Off) option
        val offSelected = !isSideActive
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(
                    if (offSelected) PhonePrimary.copy(alpha = 0.20f)
                    else Color.White.copy(alpha = 0.05f),
                )
                .border(
                    1.dp,
                    if (offSelected) PhonePrimaryBright else PhoneOnSurfaceMuted.copy(alpha = 0.24f),
                    RoundedCornerShape(14.dp),
                )
                .clickable(onClick = onSelectOff)
                .testTag("side_mode_off_option")
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SideModeFullscreenGlyph(
                selected = offSelected,
                activeColor = PhonePrimaryBright,
                modifier = Modifier.size(width = 32.dp, height = 22.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.side_mode_off_option),
                    color = PhoneOnSurface,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (offSelected) FontWeight.SemiBold else FontWeight.Medium,
                )
                Text(
                    text = stringResource(R.string.side_mode_off_subtitle),
                    color = PhoneOnSurfaceMuted,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            if (offSelected) {
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = null,
                    tint = PhonePrimaryBright,
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        // 3-column dock grid (TL, Center, TR on top; BL, TC, BR below)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stringResource(R.string.side_mode_corner_label),
                color = PhoneOnSurfaceMuted,
                style = MaterialTheme.typography.labelMedium,
            )
            val rows = listOf(
                listOf(SideCorner.TL, SideCorner.CENTER, SideCorner.TR),
                listOf(SideCorner.BL, SideCorner.TC, SideCorner.BR),
            )
            rows.forEach { rowCorners ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    rowCorners.forEach { corner ->
                        val selected = isSideActive && activeCorner == corner
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 54.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (selected) PhoneAccent.copy(alpha = 0.24f)
                                    else Color.White.copy(alpha = 0.06f),
                                )
                                .border(
                                    1.dp,
                                    if (selected) PhoneAccent else PhoneOnSurfaceMuted.copy(alpha = 0.28f),
                                    RoundedCornerShape(12.dp),
                                )
                                .clickable { onSelectCorner(corner) }
                                .testTag("side_mode_corner_${corner.name.lowercase()}")
                                .padding(vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            SideModeCornerGlyph(
                                corner = corner,
                                selected = selected,
                                activeColor = PhoneAccent,
                                modifier = Modifier.size(width = 30.dp, height = 20.dp),
                            )
                            Text(
                                text = corner.shortLabel(),
                                color = if (selected) PhoneOnSurface else PhoneOnSurfaceMuted,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            )
                        }
                    }
                }
            }
        }

        // Size slider: 100% represents Off (Fullscreen); anything below 100%
        // defaults to Center when starting from Off, or resizes the active position.
        val sliderTargetCorner = if (isSideActive) activeCorner else SideCorner.CENTER
        val sliderValue = if (isSideActive) cornerSize else 100
        AnimatedVisibility(
            visible = true,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(
                        R.string.side_mode_size_label,
                        sliderTargetCorner.shortLabel(),
                        sliderValue,
                    ),
                    color = PhoneOnSurface,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                )
                Slider(
                    value = sliderValue.toFloat().coerceIn(40f, 100f),
                    onValueChange = { v ->
                        val pct = kotlin.math.round(v).toInt().coerceIn(40, 100)
                        if (pct >= 100) {
                            if (isSideActive) onSliderSelectOff()
                        } else {
                            onChangeSize(sliderTargetCorner, pct)
                        }
                    },
                    valueRange = 40f..100f,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("side_mode_size_slider"),
                    colors = SliderDefaults.colors(
                        thumbColor = PhonePrimaryBright,
                        activeTrackColor = PhonePrimary,
                        inactiveTrackColor = PhoneSurface,
                    ),
                )
            }
        }

        Text(
            text = stringResource(R.string.side_mode_all_modes_note),
            color = PhoneOnSurfaceMuted,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
fun SideModeCornerGlyph(
    corner: SideCorner,
    selected: Boolean,
    activeColor: Color = PhoneAccent,
    modifier: Modifier = Modifier.size(width = 34.dp, height = 23.dp),
) {
    val c = if (selected) activeColor else PhoneOnSurfaceMuted
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val sw = (h * 0.09f).coerceAtLeast(1.5f)
        drawRoundRect(
            color = c.copy(alpha = if (selected) 0.65f else 0.45f),
            topLeft = Offset(sw / 2f, sw / 2f),
            size = Size(w - sw, h - sw),
            cornerRadius = CornerRadius(h * 0.22f, h * 0.22f),
            style = Stroke(width = sw),
        )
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
        drawRoundRect(
            color = c,
            topLeft = Offset(left, top),
            size = Size(bw, bh),
            cornerRadius = CornerRadius(h * 0.12f, h * 0.12f),
        )
    }
}

@Composable
fun SideModeFullscreenGlyph(
    selected: Boolean,
    activeColor: Color = PhonePrimaryBright,
    modifier: Modifier = Modifier.size(width = 32.dp, height = 22.dp),
) {
    val c = if (selected) activeColor else PhoneOnSurfaceMuted
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val sw = (h * 0.09f).coerceAtLeast(1.5f)
        drawRoundRect(
            color = c.copy(alpha = if (selected) 0.85f else 0.55f),
            topLeft = Offset(sw / 2f, sw / 2f),
            size = Size(w - sw, h - sw),
            cornerRadius = CornerRadius(h * 0.22f, h * 0.22f),
            style = Stroke(width = sw),
        )
        val inset = w * 0.13f
        val insetY = h * 0.16f
        drawRoundRect(
            color = c.copy(alpha = if (selected) 0.90f else 0.42f),
            topLeft = Offset(inset, insetY),
            size = Size((w - inset * 2f).coerceAtLeast(1f), (h - insetY * 2f).coerceAtLeast(1f)),
            cornerRadius = CornerRadius(h * 0.12f, h * 0.12f),
        )
    }
}

private fun SideCorner.shortLabel(): String = when (this) {
    SideCorner.TL -> "TL"
    SideCorner.CENTER -> "Center"
    SideCorner.TC -> "TC"
    SideCorner.TR -> "TR"
    SideCorner.BL -> "BL"
    SideCorner.BR -> "BR"
}
