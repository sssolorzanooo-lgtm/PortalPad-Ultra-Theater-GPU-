# In-App Controls Preview & Live 16:9 External Display Canvas

Enable full offline testing of both the **Touchpad / Air Mouse / Remote** surface (launched directly from the **Controls** tab) and the **External Display customization pages** (**Dock**, **Top Bar**, **Folder Window**, and **Widget Overlay**) using a pinned live 16:9 simulated desktop canvas with an interactive full-screen expand mode.

---

## User Review & Critical Decisions

> [!IMPORTANT] All core workflow and preview content choices were confirmed during clarification. Review the architectural summary below and approve to begin implementation.

- **Confirmed Decision 1 — Controls Tab Preview Entry**: Add a dedicated **Preview Touchpad / Air Mouse / Remote** action inside the **Controls** tab (grouped with the Home & Back button customization area) that launches the live control interface in an offline Preview Mode—bypassing external-display and Shizuku/Root readiness gates.
- **Confirmed Decision 2 — Pinned 16:9 Preview + Interactive Expand**: Each of the four external display customization pages (**Dock**, **Top Bar**, **Folder Window**, and **Widget Overlay**) pins a compact live 16:9 simulated external display canvas above its scrollable settings, complete with an **Expand** control to open an interactive full-screen landscape preview.
- **Confirmed Decision 3 — Real Wallpaper, Real Dock/Folders & Simulated Cursor**: Both Preview Mode and the expanded 16:9 canvas reflect the user's actual wallpaper, real dock items/folders, and live customization preferences, paired with an interactive simulated cursor dot (no fake placeholder apps or mock system bars needed).

---

## 1. Overview & Core Concept

- **What It Does**:
  1. **Offline Controls Preview**: Allows opening the full Touchpad, Air Mouse, and Remote interface directly from the **Controls** tab on the phone, rendering an interactive **Simulated Cursor Bar** at the top of the screen so taps, cursor drags, scroll bars, Home/Back assignments, and button toggles produce visible pointer feedback without hardware connected.
  2. **Pinned Live 16:9 External Display Preview**: Replaces the static `"Connect your external display to preview..."` hint on customization screens with a live, auto-updating 16:9 miniature desktop canvas rendering the user's actual wallpaper backdrop and real configured chrome (Dock, Top Bar + reveal zone highlight, Folder Window popup, or Widget Overlay layer).
  3. **Interactive Expanded Desktop Preview**: Tapping the expand button on any 16:9 preview opens a full-screen interactive simulated desktop where users can tap/hover dock items, open folders, toggle notification/quick-settings popups, inspect fade animations, and test top-bar/widget layouts.
- **Target Audience / Persona**: PortalPad Ultra users configuring or testing their layout, button visibility, scroll regions, dock styling, and window chrome on their phone before plugging in AR glasses or an external monitor.
- **Key Value**: Eliminates the trial-and-error loop of plugging in glasses just to check slider tweaks, spacing, animations, or touchpad button layouts.

---

## 2. User Experience & Visual Design

### Key User Flows

