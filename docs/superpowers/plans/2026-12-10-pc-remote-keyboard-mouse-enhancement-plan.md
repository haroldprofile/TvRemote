# Implementation Plan - PC Remote Keyboard & Mouse Enhancements (v1.6.0)

Enhance the keyboard tab with full QWERTY layout, functional modifier holding, and shortcuts grid, and enhance the touchpad tab with DPI adjustment slider and drag lock.

## User Review Required
> Please review the design spec in `docs/superpowers/specs/2026-12-10-pc-remote-keyboard-mouse-enhancement-design.md`.

- [ ] Task 1: Update `HidKeyMap.kt` to support all standard QWERTY character keys, function keys (`F1-F12`), and additional modifier actions.
- [ ] Task 2: Enhance `BluetoothHidController.kt` and `RemoteViewModel.kt` to support holding modifier states and sending key combinations.
- [ ] Task 3: Update `KeyboardTab.kt` with a full virtual QWERTY keyboard view, sticky modifier toggles (`Shift`, `Ctrl`, `Alt`, `Win`), function keys row, and productivity shortcuts grid.
- [ ] Task 4: Update `TouchpadTab.kt` and `RemoteViewModel.kt` to add DPI sensitivity adjustment slider (`0.5x - 3.0x`) and Drag Lock button.
- [ ] Task 5: Run tests, verify build (`gradlew test`), version bump to v1.6.0, and push git tags & commits.
