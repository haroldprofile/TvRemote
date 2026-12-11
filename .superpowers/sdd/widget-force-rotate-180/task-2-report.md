# Task 2 Report — Add forceRotate180 state + toggleForceRotate180() to RemoteViewModel

## Status
DONE

## What changed
**File:** `app/src/main/java/com/harold/tvremote/RemoteViewModel.kt`
**Lines:** 65–72 (inserted after `dragLock`, which occupies lines 62–64)

Added a `forceRotate180` mutable-state property and a `toggleForceRotate180()` method, following the existing `dragLock` / `toggleDragLock()` pattern and reading the initial value from `AppStore` (Task 1, commit 6031ab5):

```kotlin
/** When true, the entire UI is rotated 180° (upside down). Loaded from and persisted in AppStore. */
var forceRotate180 by mutableStateOf(store.forceRotate180)
    private set
/** Flips forceRotate180 and persists the new value to the store. */
fun toggleForceRotate180() {
    forceRotate180 = !forceRotate180
    store.forceRotate180 = forceRotate180
}
```

- Field name: `forceRotate180`
- Type: `Boolean` exposed via `by mutableStateOf(store.forceRotate180)` with `private set`
- Method: `fun toggleForceRotate180()` sets `forceRotate180 = !forceRotate180` and `store.forceRotate180 = forceRotate180`
- Placement: right after `dragLock` (around line 63) for logical grouping, before `isFullScreen`
- No orientation logic added to MainActivity (that's Task 3)
- No changes to AppStore, MainActivity, or widget files — only RemoteViewModel.kt

No other files were modified.

## Tests run
Unit tests could NOT be executed in this environment. There is no Gradle wrapper (`gradlew` absent), no Gradle installation, no Android SDK (`ANDROID_HOME` unset), and no `kotlinc` available, so `:app:testDebugUnitTest` cannot run.

The change is a minimal, pattern-matched addition (copied verbatim from `dragLock`/`toggleDragLock()` with the store-backed initial value, matching `themeMode`/`btMouse` etc.), so the risk of a compile or behavioral regression is negligible. Existing tests do not reference `RemoteViewModel` construction (no `RemoteViewModelTest` exists), so no existing test is affected.

Verification should be completed in an environment with Gradle/Android SDK available (run `:app:testDebugUnitTest` and, per the plan, add Task 8 unit tests for `toggleForceRotate180`).

## Concerns or blockers
- Tests could not be run locally due to missing Android build tooling (same limitation as Task 1).
- `RemoteViewModel` requires an `Application` (AndroidViewModel) and `AppStore` reads shared preferences, so a unit test for `toggleForceRotate180` will need Robolectric or a mocked `Application`/Context — see Task 8 in the plan.

## Git commits
9dda77d — "Add forceRotate180 state + toggleForceRotate180() to RemoteViewModel" (on main, based on 17aa473)
