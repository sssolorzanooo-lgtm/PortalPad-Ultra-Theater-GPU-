package com.portalpad.app.presentation

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.PixelFormat
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import android.view.Display
import android.view.Gravity
import android.view.KeyEvent
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.KeyboardReturn
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.portalpad.app.KeyboardRelayActivity
import com.portalpad.app.MicPermissionActivity
import com.portalpad.app.PortalPadApp
import com.portalpad.app.service.PortalPadAccessibilityService
import com.portalpad.app.service.PortalPadForegroundService
import com.portalpad.app.ui.common.KeyboardMode
import com.portalpad.app.ui.theme.PhoneBackground
import com.portalpad.app.ui.theme.PhoneDanger
import com.portalpad.app.ui.theme.PhoneNavPill
import com.portalpad.app.ui.theme.PhoneOnSurface
import com.portalpad.app.ui.theme.PhoneOnSurfaceDim
import com.portalpad.app.ui.theme.PhoneOnSurfaceMuted
import com.portalpad.app.ui.theme.PhonePrimary
import com.portalpad.app.ui.theme.PhonePrimaryBright
import com.portalpad.app.ui.theme.PhonePrimaryDim
import com.portalpad.app.ui.theme.PhoneSurface
import com.portalpad.app.ui.theme.PhoneSurfaceElevated
import com.portalpad.app.ui.theme.PhoneSurfaceVariant
import com.portalpad.app.ui.theme.PortalPadTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Centered Voice Text-to-Speech keyboard overlay rendered on the external display.
 *
 * Designed to match the Media Controls (play/pause, seek, volume) palette and
 * circular button styling. Keeps FLAG_NOT_FOCUSABLE so the underlying app's
 * text field retains accessibility focus while the user clicks controls with
 * their touchpad, air mouse, or remote cursor.
 */
object VoiceKeyboardOverlay : LifecycleOwner, SavedStateRegistryOwner, ViewModelStoreOwner {
    private const val TAG = "PortalPadVoiceKb"
    private const val VOICE_BASELINE_DENSITY = 1.53f

    private var view: ComposeView? = null
    private var windowManager: WindowManager? = null
    private var hostContext: Context? = null
    private var activeDisplayId: Int = Display.INVALID_DISPLAY
    @Volatile private var isShowing = false
    private var stateAttached = false

    private var speechRecognizer: SpeechRecognizer? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private val overlayScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val lifecycleRegistry = LifecycleRegistry(this)
    override val lifecycle: Lifecycle get() = lifecycleRegistry

    private val savedStateController = SavedStateRegistryController.create(this)
    override val savedStateRegistry: SavedStateRegistry
        get() = savedStateController.savedStateRegistry

    private val store = ViewModelStore()
    override val viewModelStore: ViewModelStore get() = store

    // Compose-observed UI state, reset on each show() and clear().
    private var committedText by mutableStateOf("")
    private var partialText by mutableStateOf("")
    private var isListening by mutableStateOf(false)
    private var statusMessage by mutableStateOf<String?>(null)
    private var isErrorStatus by mutableStateOf(false)
    private var fallbackMenuOpen by mutableStateOf(false)

    fun isVisible(): Boolean = isShowing

    fun toggle(context: Context, displayId: Int) {
        if (isShowing) dismiss() else show(context, displayId)
    }

