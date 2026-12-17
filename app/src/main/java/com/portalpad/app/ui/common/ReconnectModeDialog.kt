package com.portalpad.app.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.portalpad.app.PortalPadApp
import com.portalpad.app.R
import com.portalpad.app.ui.theme.PhoneOnSurface
import com.portalpad.app.ui.theme.PhoneOnSurfaceMuted
import com.portalpad.app.ui.theme.PhonePrimaryBright
import com.portalpad.app.ui.theme.PhonePrimaryDim
import com.portalpad.app.ui.theme.PhoneSurface
import com.portalpad.app.ui.theme.PhoneSurfaceVariant
import com.portalpad.app.ui.theme.PhoneTeal

@Composable
fun ReconnectModeDialog(
    state: PortalPadApp.ReconnectPromptState,
    onChooseInputOnly: () -> Unit,
    onChoosePortalPad: () -> Unit,
    onHighlightChange: (Boolean) -> Unit = {},
    onConfirmHighlighted: () -> Unit = {
        if (state.highlightedInputOnly) onChooseInputOnly() else onChoosePortalPad()
    },
) {
    val progress = (state.remainingSeconds.toFloat() / state.totalSeconds.coerceAtLeast(1).toFloat())
        .coerceIn(0f, 1f)

    AlertDialog(
        modifier = Modifier
            .testTag("phone_reconnect_mode_dialog")
            .border(1.dp, PhonePrimaryDim, RoundedCornerShape(28.dp))
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.DirectionLeft, Key.DirectionUp -> {
                        onHighlightChange(true)
                        true
                    }
                    Key.DirectionRight, Key.DirectionDown -> {
                        onHighlightChange(false)
                        true
                    }
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                        onConfirmHighlighted()
                        true
                    }
                    else -> false
                }
            },
        onDismissRequest = {},
        containerColor = PhoneSurface,
        titleContentColor = PhoneOnSurface,
        textContentColor = PhoneOnSurfaceMuted,
        title = {
            Text(
                text = stringResource(R.string.reconnect_mode_title),
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = stringResource(R.string.reconnect_mode_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = PhoneOnSurfaceMuted,
                )

                ReconnectChoiceCard(
                    title = stringResource(R.string.reconnect_mode_input_only),
                    description = stringResource(R.string.reconnect_mode_input_only_desc),
                    icon = Icons.Rounded.TouchApp,
                    accent = PhoneTeal,
                    highlighted = state.highlightedInputOnly,
                    testTag = "phone_reconnect_input_only_button",
                    onClick = onChooseInputOnly,
                )

                ReconnectChoiceCard(
                    title = stringResource(R.string.reconnect_mode_portalpad),
                    description = stringResource(R.string.reconnect_mode_portalpad_desc),
                    icon = Icons.Rounded.DesktopWindows,
                    accent = PhonePrimaryBright,
                    highlighted = !state.highlightedInputOnly,
                    testTag = "phone_reconnect_portalpad_button",
                    onClick = onChoosePortalPad,
                )

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(4.dp)),
                        color = PhonePrimaryBright,
                        trackColor = PhoneSurfaceVariant,
                    )
                    Text(
                        text = stringResource(R.string.reconnect_mode_countdown, state.remainingSeconds),
                        style = MaterialTheme.typography.labelMedium,
                        color = PhoneOnSurfaceMuted,
                    )
                }
            }
        },
        confirmButton = {},
    )
}

/**
 * Compact non-blocking mode chooser rendered at the top of the Trackpad/Remote screen so the
 * user can tap a mode directly on the phone OR continue using Trackpad cursor and Remote OK below.
 */
@Composable
fun ReconnectModeTopBanner(
    state: PortalPadApp.ReconnectPromptState,
    onChooseInputOnly: () -> Unit,
    onChoosePortalPad: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val progress = (state.remainingSeconds.toFloat() / state.totalSeconds.coerceAtLeast(1).toFloat())
        .coerceIn(0f, 1f)

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("trackpad_reconnect_mode_banner"),
        shape = RoundedCornerShape(18.dp),
        color = PhoneSurface,
        border = BorderStroke(1.5.dp, PhonePrimaryDim),
        tonalElevation = 4.dp,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.reconnect_mode_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = PhoneOnSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.reconnect_mode_countdown, state.remainingSeconds),
                    style = MaterialTheme.typography.labelSmall,
                    color = PhoneOnSurfaceMuted,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CompactReconnectChip(
                    title = stringResource(R.string.reconnect_mode_input_only),
                    icon = Icons.Rounded.TouchApp,
                    accent = PhoneTeal,
                    highlighted = state.highlightedInputOnly,
                    testTag = "trackpad_reconnect_input_only_button",
                    onClick = onChooseInputOnly,
                    modifier = Modifier.weight(1f),
                )
                CompactReconnectChip(
                    title = stringResource(R.string.reconnect_mode_portalpad),
                    icon = Icons.Rounded.DesktopWindows,
                    accent = PhonePrimaryBright,
                    highlighted = !state.highlightedInputOnly,
                    testTag = "trackpad_reconnect_portalpad_button",
                    onClick = onChoosePortalPad,
                    modifier = Modifier.weight(1f),
                )
            }

            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(4.dp)),
                color = PhonePrimaryBright,
                trackColor = PhoneSurfaceVariant,
            )
        }
    }
}

@Composable
private fun CompactReconnectChip(
    title: String,
    icon: ImageVector,
    accent: Color,
    highlighted: Boolean,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(14.dp))
            .semantics { this.selected = highlighted }
            .clickable(onClick = onClick)
            .testTag(testTag),
        shape = RoundedCornerShape(14.dp),
        color = accent.copy(alpha = if (highlighted) 0.22f else 0.08f),
        border = BorderStroke(
            width = if (highlighted) 2.dp else 1.dp,
            color = if (highlighted) accent else accent.copy(alpha = 0.38f),
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = title,
                color = PhoneOnSurface,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (highlighted) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ReconnectChoiceCard(
    title: String,
    description: String,
    icon: ImageVector,
    accent: Color,
    highlighted: Boolean,
    testTag: String,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(16.dp))
            .semantics { this.selected = highlighted }
            .clickable(onClick = onClick)
            .testTag(testTag),
        shape = RoundedCornerShape(16.dp),
        color = accent.copy(alpha = if (highlighted) 0.22f else 0.08f),
        border = BorderStroke(
            width = if (highlighted) 2.dp else 1.dp,
            color = if (highlighted) accent else accent.copy(alpha = 0.35f),
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(accent.copy(alpha = if (highlighted) 0.28f else 0.16f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = accent,
                    modifier = Modifier.size(22.dp),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = title,
                        color = PhoneOnSurface,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (highlighted) {
                        Spacer(Modifier.width(6.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(accent.copy(alpha = 0.26f))
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = "OK",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = accent,
                            )
                        }
                    }
                }
                Text(
                    text = description,
                    color = PhoneOnSurfaceMuted,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}