1. **Testing Touchpad / Air Mouse / Remote from Controls Tab**:
   - User opens **Controls** tab → sees the **Preview Touchpad / Air Mouse / Remote** action card/button directly below **Home & Back buttons**.
   - Tapping it opens the control surface in **Preview Mode** (a subtle `Preview Mode — Simulated Cursor` pill replaces the missing external-display banner, alongside an unobtrusive mini 16:9 cursor-tracking viewport at the top showing the live amber cursor dot moving over the user's wallpaper and real dock).
   - User can switch freely between **Air Mouse**, **Trackpad**, and **Remote** tabs, test **Left/Right Click** visibility, expanded scroll/touchpad area, Home/Back button taps (with toast feedback showing the assigned action), and exit cleanly with Back.

2. **Live 16:9 Preview on Customization Pages**:
   - User opens **Dock Customization**, **Top Bar Customization**, **Folder Window Customization**, or **Widget Overlay** under the Workspace tab.
   - At the top of each page sits a **pinned 16:9 Simulated Display card** (stays anchored while settings scroll underneath, with a collapse toggle if extra vertical room is desired on small screens).
   - Adjusting any slider, toggle, color picker, or gradient immediately updates the pinned preview:
     - **Dock Customization**: Renders the real dock along its configured edge (Bottom/Top/Left/Right), width, padding, style gradient, badge, and icons over the active wallpaper.
     - **Top Bar Customization**: Renders the real top window bar chrome plus the translucent reveal-zone highlight band scaled accurately inside the 16:9 frame.
     - **Folder Window Customization**: Renders the first configured dock folder open on the canvas (or a clear inline prompt to add/create a folder if none exists) with live column count, row scroll limit, icon/label sizing, and background gradient.
     - **Widget Overlay**: Renders the scrim gradient and positioned grid slots matching the user's configured overlay widgets.
   - Tapping the **Expand** icon on the 16:9 preview card opens a **Full-Screen Interactive Preview** dialog/surface (landscape-friendly or responsive fit) where users can click Dock apps/folders, trigger folder/popup fade animations, click the notification bell / quick settings, and move a simulated cursor over elements.

### Visual Identity & Theme

- **Aesthetic Direction**: High-contrast dark obsidian control deck consistent with PortalPad Ultra's phone theme (`PhoneBackground` `#0E0E12`, `PhoneSurface` `#16161B`, `PhoneSurfaceElevated` `#282832`) framing a crisp simulated glasses viewport with neutral `Ab*` overlay chrome and warm amber (`#FFB547`) cursor highlights.
- **Typography & Hierarchy**: Bold section headers matching existing customization sub-pages, compact uppercase `PREVIEW (16:9)` micro-badges, and crisp status chips (`Preview Mode • No Display Connected`) with `sp` scaling.
- **Component Styling & Layout**:
  - Pinned 16:9 preview frame uses a `16f / 9f` aspect-ratio `Box` with a subtle `1.dp` border (`PhonePrimaryDim`), rounded `14.dp` corners, authentic wallpaper rendering, and density-scaled inner viewport (`1920x1080` virtual coordinate space scaled cleanly to fit the card width) so proportions match the glasses 1:1.
  - Interactive touch targets (`Expand`, `Collapse`, `Reset Cursor`, `Close Preview`) respect the `48.dp` minimum touch-target size and provide Material ripple feedback.
- **Interactive Feedback & Motion**:
  - Smooth `160ms` fade/scale reveal when opening folders or popups inside the interactive preview, matching the unified dock animation timing.
  - Simulated cursor dot smoothly tracks pointer/touchpad deltas and pulses briefly on Left/Right Click or tap-to-click.

---

## 3. Key Product Decisions & Trade-Offs

- **Decision 1 — Scaled 1920×1080 Virtual Coordinate Compose Canvas vs. Android VirtualDisplay + System Overlays**
  - *Chosen Approach*: Render an in-app Jetpack Compose 16:9 simulated desktop canvas backed by a `1920×1080` virtual density scale factor (`LocalDensity` / layout scaling) reusing the actual `DockBar`, wallpaper renderer, and style models.
  - *Why*: Works instantaneously with zero permissions (no `SYSTEM_ALERT_WINDOW`, Shizuku, or Root needed), supports live real-time slider scrubbing without window recreation flicker, and avoids OS-level `TYPE_ACCESSIBILITY_OVERLAY` constraints on phone screens.
  - *Alternatives Considered*: Spawning a hidden Android `VirtualDisplay` mirrored into a `SurfaceView`; rejected because it requires elevated privilege/overlay permissions and introduces async attach latency while dragging customization sliders.

- **Decision 2 — Preview-Mode Flag in Controls Launch vs. Bypassing Display Checks Everywhere**
  - *Chosen Approach*: Pass an explicit `EXTRA_PREVIEW_MODE` flag when launching from the Controls tab, keeping the Start tab's real-session safety gates intact while unlocking offline UI/gesture testing on demand.
  - *Why*: Prevents accidental offline launches during normal glasses workflows while giving the Controls tab one-tap access to a full-featured sandbox with an on-screen simulated cursor viewport.

- **Decision 3 — Real Preferences & Assets Over Dummy Fixtures**
  - *Chosen Approach*: Bind every preview canvas directly to `PreferencesRepository` flows (wallpaper, dock items/folders, top bar config, folder window config, widget overlay config, touchpad/click settings).
  - *Why*: Every visual tweak, app icon, folder name, and toggle tested in preview reflects the exact configuration that will appear when the external display is connected.

---

## 4. Technical Architecture & Data Strategy *(Technical Reference)*

```
┌──────────────────────────────────────────────────────────────────────┐
│                       PreferencesRepository                          │
│  wallpaper · dockConfig · topBarConfig · folderWindowConfig · etc.   │
└──────────────┬──────────────────────────────────┬────────────────────┘
               │                                  │
               ▼                                  ▼
┌──────────────────────────────┐   ┌───────────────────────────────────┐
│   Customization Sub-Pages    │   │           Controls Tab            │
│ (Dock / TopBar / Folder /    │   │  "Preview Touchpad / Air Mouse /  │
│  Widget Overlay Pages)       │   │   Remote" Card Button             │
├──────────────────────────────┤   └──────────────┬────────────────────┘
│ Pinned 16:9 Preview Header   │                  │ launches with
│ ┌──────────────────────────┐ │                  │ EXTRA_PREVIEW_MODE=true
│ │ SimulatedDesktopCanvas   │ │                  ▼
│ │ (1920x1080 scaled 16:9)  │ │   ┌───────────────────────────────────┐
│ │ • Active Wallpaper       │ │   │        TrackpadActivity           │
│ │ • DockBar / FolderPopup  │ │   │         (Preview Mode)            │
│ │ • TopWindowBar + Zone    │ │   ├───────────────────────────────────┤
│ │ • Widget Layer Slots     │ │   │ • Top Mini 16:9 Simulated Screen  │
│ └───────────┬──────────────┘ │   │   + Live Amber Simulated Cursor   │
│             │ Tap Expand     │   │ • Full Trackpad / Air Mouse /     │
│             ▼                │   │   Remote Tabs & Click Buttons     │
│ ┌──────────────────────────┐ │   │ • Local Simulated Cursor State    │
│ │ Interactive Fullscreen   │ │   │   (absorbs deltas/clicks/scroll)  │
│ │ Preview Modal            │ │   └───────────────────────────────────┘
│ │ • Clickable Dock/Folders │ │
│ │ • Hover / Popup Preview  │ │
│ └──────────────────────────┘ │
└──────────────────────────────┘
```

### Data Model & State

- **Preferences Binding**: All preview surfaces observe existing `StateFlow` / `Flow` streams (`wallpaper`, `dockConfig`, `topBarConfig`, `folderWindowConfig`, `widgetOverlayConfig`, `showClickButtons`, `edgeScroll`, `homeAction`, `backAction`) so edits reflect immediately without separate preview state stores.
- **Simulated Preview State (`PreviewCursorState`)**: Transient UI state holding normalized cursor `(x, y)` coordinates in `[0f..1f]`, active hover target, simulated click pulse feedback, and current action toast string (e.g., `"Left click"`, `"Home → Wallpaper"`, `"Back → System Back"`) when no physical display is connected.
- **Canvas Modes (`DesktopPreviewFocus`)**: Parameterizes which layer the `SimulatedDesktopCanvas` emphasizes per page (`DOCK`, `TOP_BAR`, `FOLDER_WINDOW`, `WIDGET_OVERLAY`, or `FULL_INTERACTIVE`) while keeping the shared wallpaper and dock baseline consistent.

### Interactive Component & State Mapping

- **Simulated Desktop Canvas**: Computes scale factor `containerWidthPx / 1920f` and composes the virtual `1920×1080` layout inside a clipped `16:9` box so padding, corner radii, icon proportions, and font sizes match physical external displays.
- **Dock & Folder Reuse**: Uses the real `DockBar` composable (and folder popup composable) wired to preview-safe callbacks in non-interactive mode and live popup/hover state in interactive expanded mode—suppressing hardware-only operations (like `am start` launches) with crisp inline toast feedback.
- **Top Window Bar & Zone Preview**: Uses a lightweight Compose equivalent of the View-based top window bar chrome (mirroring its `TopBarStyle` gradient, width percentage, left/center/right alignment, scaled button density, and translucent reveal-zone highlight overlay) so live slider drags update at 60fps.
- **Widget Overlay Preview**: Renders the configured scrim background and grid cell layout using the user's real `OverlayWidget` entries (showing app widget label/size placeholders where live `AppWidgetHostView` bindings require an active system host).
- **Controls Preview Mode**: When `TrackpadActivity` opens with `EXTRA_PREVIEW_MODE = true` (or when launched in preview without an external display), touchpad drag deltas, Air Mouse tilt/motion, scroll bar gestures, click buttons, and Home/Back taps drive the simulated cursor and display non-blocking feedback inside the top mini 16:9 viewport instead of requiring `InputInjector` display injection.
