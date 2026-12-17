package com.portalpad.app.presentation

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Display
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.core.graphics.toColorInt
import kotlin.math.cos
import kotlin.math.sin

/**
 * Brief, non-interactive Gesture feedback on the active PortalPad display.
 *
 * The window is centered horizontally at 55% display height so it remains in
 * the natural field of view on ultrawide monitors. Its dimensions are derived
 * from physical display pixels, not Android density, so phone DPI/font changes
 * cannot resize it.
 */
object GestureFeedbackOverlay {

    enum class VolumeDirection {
        CLOCKWISE,
        COUNTERCLOCKWISE,
    }

    private sealed interface Model {
        data class Preset(val label: String) : Model
        data class Volume(
            val percent: Int,
            val muted: Boolean,
            val direction: VolumeDirection?,
            val unmuted: Boolean,
            val teachRotation: Boolean,
            val exactCenter: Boolean = false,
        ) : Model
        data class Seek(
            val deltaSeconds: Int,
            val direction: VolumeDirection?,
        ) : Model
        data class PlayPause(val triggerSeq: Long) : Model
    }

    private enum class FeedbackPlacement {
        PRESET_LOWER,
        CENTER_CIRCLE,
        CENTER_SEEK_CARD,
    }

    private data class Attached(
        val displayId: Int,
        val placement: FeedbackPlacement,
        val windowManager: WindowManager,
        val view: FeedbackView,
    )

    private val mainHandler = Handler(Looper.getMainLooper())
    private var current: Attached? = null
    private var fadeRunnable: Runnable? = null

    fun showPreset(
        serviceContext: Context,
        display: Display,
        label: String,
        durationMs: Long = 1500L,
    ) {
        show(
            serviceContext = serviceContext,
            display = display,
            model = Model.Preset(label),
            durationMs = durationMs,
            placement = FeedbackPlacement.PRESET_LOWER,
            autoFade = true,
        )
    }

    fun showVolume(
        serviceContext: Context,
        display: Display,
        percent: Int,
        muted: Boolean,
        direction: VolumeDirection?,
        unmuted: Boolean = false,
        teachRotation: Boolean = false,
        durationMs: Long = 1500L,
        centeredMiddle: Boolean = false,
        autoFade: Boolean = true,
    ) {
        show(
            serviceContext = serviceContext,
            display = display,
            model = Model.Volume(
                percent = percent.coerceIn(0, 100),
                muted = muted,
                direction = direction,
                unmuted = unmuted,
                teachRotation = teachRotation,
                exactCenter = centeredMiddle,
            ),
            durationMs = durationMs,
            placement = if (centeredMiddle) {
                FeedbackPlacement.CENTER_CIRCLE
            } else {
                FeedbackPlacement.PRESET_LOWER
            },
            autoFade = autoFade,
        )
    }

    fun showSeek(
        serviceContext: Context,
        display: Display,
        deltaSeconds: Int,
        direction: VolumeDirection?,
        durationMs: Long = 1500L,
        autoFade: Boolean = false,
    ) {
        val clamped = deltaSeconds.coerceIn(-60, 60)
        show(
            serviceContext = serviceContext,
            display = display,
            model = Model.Seek(
                deltaSeconds = clamped,
                direction = direction,
            ),
            durationMs = durationMs,
            placement = FeedbackPlacement.CENTER_SEEK_CARD,
            autoFade = autoFade,
        )
    }

    private var playPauseSeq = 0L

    fun showPlayPause(
        serviceContext: Context,
        display: Display,
        durationMs: Long = 720L,
    ) {
        val seq = ++playPauseSeq
        show(
            serviceContext = serviceContext,
            display = display,
            model = Model.PlayPause(seq),
            durationMs = durationMs,
            placement = FeedbackPlacement.CENTER_CIRCLE,
            autoFade = true,
        )
    }

    fun dismiss() {
        mainHandler.post { dismissNow() }
    }

    private fun show(
        serviceContext: Context,
        display: Display,
        model: Model,
        durationMs: Long,
        placement: FeedbackPlacement,
        autoFade: Boolean,
    ) {
        mainHandler.post {
            val attached = current?.takeIf {
                it.displayId == display.displayId && it.placement == placement
            } ?: attach(serviceContext, display, placement)
                ?: return@post
            fadeRunnable?.let(mainHandler::removeCallbacks)
            fadeRunnable = null
            attached.view.animate().cancel()
            attached.view.alpha = 1f
            attached.view.setModel(model)
            if (autoFade) {
                scheduleFade(attached, durationMs)
            }
        }
    }

