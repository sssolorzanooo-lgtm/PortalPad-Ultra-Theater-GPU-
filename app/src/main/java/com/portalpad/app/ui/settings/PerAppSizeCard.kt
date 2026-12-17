package com.portalpad.app.ui.settings

import android.content.Context
import android.content.Intent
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
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.portalpad.app.PortalPadApp
import com.portalpad.app.data.DEFAULT_PER_APP_ZOOM_PCT
import com.portalpad.app.data.MAX_PER_APP_ZOOM_PCT
import com.portalpad.app.data.MIN_PER_APP_ZOOM_PCT
import com.portalpad.app.data.PerAppSizeConfig
import com.portalpad.app.data.PerAppSizeEntry
import com.portalpad.app.data.PerAppSizeResolver
import com.portalpad.app.data.SideInterface
import com.portalpad.app.data.SideModeConfig
import com.portalpad.app.data.TheaterModeConfig
import com.portalpad.app.ui.dock.AppIcon
import com.portalpad.app.ui.theme.PhoneAccent
import com.portalpad.app.ui.theme.PhoneOnSurface
import com.portalpad.app.ui.theme.PhoneOnSurfaceDim
import com.portalpad.app.ui.theme.PhoneOnSurfaceMuted
import com.portalpad.app.ui.theme.PhonePrimary
import com.portalpad.app.ui.theme.PhonePrimaryBright
import com.portalpad.app.ui.theme.PhonePrimaryDim
import com.portalpad.app.ui.theme.PhoneSurface
import com.portalpad.app.ui.theme.PhoneSurfaceElevated
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

data class LaunchableAppInfo(
    val packageName: String,
    val label: String,
)

suspend fun loadLaunchablePhoneApps(context: Context): List<LaunchableAppInfo> =
    withContext(Dispatchers.IO) {
        runCatching {
            val pm = context.packageManager
            val ownPkg = context.packageName
            val launchIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val resolved = pm.queryIntentActivities(launchIntent, 0)
            val byPkg = linkedMapOf<String, LaunchableAppInfo>()
            for (info in resolved) {
                val pkg = info.activityInfo?.packageName?.trim().orEmpty()
                if (pkg.isEmpty() || pkg == ownPkg || byPkg.containsKey(pkg)) continue
                val label = runCatching { info.loadLabel(pm).toString().trim() }
                    .getOrNull()
                    ?.takeIf { it.isNotEmpty() }
                    ?: pkg
                byPkg[pkg] = LaunchableAppInfo(packageName = pkg, label = label)
            }
            byPkg.values.sortedWith(
                compareBy<LaunchableAppInfo> { it.label.lowercase() }
                    .thenBy { it.packageName.lowercase() },
            )
        }.getOrDefault(emptyList())
    }

@Composable
internal fun PerAppSizeSectionCard(
    defaultExpanded: Boolean = false,
) {
    val app = PortalPadApp.instance
    val prefs = app.prefs
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    val perAppCfg by prefs.perAppSizeConfig.collectAsState(initial = PerAppSizeConfig())
    val sideCfg by prefs.sideModeConfig.collectAsState(initial = SideModeConfig())
    val activeIface by prefs.activeSideInterface.collectAsState(initial = SideInterface.TRACKPAD)
    val theaterCfg by prefs.theaterModeConfig.collectAsState(initial = TheaterModeConfig())

    val overrideNotice = PerAppSizeResolver.activeOverrideNotice(
        sideModeConfig = sideCfg,
        activeSideInterface = activeIface,
        theaterModeConfig = theaterCfg,
    )

    PerAppSizeCollapsibleCard(
        config = perAppCfg,
        overrideNotice = overrideNotice,
        defaultExpanded = defaultExpanded,
        loadApps = { loadLaunchablePhoneApps(context) },
        onAddApp = { picked ->
            scope.launch {
                prefs.addOrUpdatePerAppSize(
                    packageName = picked.packageName,
                    label = picked.label,
                    zoomPct = DEFAULT_PER_APP_ZOOM_PCT,
                )
            }
        },
        onZoomChange = { pkg, pct ->
            scope.launch { prefs.updatePerAppSizeZoom(pkg, pct) }
        },
        onRemoveApp = { pkg ->
            scope.launch { prefs.removePerAppSize(pkg) }
        },
    )
}

