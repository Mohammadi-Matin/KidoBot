# Kido AutoPlay — Android source starter

This is a Kotlin starter project for a **local, visual auto-player prototype**. It captures the current screen using Android's AccessibilityService screenshot API (Android 11 / API 30+) and sends a tap to the safe side when a simple brown-branch detector finds a branch.

## Important limitations

- This is source code, not a compiled APK. It has not been built or tested on your specific phone.
- Branch detection is heuristic. The scan area, brown-color test, and tap coordinates need calibration from a screenshot of the exact Telegram game build and device resolution.
- It deliberately does nothing when detection is uncertain.
- The service only acts while the foreground package is the standard Telegram Android package `org.telegram.messenger`.
- Accessibility services are intended for accessibility assistance. This is a personal experimental prototype; do not publish it as an accessibility app or use it to mislead users.
- GAMEE says detected cheating can lead to a permanent ban. Do not use automation in leaderboards, reward campaigns, or prize competitions.

## Build

1. In Android Studio, create a new **Empty Views Activity** project using Kotlin, package `com.example.kidoautoplay`, minimum SDK 30, and JDK 17.
2. Install Android SDK Platform 35.
3. Copy this project’s `app/src/main` folder into the new project’s `app/src/main` folder, replacing the generated files.
4. Replace the new project’s `app/build.gradle.kts` with the one in this folder, then sync Gradle.
5. Build the `app` debug APK and install it on an Android 11+ device.
6. Open **Kido AutoPlay** → tap **Open Accessibility settings** → enable **Kido AutoPlay control**.
7. Return to the app and tap **Start Auto-play**.
8. Open the Karate Kido game in Telegram. Use **Stop Auto-play** to stop it.

## Calibration

The key values are in `BranchDetector.kt`:

- `TOP_Y`, `BOTTOM_Y`: vertical band in which the detector searches for the next branch.
- `TRUNK_HALF_WIDTH`, `OUTER_X`: horizontal region outside the central pole.
- `WOOD_RUN_MIN`: minimum contiguous wood-colored run.
- `isWood()`: RGB color rule for the branch material.

Tap position is in `KidoAccessibilityService.kt`:

- X positions: `0.24` and `0.76` of screen width.
- Y position: `0.89` of screen height.

For accurate calibration, take a screenshot during gameplay and adjust the detector to that exact image. Do not rely on the current defaults for a live leaderboard score.
# KidoBot
