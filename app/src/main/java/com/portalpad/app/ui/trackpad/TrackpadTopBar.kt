package com.portalpad.app.ui.trackpad

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Theaters
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.portalpad.app.ui.theme.PhoneOnSurface
import com.portalpad.app.ui.theme.PhoneOnSurfaceMuted
import com.portalpad.app.ui.theme.PhonePrimary
import com.portalpad.app.ui.theme.PhonePrimaryBright
import com.portalpad.app.ui.theme.PhoneSurface
import com.portalpad.app.ui.theme.PhoneSurfaceElevated

@Composable
fun TrackpadTopBar(
    mode: TrackpadViewMode,
    onSelectMode: (TrackpadViewMode) -> Unit,
    onHideClick: () -> Unit,
    onSettingsClick: () -> Unit,
    theaterActive: Boolean = false,
    onTheaterClick: () -> Unit = {},
    theaterMenuContent: @Composable () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    Row(
        modifier
            .fillMaxWidth()
            .background(PhoneSurface, RoundedCornerShape(28.dp))
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Hide button — top-left corner; moves PortalPad back to the previous app
        // (or wherever the user launched the floating button from) without sending
        // a Home command to the external display.
        IconBubble(
            onClick = onHideClick,
            modifier = Modifier.testTag("top_bar_hide_button"),
        ) {
            Icon(
                Icons.Default.ArrowDropDown,
                contentDescription = stringResource(com.portalpad.app.R.string.hide_to_previous_app),
                tint = PhoneOnSurfaceMuted,
                modifier = Modifier.size(28.dp),
            )
        }

        Row(
            Modifier
                .weight(1f)
                .clip(RoundedCornerShape(22.dp))
                .background(PhoneSurfaceElevated),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SegmentButton(
                label = "Air Mouse",
                selected = mode == TrackpadViewMode.AIR_MOUSE,
                onClick = { onSelectMode(TrackpadViewMode.AIR_MOUSE) },
                modifier = Modifier.weight(1f),
            )
            SegmentButton(
                label = "Trackpad",
                selected = mode == TrackpadViewMode.TRACKPAD,
                onClick = { onSelectMode(TrackpadViewMode.TRACKPAD) },
                modifier = Modifier.weight(1f),
            )
            SegmentButton(
                label = "Remote",
                selected = mode == TrackpadViewMode.REMOTE,
                onClick = { onSelectMode(TrackpadViewMode.REMOTE) },
                modifier = Modifier.weight(1f),
            )
        }

        Box {
            IconBubble(
                onClick = onTheaterClick,
                highlighted = theaterActive,
                modifier = Modifier.testTag("top_bar_theater_button"),
            ) {
                Icon(
                    imageVector = Icons.Filled.Theaters,
                    contentDescription = stringResource(com.portalpad.app.R.string.theater_mode_cd),
                    tint = if (theaterActive) PhonePrimaryBright else PhoneOnSurfaceMuted,
                    modifier = Modifier.size(22.dp),
                )
            }
            theaterMenuContent()
        }

        IconBubble(
            onClick = onSettingsClick,
            modifier = Modifier.testTag("top_bar_settings_button"),
        ) {
            Icon(Icons.Default.Settings, contentDescription = "Open settings", tint = PhoneOnSurfaceMuted)
        }
    }
}

/** The three modes selectable from the trackpad interface's top tab row. */
enum class TrackpadViewMode { AIR_MOUSE, TRACKPAD, REMOTE }

@Composable
private fun SegmentButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bg = if (selected) PhonePrimary else Color.Transparent
    val fg = if (selected) PhoneOnSurface else PhoneOnSurfaceMuted
    Box(
        modifier
            .clip(RoundedCornerShape(22.dp))
            .background(bg)
            .clickable {
                runCatching { com.portalpad.app.PortalPadApp.instance.injector.buzz(longPress = false) }
                onClick()
            }
            .padding(vertical = 12.dp, horizontal = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = fg,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun IconBubble(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    content: @Composable () -> Unit,
) {
    Box(
        modifier
            .size(44.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(
                if (highlighted) PhonePrimary.copy(alpha = 0.25f)
                else PhoneSurfaceElevated,
            )
            .then(
                if (highlighted) {
                    Modifier.border(
                        1.dp,
                        PhonePrimaryBright.copy(alpha = 0.72f),
                        RoundedCornerShape(22.dp),
                    )
                } else {
                    Modifier
                },
            )
            .clickable {
                runCatching { com.portalpad.app.PortalPadApp.instance.injector.buzz(longPress = false) }
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) { content() }
}
