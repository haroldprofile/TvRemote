# Implementation Plan - Full-Screen Landscape Keyboard & Mouse (v1.7.0)

Enhance KeyboardTab and TouchpadTab to be full-screen landscape experiences with Fn layer toggle, DPI slider, drag lock, and system UI hiding.

## User Review Required
> Spec approved in `docs/superpowers/specs/2026-12-10-fullscreen-landscape-keyboard-mouse-design.md`.

- [ ] Task 1: Add ViewModel state (`isFullScreen`, `fnLayer`) and update `dpi`/`dragLock` visibility.
- [ ] Task 2: Update `MainActivity.kt`/`TvRemoteApp` to force landscape orientation when Keyboard/Touchpad tab active; hide system UI (status + nav bars) in full-screen mode.
- [ ] Task 3: Rewrite `KeyboardTab.kt` as full-screen landscape QWERTY with Fn layer toggle, modifier latches, F1-F12, navigation cluster, productivity shortcuts grid.
- [ ] Task 4: Rewrite `TouchpadTab.kt` as full-screen landscape trackpad with DPI slider, drag lock, 3-button row, scroll controls.
- [ ] Task 5: Bump version to v1.7.0 in `app/build.gradle.kts`.
- [ ] Task 6: Run tests/build, commit, tag v1.7.0, push origin main and origin v1.7.0.
