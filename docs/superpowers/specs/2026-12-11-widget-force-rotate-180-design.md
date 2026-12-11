# Design Spec: 1×1 Widget Force Rotate 180° (Remove Full-Screen Mode)

**Date:** 2026-12-11  
**Author:** AI assistant (brainstorming + ui-styling + subagent-driven-development)  
**Status:** Draft — pending user approval

## 1. Problem Statement

The app currently forces landscape orientation automatically when Keyboard or Touchpad tabs are active (full-screen mode). The user wants:
- Full-screen mode **removed** from keyboard and mouse/touchpad tabs — they stay in the regular portrait tab layout always.
- A new **1×1 home screen widget** that manually forces the whole Android UI upside down (180° rotation, like the IR dongle auto-rotate behavior) and can be toggled off again.
- Widget styling: glassmorphism (dark translucent background, subtle accent border).
- Mouse trackpad height increased in portrait and full-screen touchpad modes (already done in v1.7.6, kept).

## 2. Scope

**In scope:**
- ViewModel: add `forceRotate180` boolean (persisted via AppStore), `toggleForceRotate180()`.
- MainActivity: when `forceRotate180` is true, set `SCREEN_ORIENTATION_REVERSE_PORTRAIT` regardless of which tab is active.
- Widget: new `AppWidgetProvider` (1×1) with a rotation icon; tapping toggles `forceRotate180`; visual state reflects on/off.
- Glassmorphism widget appearance: dark translucent background, subtle accent border.
- Remove `vm.isFullScreen`, `vm.toggleFullScreen()`, "Full screen" button, "Exit full screen" button from `MainActivity.kt`.
- Keyboard and Touchpad tabs remain in regular portrait layout (Scaffold + NavigationBar) always.
- Keep trackpad height increases from v1.7.6 (420.dp portrait, 450.dp full-screen + scroll).

**Out of scope:**
- Full-screen immersive keyboard/touchpad layout (deleted).
- Widget configuration activity beyond the initial toggle (widget works immediately on placement).
- Any changes to connection modes, IR, Bluetooth, Samsung/TCL clients.

## 3. Architecture & Components

### 3.1 ViewModel (`RemoteViewModel.kt`)

New state:
```kotlin
var forceRotate180 by mutableStateOf(false)  // persisted, private set
```
New method:
```kotlin
fun toggleForceRotate180() {
    forceRotate180 = !forceRotate180
    store.forceRotate180 = forceRotate180
}
```
Persistence: add `forceRotate180: Boolean` to `AppStore` (shared preferences), read on init.

Orientation logic in `MainActivity.kt`:
- When `vm.forceRotate180` is true → `SCREEN_ORIENTATION_REVERSE_PORTRAIT` (overrides everything).
- Else → existing logic (`SCREEN_ORIENTATION_REVERSE_PORTRAIT` only if `vm.rotateUi180` for IR dongle; else `SCREEN_ORIENTATION_UNSPECIFIED`).

### 3.2 Widget (`TvRemoteWidgetProvider.kt` + new `AppWidgetProviderInfo`)

- Existing `TvRemoteWidgetProvider` is a 1×1 config widget provider. We will either extend it or add a second provider dedicated to rotation toggle.
- Simplest: add a second `AppWidgetProviderInfo` resource (1×1) and a small provider class `RotationToggleWidgetProvider` that toggles `forceRotate180` via `RemoteViewModel` (requires Application context — use `AppWidgetManager`/`Context` to get application, or broadcast to a receiver that updates the store).
- Because Compose ViewModel isn't directly accessible from an AppWidgetProvider, the widget will:
  1. Read current state from `AppStore` directly (shared preferences) to show on/off visual.
  2. On tap: write toggled value to `AppStore` and send an implicit broadcast or use `AppWidgetManager.notifyAppWidgetViewDataChanged`.
  3. `MainActivity` observes `vm.forceRotate180` and applies orientation via `SideEffect`.