    private fun attach(
        serviceContext: Context,
        display: Display,
        placement: FeedbackPlacement,
    ): Attached? {
        dismissNow()
        val host = OverlayHost.forDisplay(display, serviceContext)
        @Suppress("DEPRECATION")
        val metrics = android.util.DisplayMetrics().also { display.getRealMetrics(it) }
        val shortSide = minOf(metrics.widthPixels, metrics.heightPixels).coerceAtLeast(480)
        val (widthPx, heightPx) = seekWindowSizePx(shortSide, placement)
        val feedbackView = FeedbackView(host.context, shortSide)
        val params = WindowManager.LayoutParams(
            widthPx,
            heightPx,
            host.windowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT,
        ).apply {
            if (placement != FeedbackPlacement.PRESET_LOWER) {
                gravity = Gravity.CENTER
                x = 0
                y = 0
            } else {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                y = ((metrics.heightPixels * 0.55f) - heightPx / 2f).toInt()
            }
            title = "PortalPad gesture feedback"
        }
        return runCatching {
            host.windowManager.addView(feedbackView, params)
            Attached(display.displayId, placement, host.windowManager, feedbackView).also {
                current = it
            }
        }.onFailure {
            Log.w(TAG, "attach failed display=${display.displayId}", it)
        }.getOrNull()
    }

    private fun seekWindowSizePx(shortSide: Int, placement: FeedbackPlacement): Pair<Int, Int> {
        return when (placement) {
            FeedbackPlacement.CENTER_SEEK_CARD -> {
                val w = (shortSide * 0.36f).toInt().coerceIn(248, 420)
                val h = (shortSide * 0.22f).toInt().coerceIn(156, 260)
                w to h
            }
            FeedbackPlacement.CENTER_CIRCLE -> {
                val s = (shortSide * 0.25f).toInt().coerceIn(176, 300)
                s to s
            }
            FeedbackPlacement.PRESET_LOWER -> {
                val w = (shortSide * 0.42f).toInt().coerceIn(280, 520)
                val h = (shortSide * 0.23f).toInt().coerceIn(156, 286)
                w to h
            }
        }
    }

    internal fun createSeekPreviewViewForTest(context: Context, shortSide: Int = 1080): View =
        FeedbackView(context, shortSide)

    internal fun updateSeekPreviewForTest(
        view: View,
        deltaSeconds: Int,
        direction: VolumeDirection?,
        pulseProgress: Float? = null,
    ) {
        val fv = view as? FeedbackView ?: return
        fv.setModel(Model.Seek(deltaSeconds.coerceIn(-60, 60), direction))
        if (pulseProgress != null) {
            fv.overrideSeekPulseForTest(pulseProgress.coerceIn(0f, 1f))
        }
    }

    private fun scheduleFade(attached: Attached, durationMs: Long) {
        fadeRunnable?.let(mainHandler::removeCallbacks)
        val runnable = Runnable {
            if (current !== attached) return@Runnable
            attached.view.animate()
                .alpha(0f)
                .setDuration(180L)
                .withEndAction {
                    if (current === attached) dismissNow()
                }
                .start()
        }
        fadeRunnable = runnable
        mainHandler.postDelayed(runnable, durationMs.coerceAtLeast(300L))
    }

    private fun dismissNow() {
        fadeRunnable?.let(mainHandler::removeCallbacks)
        fadeRunnable = null
        current?.let { attached ->
            attached.view.animate().cancel()
            runCatching { attached.windowManager.removeViewImmediate(attached.view) }
        }
        current = null
    }

