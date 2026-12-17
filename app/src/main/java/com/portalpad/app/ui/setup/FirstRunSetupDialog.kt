package com.portalpad.app.ui.setup

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.portalpad.app.PortalPadApp
import com.portalpad.app.R
import com.portalpad.app.data.AccessMode
import com.portalpad.app.data.PreferencesRepository
import com.portalpad.app.shizuku.ShizukuManager
import com.portalpad.app.ui.common.FitScreenDialogBox
import com.portalpad.app.ui.common.OpenInRow
import com.portalpad.app.ui.common.PageScrollChevrons
import com.portalpad.app.ui.common.gitHubDest
import com.portalpad.app.ui.settings.AccessModeSelector
import com.portalpad.app.ui.settings.DrmHdcpNoticeBody
import com.portalpad.app.ui.settings.EnableAllRequiredSettingsButton
import com.portalpad.app.ui.settings.SectionCard
import com.portalpad.app.ui.settings.SetupAnswerIcon
import com.portalpad.app.ui.settings.SetupChoiceChip
import com.portalpad.app.ui.settings.SetupRequirementRow
import com.portalpad.app.ui.settings.formatEnableAllResultNote
import com.portalpad.app.ui.settings.openUrl
import com.portalpad.app.ui.settings.runEnableAllRequiredSettings
import com.portalpad.app.ui.theme.PhoneAccent
import com.portalpad.app.ui.theme.PhoneDanger
import com.portalpad.app.ui.theme.PhoneOnSurface
import com.portalpad.app.ui.theme.PhoneOnSurfaceDim
import com.portalpad.app.ui.theme.PhoneOnSurfaceMuted
import com.portalpad.app.ui.theme.PhonePrimary
import com.portalpad.app.ui.theme.PhonePrimaryBright
import com.portalpad.app.ui.theme.PhonePrimaryDim
import com.portalpad.app.ui.theme.PhoneSuccess
import com.portalpad.app.ui.theme.PhoneSurface
import com.portalpad.app.ui.theme.PhoneSurfaceElevated
import com.portalpad.app.ui.theme.PhoneSurfaceVariant
import com.portalpad.app.ui.theme.PhoneWarning
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal enum class FirstRunStep(
    val number: Int,
    val title: String,
) {
    WELCOME(1, "Welcome to PortalPad"),
    PERMISSIONS(2, "Permissions setup"),
    RESTORE(3, "Restore settings"),
}

sealed interface BackupRestoreState {
    data object Idle : BackupRestoreState
    data object InProgress : BackupRestoreState
    data class Success(val message: String) : BackupRestoreState
    data class Error(val message: String) : BackupRestoreState
}

internal data class FirstRunPermissionsUiState(
    val accessMode: AccessMode = AccessMode.NONE,
    val shizukuStatus: ShizukuManager.Status = ShizukuManager.Status.UNKNOWN,
    val rootReady: Boolean = false,
    val privilegeReady: Boolean = false,
    val quickGrantBusy: Boolean = false,
    val quickGrantNote: String? = null,
    val overlayGranted: Boolean = false,
    val secureOverlayOk: Boolean = false,
    val notifAnswer: String = "",
    val notifEnabled: Boolean = false,
    val voiceAnswer: String = "",
    val micGranted: Boolean = false,
    val phoneStateAnswer: String = "",
    val phoneStateGranted: Boolean = false,
    val mouseAnswer: String = "",
    val batteryAnswer: String = "",
    val batteryExempt: Boolean = false,
)

internal data class FirstRunPermissionsCallbacks(
    val onSelectAccessMode: (AccessMode) -> Unit = {},
    val onAuthorizeShizuku: () -> Unit = {},
    val onOpenShizuku: () -> Unit = {},
    val onOpenShizukuGitHub: () -> Unit = {},
    val onRecheckRoot: () -> Unit = {},
    val onEnableAllRequired: () -> Unit = {},
    val onGrantOverlay: () -> Unit = {},
    val onToggleSecureOverlay: () -> Unit = {},
    val onOpenDeveloperSettings: () -> Unit = {},
    val onSetNotifAnswer: (String) -> Unit = {},
    val onEnableNotifAccess: () -> Unit = {},
    val onSetVoiceAnswer: (String) -> Unit = {},
    val onEnableMic: () -> Unit = {},
    val onSetPhoneStateAnswer: (String) -> Unit = {},
    val onGrantPhoneState: () -> Unit = {},
    val onSetMouseAnswer: (String) -> Unit = {},
    val onSetBatteryAnswer: (String) -> Unit = {},
    val onEnableBatteryExempt: () -> Unit = {},
)

