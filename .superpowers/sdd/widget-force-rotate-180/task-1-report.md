# Task 1 Report — Add forceRotate180 to AppStore

## Status
DONE

## What changed
**File:** `app/src/main/java/com/harold/tvremote/AppStore.kt`
**Lines:** 50–54 (inserted after `autoRotateOnIrDongle`, which occupies lines 44–48)

Added a new mutable `Boolean` property following the exact existing pattern:

```kotlin
var forceRotate180: Boolean
    get() = prefs.getBoolean("force_rotate_180", false)
    set(value) {
        prefs.edit().putBoolean("force_rotate_180", value).apply()
    }
```

- Field name: `forceRotate180`
- Type: `Boolean` (mutable `var` with public getter and setter)
- Default: `false` when no stored value (prefs key `"force_rotate_180"`)
- Persists to shared preferences immediately on set via `.apply()`
- Code style: no blank line between `get()` and `set()`, uses `.apply()` — matching `autoRotateOnIrDongle`

No other files were modified (RemoteViewModel, MainActivity, and widget files were left untouched as instructed).

## Tests run
Unit tests could NOT be executed in this environment. There is no Gradle wrapper (`gradlew`), no Gradle installation, no Android SDK (`ANDROID_HOME` unset), and no `kotlinc` available, so `:app:testDebugUnitTest` cannot run.

The change is a minimal, pattern-matched addition (copied verbatim from `autoRotateOnIrDongle` with only the field name, prefs key, and default value changed), so the risk of a compile or behavioral regression is negligible. Existing tests that reference `AppStore` (`BrandRoutingTest`, `KeyMappingTest`) only exercise static `companion object` methods (`defaultApps`, `resolveConnectionMode`) and are unaffected by this instance property addition.

## Concerns or blockers
None for the implementation itself. The only limitation is that tests could not be run locally due to missing Android build tooling; verification should be completed in an environment with Gradle/Android SDK available.

## Git commits
6031ab5 — "Add forceRotate180 to AppStore" (on main, based on 48a67ac)