    fun show(context: Context, displayId: Int) {
        if (isShowing) return
        val dm = context.getSystemService(android.hardware.display.DisplayManager::class.java)
        val display = dm?.getDisplay(displayId) ?: run {
            Log.w(TAG, "DIAG-VOICEKB show failed: no display $displayId")
            return
        }
        val overlayHost = OverlayHost.forDisplay(
            display,
            context,
            force2038 = PortalPadForegroundService.isCursorLockedTo2038(),
        )
        val displayContext = overlayHost.context
        val wm = overlayHost.windowManager

        if (!stateAttached) {
            savedStateController.performAttach()
            savedStateController.performRestore(null)
            stateAttached = true
        }
        if (lifecycleRegistry.currentState == Lifecycle.State.INITIALIZED) {
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        }

        resetState()
        hostContext = displayContext
        activeDisplayId = displayId

        val composeView = ComposeView(displayContext).apply {
            setViewTreeLifecycleOwner(this@VoiceKeyboardOverlay)
            setViewTreeViewModelStoreOwner(this@VoiceKeyboardOverlay)
            setViewTreeSavedStateRegistryOwner(this@VoiceKeyboardOverlay)
            setContent {
                CompositionLocalProvider(
                    LocalDensity provides Density(VOICE_BASELINE_DENSITY, 1f),
                ) {
                    PortalPadTheme(phoneTheme = false) {
                        VoiceOverlayContent()
                    }
                }
            }
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            overlayHost.windowType,
            // Non-focusable so the external app's text field keeps focus for SET_TEXT.
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 0
            y = 0
        }

        runCatching { wm.addView(composeView, params) }
            .onFailure {
                Log.e(TAG, "DIAG-VOICEKB addView failed", it)
                hostContext = null
                activeDisplayId = Display.INVALID_DISPLAY
                return
            }

        windowManager = wm
        view = composeView
        isShowing = true
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        PortalPadForegroundService.raiseCursor()
        Log.i(TAG, "DIAG-VOICEKB shown on display $displayId")
    }

    fun dismiss() {
        if (!isShowing) return
        stopAndDestroyRecognizer()
        isShowing = false
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        view?.let { v -> runCatching { windowManager?.removeView(v) } }
        view = null
        windowManager = null
        hostContext = null
        activeDisplayId = Display.INVALID_DISPLAY
        resetState()
        Log.i(TAG, "DIAG-VOICEKB dismissed")
    }

    private fun resetState() {
        committedText = ""
        partialText = ""
        isListening = false
        statusMessage = null
        isErrorStatus = false
        fallbackMenuOpen = false
    }

    private fun currentDisplayText(): String {
        val left = committedText.trim()
        val right = partialText.trim()
        return when {
            left.isEmpty() -> right
            right.isEmpty() -> left
            else -> "$left $right"
        }
    }

    private fun clearAndRestartReady() {
        stopAndDestroyRecognizer()
        committedText = ""
        partialText = ""
        isListening = false
        statusMessage = null
        isErrorStatus = false
    }

    private fun toggleListening() {
        PortalPadApp.instance.injector.buzz(longPress = false)
        if (isListening) {
            mainHandler.post {
                runCatching { speechRecognizer?.stopListening() }
                isListening = false
            }
            return
        }
        startListening()
    }

