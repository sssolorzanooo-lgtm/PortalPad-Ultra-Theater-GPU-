package com.portalpad.app.presentation

import android.content.Context
import android.graphics.PixelFormat
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Display
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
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
import com.portalpad.app.PortalPadApp
import com.portalpad.app.R
import com.portalpad.app.ui.theme.AbOnSurface
import com.portalpad.app.ui.theme.AbOnSurfaceMuted
import com.portalpad.app.ui.theme.AbPrimaryDim
import com.portalpad.app.ui.theme.AbSurface
import com.portalpad.app.ui.theme.AbSurfaceVariant
import com.portalpad.app.ui.theme.PhonePrimaryBright
import com.portalpad.app.ui.theme.PhoneTeal
import com.portalpad.app.ui.theme.PortalPadTheme

object ReconnectModeOverlay {
    private const val TAG = "ReconnectModeOverlay"
    private val mainHandler = Handler(Looper.getMainLooper())
    private var activeSession: OverlaySession? = null

    @Volatile private var inputOnlyCardBounds: RectF? = null
    @Volatile private var portalPadCardBounds: RectF? = null

    fun show(serviceContext: Context, display: Display) {
        val appCtx = serviceContext.applicationContext
        val action = { showOnMain(appCtx, display) }
        if (Looper.myLooper() == Looper.getMainLooper()) action() else mainHandler.post(action)
    }

    fun dismiss() {
        inputOnlyCardBounds = null
        portalPadCardBounds = null
        val action = {
            activeSession?.dismissNow()
            activeSession = null
        }
        if (Looper.myLooper() == Looper.getMainLooper()) action() else mainHandler.post(action)
    }

    /**
     * Hit-tests a Tier-2 software cursor click against the active external reconnect prompt cards
     * so trackpad/air-mouse clicks work even when privileged OS pointer injection is unavailable.
     */
    fun tryConsumeClick(x: Float, y: Float): Boolean {
        val session = activeSession ?: return false
        if (!session.attached) return false
        val app = runCatching { PortalPadApp.instance }.getOrNull() ?: return false
        if (app.reconnectModePrompt.value == null) return false

        val hitInputOnly = inputOnlyCardBounds?.contains(x, y) == true
        val hitPortalPad = if (!hitInputOnly) portalPadCardBounds?.contains(x, y) == true else false
        if (!hitInputOnly && !hitPortalPad) return false

        mainHandler.post {
            app.resolveReconnectPrompt(useInputOnly = hitInputOnly)
        }
        return true
    }

    private fun showOnMain(serviceContext: Context, display: Display) {
        if (activeSession?.displayId == display.displayId && activeSession?.attached == true) {
            return
        }
        activeSession?.dismissNow()
        activeSession = null
        inputOnlyCardBounds = null
        portalPadCardBounds = null

        val primaryAttempt = OverlaySession(serviceContext, display, force2038 = false)
        if (primaryAttempt.attach()) {
            activeSession = primaryAttempt
            return
        }
        primaryAttempt.dismissNow()

        val fallbackAttempt = OverlaySession(serviceContext, display, force2038 = true)
        if (fallbackAttempt.attach()) {
            activeSession = fallbackAttempt
            return
        }
        fallbackAttempt.dismissNow()
        Log.w(TAG, "Unable to attach ReconnectModeOverlay on display=${display.displayId}")
    }

    private class OverlaySession(
        serviceContext: Context,
        display: Display,
        force2038: Boolean,
    ) : LifecycleOwner, SavedStateRegistryOwner, ViewModelStoreOwner {
        val displayId: Int = display.displayId
        private val overlayHost = OverlayHost.forDisplay(display, serviceContext, force2038 = force2038)
        private val lifecycleRegistry = LifecycleRegistry(this)
        override val lifecycle: Lifecycle get() = lifecycleRegistry
        private val savedStateController = SavedStateRegistryController.create(this)
        override val savedStateRegistry: SavedStateRegistry get() = savedStateController.savedStateRegistry
        private val _viewModelStore = ViewModelStore()
        override val viewModelStore: ViewModelStore get() = _viewModelStore

        private var composeView: ComposeView? = null
        var attached: Boolean = false
            private set

        fun attach(): Boolean {
            return try {
                savedStateController.performRestore(null)
                lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
                val cv = ComposeView(overlayHost.context).apply {
                    isFocusable = true
                    isFocusableInTouchMode = true
                    setViewTreeLifecycleOwner(this@OverlaySession)
                    setViewTreeSavedStateRegistryOwner(this@OverlaySession)
                    setViewTreeViewModelStoreOwner(this@OverlaySession)
                    setContent {
                        PortalPadTheme(phoneTheme = false) {
                            val prompt by PortalPadApp.instance.reconnectModePrompt.collectAsState()
                            prompt?.let { state ->
                                ReconnectOverlayCard(
                                    state = state,
                                    onChooseInputOnly = {
                                        PortalPadApp.instance.resolveReconnectPrompt(useInputOnly = true)
                                    },
                                    onChoosePortalPad = {
                                        PortalPadApp.instance.resolveReconnectPrompt(useInputOnly = false)
                                    },
                                    onHighlightChange = { inputOnly ->
                                        PortalPadApp.instance.setReconnectPromptHighlight(inputOnly)
                                    },
                                    onConfirmHighlighted = {
                                        PortalPadApp.instance.confirmReconnectPromptHighlight()
                                    },
                                    onInputOnlyBoundsChanged = { rect ->
                                        inputOnlyCardBounds = rect
                                    },
                                    onPortalPadBoundsChanged = { rect ->
                                        portalPadCardBounds = rect
                                    },
                                )
                            }
                        }
                    }
                }
                val params = WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT,
                    overlayHost.windowType,
                    // Keep the overlay focusable so hardware Remote D-pad & OK keys reach it.
                    WindowManager.LayoutParams.FLAG_DIM_BEHIND or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT,
                ).apply {
                    gravity = Gravity.CENTER
                    dimAmount = 0.55f
                    title = "PortalPad-ReconnectMode"
                }
                overlayHost.windowManager.addView(cv, params)
                cv.requestFocus()
                composeView = cv
                attached = true
                lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
                lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
                true
            } catch (t: Throwable) {
                Log.w(TAG, "attach failed on display=$displayId type=${overlayHost.windowType}", t)
                false
            }
        }