Simpler and robust: widget writes to `AppStore` (shared prefs); `MainActivity`'s `SideEffect` reads `vm.forceRotate180` which is loaded from store on ViewModel creation and exposed as mutable state.

### 3.3 Glassmorphism Widget Styling

Widget remote view:
- Background: dark translucent (`#1A1A2E` or `windowBackground` with alpha) — achieved via `RemoteViews` `setImageViewResource` with a 9-patch or color drawable, plus `setViewPadding`.
- Icon: rotation symbol (↻ or custom arrow) in accent teal when ON, dim gray when OFF.
- Border: subtle 1dp accent color ring around the widget cell.

### 3.4 Removal of Full-Screen Mode

Delete from `MainActivity.kt`:
- `vm.isFullScreen` reference
- `vm.toggleFullScreen()` calls
- "Full screen" TextButton row in top bar
- "Exit full screen" TextButton in immersive Box
- The `isFullScreen` conditional branch entirely

Keyboard (tab 3) and Touchpad (tab 2) always render inside the Scaffold tab layout (portrait).

## 4. Data Flow

1. User places 1×1 widget on home screen.
2. Widget reads `AppStore.forceRotate180` → shows accent icon if ON, dim if OFF.
3. User taps widget → `AppStore.forceRotate180` toggled → `notifyAppWidgetViewDataChanged` refreshes icon.
4. App is in foreground: `MainActivity` SideEffect detects `vm.forceRotate180` change → `requestedOrientation = SCREEN_ORIENTATION_REVERSE_PORTRAIT`. Whole UI flips upside down immediately.
5. User taps widget again → orientation returns to `UNSPECIFIED` (device rotates naturally).
6. App in background: `forceRotate180` persists in shared prefs; Android system honors the requested orientation while app is visible; when app is backgrounded, orientation reverts to system default (standard Android behavior — requestedOrientation only applies while activity is visible).

## 5. Error Handling

- Widget tap when store write fails: silently ignore (widget state may desync until next refresh; acceptable for a toggle).
- Orientation change while dialog open: dialog rotates with the activity (standard Android behavior).
- `LocalRotateUi180` composition local: keep for the IR dongle pairing dialog 180° flip; now independent of `forceRotate180`.

## 6. Testing

**Unit tests (existing patterns):**
- `RemoteViewModelTest`: add test for `toggleForceRotate180()` flipping state and persisting to store.
- `AppStoreTest`: verify `forceRotate180` round-trips through shared preferences.

**Instrumented (manual on device):**
- Place widget → icon dim (OFF).
- Tap widget → icon accent (ON), app flips upside down immediately.
- Tap widget again → icon dim, app returns to normal.
- Navigate to Keyboard/Touchpad tabs — both stay in portrait tab layout; no full-screen button.
- Kill and restart app → `forceRotate180` state restored on relaunch.

## 7. Files Changed

| File | Change |
|------|--------|
| `RemoteViewModel.kt` | Add `forceRotate180` state + `toggleForceRotate180()` |
| `AppStore.kt` | Add `forceRotate180` field + save/load |
| `MainActivity.kt` | Orientation logic uses `forceRotate180`; remove full-screen mode |
| `TvRemoteWidgetProvider.kt` / new provider | 1×1 rotation toggle widget |
| `res/xml/widget_info.xml` (new) | AppWidgetProviderInfo 1×1 |
| `res/drawable/` (new) | Widget icon assets (on/off) |
| `AndroidManifest.xml` | Register new widget provider |

---

**Scope check:** Single focused feature (widget rotation toggle + full-screen removal). No decomposition needed.  
**Ambiguity check:** Widget state read from AppStore directly (no ViewModel in widget process) — explicit. Orientation applies only while activity visible — standard Android, explicit.

Please review this spec. If it looks correct, I'll commit it and we move to the implementation plan.