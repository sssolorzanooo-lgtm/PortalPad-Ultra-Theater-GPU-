package com.portalpad.app.presentation

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Region
import android.os.Build
import android.util.DisplayMetrics
import android.util.Log
import android.view.Display
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import com.portalpad.app.data.TheaterZoomFrame

/**
 * Cutout theater backdrop overlay attached to the physical panel display when
 * DRM-safe System Mirror mode is active alongside Theater Seating mode.
 *
 * The mirrored VirtualDisplay projects into [screenRect], and this window draws
 * the zoomed 8K dark theater room around [screenRect] while clipping out the
 * interior screen rectangle so live video shines cleanly through.
 */
class TheaterMirrorBackdropOverlay(
    private val serviceContext: Context,
    private val display: Display,
) {
    private var attachedWm: WindowManager? = null
    private var hostLayout: FrameLayout? = null
    private var backdropView: TheaterCutoutView? = null
    private var attached = false

    fun showOrUpdate(
        drawableRes: Int,
        frame: TheaterZoomFrame,
        screenRect: Rect,
    ) {
        if (!attached) {
            attachWindow()
        }
        backdropView?.update(drawableRes, frame, screenRect)
    }

    private fun attachWindow() {
        val oh = OverlayHost.forDisplay(display, serviceContext)
        val ctx = oh.context
        @Suppress("DEPRECATION")
        val metrics = DisplayMetrics().also { display.getRealMetrics(it) }
        val view = TheaterCutoutView(ctx)
        val host = FrameLayout(ctx).apply {
            addView(
                view,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT,
                ),
            )
        }
        val lp = WindowManager.LayoutParams(
            metrics.widthPixels.coerceAtLeast(1),
            metrics.heightPixels.coerceAtLeast(1),
            oh.windowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 0
            y = 0
        }
        runCatching {
            oh.windowManager.addView(host, lp)
            attachedWm = oh.windowManager
            hostLayout = host
            backdropView = view
            attached = true
        }.onFailure {
            Log.w(TAG, "Failed adding theater mirror backdrop overlay on disp=${display.displayId}", it)
        }
    }

    fun dismiss() {
        val host = hostLayout
        val wm = attachedWm
        backdropView?.releaseBitmap()
        backdropView = null
        hostLayout = null
        attachedWm = null
        attached = false
        if (host != null && wm != null) {
            runCatching { wm.removeView(host) }
        }
    }

    private class TheaterCutoutView(context: Context) : View(context) {
        private var currentResId: Int = 0
        private var bitmap: Bitmap? = null
        private var zoomFrame: TheaterZoomFrame? = null
        private val screenRect = Rect()
        private val srcRect = Rect()
        private val dstRect = Rect()
        private val paint = Paint(Paint.FILTER_BITMAP_FLAG)

        fun update(drawableRes: Int, frame: TheaterZoomFrame, dstScreen: Rect) {
            if (currentResId != drawableRes || bitmap == null) {
                bitmap?.recycle()
                bitmap = decodeTheaterBitmap(drawableRes, initialSample = 1)
                currentResId = drawableRes
            }
            zoomFrame = frame
            screenRect.set(dstScreen)
            invalidate()
        }

        private fun decodeTheaterBitmap(drawableRes: Int, initialSample: Int): Bitmap? {
            var sample = initialSample.coerceAtLeast(1)
            while (sample <= 4) {
                try {
                    return BitmapFactory.decodeResource(
                        resources,
                        drawableRes,
                        BitmapFactory.Options().apply {
                            inScaled = false
                            inSampleSize = sample
                            inPreferredConfig = Bitmap.Config.ARGB_8888
                        },
                    )
                } catch (_: OutOfMemoryError) {
                    sample *= 2
                } catch (_: Throwable) {
                    return null
                }
            }
            return null
        }

        fun releaseBitmap() {
            bitmap?.recycle()
            bitmap = null
            currentResId = 0
        }

        override fun onDraw(canvas: Canvas) {
            var bmp = bitmap ?: return
            val frame = zoomFrame ?: return
            val w = width
            val h = height
            if (w <= 0 || h <= 0) return

            // Ensure 8K bitmap fits HWUI texture limit for the active hardware canvas
            val maxW = canvas.maximumBitmapWidth
            val maxH = canvas.maximumBitmapHeight
            if (currentResId != 0 && ((maxW > 0 && bmp.width > maxW) || (maxH > 0 && bmp.height > maxH))) {
                var sample = 2
                while ((maxW > 0 && bmp.width / sample > maxW) || (maxH > 0 && bmp.height / sample > maxH)) {
                    sample *= 2
                }
                val resized = decodeTheaterBitmap(currentResId, initialSample = sample)
                if (resized != null) {
                    bmp.recycle()
                    bmp = resized
                    bitmap = resized
                }
            }

            val save = canvas.save()
            if (!screenRect.isEmpty) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    canvas.clipOutRect(screenRect)
                } else {
                    @Suppress("DEPRECATION")
                    canvas.clipRect(screenRect, Region.Op.DIFFERENCE)
                }
            }
            srcRect.set(
                (frame.roomUvLeft * bmp.width).toInt().coerceIn(0, bmp.width - 1),
                (frame.roomUvTop * bmp.height).toInt().coerceIn(0, bmp.height - 1),
                (frame.roomUvRight * bmp.width).toInt().coerceIn(1, bmp.width),
                (frame.roomUvBottom * bmp.height).toInt().coerceIn(1, bmp.height),
            )
            dstRect.set(0, 0, w, h)
            canvas.drawColor(Color.BLACK)
            canvas.drawBitmap(bmp, srcRect, dstRect, paint)
            canvas.restoreToCount(save)
        }
    }

    companion object {
        private const val TAG = "TheaterMirrorBackdrop"
    }
}
