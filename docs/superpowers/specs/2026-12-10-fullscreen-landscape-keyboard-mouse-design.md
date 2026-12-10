# Design: Full-Screen Landscape Keyboard & Mouse (v1.7.0)

## Overview
Transform the PC Remote Keyboard and Touchpad tabs into full-screen, landscape-oriented virtual keyboard and precision virtual mouse experiences. When either tab is active, the app forces landscape orientation, hides the system status bar and bottom Navigation bar, and presents a large, immersive control surface.

## Key Decisions (user-approved)
1. **Force landscape** when Keyboard or Touchpad tab is active; revert to unspecified when leaving.
2. **Full immersion**: hide status bar + bottom Navigation bar while in keyboard/touchpad tabs.
3. **Fn key = layer toggle**: tapping Fn switches to a secondary key layer (F-keys, media keys, etc.).
4. **Single Activity, Compose full-screen mode**: no new Activities; KeyboardTab/TouchpadTab render full-screen Composables when active, sharing RemoteViewModel.
5. **Version bump to v1.7.0**.

## Feature Details

### A. Orientation Handling
- `MainActivity` SideEffect sets `requestedOrientation = SCREEN_ORIENTATION_LANDSCAPE` when active tab is Keyboard (index 3) or Touchpad (index 2).
- Reverts to `SCREEN_ORIENTATION_UNSPECIFIED` for all other tabs.
- Manifest already declares `configChanges="orientation|screenSize|screenLayout|smallestScreenSize"` so no activity restart occurs on rotation.

### B. System UI Visibility
- When full-screen keyboard/touchpad is active: `WindowInsetsController.hide(WindowInsets.Type.statusBars())` and `hide(WindowInsets.Type.systemBars())`.
- When leaving: `show()` both.
- Bottom `NavigationBar` is not rendered inside full-screen keyboard/touchpad Composables.

### C. Keyboard — Full-Screen Landscape QWERTY
Landscape layout, keys sized for thumb reach:
- Row 1: `~ 1 2 3 4 5 6 7 8 9 0 - = ⌫`
- Row 2: `⇥ Q W E R T Y U I O P [ ] \`
- Row 3: `A S D F G H J K L ; ' ↵`
- Row 4: `Fn Ctrl Win Alt ␣` (Space wide, centered)
- Navigation cluster: `Esc` `Tab` `Del` `Enter` `↑` `← ↓ →`
- **Fn layer toggle**: tap Fn to enter function/media layer (letter row → F1–F12, number row → media/volume/brightness, etc.); tap again to return.
- **Modifier latches**: Shift/Ctrl/Alt/Win stay held until toggled off or "Release All" tapped.
- **Productivity shortcuts grid**: Ctrl+C/V/X/S/Z/A/F, Alt+Tab, Win+D/L/E/R, Win+Shift+S, PgUp/PgDn, Esc.

### D. Touchpad — Full-Screen Landscape Trackpad
- Large central trackpad occupying most of the screen.
- **DPI sensitivity slider** (0.5×–3.0×) applied to cursor deltas.
- **Drag Lock toggle**: holds left mouse button while user drags across the pad; releases on tap.
- **3-button row**: Left click / Middle / Right click.
- **Scroll buttons**: Scroll ▲ / Scroll ▼; plus 2-finger gesture scroll.
- Status hint text describing gestures.

### E. State Management (RemoteViewModel additions)
- `isFullScreen: Boolean` — true when Keyboard/Touchpad tab active.
- `fnLayer: Boolean` — Fn function layer active.
- Existing `activeModifierBits`, `dpi`, `dragLock` carried over.
- `sendChar(c: Char)` and `sendKeyWithModifiers(key: PcKey)` respect `activeModifierBits` and `fnLayer`.

### F. Version
- `app/build.gradle.kts`: default `versionName = "1.7.0"`, `versionCode = 7`.

## What Stays the Same
- Existing portrait compact keyboard/touchpad (within Scaffold) remains available for non-full-screen contexts? — No: Keyboard and Touchpad tabs are now always full-screen landscape when active. Remote, Devices, and Settings tabs remain portrait.
- Bluetooth HID controller, mouse reports, char-to-usage mapping unchanged.

## Testing
- `./gradlew test` must pass.
- Manual verification: rotate device, enter Keyboard tab → landscape forced, full-screen QWERTY visible, Fn layer toggles, DPI slider adjusts cursor speed, Drag Lock works.
