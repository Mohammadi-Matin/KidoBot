# Kido AutoPlay — Android prototype v0.4

A small Kotlin Android prototype for experimenting with visual branch detection in Karate Kido. It captures the current screen through an Android `AccessibilityService`, detects brown branch pixels, and sends a tap to the selected side.

> **Prototype warning:** This project is heuristic and not guaranteed to be calibrated for every phone or current game layout. Test in a personal, non-competitive session only. Automated play may violate GAMEE rules; do not use it for leaderboards, reward campaigns, or prize competitions.

## v0.4 changes

- Keeps the screenshot and tap service flow from the working v0.3 build.
- Restores a broad branch tracking region (`0.22f..0.80f`) so branches above the player's head are not excluded from detection.
- Separates *tracking* from *acting*: the detector can see an approaching branch early, but waits until the lowest branch crosses `SWITCH_TRIGGER_Y = 0.44f` before switching sides.
- Keeps bulk pixel access and the v0.3 capture interval to avoid Android screenshot rate-limit errors.

`SWITCH_TRIGGER_Y` is an initial estimate because the target phone's actual game screenshot has not yet been calibrated. Raise it a little to switch later; lower it to switch earlier. A screenshot showing the player and the branch directly above the head is the best way to set the exact threshold.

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

- `TRACK_TOP_Y`, `TRACK_BOTTOM_Y`: vertical region in which branches are tracked.
- `SWITCH_TRIGGER_Y`: line at which the detector starts switching sides.
- `TRUNK_HALF_WIDTH`, `OUTER_X`: horizontal search bounds.
- `WOOD_RUN_MIN`: minimum contiguous wood-colored run.
- `isWood()`: color threshold.

Tap coordinates are in `KidoAccessibilityService.kt` (`0.24`, `0.76`, and `0.89` screen fractions). They may need adjustment for a different game layout.
