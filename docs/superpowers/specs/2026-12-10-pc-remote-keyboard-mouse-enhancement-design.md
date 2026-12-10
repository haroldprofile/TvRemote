# Design: PC Remote Keyboard & Mouse Enhancement (v1.6.0)

## Overview
Enhance the PC Remote Keyboard and Mouse interface in `TvRemote` (Android Jetpack Compose app) to act as a fully-featured virtual keyboard and precision virtual mouse.

## Key Features & Enhancements

1. **Virtual Keyboard (`KeyboardTab.kt`)**:
   - **Full Functional Layout**: Standard QWERTY rows (Numbers `1-0`, rows `Q-P`, `A-L`, `Z-M`), plus Function keys (`F1-F12`), Arrow keys, and Navigation cluster.
   - **Modifier Key Holding**: Latching / toggleable modifier keys (`Shift`, `Ctrl`, `Alt`, `Win / Meta`) that stay held down for subsequent keystrokes or combinations.
   - **Keyboard Shortcuts Grid**: Quick access panel for common PC shortcuts (`Ctrl+C`, `Ctrl+V`, `Ctrl+X`, `Ctrl+A`, `Ctrl+Z`, `Ctrl+F`, `Win+D`, `Alt+Tab`, etc.).

2. **Virtual Mouse & Trackpad (`TouchpadTab.kt` & `BluetoothHidController.kt`)**:
   - **DPI Adjustment**: Sensitivity multiplier slider (`0.5x` to `3.0x`) applied to cursor delta movements (`moveCursor(dx * dpi, dy * dpi)`).
   - **Drag & Drop / Drag Lock**: A dedicated "Drag Lock" toggle button that keeps the Left Mouse Button held down while dragging across the pad, releasing on tap.
   - **Precision Scroll Wheel & Gestures**: Smooth 2-finger scroll, explicit scroll buttons, and 3-button click area (Left, Middle, Right).

3. **Version Bump & Git Operations**:
   - Update version in build/gradle files if necessary.
   - Commit changes, tag `v1.6.0`, and push `origin main` and `origin v1.6.0`.
