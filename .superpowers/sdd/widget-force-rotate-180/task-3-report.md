# Task 3 Report — Update MainActivity orientation logic + remove full-screen mode

## Status
DONE

## What changed
**File:** `app/src/main/java/com/harold/tvremote/MainActivity.kt`

Only `MainActivity.kt` was modified. `RemoteViewModel.kt`, `AppStore.kt`, `TouchpadTab.kt`, `KeyboardTab.kt`, widget files, and `AndroidManifest.xml` were NOT touched (per constraints).

1. **Removed full-screen mode variables** (previously lines 124-125):
   - Deleted `val isKbOrTouchpad = tab == 2 || tab == 3`
   - Deleted `val isFullScreen = vm.isFullScreen && isKbOrTouchpad`

2. **Updated orientation SideEffect** (previously lines 127-146):
   - `vm.forceRotate180` added as the highest-priority orientation: when true → `SCREEN_ORIENTATION_REVERSE_PORTRAIT`
   - Then `vm.rotateUi180` → `SCREEN_ORIENTATION_REVERSE_PORTRAIT`, else → `SCREEN_ORIENTATION_UNSPECIFIED`
   - Removed the `if (isFullScreen)` system bars hide/show block — system bars are ALWAYS shown now
   - New orientation logic:
     ```kotlin
     val targetOrientation = when {
         vm.forceRotate180 -> ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT
         vm.rotateUi180 -> ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT
         else -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
     }
     ```
   - System bars: always `controller.show(WindowInsetsCompat.Type.statusBars())` and `controller.show(WindowInsetsCompat.Type.systemBars())`

3. **Removed the full-screen immersive Box branch** (previously lines 149-178):
   - Deleted the entire `if (isFullScreen) { ... }` block (including the "Exit full screen" `TextButton`, `TouchpadTabFullScreen`, `KeyboardTabFullScreen` references)
   - Kept only the `else` branch (the Scaffold-based tab layout) as the single unconditional branch

4. **Removed "Full screen" button from top bar** (previously lines 207-222):
   - Deleted the `if (isKbOrTouchpad) { ... }` block containing the "Full screen" `TextButton`
   - Kept `StatusBar(vm)` and the notice box

Result: `KeyboardTab(vm)` (tab 3) and `TouchpadTab(vm)` (tab 2) always render inside the regular Scaffold tab layout (portrait). No full-screen mode, no "Full screen" button, no "Exit full screen" button. The `TvRemoteApp` function now consists of a single `CompositionLocalProvider`/`Scaffold` block (extra closing brace removed to keep braces balanced). All remaining references to `isKbOrTouchpad`, `isFullScreen`, `toggleFullScreen`, `TouchpadTabFullScreen`, `KeyboardTabFullScreen` were removed — verified with grep (no matches remain).

## Tests run
`BUILD SUCCESSFUL` for both tasks in this environment (JAVA_HOME = Android Studio jbr, ANDROID_HOME = user AppData Android SDK, Gradle 8.7 from user .gradle wrapper dists, `--offline`):

- `:app:compileDebugKotlin` → `BUILD SUCCESSFUL in 1m 59s`
  - Only pre-existing warnings in `KeyboardTab.kt` and `TouchpadTabFullScreen.kt` (files not touched in this task).
- `:app:testDebugUnitTest` → `BUILD SUCCESSFUL in 1m 14s`
  - All unit tests pass (23 actionable tasks; compile/test tasks executed).

No test files were added for Task 3 itself (Task 3 adds no new functions; tests for `toggleForceRotate180`/AppStore persistence are Tasks 8 and 9).

## Concerns or blockers
None. All four required edits applied cleanly, the code compiles, and all existing unit tests pass.

## Git commits
Working on `main` at base commit `53fcdf6` (HEAD). No commit made yet in this report — to be committed after report is written.
