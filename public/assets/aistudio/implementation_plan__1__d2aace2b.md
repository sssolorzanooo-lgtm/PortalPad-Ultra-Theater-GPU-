# Per-App Size Display Setting

Add a **Per-App Size** collapsible card in **Settings → Display** (between **Display mode (beta)** and **Audio output**) so you can select apps from your phone and assign each a dedicated zoom percentage (`70%–100%`). When a configured app opens in PortalPad while Side Mode and Theater Seating are off, the external screen automatically scales to that app's saved size so clipped UI edges become visible—and automatically expands to **100%** whenever video or media plays in fullscreen inside that app.

## User Review & Critical Decisions

> [!IMPORTANT] All confirmed preferences from your answers are locked in below. Review the full flow and approve when ready to build.

- **Placement & Style**: Collapsible card titled **Per-App Size** positioned directly between **Display mode (beta)** and **Audio output** in Display Settings.
- **Mode Precedence**: Active **only when Side Mode and Theater Seating are both Off**; if either is turned on, that mode stays in control.
- **Zoom Range**: **`70%` to `100%`** in 1% steps for fine overscan edge adjustment.
- **Fullscreen Video Expansion**: **Always automatic (no extra toggle)**—expands to **`100%`** **only when video or media is playing in fullscreen** inside that app, then returns to the app's saved zoom once fullscreen playback ends or stops.
- **Default Zoom on Add**: Newly added apps start at **`92%`** so edge framing is immediately noticeable and ready to fine-tune.

---

## 1. Overview & Core Concept

- **What It Does**: Saves a persistent list of phone apps and their custom zoom percentages in PortalPad's settings store (automatically included in PortalPad JSON backups). Opening a configured app on the external display triggers its saved zoom immediately; opening a fullscreen video inside that app expands the display to `100%`; exiting fullscreen, closing the app, or switching to another app restores the appropriate size automatically.
- **Target Problem**: Fixes monitors, TVs, and glasses that crop outer edges or corner buttons of specific apps, without shrinking other apps or shrinking fullscreen video playback.

---

## 2. User Experience & Visual Design

### Step-by-Step User Flows
1. **Pick Apps & Set Zoom in Display Settings**:
   - Open **Settings → Display**, scroll between **Display mode (beta)** and **Audio output**, and expand **Per-App Size**.
   - Tap **Add app** to open an in-place searchable app picker dialog listing launchable phone apps (with app icons and names).
   - Apps already saved show an **Added** badge with their percentage; tapping an unadded app saves it at `92%` and closes the picker so its row appears right away.
   - Each saved app row shows the app icon, app name, live zoom badge (`e.g. 90%`), a **`70%–100%`** slider that updates the external display live if that app is currently open, and a remove button (`48dp+` touch target).
2. **Automatic App Zoom on External Display**:
   - When Side Mode and Theater Seating are Off and a configured app comes to the front (whether launched from the Dock, App Drawer, Search, or Desktop), the external viewport centers at that app's saved zoom (`70%–100%`).
   - Switching to an unconfigured app, minimizing all windows, or pressing Home to return to the wallpaper smoothly restores your global **Screen size**.
3. **Automatic 100% Fullscreen Video Expansion**:
   - While a configured app is open at its saved zoom (e.g., `90%`), entering fullscreen video playback with media actively playing (e.g., YouTube, Netflix, VLC, or browser video players) automatically expands the screen to **`100%`**.
   - Brief buffering or scrubbing will not cause size flicker, and exiting fullscreen or stopping playback restores the app's saved zoom (`90%`).

### Visual Polish
- Uses the exact `CollapsibleCard` visual language (`PhoneSurface`, `PhoneSurfaceElevated`, `PhoneAccent`, `PhonePrimary`, `20.dp` corner radius) of **Display mode (beta)** and **Audio output**.
- Displays a friendly empty state before any apps are added, plus a subtle status notice if Side Mode or Theater Seating is currently overriding Per-App Size.

---

## 3. Key Product Decisions & Trade-Offs

- **In-Settings Searchable App Picker Modal**:
  - *Chosen Approach*: Modal dialog inside Display Settings triggered by **Add app**.
  - *Why*: Lets you pick an app and adjust its `70%–100%` slider right away without navigating away from Display Settings.
- **Dual-Signal Fullscreen Media Check**:
  - *Chosen Approach*: Expands to `100%` only when **both** (1) the active app's window on the external display is in fullscreen/immersive state (hidden system bars, full-canvas player without desktop caption chrome, or active exit-fullscreen player controls) **and** (2) media/video is actively playing (active media session or active media audio stream), with short stabilization debounce across seeks.
  - *Why*: Avoids expanding non-video full-screen screens or paused menus, while working across both native video apps and in-browser video players without manual toggles.
- **Viewport-Level Scaling Across Both Display Pipelines**:
  - *Chosen Approach*: Resolves the active zoom scale in the unified projection transform pipeline (`Theater Mode > Side Mode > Fullscreen Playing Video (100%) > Per-App Saved Size (70–100%) > Global Screen Size`).
  - *Why*: Instantaneous transitions across both GL overlay and DRM-safe mirror projection without relaunching or restarting the running app.

---

## 4. Technical Architecture & Data Strategy *(Technical Reference)*

```
┌────────────────────────────────────────────────────────────────────────────┐
│                   Settings → Display → Per-App Size Card                   │
│  [Add App] ─▶ Searchable App Picker Modal ─▶ Saved App Rows (70%–100%)     │
└──────────────────────────────────┬─────────────────────────────────────────┘
                                   │ persists JSON map
                                   ▼
┌────────────────────────────────────────────────────────────────────────────┐
│                   Preferences Repository (DataStore + Backup)              │
│   perAppSizeConfig + global screenSizePct + sideModeConfig + theaterConfig │
└──────────────────────────────────┬─────────────────────────────────────────┘
                                   │ reactive Flows
                                   ▼
┌────────────────────────────────────────────────────────────────────────────┐
│            External Foreground & Fullscreen Media State Resolver           │
│  • activeExternalPackage ◄── Launch Hooks + Accessibility + WindowMonitor  │
│  • isFullscreenMediaPlaying ◄── External Window Fullscreen/Immersive Check │
│                                  + Active Media Session / Media Audio      │
└──────────────────────────────────┬─────────────────────────────────────────┘
                                   │
                                   ▼
┌────────────────────────────────────────────────────────────────────────────┐
│                    Display Projection & Transform Pipeline                 │
│  1. Theater Mode active?            ──▶ Apply Theater Room Framing         │
│  2. Side Mode enabled?              ──▶ Apply Side Mode Transform          │
│  3. Saved app + Fullscreen Playing? ──▶ Expand to 100% (1.0f centered)     │
│  4. Saved app active (normal UI)?   ──▶ Apply App Zoom (70%–100% centered) │
│  5. Otherwise                       ──▶ Apply Global Screen Size (50–100%) │
└────────────────────────────────────────────────────────────────────────────┘
```

- **Storage & Backup**: Stored as a serializable package-keyed map in DataStore preferences, ensuring automatic persistence across app restarts and inclusion in PortalPad's manual and scheduled backups.
- **Low-Overhead Monitoring**: Fullscreen-media evaluation only runs while an app with a saved Per-App Size rule is in the foreground in regular mode.
- **Testing & Verification**: Unit tests for model clamping (`70..100`), precedence resolution (`Theater > Side > Fullscreen Video 100% > Per-App Size > Global Size`), and Compose UI tests for adding, adjusting, and removing Per-App Size rules.