    private fun startListening() {
        val ctx = hostContext ?: PortalPadApp.instance
        if (ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            runCatching {
                val intent = Intent(ctx, MicPermissionActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                ctx.startActivity(intent)
            }
            isErrorStatus = true
            statusMessage = "Grant microphone permission on phone, then click Mic again"
            return
        }

        if (!SpeechRecognizer.isRecognitionAvailable(ctx)) {
            isErrorStatus = true
            statusMessage = "Speech recognition unavailable on this device"
            return
        }

        mainHandler.post {
            if (!isShowing) return@post
            stopAndDestroyRecognizer()
            isErrorStatus = false
            statusMessage = "Listening… say \"Enter\" or \"Send\" to submit"
            partialText = ""

            val sr = SpeechRecognizer.createSpeechRecognizer(ctx)
            speechRecognizer = sr
            sr.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    isListening = true
                    isErrorStatus = false
                }

                override fun onBeginningOfSpeech() {
                    isListening = true
                }

                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}

                override fun onEndOfSpeech() {
                    isListening = false
                }

                override fun onError(error: Int) {
                    isListening = false
                    partialText = ""
                    isErrorStatus = true
                    statusMessage = when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH -> "Didn't catch that — click Mic to try again"
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech heard — click Mic to try again"
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                            "Grant microphone permission on phone, then retry"
                        SpeechRecognizer.ERROR_NETWORK,
                        SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                            "Network issue — check connection and retry"
                        else -> "Couldn't recognize speech — click Mic to retry"
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val partial = partialResults
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        .orEmpty()
                        .trim()
                    if (partial.isNotEmpty()) {
                        partialText = partial
                    }
                }

                override fun onResults(results: Bundle?) {
                    isListening = false
                    val spoken = results
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        .orEmpty()
                    partialText = ""
                    handleRecognizedSpeech(spoken)
                }

                override fun onEvent(eventType: Int, params: Bundle?) {}
            })

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
                )
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            }
            runCatching {
                isListening = true
                sr.startListening(intent)
            }.onFailure {
                isListening = false
                isErrorStatus = true
                statusMessage = "Couldn't start the microphone"
                Log.w(TAG, "DIAG-VOICEKB startListening failed", it)
            }
        }
    }

    private fun handleRecognizedSpeech(spoken: String) {
        val parsed = VoiceCommandParser.parse(spoken)
        val merged = VoiceCommandParser.combinePreview(committedText, parsed.text)
        committedText = merged
        statusMessage = null
        isErrorStatus = false

        if (parsed.shouldSubmit) {
            submitAndClose(merged)
        }
    }

    private fun submitAndClose(textToSubmit: String = currentDisplayText()) {
        val app = PortalPadApp.instance
        val injector = app.injector
        val cleanText = textToSubmit.trim()
        injector.buzz(longPress = false)
        stopAndDestroyRecognizer()

        overlayScope.launch {
            if (cleanText.isNotEmpty()) {
                val a11y = PortalPadAccessibilityService.instance
                val wrote = runCatching { a11y?.setFieldText(cleanText) == true }
                    .getOrDefault(false)
                injector.setSearchQuery(cleanText)
                Log.i(TAG, "DIAG-VOICEKB submit len=${cleanText.length} wrote=$wrote")
                if (wrote) {
                    // Allow editor/Chrome to ingest ACTION_SET_TEXT before Enter arrives.
                    delay(120)
                }
            }
            injector.submitSearch()
            injector.pressKey(KeyEvent.KEYCODE_ENTER)
            dismiss()
        }
    }

    private fun switchToFallbackKeyboard(mode: Int) {
        val app = PortalPadApp.instance
        val disp = activeDisplayId.takeIf { it != Display.INVALID_DISPLAY }
            ?: app.virtualDisplayId
            ?: app.externalDisplayId.value
        app.injector.buzz(longPress = false)
        dismiss()

        when (mode) {
            KeyboardMode.FLOATING -> {
                FloatingKeyboardOverlay.show(app)
            }
            KeyboardMode.ON_DISPLAY -> {
                if (disp != null) {
                    ExternalKeyboardProbe.show(app, disp)
                } else {
                    android.widget.Toast.makeText(
                        app,
                        "Connect the external display first",
                        android.widget.Toast.LENGTH_SHORT,
                    ).show()
                }
            }
            KeyboardMode.CUSTOM -> launchFallbackRelay(app, startOnAndroid = false)
            KeyboardMode.TEXT_BOX,
            KeyboardMode.DIRECT,
            KeyboardMode.EXTERNAL -> launchFallbackRelay(app, startOnAndroid = true)
        }
    }

    private fun launchFallbackRelay(app: PortalPadApp, startOnAndroid: Boolean) {
        app.phoneHomeExitCoordinator.markInternalNavigation()
        val a11y = PortalPadAccessibilityService.instance
        if (a11y != null) {
            a11y.openRelayForFocusedExternalField(
                displayId = app.virtualDisplayId,
                temporaryRelay = true,
                startOnAndroid = startOnAndroid,
                restoreExternalRouteOnClose = false,
            )
            return
        }
        app.startActivity(
            Intent(app, KeyboardRelayActivity::class.java)
                .addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_NO_USER_ACTION,
                )
                .apply {
                    putExtra(KeyboardRelayActivity.EXTRA_TEMPORARY_RELAY, true)
                    putExtra(KeyboardRelayActivity.EXTRA_START_ON_ANDROID, startOnAndroid)
                },
        )
    }

    private fun stopAndDestroyRecognizer() {
        val runDestroy = {
            runCatching { speechRecognizer?.cancel() }
            runCatching { speechRecognizer?.destroy() }
            speechRecognizer = null
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            runDestroy()
        } else {
            mainHandler.post(runDestroy)
        }
    }

    @Composable
    private fun VoiceOverlayContent() {
        val displayText = currentDisplayText()
        val hasText = displayText.isNotEmpty()
        val noIndication = remember { MutableInteractionSource() }

        val pulseTransition = rememberInfiniteTransition(label = "voice_mic_pulse")
        val pulseScale by pulseTransition.animateFloat(
            initialValue = 1.0f,
            targetValue = 1.16f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 750),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "voice_mic_scale",
        )

        // Full-screen transparent/scrimmed backdrop: clicking outside the popup
        // (or outside the fallback picker menu) closes the Voice overlay.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.35f))
                .clickable(
                    interactionSource = noIndication,
                    indication = null,
                ) {
                    dismiss()
                },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .width(500.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(PhoneSurface)
                    .border(
                        width = if (isListening) 1.5.dp else 1.dp,
                        color = if (isListening) PhonePrimaryBright else PhonePrimaryDim,
                        shape = RoundedCornerShape(24.dp),
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) {
                        if (fallbackMenuOpen) fallbackMenuOpen = false
                    }
                    .padding(20.dp),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // Header row: status title + fallback keyboard picker button + close
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        isListening -> PhonePrimaryBright
                                        isErrorStatus -> PhoneDanger
                                        hasText -> PhonePrimary
                                        else -> PhoneOnSurfaceDim
                                    },
                                ),
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "Voice Keyboard",
                                color = PhoneOnSurface,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = statusMessage ?: when {
                                    isListening -> "Listening… say \"Enter\" or \"Send\""
                                    hasText -> "Click Enter or say \"Enter\" / \"Send\""
                                    else -> "Click the mic button to speak"
                                },
                                color = if (isErrorStatus) PhoneDanger else PhoneOnSurfaceMuted,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        // Fallback keyboard option visible on the mic screen
                        Box(
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(24.dp))
                                .background(
                                    if (fallbackMenuOpen) PhoneNavPill else PhoneSurfaceElevated,
                                )
                                .border(
                                    width = 1.dp,
                                    color = if (fallbackMenuOpen) {
                                        PhonePrimaryBright
                                    } else {
                                        PhoneOnSurfaceMuted.copy(alpha = 0.4f)
                                    },
                                    shape = RoundedCornerShape(24.dp),
                                )
                                .clickable {
                                    PortalPadApp.instance.injector.buzz(longPress = false)
                                    fallbackMenuOpen = !fallbackMenuOpen
                                }
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                                .semantics { contentDescription = "Switch keyboard option" },
                            contentAlignment = Alignment.Center,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Keyboard,
                                    contentDescription = null,
                                    tint = if (fallbackMenuOpen) PhonePrimaryBright else PhoneOnSurface,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = "Keyboards",
                                    color = if (fallbackMenuOpen) PhonePrimaryBright else PhoneOnSurface,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                        }

                        Spacer(Modifier.width(8.dp))

                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(PhoneSurfaceElevated)
                                .border(
                                    1.dp,
                                    PhoneOnSurfaceMuted.copy(alpha = 0.4f),
                                    CircleShape,
                                )
                                .clickable { dismiss() },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Close voice keyboard",
                                tint = PhoneOnSurface,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }

                    Spacer(Modifier.height(18.dp))

                    // Middle display area showing recognized words + inline "x" clear button
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 84.dp, max = 160.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(PhoneSurfaceVariant)
                            .border(
                                width = 1.dp,
                                color = if (hasText || isListening) {
                                    PhonePrimaryBright.copy(alpha = 0.7f)
                                } else {
                                    PhoneOnSurfaceMuted.copy(alpha = 0.25f)
                                },
                                shape = RoundedCornerShape(18.dp),
                            )
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (!hasText) {
                            Text(
                                text = if (isListening) {
                                    "Listening…"
                                } else {
                                    "Your spoken words will appear here"
                                },
                                color = PhoneOnSurfaceMuted,
                                fontSize = 17.sp,
                                textAlign = TextAlign.Center,
                            )
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .verticalScroll(rememberScrollState()),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = displayText,
                                        color = PhoneOnSurface,
                                        fontSize = 19.sp,
                                        fontWeight = FontWeight.Medium,
                                        textAlign = TextAlign.Center,
                                    )
                                }
                                Spacer(Modifier.width(10.dp))
                                // "x" button at the end of what was typed to clear and start over
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .background(PhoneSurfaceElevated)
                                        .border(
                                            1.dp,
                                            PhoneOnSurfaceMuted.copy(alpha = 0.45f),
                                            CircleShape,
                                        )
                                        .clickable {
                                            PortalPadApp.instance.injector.buzz(longPress = false)
                                            clearAndRestartReady()
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Clear text and start over",
                                        tint = PhoneOnSurface,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(20.dp))

                    // Bottom controls: Mic button (matching Play/Pause & Volume colors) +
                    // Enter button when typed text appears
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier.size(92.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (isListening) {
                                Box(
                                    modifier = Modifier
                                        .size(80.dp)
                                        .scale(pulseScale)
                                        .clip(CircleShape)
                                        .background(PhonePrimary.copy(alpha = 0.28f)),
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(76.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isListening) PhoneNavPill else PhoneSurfaceElevated,
                                    )
                                    .border(
                                        width = if (isListening) 1.5.dp else 1.dp,
                                        color = if (isListening) {
                                            PhonePrimaryBright
                                        } else {
                                            PhoneOnSurfaceMuted.copy(alpha = 0.4f)
                                        },
                                        shape = CircleShape,
                                    )
                                    .clickable { toggleListening() },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Mic,
                                    contentDescription = if (isListening) {
                                        "Stop listening"
                                    } else {
                                        "Start voice input"
                                    },
                                    tint = if (isListening) PhonePrimaryBright else PhoneOnSurface,
                                    modifier = Modifier.size(32.dp),
                                )
                            }
                        }

                        AnimatedVisibility(
                            visible = hasText,
                            enter = fadeIn() + scaleIn(initialScale = 0.9f),
                            exit = fadeOut() + scaleOut(targetScale = 0.9f),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Spacer(Modifier.width(20.dp))
                                Box(
                                    modifier = Modifier
                                        .height(56.dp)
                                        .clip(RoundedCornerShape(28.dp))
                                        .background(PhonePrimary)
                                        .border(
                                            1.dp,
                                            PhonePrimaryBright,
                                            RoundedCornerShape(28.dp),
                                        )
                                        .clickable { submitAndClose() }
                                        .padding(horizontal = 24.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.KeyboardReturn,
                                            contentDescription = null,
                                            tint = PhoneOnSurface,
                                            modifier = Modifier.size(22.dp),
                                        )
                                        Text(
                                            text = "Enter",
                                            color = PhoneOnSurface,
                                            fontSize = 16.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Fallback keyboard quick-picker menu when toggled
                    AnimatedVisibility(visible = fallbackMenuOpen) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 14.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(PhoneBackground)
                                .border(1.dp, PhonePrimaryDim, RoundedCornerShape(16.dp))
                                .padding(8.dp),
                        ) {
                            Text(
                                text = "Switch to another keyboard",
                                color = PhonePrimaryBright,
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            )
                            val fallbackModes = listOf(
                                KeyboardMode.FLOATING,
                                KeyboardMode.CUSTOM,
                                KeyboardMode.ON_DISPLAY,
                                KeyboardMode.TEXT_BOX,
                                KeyboardMode.DIRECT,
                                KeyboardMode.EXTERNAL,
                            )
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 220.dp)
                                    .verticalScroll(rememberScrollState()),
                            ) {
                                fallbackModes.forEachIndexed { idx, mode ->
                                    if (idx > 0) {
                                        HorizontalDivider(
                                            color = PhonePrimaryDim.copy(alpha = 0.4f),
                                        )
                                    }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable { switchToFallbackKeyboard(mode) }
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Keyboard,
                                            contentDescription = null,
                                            tint = PhoneOnSurfaceMuted,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(Modifier.width(10.dp))
                                        Text(
                                            text = KeyboardMode.labels[mode],
                                            color = PhoneOnSurface,
                                            style = MaterialTheme.typography.bodyMedium,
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
