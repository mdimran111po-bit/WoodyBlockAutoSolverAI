# Woody Block Auto Solver AI

A Kotlin + Jetpack Compose Android project with:
- Dark control-panel UI and live status.
- Android MediaProjection foreground service (explicit system consent).
- Android AccessibilityService with gesture dispatch (user must explicitly enable it).
- A bounded beam-search puzzle solver supporting 10×10 boards, arbitrary piece shapes, and row/column clears.
- Manual piece-shape input and board preview.

## Build
Open this folder in Android Studio (Giraffe or newer) with JDK 17 and Android SDK 35 installed, then Sync and Build > Build APK(s). Or run `gradle :app:assembleDebug` with Gradle 8.9+ installed. Output: `app/build/outputs/apk/debug/app-debug.apk`.

## Important functional limitations
This is a real Android project, not an APK. This execution environment has no Android SDK, adb, or Gradle installation, so a compiled APK cannot be produced here.

Woody Block Color Blast can change layout, board size, colors, animations, and tray positions between versions/devices. MediaProjection capture is implemented, but this release deliberately does **not** claim reliable automatic recognition of that game's board or pieces: a robust recognizer needs device/game-specific calibration and image samples. The board model currently starts empty; pieces can be entered in Setup. Likewise, auto gestures are disabled until `SolverState.calibration` is populated with measured board/tray coordinates. This avoids sending unsafe guessed taps to another app.

To complete device-specific automation, implement a calibration flow that records board top-left, cell size, tray centers, then add image segmentation for the exact game build. Re-scan and solve after each placement because clears change the board. The solver currently searches up to three pieces (the typical tray size) and returns a high-scoring sequence, not a guarantee of globally optimal future-game score.

## Permissions and safety
Screen capture is started only after Android's MediaProjection consent dialog. Gesture automation requires the user to enable this app in Android Accessibility settings. No security restrictions are bypassed. The accessibility service does not inspect window contents.
