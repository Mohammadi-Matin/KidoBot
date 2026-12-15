# Kido AutoPlay — Android prototype v0.3

A small Kotlin Android prototype for experimenting with visual branch detection in Karate Kido. It captures the current screen through an Android `AccessibilityService`, detects brown branch pixels, and sends a tap to the selected side.

> **Prototype warning:** This project is heuristic and not guaranteed to be calibrated for every phone or current game layout. Test in a personal, non-competitive session only. Automated play may violate GAMEE rules; do not use it for leaderboards, reward campaigns, or prize competitions.

## v0.3 changes

- Restores the stable screenshot-callback processing flow from the first working version.
- Avoids v0.2's 35 ms screenshot polling, which can trigger Android's `ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT` rate-limit response.
- Uses a 120 ms capture loop, with a retry delay when Android explicitly rate-limits a screenshot request.
- Reduces the analysis bitmap width to 360 px and reads pixels in bulk for faster detection.
- Shifts the branch search band moderately down to `0.40f..0.75f`, rather than the very narrow `0.71f..0.82f` band used in v0.2.

The search band still needs calibration against a screenshot from the target phone. It is not possible to confirm the exact one-branch timing without that image.

## Build an APK with GitHub Actions

This repository includes `.github/workflows/android-build.yml`. Push to `main` or `master`, open a pull request targeting either branch, or run the workflow manually. GitHub Actions builds a debug APK and uploads `KidoAutoPlay-debug-apk` under the run's **Artifacts** section.

1. Extract this ZIP.
2. Create an empty GitHub repository.
3. Upload the **contents** of `KidoAutoPlay-Android` to the repository root (including the hidden `.github` folder).
4. Commit and push to `main`.
5. Open **Actions**, select the latest **Build Android APK** run, and wait for it to pass.
6. Download the `KidoAutoPlay-debug-apk` artifact and extract `app-debug.apk`.

The project uses Android Gradle Plugin `8.7.3`, Gradle `8.9`, Kotlin `2.0.21`, JDK `17`, compile SDK `35`, and minimum SDK `30` (Android 11).

## Run on your phone

1. Install the APK on Android 11 or later.
2. Open **Kido AutoPlay**.
3. Open Accessibility settings and enable **Kido AutoPlay control**.
4. Return to the app and tap **Start Auto-play**.
5. Open Karate Kido in the standard Telegram Android app.
6. Use **Stop Auto-play** when finished.

Android requires you to explicitly enable the Accessibility service. The prototype only attempts to act while the foreground package is `org.telegram.messenger`.

## Calibration

The color detector is a heuristic, not a trained vision model. Relevant values are in `app/src/main/java/com/example/kidoautoplay/BranchDetector.kt`:

- `TOP_Y`, `BOTTOM_Y`: vertical search band.
- `TRUNK_HALF_WIDTH`, `OUTER_X`: horizontal search bounds.
- `WOOD_RUN_MIN`: minimum contiguous wood-colored run.
- `isWood()`: color threshold.

Tap coordinates are in `KidoAccessibilityService.kt` (`0.24`, `0.76`, and `0.89` screen fractions). They may need adjustment for a different game layout.