    private class FeedbackView(
        context: Context,
        private val shortSide: Int,
    ) : View(context) {

        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        // Remote / Preset violet palette
        private val cardFill = "#F216161B".toColorInt()
        private val ringTrack = "#5A554F68".toColorInt()
        private val accent = "#A465FF".toColorInt()
        private val accentBright = "#D0ACFF".toColorInt()
        private val primaryText = "#F4EFFA".toColorInt()
        private val mutedText = "#B9AEC8".toColorInt()
        // Touchpad HUD Crimson Red palette (matches app Phone* theme)
        private val redCardFill = "#F216161B".toColorInt()
        private val redRingTrack = "#5A444452".toColorInt()
        private val redAccent = "#DC2626".toColorInt()
        private val redAccentBright = "#F87171".toColorInt()
        private val redPrimaryText = "#F4F4F6".toColorInt()
        private val redMutedText = "#B4B4C0".toColorInt()

        private var model: Model = Model.Preset("D-pad")
        private var rotationCueAngle = 0f
        private var rotationCueAnimator: ValueAnimator? = null
        private var playPausePopProgress = 1f
        private var playPauseAnimator: ValueAnimator? = null
        private var seekStepPulseProgress = 1f
        private var seekPulseAnimator: ValueAnimator? = null
        private var lastSeekDeltaSeconds: Int? = null
        private var lastSeekDirection: VolumeDirection? = null
        private val seekCardRect = RectF()
        private val seekBarRect = RectF()
        private val seekTrianglePath = Path()
        private val seekArrowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            strokeJoin = Paint.Join.ROUND
            strokeCap = Paint.Cap.ROUND
        }

        internal fun overrideSeekPulseForTest(progress: Float) {
            seekPulseAnimator?.cancel()
            seekPulseAnimator = null
            seekStepPulseProgress = progress.coerceIn(0f, 1f)
            invalidate()
        }

        fun setModel(value: Model) {
            val prevModel = model
            val shouldTeachRotation =
                value is Model.Volume && value.teachRotation && prevModel !is Model.Volume
            model = value
            if (shouldTeachRotation) {
                rotationCueAnimator?.cancel()
                rotationCueAnimator = ValueAnimator.ofFloat(0f, 14f, -14f, 0f).apply {
                    duration = 640L
                    addUpdateListener {
                        rotationCueAngle = it.animatedValue as Float
                        invalidate()
                    }
                    start()
                }
            } else if (value !is Model.Volume || !value.teachRotation) {
                rotationCueAnimator?.cancel()
                rotationCueAnimator = null
                rotationCueAngle = 0f
            }

            if (value is Model.PlayPause) {
                playPauseAnimator?.cancel()
                playPausePopProgress = 0f
                playPauseAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
                    duration = 240L
                    addUpdateListener {
                        playPausePopProgress = it.animatedValue as Float
                        invalidate()
                    }
                    start()
                }
            } else {
                playPauseAnimator?.cancel()
                playPauseAnimator = null
                playPausePopProgress = 1f
            }