        fun dismissNow() {
            if (attached) {
                runCatching {
                    lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
                    lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
                    lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
                }
            }
            composeView?.let { v ->
                runCatching { overlayHost.windowManager.removeViewImmediate(v) }
            }
            composeView = null
            attached = false
            runCatching { _viewModelStore.clear() }
        }
    }
}

@Composable
internal fun ReconnectOverlayCard(
    state: PortalPadApp.ReconnectPromptState,
    onChooseInputOnly: () -> Unit,
    onChoosePortalPad: () -> Unit,
    onHighlightChange: (Boolean) -> Unit = {},
    onConfirmHighlighted: () -> Unit = {
        if (state.highlightedInputOnly) onChooseInputOnly() else onChoosePortalPad()
    },
    onInputOnlyBoundsChanged: (RectF) -> Unit = {},
    onPortalPadBoundsChanged: (RectF) -> Unit = {},
) {
    val progress = (state.remainingSeconds.toFloat() / state.totalSeconds.coerceAtLeast(1).toFloat())
        .coerceIn(0f, 1f)
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.45f))
            .padding(24.dp)
            .focusRequester(focusRequester)
            .focusable()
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
                    Key.Tab -> {
                        onHighlightChange(!state.highlightedInputOnly)
                        true
                    }
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                        onConfirmHighlighted()
                        true
                    }
                    else -> false
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 560.dp),
            shape = RoundedCornerShape(28.dp),
            color = AbSurface,
            border = BorderStroke(1.5.dp, AbPrimaryDim),
            tonalElevation = 8.dp,
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = stringResource(R.string.reconnect_mode_title),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = AbOnSurface,
                    )
                    Text(
                        text = stringResource(R.string.reconnect_mode_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = AbOnSurfaceMuted,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    OverlayReconnectChoiceButton(
                        title = stringResource(R.string.reconnect_mode_input_only),
                        description = stringResource(R.string.reconnect_mode_input_only_desc),
                        icon = Icons.Rounded.TouchApp,
                        accent = PhoneTeal,
                        highlighted = state.highlightedInputOnly,
                        testTag = "external_reconnect_input_only_button",
                        onClick = onChooseInputOnly,
                        modifier = Modifier
                            .weight(1f)
                            .onGloballyPositioned { coords ->
                                val b = coords.boundsInRoot()
                                onInputOnlyBoundsChanged(RectF(b.left, b.top, b.right, b.bottom))
                            },
                    )
                    OverlayReconnectChoiceButton(
                        title = stringResource(R.string.reconnect_mode_portalpad),
                        description = stringResource(R.string.reconnect_mode_portalpad_desc),
                        icon = Icons.Rounded.DesktopWindows,
                        accent = PhonePrimaryBright,
                        highlighted = !state.highlightedInputOnly,
                        testTag = "external_reconnect_portalpad_button",
                        onClick = onChoosePortalPad,
                        modifier = Modifier
                            .weight(1f)
                            .onGloballyPositioned { coords ->
                                val b = coords.boundsInRoot()
                                onPortalPadBoundsChanged(RectF(b.left, b.top, b.right, b.bottom))
                            },
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(4.dp)),
                        color = PhonePrimaryBright,
                        trackColor = AbSurfaceVariant,
                    )
                    Text(
                        text = stringResource(R.string.reconnect_mode_countdown, state.remainingSeconds),
                        style = MaterialTheme.typography.labelLarge,
                        color = AbOnSurfaceMuted,
                    )
                }
            }
        }
    }
}

@Composable
private fun OverlayReconnectChoiceButton(
    title: String,
    description: String,
    icon: ImageVector,
    accent: Color,
    highlighted: Boolean,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .heightIn(min = 76.dp)
            .clip(RoundedCornerShape(18.dp))
            .semantics { this.selected = highlighted }
            .clickable(onClick = onClick)
            .testTag(testTag),
        shape = RoundedCornerShape(18.dp),
        color = accent.copy(alpha = if (highlighted) 0.24f else 0.08f),
        border = BorderStroke(
            width = if (highlighted) 2.dp else 1.dp,
            color = if (highlighted) accent else accent.copy(alpha = 0.35f),
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(accent.copy(alpha = if (highlighted) 0.30f else 0.16f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = accent,
                    modifier = Modifier.size(24.dp),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = AbOnSurface,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (highlighted) {
                        Spacer(Modifier.width(6.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(accent.copy(alpha = 0.28f))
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
                    style = MaterialTheme.typography.bodySmall,
                    color = AbOnSurfaceMuted,
                )
            }
        }
    }
}
