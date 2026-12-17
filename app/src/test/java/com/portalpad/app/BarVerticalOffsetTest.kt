package com.portalpad.app

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.portalpad.app.data.DEFAULT_DOCK_BOTTOM_OFFSET_DP
import com.portalpad.app.data.DEFAULT_TOP_BAR_OFFSET_DP
import com.portalpad.app.data.DockConfig
import com.portalpad.app.data.MAX_DOCK_BOTTOM_OFFSET_DP
import com.portalpad.app.data.MAX_TOP_BAR_OFFSET_DP
import com.portalpad.app.data.MIN_DOCK_BOTTOM_OFFSET_DP
import com.portalpad.app.data.MIN_TOP_BAR_OFFSET_DP
import com.portalpad.app.data.PreferencesRepository
import com.portalpad.app.data.TopBarConfig
import com.portalpad.app.data.clampDockBottomOffsetDp
import com.portalpad.app.data.clampTopBarOffsetDp
import com.portalpad.app.data.dockInternalBottomPadDp
import com.portalpad.app.data.dockOverlayWindowYOffsetDp
import com.portalpad.app.data.formatDockBottomOffsetDp
import com.portalpad.app.data.formatTopBarOffsetDp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class BarVerticalOffsetTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun dockConfig_bottomOffsetDefaultsLegacyAndRoundTrips() {
        val defaultCfg = DockConfig()
        assertEquals(DEFAULT_DOCK_BOTTOM_OFFSET_DP, defaultCfg.bottomOffsetDp)

        val legacy = json.decodeFromString<DockConfig>("{}")
        assertEquals(DEFAULT_DOCK_BOTTOM_OFFSET_DP, legacy.bottomOffsetDp)

        val flush = DockConfig(bottomOffsetDp = MIN_DOCK_BOTTOM_OFFSET_DP)
        assertEquals(flush, json.decodeFromString<DockConfig>(json.encodeToString(DockConfig.serializer(), flush)))

        val raised = DockConfig(bottomOffsetDp = MAX_DOCK_BOTTOM_OFFSET_DP)
        assertEquals(raised, json.decodeFromString<DockConfig>(json.encodeToString(DockConfig.serializer(), raised)))
    }

    @Test
    fun topBarConfig_topOffsetDefaultsLegacyAndRoundTrips() {
        val defaultCfg = TopBarConfig()
        assertEquals(DEFAULT_TOP_BAR_OFFSET_DP, defaultCfg.topOffsetDp)

        val legacy = json.decodeFromString<TopBarConfig>("{}")
        assertEquals(DEFAULT_TOP_BAR_OFFSET_DP, legacy.topOffsetDp)

        val lowered = TopBarConfig(topOffsetDp = 48)
        assertEquals(lowered, json.decodeFromString<TopBarConfig>(json.encodeToString(TopBarConfig.serializer(), lowered)))

        val maxLowered = TopBarConfig(topOffsetDp = MAX_TOP_BAR_OFFSET_DP)
        assertEquals(
            maxLowered,
            json.decodeFromString<TopBarConfig>(json.encodeToString(TopBarConfig.serializer(), maxLowered)),
        )
    }

    @Test
    fun dockOffsetSplit_preservesExactTotalOffsetAndKeepsWindowTouchTransparent() {
        listOf(-20, 0, 5, 10, 11, 45, 120, 200).forEach { raw ->
            val clamped = clampDockBottomOffsetDp(raw)
            val internal = dockInternalBottomPadDp(raw)
            val windowY = dockOverlayWindowYOffsetDp(raw)
            assertTrue(internal in 0..DEFAULT_DOCK_BOTTOM_OFFSET_DP)
            assertTrue(windowY >= 0)
            assertEquals(clamped, internal + windowY)
        }
        assertEquals(0, dockInternalBottomPadDp(0))
        assertEquals(0, dockOverlayWindowYOffsetDp(0))
        assertEquals(10, dockInternalBottomPadDp(10))
        assertEquals(0, dockOverlayWindowYOffsetDp(10))
        assertEquals(10, dockInternalBottomPadDp(60))
        assertEquals(50, dockOverlayWindowYOffsetDp(60))
    }

    @Test
    fun topBarOffsetClamp_enforcesBounds() {
        assertEquals(MIN_TOP_BAR_OFFSET_DP, clampTopBarOffsetDp(-15))
        assertEquals(0, clampTopBarOffsetDp(0))
        assertEquals(36, clampTopBarOffsetDp(36))
        assertEquals(MAX_TOP_BAR_OFFSET_DP, clampTopBarOffsetDp(180))
    }

    @Test
    fun formatters_describeFlushDefaultLoweredAndHigher() {
        assertEquals("0 dp (flush with bottom)", formatDockBottomOffsetDp(0))
        assertEquals("4 dp (lowered)", formatDockBottomOffsetDp(4))
        assertEquals("10 dp (default)", formatDockBottomOffsetDp(10))
        assertEquals("35 dp (+25 dp higher)", formatDockBottomOffsetDp(35))

        assertEquals("0 dp (flush with top · default)", formatTopBarOffsetDp(0))
        assertEquals("28 dp (lowered)", formatTopBarOffsetDp(28))
    }

    @Test
    fun preferencesRepository_persistsDockAndTopBarVerticalOffsets() = runBlocking {
        val context: Context = ApplicationProvider.getApplicationContext()
        val prefs = PreferencesRepository(context)

        prefs.setDockConfig(DockConfig(bottomOffsetDp = 64))
        prefs.setTopBarConfig(TopBarConfig(topOffsetDp = 42))

        assertEquals(64, prefs.dockConfig.first().bottomOffsetDp)
        assertEquals(42, prefs.topBarConfig.first().topOffsetDp)

        prefs.setDockConfig(DockConfig())
        prefs.setTopBarConfig(TopBarConfig())
        assertEquals(DEFAULT_DOCK_BOTTOM_OFFSET_DP, prefs.dockConfig.first().bottomOffsetDp)
        assertEquals(DEFAULT_TOP_BAR_OFFSET_DP, prefs.topBarConfig.first().topOffsetDp)
    }
}