@Composable
internal fun PerAppSizeCollapsibleCard(
    config: PerAppSizeConfig,
    overrideNotice: String?,
    defaultExpanded: Boolean = false,
    loadApps: suspend () -> List<LaunchableAppInfo>,
    onAddApp: (LaunchableAppInfo) -> Unit,
    onZoomChange: (packageName: String, zoomPct: Int) -> Unit,
    onRemoveApp: (packageName: String) -> Unit,
) {
    CollapsibleCard(
        title = "Per-App Size",
        defaultExpanded = defaultExpanded,
        modifier = Modifier.testTag("per_app_size_card"),
        headerTestTag = "per_app_size_card_header",
    ) {
        PerAppSizeCardBody(
            config = config,
            overrideNotice = overrideNotice,
            loadApps = loadApps,
            onAddApp = onAddApp,
            onZoomChange = onZoomChange,
            onRemoveApp = onRemoveApp,
        )
    }
}

@Composable
internal fun PerAppSizeCardBody(
    config: PerAppSizeConfig,
    overrideNotice: String?,
    loadApps: suspend () -> List<LaunchableAppInfo>,
    onAddApp: (LaunchableAppInfo) -> Unit,
    onZoomChange: (packageName: String, zoomPct: Int) -> Unit,
    onRemoveApp: (packageName: String) -> Unit,
) {
    var showPicker by remember { mutableStateOf(false) }
    val sortedEntries = remember(config) { config.sortedEntries() }

    Text(
        text = "Assign a dedicated zoom (${MIN_PER_APP_ZOOM_PCT}%–${MAX_PER_APP_ZOOM_PCT}%) for specific apps to reveal clipped edges. Expands to 100% automatically during fullscreen playing video.",
        color = PhoneOnSurfaceMuted,
        style = MaterialTheme.typography.bodySmall,
    )

    if (overrideNotice != null) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(PhonePrimary.copy(alpha = 0.14f))
                .border(1.dp, PhonePrimaryDim.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp)
                .testTag("per_app_size_override_notice"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Default.Info,
                contentDescription = null,
                tint = PhonePrimaryBright,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = overrideNotice,
                color = PhoneOnSurface,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f),
            )
        }
    }

    if (sortedEntries.isEmpty()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(PhoneSurfaceElevated.copy(alpha = 0.75f))
                .border(1.dp, PhonePrimaryDim.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
                .padding(horizontal = 16.dp, vertical = 18.dp)
                .testTag("per_app_size_empty_state"),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = Icons.Default.Tune,
                contentDescription = null,
                tint = PhoneAccent,
                modifier = Modifier.size(24.dp),
            )
            Text(
                text = "No apps added yet",
                color = PhoneOnSurface,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "Tap Add app to set custom framing (${MIN_PER_APP_ZOOM_PCT}%–${MAX_PER_APP_ZOOM_PCT}%) for an app. New apps start at $DEFAULT_PER_APP_ZOOM_PCT%.",
                color = PhoneOnSurfaceMuted,
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
            )
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            sortedEntries.forEach { entry ->
                PerAppSizeEntryRow(
                    entry = entry,
                    onZoomChange = { nextPct -> onZoomChange(entry.packageName, nextPct) },
                    onRemove = { onRemoveApp(entry.packageName) },
                )
            }
        }
    }

    Button(
        onClick = { showPicker = true },
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = PhonePrimary,
            contentColor = PhoneOnSurface,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .testTag("per_app_size_add_app_button"),
    ) {
        Icon(
            imageVector = Icons.Default.Add,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = "Add app",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
        )
    }

    if (showPicker) {
        PerAppSizeAppPickerDialog(
            config = config,
            loadApps = loadApps,
            onSelectApp = { app ->
                onAddApp(app)
                showPicker = false
            },
            onDismiss = { showPicker = false },
        )
    }
}

