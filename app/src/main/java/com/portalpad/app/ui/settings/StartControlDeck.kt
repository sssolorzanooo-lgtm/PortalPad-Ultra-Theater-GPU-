package com.portalpad.app.ui.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.portalpad.app.ui.theme.PhoneOnSurface
import com.portalpad.app.ui.theme.PhoneOnSurfaceDim
import com.portalpad.app.ui.theme.PhoneOnSurfaceMuted
import com.portalpad.app.ui.theme.PhoneSurface
import com.portalpad.app.ui.theme.PhoneSurfaceElevated
import com.portalpad.app.ui.theme.PhoneSurfaceVariant
import com.portalpad.app.ui.theme.PhoneTeal

/**
 * Primary Start-tab control deck:
 * 1. Top section: compact full-width launch mode buttons (`Standard` vs `Input-Only`) matching
 *    the width of the action row below.
 * 2. Bottom row: a matching full-width slim `Start` button when stopped, transitioning to
 *    side-by-side `Stop Service` and `Launch Trackpad` buttons while running.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun StartControlDeck(
    serviceRunning: Boolean,
    inputOnlyMode: Boolean,
    externalDisplayConnected: Boolean,
    launchLabel: String,
    onSelectInputOnlyMode: (Boolean) -> Unit,
    onStartClick: () -> Unit,
    onStopClick: () -> Unit,
    onLongPressSetup: () -> Unit,
    onLaunchTrackpadClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val standardBlueBorder = Color(0xFF609BF0)
    val standardBlueBrush = Brush.verticalGradient(
        listOf(Color(0xFF2D599C), Color(0xFF1E3E72)),
    )
    val inputOnlyBrush = Brush.verticalGradient(
        listOf(Color(0xFF1B768B), Color(0xFF135061)),
    )
    val greenBrush = Brush.verticalGradient(
        listOf(Color(0xFF31A661), Color(0xFF217D47)),
    )
    val greenBorder = Color(0xFF4FD085)
    val roseBrush = Brush.verticalGradient(
        listOf(Color(0xFFB5586A), Color(0xFF934152)),
    )
    val roseBorder = Color(0xFFD67D8E)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Top section: two compact full-width launch mode buttons (matching Start button width).
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .selectableGroup(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            LaunchModeCard(
                title = "Standard",
                subtitle = "Virtual display & overlays",
                icon = Icons.Default.Tv,
                selected = !inputOnlyMode,
                selectedBrush = standardBlueBrush,
                accentColor = standardBlueBorder,
                onClick = { onSelectInputOnlyMode(false) },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("mode_option_standard"),
            )
            LaunchModeCard(
                title = "Input-Only",
                subtitle = "Native Pixel / DeX control",
                icon = Icons.Default.TouchApp,
                selected = inputOnlyMode,
                selectedBrush = inputOnlyBrush,
                accentColor = PhoneTeal,
                onClick = { onSelectInputOnlyMode(true) },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("mode_option_input_only"),
            )
        }

        // Bottom row: large Start button when stopped; Stop + Launch side-by-side when running.
        AnimatedContent(
            targetState = serviceRunning,
            modifier = Modifier.fillMaxWidth(),
            transitionSpec = {
                (fadeIn(animationSpec = tween(220)) togetherWith
                    fadeOut(animationSpec = tween(160)))
                    .using(SizeTransform(clip = false))
            },
            label = "start_tab_action_row",
        ) { isRunning ->
            if (!isRunning) {
                val startShape = RoundedCornerShape(16.dp)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .clip(startShape)
                        .background(greenBrush)
                        .border(1.5.dp, greenBorder, startShape)
                        .testTag("start_service_button")
                        .combinedClickable(
                            onClick = onStartClick,
                            onLongClick = onLongPressSetup,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.18f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = null,
                                tint = PhoneOnSurface,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(
                            horizontalAlignment = Alignment.Start,
                            verticalArrangement = Arrangement.spacedBy(1.dp),
                        ) {
                            Text(
                                text = if (inputOnlyMode) "Start Input-Only" else "Start Service",
                                color = PhoneOnSurface,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = if (inputOnlyMode) {
                                    "Native desktop mode • Long-press for Setup"
                                } else {
                                    "Standard PortalPad • Long-press for Setup"
                                },
                                color = PhoneOnSurface.copy(alpha = 0.86f),
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            } else {
                val canLaunchTrackpad = externalDisplayConnected
                val disabledBrush = Brush.verticalGradient(listOf(PhoneSurface, PhoneSurface))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Max),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .heightIn(min = 64.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(roseBrush)
                            .border(1.5.dp, roseBorder, RoundedCornerShape(18.dp))
                            .testTag("stop_service_button")
                            .combinedClickable(
                                onClick = onStopClick,
                                onLongClick = onLongPressSetup,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                        ) {
                            Text(
                                text = "Stop Service",
                                color = PhoneOnSurface,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "(stops the external display)",
                                color = PhoneOnSurface.copy(alpha = 0.86f),
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .heightIn(min = 64.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(if (canLaunchTrackpad) greenBrush else disabledBrush)
                            .border(
                                width = if (canLaunchTrackpad) 1.5.dp else 1.dp,
                                color = if (canLaunchTrackpad) greenBorder else PhoneSurfaceElevated,
                                shape = RoundedCornerShape(18.dp),
                            )
                            .testTag("start_launch_trackpad_button")
                            .clickable(enabled = canLaunchTrackpad, onClick = onLaunchTrackpadClick),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                        ) {
                            Text(
                                text = launchLabel,
                                color = if (canLaunchTrackpad) PhoneOnSurface else PhoneOnSurfaceMuted,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = if (canLaunchTrackpad) "(opens on the display)" else "(connect a display)",
                                color = if (canLaunchTrackpad) {
                                    PhoneOnSurface.copy(alpha = 0.86f)
                                } else {
                                    PhoneOnSurfaceMuted
                                },
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LaunchModeCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    selected: Boolean,
    selectedBrush: Brush,
    accentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(16.dp)
    val unselectedBrush = Brush.verticalGradient(listOf(PhoneSurfaceVariant, PhoneSurface))

    Row(
        modifier = modifier
            .heightIn(min = 50.dp)
            .clip(shape)
            .background(if (selected) selectedBrush else unselectedBrush)
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) accentColor else PhoneSurfaceElevated,
                shape = shape,
            )
            .semantics {
                role = Role.RadioButton
                this.selected = selected
            }
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(
                    if (selected) accentColor.copy(alpha = 0.24f) else PhoneSurfaceElevated,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) PhoneOnSurface else PhoneOnSurfaceMuted,
                modifier = Modifier.size(16.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Text(
                text = title,
                color = if (selected) PhoneOnSurface else PhoneOnSurface.copy(alpha = 0.88f),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                color = if (selected) PhoneOnSurface.copy(alpha = 0.86f) else PhoneOnSurfaceMuted,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(10.dp))
        if (selected) {
            Icon(
                imageVector = Icons.Default.CheckCircle,
                contentDescription = "$title selected",
                tint = accentColor,
                modifier = Modifier.size(18.dp),
            )
        } else {
            Box(
                modifier = Modifier
                    .size(18.dp)
                    .border(1.5.dp, PhoneOnSurfaceDim.copy(alpha = 0.5f), CircleShape),
            )
        }
    }
}