@Composable
fun FirstRunSetupDialog(
    restoreState: BackupRestoreState,
    onRestoreFromFile: () -> Unit,
    onComplete: () -> Unit,
) {
    val app = PortalPadApp.instance
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var currentStep by remember { mutableStateOf(FirstRunStep.WELCOME) }
    var refreshTick by remember { mutableIntStateOf(0) }
    var quickGrantBusy by remember { mutableStateOf(false) }
    var quickGrantNote by remember { mutableStateOf<String?>(null) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refreshTick++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val accessMode by app.prefs.accessMode.collectAsState(initial = AccessMode.NONE)
    val shizukuStatus by app.shizuku.status.collectAsState()
    val notifAnswer by app.prefs.string(PreferencesRepository.Keys.SETUP_WANTS_NOTIF_ACCESS)
        .collectAsState(initial = "")
    val voiceAnswer by app.prefs.string(PreferencesRepository.Keys.SETUP_WANTS_VOICE_SEARCH)
        .collectAsState(initial = "")
    val batteryAnswer by app.prefs.string(PreferencesRepository.Keys.SETUP_WANTS_BACKGROUND)
        .collectAsState(initial = "")
    val phoneStateAnswer by app.prefs.string(PreferencesRepository.Keys.SETUP_WANTS_PHONE_STATE)
        .collectAsState(initial = "")
    val mouseAnswer by app.prefs.string(PreferencesRepository.Keys.SETUP_MOUSE_ANSWER)
        .collectAsState(initial = "")

    val overlayGranted = remember(refreshTick) { Settings.canDrawOverlays(context) }
    val notifEnabled = remember(refreshTick) {
        runCatching {
            Settings.Secure.getString(
                context.contentResolver,
                "enabled_notification_listeners",
            )?.contains(context.packageName) == true
        }.getOrDefault(false)
    }
    val micGranted = remember(refreshTick) {
        context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
    }
    val batteryExempt = remember(refreshTick) {
        runCatching {
            context.getSystemService(PowerManager::class.java)
                ?.isIgnoringBatteryOptimizations(context.packageName) == true
        }.getOrDefault(false)
    }
    val phoneStateGranted = remember(refreshTick) {
        context.checkSelfPermission(Manifest.permission.READ_PHONE_STATE) ==
            PackageManager.PERMISSION_GRANTED &&
            context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) ==
            PackageManager.PERMISSION_GRANTED
    }

    val privilegeReady = when (accessMode) {
        AccessMode.SHIZUKU -> shizukuStatus == ShizukuManager.Status.READY
        AccessMode.ROOT -> app.root.isReady
        AccessMode.NONE -> false
    }

    var secureOverlayOk by remember(refreshTick, privilegeReady) { mutableStateOf(false) }
    LaunchedEffect(refreshTick, privilegeReady) {
        secureOverlayOk = if (privilegeReady) {
            withContext(Dispatchers.IO) {
                runCatching {
                    app.access.execShell("settings get secure secure_overlay_settings")
                        .trim().startsWith("1")
                }.getOrDefault(false)
            }
        } else {
            false
        }
    }

    fun showReturnToast() = runCatching {
        Toast.makeText(
            context,
            "Come back to PortalPad's setup to continue.",
            Toast.LENGTH_LONG,
        ).show()
    }

    fun openIntent(action: String) = runCatching {
        showReturnToast()
        when {
            action == Settings.ACTION_MANAGE_OVERLAY_PERMISSION -> {
                context.startActivity(
                    Intent(action, Uri.parse("package:${context.packageName}"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
            action == Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS && Build.VERSION.SDK_INT >= 30 -> {
                val cn = android.content.ComponentName(
                    context,
                    com.portalpad.app.service.PortalPadNotificationListenerService::class.java,
                )
                context.startActivity(
                    Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                        .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, cn.flattenToString())
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
            action == Settings.ACTION_APPLICATION_DETAILS_SETTINGS -> {
                context.startActivity(
                    Intent(action, Uri.parse("package:${context.packageName}"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
            else -> {
                context.startActivity(
                    Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
        }
    }.recoverCatching {
        context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    val micLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        refreshTick++
        if (!granted) {
            val activity = context as? Activity
            val canAskAgain = activity?.shouldShowRequestPermissionRationale(
                Manifest.permission.RECORD_AUDIO,
            ) ?: false
            if (!canAskAgain) {
                openIntent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
            }
        }
    }

    val grantViaShell: (List<String>, () -> Boolean, () -> Unit) -> Unit =
        { commands, readBack, fallback ->
            scope.launch {
                withContext(Dispatchers.IO) {
                    commands.forEach { cmd -> runCatching { app.access.execShell(cmd) } }
                }
                var ok = false
                for (i in 0 until 6) {
                    delay(400)
                    refreshTick++
                    ok = runCatching { readBack() }.getOrDefault(false)
                    if (ok) break
                }
                if (!ok) fallback()
            }
        }

    val openShizuku: () -> Unit = {
        runCatching {
            context.packageManager
                .getLaunchIntentForPackage("moe.shizuku.privileged.api")?.let {
                    showReturnToast()
                    it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(it)
                }
        }
    }

    val permissionsUiState = FirstRunPermissionsUiState(
        accessMode = accessMode,
        shizukuStatus = shizukuStatus,
        rootReady = app.root.isReady,
        privilegeReady = privilegeReady,
        quickGrantBusy = quickGrantBusy,
        quickGrantNote = quickGrantNote,
        overlayGranted = overlayGranted,
        secureOverlayOk = secureOverlayOk,
        notifAnswer = notifAnswer,
        notifEnabled = notifEnabled,
        voiceAnswer = voiceAnswer,
        micGranted = micGranted,
        phoneStateAnswer = phoneStateAnswer,
        phoneStateGranted = phoneStateGranted,
        mouseAnswer = mouseAnswer,
        batteryAnswer = batteryAnswer,
        batteryExempt = batteryExempt,
    )

    val permissionsCallbacks = FirstRunPermissionsCallbacks(
        onSelectAccessMode = { mode ->
            scope.launch { app.prefs.setAccessMode(mode) }
            when (mode) {
                AccessMode.SHIZUKU -> {
                    app.shizuku.refresh()
                    if (app.shizuku.isReady) app.shizukuClickBackend.bind()
                }
                AccessMode.ROOT -> {
                    app.root.refresh()
                    if (app.root.isReady) {
                        app.root.grantInjectEvents()
                        app.rootClickBackend.bind()
                    }
                }
                AccessMode.NONE -> Unit
            }
        },
        onAuthorizeShizuku = { app.shizuku.requestPermission() },
        onOpenShizuku = openShizuku,
        onOpenShizukuGitHub = { openUrl(context, "https://github.com/thedjchi/Shizuku") },
        onRecheckRoot = {
            scope.launch {
                withContext(Dispatchers.IO) {
                    runCatching { Runtime.getRuntime().exec(arrayOf("su", "-c", "id")).waitFor() }
                }
                app.root.refresh()
                if (app.root.isReady) {
                    app.root.grantInjectEvents()
                    app.rootClickBackend.bind()
                }
                refreshTick++
            }
        },
        onEnableAllRequired = {
            val shellAccess = listOf(app.access, app.shizuku, app.root)
                .firstOrNull { it.isReady }
            if (shellAccess == null) {
                quickGrantNote = "Connect Shizuku or Root in Privilege mode first."
                return@FirstRunPermissionsCallbacks
            }
            quickGrantBusy = true
            quickGrantNote = "Applying required settings via ${
                if (app.root.isReady && accessMode == AccessMode.ROOT) "Root" else "Shizuku"
            }..."
            scope.launch {
                app.prefs.markUnansweredSetupPermissionsYes()
                val result = runEnableAllRequiredSettings(
                    context = context,
                    shellAccess = shellAccess,
                    onTick = { refreshTick++ },
                )
                quickGrantNote = formatEnableAllResultNote(result)
                quickGrantBusy = false
            }
        },
        onGrantOverlay = {
            if (privilegeReady) {
                grantViaShell(
                    listOf("appops set ${context.packageName} SYSTEM_ALERT_WINDOW allow"),
                    { Settings.canDrawOverlays(context) },
                    { openIntent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION) },
                )
            } else {
                openIntent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)
            }
        },
        onToggleSecureOverlay = {
            if (privilegeReady) {
                val target = if (secureOverlayOk) "0" else "1"
                scope.launch {
                    withContext(Dispatchers.IO) {
                        runCatching {
                            app.access.execShell("settings put secure secure_overlay_settings $target")
                        }
                    }
                    refreshTick++
                }
            }
        },
        onOpenDeveloperSettings = { openIntent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS) },
        onSetNotifAnswer = { ans ->
            scope.launch {
                app.prefs.setString(PreferencesRepository.Keys.SETUP_WANTS_NOTIF_ACCESS, ans)
            }
        },
        onEnableNotifAccess = {
            if (privilegeReady) {
                val comp = "${context.packageName}/com.portalpad.app.service.PortalPadNotificationListenerService"
                grantViaShell(
                    listOf("cmd notification allow_listener $comp"),
                    {
                        runCatching {
                            Settings.Secure.getString(
                                context.contentResolver,
                                "enabled_notification_listeners",
                            )?.contains(context.packageName) == true
                        }.getOrDefault(false)
                    },
                    { openIntent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS) },
                )
            } else {
                openIntent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
            }
        },
        onSetVoiceAnswer = { ans ->
            scope.launch {
                app.prefs.setString(PreferencesRepository.Keys.SETUP_WANTS_VOICE_SEARCH, ans)
            }
        },
        onEnableMic = {
            if (privilegeReady) {
                grantViaShell(
                    listOf("pm grant ${context.packageName} android.permission.RECORD_AUDIO"),
                    {
                        context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) ==
                            PackageManager.PERMISSION_GRANTED
                    },
                    {
                        runCatching { micLauncher.launch(Manifest.permission.RECORD_AUDIO) }
                            .onFailure { openIntent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS) }
                    },
                )
            } else {
                runCatching { micLauncher.launch(Manifest.permission.RECORD_AUDIO) }
                    .onFailure { openIntent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS) }
            }
        },
        onSetPhoneStateAnswer = { ans ->
            scope.launch {
                app.prefs.setString(PreferencesRepository.Keys.SETUP_WANTS_PHONE_STATE, ans)
            }
        },
        onGrantPhoneState = {
            if (privilegeReady) {
                scope.launch {
                    withContext(Dispatchers.IO) {
                        runCatching {
                            app.access.execShell(
                                "pm grant ${context.packageName} android.permission.READ_PHONE_STATE",
                            )
                        }
                        runCatching {
                            app.access.execShell(
                                "pm grant ${context.packageName} android.permission.BLUETOOTH_CONNECT",
                            )
                        }
                    }
                    refreshTick++
                }
            }
        },
        onSetMouseAnswer = { ans ->
            scope.launch {
                app.prefs.setString(PreferencesRepository.Keys.SETUP_MOUSE_ANSWER, ans)
                app.prefs.setBool(PreferencesRepository.Keys.EXT_MOUSE_ENABLED, ans == "yes")
            }
        },
        onSetBatteryAnswer = { ans ->
            scope.launch {
                app.prefs.setString(PreferencesRepository.Keys.SETUP_WANTS_BACKGROUND, ans)
            }
        },
        onEnableBatteryExempt = {
            val openBatteryScreen = {
                runCatching {
                    context.startActivity(
                        Intent(
                            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                            Uri.parse("package:${context.packageName}"),
                        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                }
                Unit
            }
            if (privilegeReady) {
                grantViaShell(
                    listOf(
                        "cmd deviceidle whitelist +${context.packageName}",
                        "dumpsys deviceidle whitelist +${context.packageName}",
                    ),
                    {
                        context.getSystemService(PowerManager::class.java)
                            ?.isIgnoringBatteryOptimizations(context.packageName) == true
                    },
                    openBatteryScreen,
                )
            } else {
                openBatteryScreen()
            }
        },
    )

    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false,
        ),
    ) {
        FitScreenDialogBox(applySafeDrawingPadding = false) {
            FirstRunSetupContent(
                currentStep = currentStep,
                onSelectStep = { currentStep = it },
                permissionsState = permissionsUiState,
                permissionsCallbacks = permissionsCallbacks,
                restoreState = restoreState,
                onRestoreFromFile = onRestoreFromFile,
                onComplete = onComplete,
            )
        }
    }
}

@Composable
internal fun FirstRunSetupContent(
    currentStep: FirstRunStep,
    onSelectStep: (FirstRunStep) -> Unit,
    permissionsState: FirstRunPermissionsUiState,
    permissionsCallbacks: FirstRunPermissionsCallbacks,
    restoreState: BackupRestoreState,
    onRestoreFromFile: () -> Unit,
    onComplete: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 16.dp, vertical = 20.dp)
            .testTag("first_run_setup_dialog"),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 540.dp)
                .heightIn(max = 740.dp),
            shape = RoundedCornerShape(24.dp),
            color = PhoneSurface,
            border = BorderStroke(1.dp, PhonePrimaryDim),
            tonalElevation = 6.dp,
        ) {
            Column(Modifier.fillMaxWidth()) {
                // Top accent bar
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(
                            Brush.horizontalGradient(listOf(PhonePrimary, PhonePrimaryBright)),
                        ),
                )

                // Header row with step badge, title, and Skip action
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 18.dp, end = 8.dp, top = 12.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "Step ${currentStep.number} of 3",
                            color = PhonePrimaryBright,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.testTag("first_run_step_badge"),
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = currentStep.title,
                            color = PhoneOnSurface,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.testTag("first_run_step_title"),
                        )
                    }
                    TextButton(
                        onClick = onComplete,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("first_run_skip_button"),
                    ) {
                        Text(
                            "Skip",
                            color = PhoneOnSurfaceMuted,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }

                // 3-step progress bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FirstRunStep.entries.forEach { step ->
                        val active = step.number <= currentStep.number
                        Box(
                            Modifier
                                .weight(1f)
                                .height(4.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(
                                    if (active) PhonePrimaryBright else PhoneSurfaceElevated,
                                ),
                        )
                    }
                }

                Spacer(Modifier.height(6.dp))
                HorizontalDivider(color = PhoneSurfaceElevated, thickness = 1.dp)

                // Scrollable body
                val scrollState = rememberScrollState()
                LaunchedEffect(currentStep) {
                    scrollState.scrollTo(0)
                }

                Box(
                    Modifier
                        .weight(1f, fill = false)
                        .fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(scrollState)
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        when (currentStep) {
                            FirstRunStep.WELCOME -> FirstRunWelcomeStepBody()
                            FirstRunStep.PERMISSIONS -> FirstRunPermissionsStepBody(
                                state = permissionsState,
                                callbacks = permissionsCallbacks,
                            )
                            FirstRunStep.RESTORE -> FirstRunRestoreStepBody(
                                restoreState = restoreState,
                                onRestoreFromFile = onRestoreFromFile,
                            )
                        }
                    }
                    PageScrollChevrons(scrollState)
                }

                HorizontalDivider(color = PhoneSurfaceElevated, thickness = 1.dp)

                // Bottom navigation bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (currentStep != FirstRunStep.WELCOME) {
                        OutlinedButton(
                            onClick = {
                                val prev = when (currentStep) {
                                    FirstRunStep.PERMISSIONS -> FirstRunStep.WELCOME
                                    FirstRunStep.RESTORE -> FirstRunStep.PERMISSIONS
                                    FirstRunStep.WELCOME -> FirstRunStep.WELCOME
                                }
                                onSelectStep(prev)
                            },
                            border = BorderStroke(1.dp, PhoneSurfaceElevated),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("first_run_back_button"),
                        ) {
                            Text("Back", color = PhoneOnSurface)
                        }
                    } else {
                        Spacer(Modifier.width(1.dp))
                    }

                    if (currentStep != FirstRunStep.RESTORE) {
                        Button(
                            onClick = {
                                val next = when (currentStep) {
                                    FirstRunStep.WELCOME -> FirstRunStep.PERMISSIONS
                                    FirstRunStep.PERMISSIONS -> FirstRunStep.RESTORE
                                    FirstRunStep.RESTORE -> FirstRunStep.RESTORE
                                }
                                onSelectStep(next)
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = PhonePrimary,
                                contentColor = PhoneOnSurface,
                            ),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("first_run_next_button"),
                        ) {
                            Text("Next", fontWeight = FontWeight.SemiBold)
                        }
                    } else {
                        Button(
                            onClick = onComplete,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFF2E9E5B),
                                contentColor = PhoneOnSurface,
                            ),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("first_run_finish_button"),
                        ) {
                            Text("Finish", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FirstRunWelcomeStepBody() {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = PhoneSurfaceVariant,
        border = BorderStroke(1.dp, PhonePrimaryDim.copy(alpha = 0.6f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("first_run_welcome_overview"),
    ) {
        Column(
            modifier = Modifier
                .background(
                    Brush.verticalGradient(
                        listOf(PhonePrimary.copy(alpha = 0.14f), Color.Transparent),
                    ),
                )
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(PhoneSurfaceElevated)
                        .border(1.dp, PhonePrimaryDim, RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        painter = painterResource(R.drawable.ic_launcher_foreground),
                        contentDescription = null,
                        modifier = Modifier.size(34.dp),
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        "PortalPad",
                        color = PhoneOnSurface,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        "External display workspace & phone controller",
                        color = PhoneOnSurfaceMuted,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }

            Text(
                "PortalPad turns your phone into a controller and desktop launcher for AR/XR glasses and external monitors — creating a customizable workspace on your secondary display while keeping controls at your fingertips.",
                color = PhoneOnSurface,
                style = MaterialTheme.typography.bodyMedium,
            )

            WelcomeFeatureRow(
                icon = Icons.Default.TouchApp,
                title = "Trackpad, Air Mouse & Remote",
                desc = "Move a smooth cursor, scroll, type from your phone keyboard, or control media playback on your external screen.",
            )
            WelcomeFeatureRow(
                icon = Icons.Default.GridView,
                title = "Dock, Folders, Top Bar & Windows",
                desc = "Launch apps into fullscreen or resizable freeform windows with a customizable dock, quick wheel, and widget overlays.",
            )
            WelcomeFeatureRow(
                icon = Icons.Default.Devices,
                title = "Automatic Connect & Session Resume",
                desc = "Detects external displays automatically, adapts aspect ratio & color tuning, and restores your workspace layout.",
            )
        }
    }

    // DRM & HDCP notice pinned at the bottom of the first page
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = Color(0xFFE6B800).copy(alpha = 0.08f),
        border = BorderStroke(1.dp, Color(0xFFE6B800).copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("first_run_welcome_drm_notice"),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.Warning,
                    contentDescription = null,
                    tint = PhoneWarning,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    "DRM & HDCP video notice",
                    color = PhoneOnSurface,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            DrmHdcpNoticeBody()
        }
    }
}

@Composable
private fun WelcomeFeatureRow(
    icon: ImageVector,
    title: String,
    desc: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(PhoneSurfaceElevated),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = PhonePrimaryBright,
                modifier = Modifier.size(17.dp),
            )
        }
        Column(Modifier.weight(1f)) {
            Text(
                title,
                color = PhoneOnSurface,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                desc,
                color = PhoneOnSurfaceMuted,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun FirstRunPermissionsStepBody(
    state: FirstRunPermissionsUiState,
    callbacks: FirstRunPermissionsCallbacks,
) {
    Text(
        text = "Permissions are required to use PortalPad.",
        color = PhoneOnSurface,
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.testTag("first_run_permissions_notice"),
    )
    Text(
        text = "Choose a privilege mode first, then accept or decline the permissions below. You can still tap Next or Skip at any time.",
        color = PhoneOnSurfaceMuted,
        style = MaterialTheme.typography.bodySmall,
    )

    // 1. Privilege mode selection & authorization
    SectionCard(title = "Privilege mode") {
        Text(
            "Required to create the external display and inject taps, clicks, and keys. Choose Shizuku or Root.",
            color = PhoneOnSurfaceMuted,
            style = MaterialTheme.typography.bodySmall,
        )
        AccessModeSelector(
            accessMode = state.accessMode,
            shizukuReady = state.shizukuStatus == ShizukuManager.Status.READY,
            rootReady = state.rootReady,
            onSelect = callbacks.onSelectAccessMode,
        )

        if (state.accessMode != AccessMode.NONE) {
            data class PrivStatusInfo(
                val title: String,
                val detail: String,
                val actionLabel: String,
                val onAction: () -> Unit,
            )

            val info = when (state.accessMode) {
                AccessMode.SHIZUKU -> when (state.shizukuStatus) {
                    ShizukuManager.Status.READY -> PrivStatusInfo(
                        "Shizuku connected",
                        "Authorized and ready to drive the external display.",
                        "",
                        {},
                    )
                    ShizukuManager.Status.NEEDS_PERMISSION -> PrivStatusInfo(
                        "Shizuku needs authorization",
                        "Shizuku is running. Tap below to authorize PortalPad.",
                        "Authorize Shizuku",
                        callbacks.onAuthorizeShizuku,
                    )
                    ShizukuManager.Status.NOT_RUNNING -> PrivStatusInfo(
                        "Shizuku not running",
                        "Open Shizuku and start its service via wireless debugging or ADB, then return.",
                        "Open Shizuku",
                        callbacks.onOpenShizuku,
                    )
                    ShizukuManager.Status.NOT_INSTALLED -> PrivStatusInfo(
                        "Shizuku not installed",
                        "Install the recommended GitHub build of Shizuku (start-on-boot + watchdog), then start its service.",
                        "",
                        {},
                    )
                    ShizukuManager.Status.UNKNOWN -> PrivStatusInfo(
                        "Shizuku status unknown",
                        "Open Shizuku and return to refresh status.",
                        "Open Shizuku",
                        callbacks.onOpenShizuku,
                    )
                }
                AccessMode.ROOT -> if (state.rootReady) {
                    PrivStatusInfo(
                        "Root active",
                        "Superuser granted and ready to drive the external display.",
                        "",
                        {},
                    )
                } else {
                    PrivStatusInfo(
                        "Root not granted",
                        "Grant superuser access to PortalPad in your root manager (e.g. Magisk), then tap Re-check.",
                        "Re-check root",
                        callbacks.onRecheckRoot,
                    )
                }
                AccessMode.NONE -> PrivStatusInfo("", "", "", {})
            }

            SetupRequirementRow(
                met = state.privilegeReady,
                title = info.title,
                detail = info.detail,
                actionLabel = info.actionLabel,
                onAction = info.onAction,
                extra = if (state.accessMode == AccessMode.SHIZUKU &&
                    state.shizukuStatus == ShizukuManager.Status.NOT_INSTALLED
                ) {
                    {
                        OpenInRow(
                            destinations = listOf(
                                gitHubDest { callbacks.onOpenShizukuGitHub() },
                            ),
                        )
                    }
                } else {
                    null
                },
            )
        }

        // Revealed right after privilege mode is accepted and authorized
        AnimatedVisibility(
            visible = state.privilegeReady,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp)
                    .testTag("first_run_enable_all_container"),
            ) {
                EnableAllRequiredSettingsButton(
                    privilegeReady = true,
                    busy = state.quickGrantBusy,
                    note = state.quickGrantNote,
                    buttonTestTag = "first_run_enable_all_button",
                    onClick = callbacks.onEnableAllRequired,
                )
            }
        }
    }

    // 2. Core display overlay permissions
    SectionCard(title = "Required permissions") {
        SetupRequirementRow(
            met = state.overlayGranted,
            title = "Display over other apps",
            detail = "Draws the cursor, dock, and controls over apps on your external display.",
            actionLabel = "Grant overlay permission",
            onAction = callbacks.onGrantOverlay,
        )
        SetupRequirementRow(
            met = state.secureOverlayOk,
            title = "Allow screen overlays on Settings",
            detail = "Keeps the dock and cursor visible if you open Android Settings on the external display.",
            actionLabel = if (state.secureOverlayOk) "Tap to disable" else "Tap to enable",
            actionEnabled = state.privilegeReady,
            actionWhenMet = true,
            onAction = callbacks.onToggleSecureOverlay,
            extra = if (!state.privilegeReady) {
                {
                    Text(
                        "Open developer settings",
                        color = PhonePrimaryBright,
                        fontWeight = FontWeight.SemiBold,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { callbacks.onOpenDeveloperSettings() }
                            .padding(vertical = 2.dp),
                    )
                }
            } else {
                null
            },
        )
    }

    // 3. Accept or decline optional permissions
    SectionCard(title = "Optional permissions") {
        PermissionChoiceBlock(
            title = "Media & notifications access",
            desc = "Powers media playback controls and notifications on the external display.",
            answer = state.notifAnswer,
            granted = state.notifEnabled,
            declineLabel = "Decline",
            grantTitle = "Notification access",
            grantActionLabel = "Enable notification access",
            onAccept = { callbacks.onSetNotifAnswer("yes") },
            onDecline = { callbacks.onSetNotifAnswer("no") },
            onGrant = callbacks.onEnableNotifAccess,
            tagPrefix = "notif",
        )
        HorizontalDivider(color = PhoneSurfaceElevated)
        PermissionChoiceBlock(
            title = "Microphone (Voice search)",
            desc = "Enables voice search inside the app drawer.",
            answer = state.voiceAnswer,
            granted = state.micGranted,
            declineLabel = "Decline",
            grantTitle = "Microphone access",
            grantActionLabel = "Enable microphone",
            onAccept = { callbacks.onSetVoiceAnswer("yes") },
            onDecline = { callbacks.onSetVoiceAnswer("no") },
            onGrant = callbacks.onEnableMic,
            tagPrefix = "voice",
        )
        HorizontalDivider(color = PhoneSurfaceElevated)
        PermissionChoiceBlock(
            title = "Connectivity details",
            desc = "Shows mobile network type (5G/LTE) and connected Bluetooth device count in the status bar.",
            answer = state.phoneStateAnswer,
            granted = state.phoneStateGranted,
            declineLabel = "Decline",
            grantTitle = "Phone state & Bluetooth access",
            grantActionLabel = if (state.privilegeReady) "Grant access" else "Requires privilege mode",
            onAccept = { callbacks.onSetPhoneStateAnswer("yes") },
            onDecline = { callbacks.onSetPhoneStateAnswer("no") },
            onGrant = callbacks.onGrantPhoneState,
            grantEnabled = state.privilegeReady,
            tagPrefix = "connectivity",
        )
        HorizontalDivider(color = PhoneSurfaceElevated)
        PermissionChoiceBlock(
            title = "Background running",
            desc = "Excludes PortalPad from battery optimization so sessions stay alive reliably.",
            answer = state.batteryAnswer,
            granted = state.batteryExempt,
            declineLabel = "Decline",
            grantTitle = "Ignore battery optimization",
            grantActionLabel = "Allow background running",
            onAccept = { callbacks.onSetBatteryAnswer("yes") },
            onDecline = { callbacks.onSetBatteryAnswer("no") },
            onGrant = callbacks.onEnableBatteryExempt,
            tagPrefix = "battery",
        )
        HorizontalDivider(color = PhoneSurfaceElevated)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SetupAnswerIcon(state.mouseAnswer, state.mouseAnswer == "yes")
                Column(Modifier.weight(1f)) {
                    Text(
                        "External physical mouse",
                        color = PhoneOnSurface,
                        fontWeight = FontWeight.SemiBold,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        "Let a Bluetooth or USB mouse control your external display cursor.",
                        color = PhoneOnSurfaceMuted,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.testTag("first_run_mouse_accept")) {
                    SetupChoiceChip("Accept", selected = state.mouseAnswer == "yes") {
                        callbacks.onSetMouseAnswer("yes")
                    }
                }
                Box(Modifier.testTag("first_run_mouse_decline")) {
                    SetupChoiceChip("Decline", selected = state.mouseAnswer == "no") {
                        callbacks.onSetMouseAnswer("no")
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionChoiceBlock(
    title: String,
    desc: String,
    answer: String,
    granted: Boolean,
    declineLabel: String,
    grantTitle: String,
    grantActionLabel: String,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
    onGrant: () -> Unit,
    grantEnabled: Boolean = true,
    tagPrefix: String,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SetupAnswerIcon(answer, answer == "yes" && granted)
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    color = PhoneOnSurface,
                    fontWeight = FontWeight.SemiBold,
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    desc,
                    color = PhoneOnSurfaceMuted,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.testTag("first_run_${tagPrefix}_accept")) {
                SetupChoiceChip("Accept", selected = answer == "yes", onClick = onAccept)
            }
            Box(Modifier.testTag("first_run_${tagPrefix}_decline")) {
                SetupChoiceChip(declineLabel, selected = answer == "no", onClick = onDecline)
            }
        }
        if (answer == "yes") {
            SetupRequirementRow(
                met = granted,
                title = grantTitle,
                detail = if (granted) "Granted" else "Tap below to grant",
                actionLabel = grantActionLabel,
                actionEnabled = grantEnabled,
                onAction = onGrant,
            )
        }
    }
}

@Composable
private fun FirstRunRestoreStepBody(
    restoreState: BackupRestoreState,
    onRestoreFromFile: () -> Unit,
) {
    SectionCard(title = "Restore from backup") {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(PhoneSurfaceElevated),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Default.Restore,
                    contentDescription = null,
                    tint = PhonePrimaryBright,
                    modifier = Modifier.size(22.dp),
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    "Have a PortalPad backup file?",
                    color = PhoneOnSurface,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    "Restore your saved settings, dock layout, folders, and gesture preferences from a .json backup file.",
                    color = PhoneOnSurfaceMuted,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }

        val busy = restoreState is BackupRestoreState.InProgress
        Button(
            onClick = onRestoreFromFile,
            enabled = !busy,
            colors = ButtonDefaults.buttonColors(
                containerColor = PhonePrimary,
                contentColor = PhoneOnSurface,
                disabledContainerColor = PhoneSurfaceElevated,
                disabledContentColor = PhoneOnSurfaceDim,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("first_run_restore_button"),
        ) {
            if (busy) {
                CircularProgressIndicator(
                    color = PhoneOnSurface,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(10.dp))
                Text("Restoring backup...")
            } else {
                Text("Restore from backup file", fontWeight = FontWeight.SemiBold)
            }
        }

        when (restoreState) {
            is BackupRestoreState.Success -> {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = PhoneSuccess.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, PhoneSuccess.copy(alpha = 0.6f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("first_run_restore_status"),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = "Backup restored",
                            tint = PhoneSuccess,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = restoreState.message,
                            color = PhoneOnSurface,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
            is BackupRestoreState.Error -> {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = PhoneDanger.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, PhoneDanger.copy(alpha = 0.6f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("first_run_restore_status"),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.ErrorOutline,
                            contentDescription = "Restore failed",
                            tint = PhoneDanger,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = restoreState.message,
                            color = PhoneOnSurface,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
            BackupRestoreState.InProgress -> Unit
            BackupRestoreState.Idle -> {
                Text(
                    text = buildAnnotatedString {
                        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) {
                            append("Starting fresh? ")
                        }
                        append("You can skip restoring and tap Finish to go straight to the Start screen. Backup & restore is always available later under Settings.")
                    },
                    color = PhoneOnSurfaceMuted,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.testTag("first_run_restore_hint"),
                )
            }
        }
    }
}
