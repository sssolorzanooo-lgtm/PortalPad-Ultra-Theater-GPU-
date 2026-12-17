package com.portalpad.app.ui.trackpad

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.portalpad.app.ui.theme.PhoneOnSurface
import com.portalpad.app.ui.theme.PhoneOnSurfaceDim
import com.portalpad.app.ui.theme.PhonePrimary
import com.portalpad.app.ui.theme.PhoneSurfaceElevated

/**
 * Two pill buttons — Left click and Right click — sitting between the trackpad
 * surface and the system-nav bar. Both are equal-width, same-color momentary
 * buttons. They flash brighter while pressed (no persistent highlight), so the
 * user sees they're tap actions, not toggles. When [showClickButtons] is false
 * and [showArrange] is true (desktop mode), only [ArrangePill] stays visible.
 */
@Composable
fun TrackpadClickButtons(
    onLeftClick: () -> Unit,
    onRightClick: () -> Unit,
    onArrange: () -> Unit,
    onArrangeLongPress: () -> Unit,
    showArrange: Boolean,
    showClickButtons: Boolean = false,
    modifier: Modifier = Modifier,
) {
    if (!showClickButtons && !showArrange) return
    Row(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp),
        horizontalArrangement = if (showClickButtons) {
            Arrangement.spacedBy(10.dp)
        } else {
            Arrangement.Center
        },
    ) {
        if (showClickButtons) {
            ClickPill(
                label = "Left click",
                onClick = onLeftClick,
                modifier = Modifier
                    .weight(1f)
                    .testTag("left_click_button"),
            )
            ClickPill(
                label = "Right click",
                onClick = onRightClick,
                modifier = Modifier
                    .weight(1f)
                    .testTag("right_click_button"),
            )
        }
        // Narrow icon button (edge-strip width), only when desktop windows is on
        // (nothing to arrange otherwise). When click buttons are hidden, stays
        // visible alone centered.
        if (showArrange) {
            ArrangePill(
                onTap = onArrange,
                onLongPress = onArrangeLongPress,
                modifier = Modifier
                    .width(if (showClickButtons) 44.dp else 72.dp)
                    .testTag("arrange_windows_button"),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ArrangePill(
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val bgColor = if (pressed) PhonePrimary else PhoneSurfaceElevated

    Box(
        modifier
            .height(56.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(bgColor)
            .border(1.dp, PhoneOnSurfaceDim.copy(alpha = 0.4f), RoundedCornerShape(18.dp))
            .semantics { contentDescription = "Arrange windows" }
            .combinedClickable(
                interactionSource = interactionSource,
                indication = ripple(),
                onClick = {
                    runCatching { com.portalpad.app.PortalPadApp.instance.injector.buzz(longPress = false) }
                    onTap()
                },
                onLongClick = {
                    runCatching { com.portalpad.app.PortalPadApp.instance.injector.buzz(longPress = true) }
                    onLongPress()
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "\u2637", // ☷ — arrange evenly (matches the top bar glyph)
            color = PhoneOnSurface,
            fontWeight = FontWeight.SemiBold,
            fontSize = 22.sp,
        )
    }
}

@Composable
private fun ClickPill(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Track press state ourselves so we can brighten while held — gives tactile
    // feedback without making the button look like a persistent toggle.
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val bgColor = if (pressed) PhonePrimary else PhoneSurfaceElevated

    Box(
        modifier
            .height(56.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(bgColor)
            .border(1.dp, PhoneOnSurfaceDim.copy(alpha = 0.4f), RoundedCornerShape(18.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(),
            ) { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = PhoneOnSurface,
            fontWeight = FontWeight.SemiBold,
            style = MaterialTheme.typography.titleSmall,
        )
    }
}