            if (value is Model.Seek) {
                val stepChanged = value.deltaSeconds != 0 && (
                    prevModel !is Model.Seek ||
                        value.deltaSeconds != lastSeekDeltaSeconds ||
                        value.direction != lastSeekDirection
                    )
                lastSeekDeltaSeconds = value.deltaSeconds
                lastSeekDirection = value.direction
                if (stepChanged) {
                    seekPulseAnimator?.cancel()
                    seekStepPulseProgress = 0f
                    seekPulseAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
                        duration = 260L
                        addUpdateListener {
                            seekStepPulseProgress = it.animatedValue as Float
                            invalidate()
                        }
                        start()
                    }
                } else if (value.deltaSeconds == 0) {
                    seekPulseAnimator?.cancel()
                    seekPulseAnimator = null
                    seekStepPulseProgress = 1f
                }
            } else {
                seekPulseAnimator?.cancel()
                seekPulseAnimator = null
                seekStepPulseProgress = 1f
                lastSeekDeltaSeconds = null
                lastSeekDirection = null
            }

            contentDescription = when (value) {
                is Model.Preset -> "Gesture preset: ${value.label}"
                is Model.Volume -> when {
                    value.muted -> "Muted"
                    value.unmuted -> "Unmuted, ${value.percent} percent"
                    else -> "Volume ${value.percent} percent"
                }
                is Model.Seek -> when {
                    value.deltaSeconds > 0 -> "Seek forward ${value.deltaSeconds} seconds"
                    value.deltaSeconds < 0 -> "Rewind ${kotlin.math.abs(value.deltaSeconds)} seconds"
                    else -> "Seek 0 seconds"
                }
                is Model.PlayPause -> "Play or pause media"
            }
            invalidate()
        }

        override fun onDetachedFromWindow() {
            rotationCueAnimator?.cancel()
            rotationCueAnimator = null
            playPauseAnimator?.cancel()
            playPauseAnimator = null
            seekPulseAnimator?.cancel()
            seekPulseAnimator = null
            super.onDetachedFromWindow()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            when (val value = model) {
                is Model.Preset -> drawPreset(canvas, value)
                is Model.Volume -> drawVolume(canvas, value)
                is Model.Seek -> drawSeek(canvas, value)
                is Model.PlayPause -> drawPlayPause(canvas)
            }
        }

        private fun drawPreset(canvas: Canvas, value: Model.Preset) {
            val text = "Gesture preset: ${value.label}"
            val textSize = (shortSide * 0.032f).coerceIn(24f, 42f)
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = textSize
            val textWidth = paint.measureText(text)
            val padH = shortSide * 0.034f
            val pillWidth = (textWidth + padH * 2f).coerceAtMost(width * 0.94f)
            val pillHeight = (textSize * 2.15f).coerceAtMost(height * 0.58f)
            val rect = RectF(
                (width - pillWidth) / 2f,
                (height - pillHeight) / 2f,
                (width + pillWidth) / 2f,
                (height + pillHeight) / 2f,
            )
            paint.style = Paint.Style.FILL
            paint.color = cardFill
            canvas.drawRoundRect(rect, pillHeight / 2f, pillHeight / 2f, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = (shortSide * 0.0025f).coerceAtLeast(2f)
            paint.color = accent
            canvas.drawRoundRect(rect, pillHeight / 2f, pillHeight / 2f, paint)
            paint.style = Paint.Style.FILL
            paint.color = primaryText
            paint.textAlign = Paint.Align.CENTER
            val baseline = rect.centerY() - (paint.ascent() + paint.descent()) / 2f
            canvas.drawText(text, rect.centerX(), baseline, paint)
        }

        private fun drawVolume(canvas: Canvas, value: Model.Volume) {
            val useRed = value.exactCenter
            val cFill = if (useRed) redCardFill else cardFill
            val cTrack = if (useRed) redRingTrack else ringTrack
            val cAccent = if (useRed) redAccent else accent
            val cBright = if (useRed) redAccentBright else accentBright
            val cText = if (useRed) redPrimaryText else primaryText
            val cMuted = if (useRed) redMutedText else mutedText

            val cx = width / 2f
            val cy = if (value.exactCenter) height / 2f else height * 0.54f
            val radius = minOf(width, height) * 0.35f
            val ringWidth = (shortSide * 0.010f).coerceIn(8f, 14f)
            val ringRect = RectF(cx - radius, cy - radius, cx + radius, cy + radius)

            paint.style = Paint.Style.FILL
            paint.color = cFill
            canvas.drawCircle(cx, cy, radius + ringWidth * 0.85f, paint)

            paint.style = Paint.Style.STROKE
            paint.strokeCap = Paint.Cap.ROUND
            paint.strokeWidth = ringWidth
            paint.color = cTrack
            canvas.drawArc(ringRect, -90f, 360f, false, paint)
            if (value.percent > 0) {
                paint.color = if (value.muted) {
                    if (useRed) Color.argb(86, 220, 38, 38) else Color.argb(78, 164, 101, 255)
                } else {
                    cAccent
                }
                canvas.drawArc(
                    ringRect,
                    -90f,
                    360f * value.percent / 100f,
                    false,
                    paint,
                )
            }
            paint.strokeCap = Paint.Cap.BUTT

            val levelAngle =
                -90f + 360f * value.percent.coerceIn(0, 100) / 100f + rotationCueAngle
            if (value.direction != null && !value.muted) {
                val cueSweep = when (value.direction) {
                    VolumeDirection.CLOCKWISE -> 24f
                    VolumeDirection.COUNTERCLOCKWISE -> -24f
                }
                val cueRadius = radius + ringWidth * 1.15f
                val cueRect = RectF(
                    cx - cueRadius,
                    cy - cueRadius,
                    cx + cueRadius,
                    cy + cueRadius,
                )
                paint.style = Paint.Style.STROKE
                paint.strokeCap = Paint.Cap.ROUND
                paint.strokeWidth = (ringWidth * 0.42f).coerceAtLeast(3f)
                paint.color = if (useRed) {
                    Color.argb(175, 248, 113, 113)
                } else {
                    Color.argb(150, 208, 172, 255)
                }
                canvas.drawArc(cueRect, levelAngle - cueSweep, cueSweep, false, paint)
            }
            val handleRadians = Math.toRadians(levelAngle.toDouble())
            val handleX = cx + cos(handleRadians).toFloat() * radius
            val handleY = cy + sin(handleRadians).toFloat() * radius
            paint.style = Paint.Style.FILL
            paint.color = cFill
            canvas.drawCircle(handleX, handleY, ringWidth * 0.92f, paint)
            paint.color = if (value.muted) {
                if (useRed) Color.argb(140, 248, 113, 113) else Color.argb(130, 208, 172, 255)
            } else {
                cBright
            }
            canvas.drawCircle(handleX, handleY, ringWidth * 0.62f, paint)
            paint.strokeCap = Paint.Cap.BUTT

            if (value.muted) {
                drawSpeaker(canvas, cx, cy - radius * 0.18f, radius * 0.42f, crossed = true, color = cBright)
                drawCenteredText(
                    canvas,
                    "Muted",
                    cx,
                    cy + radius * 0.48f,
                    (shortSide * 0.031f).coerceIn(24f, 40f),
                    cText,
                    bold = true,
                )
            } else {
                drawCenteredText(
                    canvas,
                    "${value.percent}%",
                    cx,
                    cy + radius * 0.08f,
                    (shortSide * 0.043f).coerceIn(34f, 54f),
                    cText,
                    bold = true,
                )
                if (value.unmuted) {
                    drawCenteredText(
                        canvas,
                        "Unmuted",
                        cx,
                        cy + radius * 0.52f,
                        (shortSide * 0.020f).coerceIn(17f, 26f),
                        cMuted,
                        bold = false,
                    )
                }
            }
        }

        private fun drawSeek(canvas: Canvas, value: Model.Seek) {
            val borderW = (shortSide * 0.0025f).coerceAtLeast(2f)
            seekCardRect.set(borderW, borderW, width - borderW, height - borderW)
            val cardW = seekCardRect.width().coerceAtLeast(1f)
            val cardH = seekCardRect.height().coerceAtLeast(1f)
            val cx = seekCardRect.centerX()
            val corner = cardH * 0.24f

            val isForward = value.deltaSeconds > 0
            val isRewind = value.deltaSeconds < 0
            val isNeutral = value.deltaSeconds == 0
            val stepCount = (kotlin.math.abs(value.deltaSeconds) / 10).coerceIn(0, 6)

            // Smooth pulse envelope: 0 -> 1 -> 0 across the 260ms step pulse.
            val p = seekStepPulseProgress.coerceIn(0f, 1f)
            val pulseWave = if (!isNeutral) sin(Math.PI * p).toFloat().coerceIn(0f, 1f) else 0f

            // Card dark obsidian fill + crimson border
            paint.style = Paint.Style.FILL
            paint.color = redCardFill
            canvas.drawRoundRect(seekCardRect, corner, corner, paint)

            paint.style = Paint.Style.STROKE
            paint.strokeWidth = borderW
            paint.color = if (isNeutral) {
                Color.argb(128, 220, 38, 38)
            } else {
                blendColor(redAccent, redAccentBright, pulseWave * 0.65f)
            }
            canvas.drawRoundRect(seekCardRect, corner, corner, paint)

            // Staggered arrow pulse factors (lead triangle peaks first, trail triangle second)
            val leadWave = if (!isNeutral) {
                val u = (p / 0.72f).coerceIn(0f, 1f)
                sin(Math.PI * u).toFloat().coerceIn(0f, 1f)
            } else 0f
            val trailWave = if (!isNeutral) {
                val u = ((p - 0.24f) / 0.76f).coerceIn(0f, 1f)
                sin(Math.PI * u).toFloat().coerceIn(0f, 1f)
            } else 0f

            val rowY = seekCardRect.top + cardH * 0.39f
            val triH = (cardH * 0.19f).coerceIn(22f, 44f)
            val triW = triH * 0.80f
            val pairSpan = triW * 0.78f
            val nudgeMax = cardW * 0.022f

            // Left Rewind double arrows (<<)
            val leftCenterX = seekCardRect.left + cardW * 0.19f
            val leftInactiveColor = if (isNeutral) Color.argb(105, 244, 244, 246) else Color.argb(40, 180, 180, 192)
            // Inner triangle (closer to center, leads leftward) + outer left triangle (trails)
            val leftInnerShift = if (isRewind) -leadWave * nudgeMax else 0f
            val leftOuterShift = if (isRewind) -trailWave * nudgeMax else 0f
            val leftInnerColor = when {
                isRewind -> blendColor(redPrimaryText, Color.WHITE, leadWave * 0.6f)
                else -> leftInactiveColor
            }
            val leftOuterColor = when {
                isRewind -> blendColor(redAccentBright, redPrimaryText, trailWave * 0.85f)
                else -> leftInactiveColor
            }
            drawTransportTriangle(
                canvas = canvas,
                centerX = leftCenterX + pairSpan * 0.5f + leftInnerShift,
                centerY = rowY,
                width = triW,
                height = triH,
                pointingRight = false,
                scale = if (isRewind) 1f + 0.14f * leadWave else 1f,
                color = leftInnerColor,
            )
            drawTransportTriangle(
                canvas = canvas,
                centerX = leftCenterX - pairSpan * 0.5f + leftOuterShift,
                centerY = rowY,
                width = triW,
                height = triH,
                pointingRight = false,
                scale = if (isRewind) 1f + 0.18f * trailWave else 1f,
                color = leftOuterColor,
            )

            // Right Fast-Forward double arrows (>>)
            val rightCenterX = seekCardRect.right - cardW * 0.19f
            val rightInactiveColor = if (isNeutral) Color.argb(105, 244, 244, 246) else Color.argb(40, 180, 180, 192)
            val rightInnerShift = if (isForward) leadWave * nudgeMax else 0f
            val rightOuterShift = if (isForward) trailWave * nudgeMax else 0f
            val rightInnerColor = when {
                isForward -> blendColor(redPrimaryText, Color.WHITE, leadWave * 0.6f)
                else -> rightInactiveColor
            }
            val rightOuterColor = when {
                isForward -> blendColor(redAccentBright, redPrimaryText, trailWave * 0.85f)
                else -> rightInactiveColor
            }
            drawTransportTriangle(
                canvas = canvas,
                centerX = rightCenterX - pairSpan * 0.5f + rightInnerShift,
                centerY = rowY,
                width = triW,
                height = triH,
                pointingRight = true,
                scale = if (isForward) 1f + 0.14f * leadWave else 1f,
                color = rightInnerColor,
            )
            drawTransportTriangle(
                canvas = canvas,
                centerX = rightCenterX + pairSpan * 0.5f + rightOuterShift,
                centerY = rowY,
                width = triW,
                height = triH,
                pointingRight = true,
                scale = if (isForward) 1f + 0.18f * trailWave else 1f,
                color = rightOuterColor,
            )

            // Center timer ("+20s" / "-20s" / "0s") and action label ("Seek" / "Rewind" / "Release")
            val primaryLabel = when {
                isForward -> "+${value.deltaSeconds}s"
                isRewind -> "${value.deltaSeconds}s"
                else -> "0s"
            }
            val subLabel = when {
                isForward -> "Seek"
                isRewind -> "Rewind"
                else -> "Release"
            }
            drawCenteredText(
                canvas = canvas,
                text = primaryLabel,
                x = cx,
                centerY = rowY - cardH * 0.055f,
                textSize = (cardH * 0.22f).coerceIn(24f, 44f),
                color = redPrimaryText,
                bold = true,
            )
            drawCenteredText(
                canvas = canvas,
                text = subLabel,
                x = cx,
                centerY = rowY + cardH * 0.155f,
                textSize = (cardH * 0.105f).coerceIn(13f, 20f),
                color = if (isNeutral) redMutedText else blendColor(redMutedText, redPrimaryText, 0.35f),
                bold = !isNeutral,
            )

            // Bottom 12-segment center-origin 10s step bar (-60s..0..+60s, 6 steps each side)
            val barY = seekCardRect.top + cardH * 0.78f
            val totalBarW = cardW * 0.80f
            val zeroTickW = (cardW * 0.008f).coerceIn(2.5f, 4f)
            val centerGap = (cardW * 0.018f).coerceIn(5f, 9f)
            val halfBarW = (totalBarW - zeroTickW - centerGap * 2f) / 2f
            val segGap = (cardW * 0.011f).coerceIn(3f, 6f)
            val segW = (halfBarW - segGap * 5f) / 6f
            val segH = (cardH * 0.064f).coerceIn(7f, 13f)
            val segCorner = segH / 2f

            // Center zero marker
            seekBarRect.set(
                cx - zeroTickW / 2f,
                barY - (segH * 1.55f) / 2f,
                cx + zeroTickW / 2f,
                barY + (segH * 1.55f) / 2f,
            )
            paint.style = Paint.Style.FILL
            paint.color = if (isNeutral) redPrimaryText else Color.argb(195, 244, 244, 246)
            canvas.drawRoundRect(seekBarRect, zeroTickW / 2f, zeroTickW / 2f, paint)

            for (stepIdx in 1..6) {
                val leftSegRight = cx - zeroTickW / 2f - centerGap - (stepIdx - 1) * (segW + segGap)
                val leftSegLeft = leftSegRight - segW
                val leftActive = isRewind && stepIdx <= stepCount
                val leftTip = isRewind && stepIdx == stepCount
                seekBarRect.set(leftSegLeft, barY - segH / 2f, leftSegRight, barY + segH / 2f)
                paint.color = when {
                    leftTip -> blendColor(redAccentBright, redPrimaryText, pulseWave * 0.55f)
                    leftActive -> redAccent
                    else -> redRingTrack
                }
                canvas.drawRoundRect(seekBarRect, segCorner, segCorner, paint)

                val rightSegLeft = cx + zeroTickW / 2f + centerGap + (stepIdx - 1) * (segW + segGap)
                val rightSegRight = rightSegLeft + segW
                val rightActive = isForward && stepIdx <= stepCount
                val rightTip = isForward && stepIdx == stepCount
                seekBarRect.set(rightSegLeft, barY - segH / 2f, rightSegRight, barY + segH / 2f)
                paint.color = when {
                    rightTip -> blendColor(redAccentBright, redPrimaryText, pulseWave * 0.55f)
                    rightActive -> redAccent
                    else -> redRingTrack
                }
                canvas.drawRoundRect(seekBarRect, segCorner, segCorner, paint)
            }
        }

        private fun drawTransportTriangle(
            canvas: Canvas,
            centerX: Float,
            centerY: Float,
            width: Float,
            height: Float,
            pointingRight: Boolean,
            scale: Float,
            color: Int,
        ) {
            val hw = (width * scale) / 2f
            val hh = (height * scale) / 2f
            seekTrianglePath.reset()
            if (pointingRight) {
                seekTrianglePath.moveTo(centerX - hw, centerY - hh)
                seekTrianglePath.lineTo(centerX + hw, centerY)
                seekTrianglePath.lineTo(centerX - hw, centerY + hh)
            } else {
                seekTrianglePath.moveTo(centerX + hw, centerY - hh)
                seekTrianglePath.lineTo(centerX - hw, centerY)
                seekTrianglePath.lineTo(centerX + hw, centerY + hh)
            }
            seekTrianglePath.close()
            seekArrowPaint.style = Paint.Style.FILL_AND_STROKE
            seekArrowPaint.strokeWidth = (height * scale * 0.14f).coerceAtLeast(2f)
            seekArrowPaint.color = color
            canvas.drawPath(seekTrianglePath, seekArrowPaint)
        }

        private fun blendColor(from: Int, to: Int, fraction: Float): Int {
            val t = fraction.coerceIn(0f, 1f)
            val a = (Color.alpha(from) + (Color.alpha(to) - Color.alpha(from)) * t).toInt()
            val r = (Color.red(from) + (Color.red(to) - Color.red(from)) * t).toInt()
            val g = (Color.green(from) + (Color.green(to) - Color.green(from)) * t).toInt()
            val b = (Color.blue(from) + (Color.blue(to) - Color.blue(from)) * t).toInt()
            return Color.argb(a, r, g, b)
        }

        private fun drawPlayPause(canvas: Canvas) {
            val cx = width / 2f
            val cy = height / 2f
            val radius = minOf(width, height) * 0.35f
            val ringWidth = (shortSide * 0.010f).coerceIn(8f, 14f)

            // Crisp elastic pop-in scale: 0.84 -> 1.05 -> 1.0
            val p = playPausePopProgress.coerceIn(0f, 1f)
            val scale = if (p < 0.65f) {
                val t = p / 0.65f
                0.84f + (1.05f - 0.84f) * t
            } else {
                val t = (p - 0.65f) / 0.35f
                1.05f - (1.05f - 1.0f) * t
            }

            canvas.save()
            canvas.scale(scale, scale, cx, cy)

            paint.style = Paint.Style.FILL
            paint.color = redCardFill
            canvas.drawCircle(cx, cy, radius + ringWidth * 0.85f, paint)

            // Outer pulse halo ring that settles cleanly
            val pulseAlpha = ((1f - p * 0.55f) * 140f).toInt().coerceIn(45, 140)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = (ringWidth * 0.45f).coerceAtLeast(3f)
            paint.color = Color.argb(pulseAlpha, 248, 113, 113)
            canvas.drawCircle(cx, cy, radius + ringWidth * 0.55f, paint)

            // Solid crimson accent ring
            paint.strokeWidth = ringWidth * 0.85f
            paint.color = redAccent
            canvas.drawCircle(cx, cy, radius, paint)

            // Single combined Play/Pause symbol centered in the circle:
            // Play triangle on the left + two vertical pause bars on the right.
            val symH = radius * 0.72f
            val halfH = symH / 2f
            val triLeft = cx - radius * 0.42f
            val triRight = cx - radius * 0.02f
            val triPath = Path().apply {
                moveTo(triLeft, cy - halfH)
                lineTo(triRight, cy)
                lineTo(triLeft, cy + halfH)
                close()
            }
            paint.style = Paint.Style.FILL
            paint.color = redPrimaryText
            canvas.drawPath(triPath, paint)

            val barW = (radius * 0.14f).coerceAtLeast(6f)
            val barCorner = barW / 2f
            val bar1Left = cx + radius * 0.08f
            val bar2Left = cx + radius * 0.28f
            val barRect1 = RectF(bar1Left, cy - halfH, bar1Left + barW, cy + halfH)
            val barRect2 = RectF(bar2Left, cy - halfH, bar2Left + barW, cy + halfH)
            canvas.drawRoundRect(barRect1, barCorner, barCorner, paint)
            canvas.drawRoundRect(barRect2, barCorner, barCorner, paint)

            canvas.restore()
        }

        private fun drawSpeaker(
            canvas: Canvas,
            cx: Float,
            cy: Float,
            size: Float,
            crossed: Boolean,
            color: Int = accentBright,
        ) {
            val path = Path().apply {
                moveTo(cx - size * 0.48f, cy - size * 0.16f)
                lineTo(cx - size * 0.20f, cy - size * 0.16f)
                lineTo(cx + size * 0.10f, cy - size * 0.43f)
                lineTo(cx + size * 0.10f, cy + size * 0.43f)
                lineTo(cx - size * 0.20f, cy + size * 0.16f)
                lineTo(cx - size * 0.48f, cy + size * 0.16f)
                close()
            }
            paint.style = Paint.Style.FILL
            paint.color = color
            canvas.drawPath(path, paint)
            if (crossed) {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = (size * 0.12f).coerceAtLeast(3f)
                paint.strokeCap = Paint.Cap.ROUND
                canvas.drawLine(
                    cx - size * 0.48f,
                    cy - size * 0.48f,
                    cx + size * 0.48f,
                    cy + size * 0.48f,
                    paint,
                )
                paint.strokeCap = Paint.Cap.BUTT
            }
        }

        private fun drawCenteredText(
            canvas: Canvas,
            text: String,
            x: Float,
            centerY: Float,
            textSize: Float,
            color: Int,
            bold: Boolean,
        ) {
            paint.style = Paint.Style.FILL
            paint.color = color
            paint.textSize = textSize
            paint.textAlign = Paint.Align.CENTER
            paint.typeface = Typeface.create(
                Typeface.DEFAULT,
                if (bold) Typeface.BOLD else Typeface.NORMAL,
            )
            canvas.drawText(text, x, centerY - (paint.ascent() + paint.descent()) / 2f, paint)
        }
    }

    private const val TAG = "GestureFeedback"
}
