package com.portalpad.app

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.portalpad.app.data.AccessMode
import com.portalpad.app.data.BarGradientType
import com.portalpad.app.data.BarStyle
import com.portalpad.app.data.DEFAULT_THEATER_ZOOM_PCT
import com.portalpad.app.data.DockConfig
import com.portalpad.app.data.MirrorKeepAwakeMode
import com.portalpad.app.data.PreferencesRepository
import com.portalpad.app.data.SideCorner
import com.portalpad.app.data.SideModeConfig
import com.portalpad.app.data.TheaterModeConfig
import com.portalpad.app.data.TheaterRoom
import com.portalpad.app.data.TopBarConfig
import com.portalpad.app.data.TopBarPosition
import com.portalpad.app.data.Wallpaper
import com.portalpad.app.data.WidgetOverlayConfig
import com.portalpad.app.ui.common.KeyboardMode
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class DefaultSettingsAlignmentTest {

    @Test
    fun modelDefaults_matchApprovedBackupConfigurationAndOverrides() {
        val dock = DockConfig()
        assertEquals(48, dock.iconSizeDp)
        assertFalse(dock.showLabels)
        assertEquals(14, dock.labelSizeSp)
        assertEquals(68, dock.dockWidthPct)
        assertEquals(3, dock.autoHideAfterSec)
        assertEquals(1, dock.revealZoneHeightPx)
        assertEquals(38, dock.revealZoneWidthPct)
        assertFalse(dock.showRecentAppsButton)
        assertEquals(BarStyle(), dock.style)
        assertTrue(dock.items.isEmpty())

        val topBar = TopBarConfig()
        assertEquals(TopBarPosition.CENTER, topBar.position)
        assertEquals(30, topBar.widthPct)
        assertEquals(60, topBar.sizePct)
        assertEquals(2, topBar.autoHideAfterSec)
        assertEquals(1, topBar.revealZoneHeightPx)
        assertEquals(35, topBar.revealZoneWidthPct)
        assertEquals(BarStyle(), topBar.style)

        val widgets = WidgetOverlayConfig()
        assertTrue(widgets.widgets.isEmpty())
        assertEquals(BarGradientType.RADIAL, widgets.background.gradientType)
        assertEquals(0, widgets.background.cornerRadiusDp)

        val side = SideModeConfig()
        assertFalse(side.anyEnabled())
        assertEquals(SideCorner.TR, side.airMouse.corner)
        assertEquals(SideCorner.TR, side.trackpad.corner)
        assertEquals(SideCorner.TR, side.remote.corner)

        val theater = TheaterModeConfig()
        assertTrue(theater.featureEnabled)
        assertFalse(theater.active)
        assertEquals(TheaterRoom.HOME_LIVING_DEN, theater.room)
        assertEquals(DEFAULT_THEATER_ZOOM_PCT, theater.zoomPct)
    }

    @Test
    fun preferencesRepository_freshDefaultsMatchApprovedSettingsAndPreserveExclusions() = runBlocking {
        val context: Context = ApplicationProvider.getApplicationContext()
        val prefs = PreferencesRepository(context)
        prefs.clearAllForFactoryReset()

        // Updated behavioral defaults
        assertEquals(
            listOf("appdrawer", "home", "back", "keyboard"),
            prefs.navButtonOrder.first(),
        )
        assertEquals(10, prefs.vibrationMs.first())
        assertEquals(2, prefs.remoteInputMode.first())
        assertEquals(MirrorKeepAwakeMode.DIM_SCREEN, prefs.mirrorKeepAwakeMode.first())
        assertTrue(prefs.autoOpenMainOnDisplayConnect.first())
        assertEquals(0.4f, prefs.float(PreferencesRepository.Keys.SCROLL_SPEED, 0.4f).first(), 0.001f)
        assertTrue(prefs.bool(PreferencesRepository.Keys.INVERT_SCROLL, true).first())
        assertTrue(prefs.bool(PreferencesRepository.Keys.MEDIA_AUTOHIDE_CURSOR, true).first())
        assertEquals(3, prefs.int(PreferencesRepository.Keys.MEDIA_AUTOHIDE_CURSOR_SEC, 3).first())
        assertEquals(3, prefs.int(PreferencesRepository.Keys.MAX_WINDOWS, 3).first())
        assertFalse(prefs.bool(PreferencesRepository.Keys.DOCK_OPENS_FREEFORM, false).first())
        assertFalse(prefs.bool(PreferencesRepository.Keys.OFFER_RESTORE_ON_RECONNECT, false).first())
        assertEquals(30, prefs.int(PreferencesRepository.Keys.AUTO_DISABLE_AFTER_MIN, 30).first())

        val kbMode = KeyboardMode.of(
            onExternal = prefs.bool(PreferencesRepository.Keys.IME_ON_EXTERNAL, false).first(),
            autoOpen = prefs.bool(PreferencesRepository.Keys.AUTO_OPEN_RELAY_ON_FIELD, false).first(),
            androidTab = prefs.bool(PreferencesRepository.Keys.RELAY_OPENS_ON_ANDROID_TAB, false).first(),
            ppOnDisplay = prefs.bool(PreferencesRepository.Keys.PORTALPAD_KB_ON_DISPLAY, false).first(),
            ppFloating = prefs.bool(PreferencesRepository.Keys.PORTALPAD_KB_FLOATING, false).first(),
            ppVoice = prefs.bool(PreferencesRepository.Keys.PORTALPAD_KB_VOICE, true).first(),
        )
        assertEquals(KeyboardMode.VOICE, kbMode)

        // Preserved exclusions
        assertFalse(prefs.forceSeparateDisplay.first())
        assertTrue(prefs.bool(PreferencesRepository.Keys.AUTO_DESKTOP_ON_CONNECT, true).first())
        assertEquals(AccessMode.NONE, prefs.accessMode.first())
        assertFalse(prefs.bool(PreferencesRepository.Keys.EXT_MOUSE_ENABLED, false).first())
        assertEquals("", prefs.string(PreferencesRepository.Keys.SETUP_WANTS_NOTIF_ACCESS, "").first())
        assertEquals("", prefs.string(PreferencesRepository.Keys.SETUP_MOUSE_ANSWER, "").first())
        assertTrue(prefs.wheelSlots.first().all { it == null })
        assertNull(prefs.lastForegroundApp.first())
        assertNull(prefs.customWallpaperPath.first())
        assertEquals(Wallpaper.OBSIDIAN_RUBY_COSMOS, prefs.homeWallpaperFor(ultrawide = false).first())
        assertEquals(Wallpaper.COSMIC_GENESIS, prefs.homeWallpaperFor(ultrawide = true).first())
        assertFalse(prefs.bool(PreferencesRepository.Keys.CAPTURE_INTRO_SHOWN, false).first())
        assertFalse(prefs.bool(PreferencesRepository.Keys.WIDGET_OVERLAY_NUDGE_SEEN, false).first())
        assertEquals(0, prefs.int(PreferencesRepository.Keys.WIDGET_OVERLAY_EDIT_HINT_COUNT, 0).first())
        assertFalse(prefs.bool(PreferencesRepository.Keys.SCREEN_OFF_EXPLAINED, false).first())
        assertEquals(0, prefs.int(PreferencesRepository.Keys.BACKUP_DAY, 0).first())
        assertEquals(3, prefs.int(PreferencesRepository.Keys.BACKUP_HOUR, 3).first())
        assertEquals("", prefs.colorTuning.first())
    }
}