@Composable
private fun PerAppSizeEntryRow(
    entry: PerAppSizeEntry,
    onZoomChange: (Int) -> Unit,
    onRemove: () -> Unit,
) {
    var localZoomPct by remember(entry.packageName, entry.zoomPct) {
        mutableIntStateOf(entry.zoomPct.coerceIn(MIN_PER_APP_ZOOM_PCT, MAX_PER_APP_ZOOM_PCT))
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(PhoneSurfaceElevated)
            .border(1.dp, PhonePrimaryDim.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
            .padding(start = 12.dp, end = 6.dp, top = 10.dp, bottom = 10.dp)
            .testTag("per_app_size_row_${entry.packageName}"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PerAppPackageAvatar(packageName = entry.packageName, sizeDp = 36)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f).padding(end = 8.dp)) {
                Text(
                    text = entry.displayLabel(),
                    color = PhoneOnSurface,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = entry.packageName,
                    color = PhoneOnSurfaceDim,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(PhonePrimary.copy(alpha = 0.22f))
                    .border(1.dp, PhonePrimary.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 4.dp)
                    .testTag("per_app_size_badge_${entry.packageName}"),
            ) {
                Text(
                    text = "$localZoomPct%",
                    color = PhonePrimaryBright,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                )
            }
            IconButton(
                onClick = onRemove,
                modifier = Modifier
                    .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                    .testTag("per_app_size_remove_${entry.packageName}"),
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Remove ${entry.displayLabel()}",
                    tint = PhoneOnSurfaceMuted,
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Column(modifier = Modifier.fillMaxWidth().padding(end = 8.dp)) {
            Slider(
                value = localZoomPct.toFloat(),
                onValueChange = { raw ->
                    val rounded = raw.roundToInt().coerceIn(MIN_PER_APP_ZOOM_PCT, MAX_PER_APP_ZOOM_PCT)
                    if (rounded != localZoomPct) {
                        localZoomPct = rounded
                        onZoomChange(rounded)
                    }
                },
                valueRange = MIN_PER_APP_ZOOM_PCT.toFloat()..MAX_PER_APP_ZOOM_PCT.toFloat(),
                colors = SliderDefaults.colors(
                    thumbColor = PhonePrimaryBright,
                    activeTrackColor = PhonePrimary,
                    inactiveTrackColor = PhoneSurface,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("per_app_size_slider_${entry.packageName}"),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "$MIN_PER_APP_ZOOM_PCT%",
                    color = PhoneOnSurfaceDim,
                    style = MaterialTheme.typography.labelSmall,
                )
                Text(
                    text = "$MAX_PER_APP_ZOOM_PCT%",
                    color = PhoneOnSurfaceDim,
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
    }
}

@Composable
private fun PerAppSizeAppPickerDialog(
    config: PerAppSizeConfig,
    loadApps: suspend () -> List<LaunchableAppInfo>,
    onSelectApp: (LaunchableAppInfo) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var apps by remember { mutableStateOf<List<LaunchableAppInfo>?>(null) }

    LaunchedEffect(loadApps) {
        apps = loadApps()
    }

    val filtered = remember(apps, query) {
        val list = apps ?: return@remember emptyList()
        val q = query.trim()
        if (q.isEmpty()) list
        else list.filter {
            it.label.contains(q, ignoreCase = true) ||
                it.packageName.contains(q, ignoreCase = true)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            color = PhoneSurface,
            shape = RoundedCornerShape(22.dp),
            tonalElevation = 6.dp,
            modifier = Modifier
                .padding(horizontal = 18.dp, vertical = 24.dp)
                .fillMaxWidth()
                .widthIn(max = 540.dp)
                .heightIn(min = 300.dp, max = 580.dp)
                .border(1.dp, PhonePrimaryDim.copy(alpha = 0.6f), RoundedCornerShape(22.dp))
                .testTag("per_app_size_picker_dialog"),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "Add app",
                            color = PhoneAccent,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = "New apps start at $DEFAULT_PER_APP_ZOOM_PCT% zoom",
                            color = PhoneOnSurfaceMuted,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                            .testTag("per_app_size_picker_close"),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close app picker",
                            tint = PhoneOnSurfaceMuted,
                        )
                    }
                }

                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = {
                        Text("Search apps", color = PhoneOnSurfaceDim)
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = null,
                            tint = PhoneOnSurfaceMuted,
                        )
                    },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(
                                onClick = { query = "" },
                                modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Clear search",
                                    tint = PhoneOnSurfaceMuted,
                                )
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = PhoneSurfaceElevated,
                        unfocusedContainerColor = PhoneSurfaceElevated,
                        focusedBorderColor = PhonePrimaryBright,
                        unfocusedBorderColor = PhonePrimaryDim,
                        focusedTextColor = PhoneOnSurface,
                        unfocusedTextColor = PhoneOnSurface,
                        cursorColor = PhonePrimaryBright,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("per_app_size_picker_search"),
                )

                HorizontalDivider(color = PhonePrimaryDim.copy(alpha = 0.35f))

                when {
                    apps == null -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(220.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(color = PhonePrimaryBright)
                        }
                    }
                    filtered.isEmpty() -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(180.dp)
                                .testTag("per_app_size_picker_empty"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = if (query.isBlank()) "No launchable apps found." else "No matching apps found.",
                                color = PhoneOnSurfaceMuted,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                    else -> {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f, fill = false),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            items(filtered, key = { it.packageName }) { appInfo ->
                                val savedEntry = config.entryFor(appInfo.packageName)
                                val alreadyAdded = savedEntry != null
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 56.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(
                                            if (alreadyAdded) PhoneSurfaceElevated.copy(alpha = 0.55f)
                                            else PhoneSurfaceElevated,
                                        )
                                        .border(
                                            1.dp,
                                            if (alreadyAdded) PhonePrimaryDim.copy(alpha = 0.35f)
                                            else PhonePrimaryDim.copy(alpha = 0.55f),
                                            RoundedCornerShape(14.dp),
                                        )
                                        .then(
                                            if (alreadyAdded) Modifier.alpha(0.72f)
                                            else Modifier.clickable { onSelectApp(appInfo) },
                                        )
                                        .padding(horizontal = 12.dp, vertical = 10.dp)
                                        .testTag("per_app_size_picker_item_${appInfo.packageName}"),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    PerAppPackageAvatar(packageName = appInfo.packageName, sizeDp = 36)
                                    Spacer(Modifier.width(12.dp))
                                    Column(Modifier.weight(1f).padding(end = 8.dp)) {
                                        Text(
                                            text = appInfo.label,
                                            color = PhoneOnSurface,
                                            style = MaterialTheme.typography.bodyLarge,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = appInfo.packageName,
                                            color = PhoneOnSurfaceDim,
                                            style = MaterialTheme.typography.bodySmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    if (savedEntry != null) {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(PhonePrimary.copy(alpha = 0.2f))
                                                .border(
                                                    1.dp,
                                                    PhonePrimary.copy(alpha = 0.5f),
                                                    RoundedCornerShape(10.dp),
                                                )
                                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                                .testTag("per_app_size_picker_added_${appInfo.packageName}"),
                                        ) {
                                            Text(
                                                text = "Added · ${savedEntry.zoomPct}%",
                                                color = PhonePrimaryBright,
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.SemiBold,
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

@Composable
private fun PerAppPackageAvatar(packageName: String, sizeDp: Int) {
    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(PhoneSurface),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Default.Apps,
            contentDescription = null,
            tint = PhoneOnSurfaceDim,
            modifier = Modifier.size((sizeDp * 0.55f).dp),
        )
        AppIcon(packageName = packageName, sizeDp = sizeDp)
    }
}
