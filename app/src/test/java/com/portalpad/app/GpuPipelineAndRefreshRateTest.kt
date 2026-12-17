package com.portalpad.app

import android.app.Application
import android.content.Context
import android.graphics.PixelFormat
import androidx.test.core.app.ApplicationProvider
import com.portalpad.app.data.DisplayRefreshMode
import com.portalpad.app.data.ExternalRefreshRate
import com.portalpad.app.data.ExternalRefreshRateResolver
import com.portalpad.app.data.PreferencesRepository
import com.portalpad.app.presentation.GlColorRenderer
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class GpuPipelineAndRefreshRateTest {

    @Test
    fun externalRefreshRate_roundTripsAndPersistsInPreferences() = runBlocking {
        val context: Context = ApplicationProvider.getApplicationContext()
        val prefs = PreferencesRepository(context)
        prefs.clearAllForFactoryReset()

        assertEquals(ExternalRefreshRate.AUTO, prefs.externalRefreshRate.first())
        assertEquals(ExternalRefreshRate.AUTO, ExternalRefreshRate.fromId(null))
        assertEquals(ExternalRefreshRate.AUTO, ExternalRefreshRate.fromId("unknown"))

        for (rate in ExternalRefreshRate.entries) {
            assertEquals(rate, ExternalRefreshRate.fromId(rate.id))
            prefs.setExternalRefreshRate(rate)
            assertEquals(rate, prefs.externalRefreshRate.first())
        }
    }

    @Test
    fun externalRefreshRateResolver_handles1200pModesAndClosestCapFallback() {
        val mode60 = DisplayRefreshMode(modeId = 1, physicalWidth = 1920, physicalHeight = 1200, refreshRate = 59.94f)
        val mode120 = DisplayRefreshMode(modeId = 2, physicalWidth = 1920, physicalHeight = 1200, refreshRate = 120.0f)
        val otherRes90 = DisplayRefreshMode(modeId = 3, physicalWidth = 1920, physicalHeight = 1080, refreshRate = 90.0f)
        val modes = listOf(mode60, mode120, otherRes90)

        // Auto picks highest mode at the active 1920x1200 resolution.
        val autoSel = ExternalRefreshRateResolver.resolve(modes, currentMode = mode60, preference = ExternalRefreshRate.AUTO)
        assertEquals(2, autoSel.mode.modeId)
        assertTrue(autoSel.isExactMatch)
        assertTrue(autoSel.shouldVoteWindowMode)
        assertEquals(listOf(60, 120), autoSel.supportedRatesHz)

        // Explicit 60 Hz matches 59.94 Hz within tolerance and actively votes.
        val sel60 = ExternalRefreshRateResolver.resolve(modes, currentMode = mode120, preference = ExternalRefreshRate.HZ_60)
        assertEquals(1, sel60.mode.modeId)
        assertTrue(sel60.isExactMatch)
        assertTrue(sel60.shouldVoteWindowMode)

        // Explicit 120 Hz matches 120 Hz mode.
        val sel120 = ExternalRefreshRateResolver.resolve(modes, currentMode = mode60, preference = ExternalRefreshRate.HZ_120)
        assertEquals(2, sel120.mode.modeId)
        assertTrue(sel120.isExactMatch)
        assertTrue(sel120.shouldVoteWindowMode)

        // 90 Hz on a 60/120 Hz panel falls back to 60 Hz (does not exceed the 90 Hz cap).
        val sel90Fallback = ExternalRefreshRateResolver.resolve(modes, currentMode = mode120, preference = ExternalRefreshRate.HZ_90)
        assertEquals(1, sel90Fallback.mode.modeId)
        assertFalse(sel90Fallback.isExactMatch)
        assertTrue(sel90Fallback.shouldVoteWindowMode)

        // When panel actually advertises 90 Hz at 1920x1200, 90 Hz matches exactly.
        val mode90 = DisplayRefreshMode(modeId = 4, physicalWidth = 1920, physicalHeight = 1200, refreshRate = 90.0f)
        val sel90Exact = ExternalRefreshRateResolver.resolve(
            modes = listOf(mode60, mode90, mode120),
            currentMode = mode120,
            preference = ExternalRefreshRate.HZ_90,
        )
        assertEquals(4, sel90Exact.mode.modeId)
        assertTrue(sel90Exact.isExactMatch)
    }

    @Test
    fun glColorRenderer_selectsExact8BitMsaaFreeRgbaConfig() {
        val tenBit = GlColorRenderer.EglConfigMetrics(
            red = 10, green = 10, blue = 10, alpha = 2,
            depth = 0, stencil = 0, nativeVisualId = PixelFormat.RGBA_1010102,
        )
        val fp16 = GlColorRenderer.EglConfigMetrics(
            red = 16, green = 16, blue = 16, alpha = 16,
            depth = 0, stencil = 0, nativeVisualId = PixelFormat.RGBA_F16,
        )
        val msaaRgba8888 = GlColorRenderer.EglConfigMetrics(
            red = 8, green = 8, blue = 8, alpha = 8,
            depth = 0, stencil = 0, nativeVisualId = PixelFormat.RGBA_8888,
            sampleBuffers = 1, samples = 4,
        )
        val rgba8888WithDepth = GlColorRenderer.EglConfigMetrics(
            red = 8, green = 8, blue = 8, alpha = 8,
            depth = 24, stencil = 8, nativeVisualId = PixelFormat.RGBA_8888,
        )
        val exactRgba8888 = GlColorRenderer.EglConfigMetrics(
            red = 8, green = 8, blue = 8, alpha = 8,
            depth = 0, stencil = 0, nativeVisualId = PixelFormat.RGBA_8888,
            sampleBuffers = 0, samples = 0,
        )

        val chosen = GlColorRenderer.selectBest8BitEglConfigIndex(
            listOf(tenBit, fp16, msaaRgba8888, rgba8888WithDepth, exactRgba8888),
        )
        assertEquals(4, chosen)
    }

    @Test
    fun glColorRenderer_shadersSanitizeNonFiniteAndSupportPassthrough() {
        val es3 = GlColorRenderer.FRAGMENT_SHADER_ES3
        assertTrue(es3.contains("#version 300 es"))
        assertTrue(es3.contains("precision highp float;"))
        assertTrue(es3.contains("isnan(v.r) || isinf(v.r)"))
        assertTrue(es3.contains("uPassthrough"))
        assertTrue(es3.contains("fragColor = vec4(tuned, 1.0);"))

        val es2 = GlColorRenderer.FRAGMENT_SHADER
        assertTrue(es2.contains("precision highp float;"))
        assertFalse(es2.contains("precision mediump float;"))
        assertTrue(es2.contains("sanitizeRgb("))
        assertTrue(es2.contains("uPassthrough"))
        assertTrue(es2.contains("abs(uGamma - 1.0) > 0.001"))
        assertTrue(es2.contains("max(tuned, vec3(1e-5))"))
        assertTrue(es2.contains("gl_FragColor = vec4(tuned, 1.0);"))
    }

    @Test
    fun glColorRenderer_isIdentityColorDetectsDefaultsAndTuningChanges() {
        val identityMatrix = GlColorRenderer.matrixFromValues(GlColorRenderer.DEFAULTS)
        assertTrue(GlColorRenderer.isIdentityColor(identityMatrix, 1.0f))

        val gammaChanged = GlColorRenderer.DEFAULTS.copyOf().apply { this[5] = 1.2f }
        assertFalse(GlColorRenderer.isIdentityColor(GlColorRenderer.matrixFromValues(gammaChanged), 1.2f))

        val brightnessChanged = GlColorRenderer.DEFAULTS.copyOf().apply { this[0] = 0.85f }
        assertFalse(GlColorRenderer.isIdentityColor(GlColorRenderer.matrixFromValues(brightnessChanged), 1.0f))
    }
}
