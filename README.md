# Kido AutoPlay — Android prototype (v0.2)

A small Kotlin Android prototype that experiments with visual branch detection for Karate Kido. It captures the current screen through an Android `AccessibilityService`, runs a lightweight color-based detector, and sends a tap to the selected side.

## Changes in v0.2

- Moved branch decisions lower on the screen. The detector now ignores branches above the near-player decision zone and looks for the closest branch in the lower part of the tree. This is intended to change sides about one branch row later than v0.1.
- Increased the capture/check frequency from 160 ms to 35 ms. The minimum spacing between accepted taps is now 80 ms, with a shorter 24 ms gesture.
- Moved screenshot conversion and computer-vision processing to a dedicated background thread, so image analysis does not block the Accessibility service's main thread.
- Reduced the analysis image width from 420 px to 360 px and optimized pixel access by reading the bitmap into an array once.

> The exact branch row depends on the phone aspect ratio, display scaling, and current game layout. The lower decision zone is a first calibration based on the reported one-row timing issue; a screenshot from the actual game may still be needed for fine adjustment. Android controls screenshot frequency, so the 35 ms loop interval does not guarantee a screenshot every 35 ms.

> **Prototype warning:** This project is not yet calibrated or verified on your phone or the current Telegram game build. The detector is heuristic and may make incorrect decisions. Test only in a personal, non-competitive session. GAMEE may penalize automated play; do not use it for leaderboards, reward campaigns, or prize competitions.

## Automatic APK build with GitHub Actions

This repository includes `.github/workflows/android-build.yml`. GitHub Actions automatically builds a **debug APK** when you push to `main` or `master`, when a pull request targets either branch, or when you start the workflow manually.

### How to use it

1. Extract this ZIP file.
2. Create an empty repository on GitHub (for example, `KidoAutoPlay`).
3. Upload the **contents** of the `KidoAutoPlay-Android` folder to the repository root. The `.github/workflows/android-build.yml` file must end up at that exact path in GitHub.
4. Commit and push the files to the `main` branch.
5. Open the repository on GitHub and select **Actions**. Open the latest **Build Android APK** run.
6. When the run finishes successfully, find **KidoAutoPlay-debug-apk** under **Artifacts** and download it.
7. Extract the downloaded artifact ZIP. It contains `app-debug.apk`.
8. Transfer `app-debug.apk` to your Android phone and install it. Android may ask you to allow installation from that source.

Every later push to `main` or `master` creates a fresh APK artifact. You can also use **Actions → Build Android APK → Run workflow** to build manually.

### Build configuration

- Android Gradle Plugin: `8.7.3`
- Gradle: `8.9` (installed by the workflow; this project does not require a checked-in Gradle Wrapper)
- Kotlin Android plugin: `2.0.21`
- JDK: `17`
- Compile SDK: `35`
- Minimum Android version: Android 11 (API 30)
- Output: `app/build/outputs/apk/debug/app-debug.apk`

The workflow creates a **debug APK**, not a Play Store-ready release APK. A release build requires a signing key and secure GitHub Actions secrets; do not commit a keystore or passwords to the repository.

## Run on your phone

1. Install the APK on an Android 11+ device.
2. Open **Kido AutoPlay**.
3. Tap **Open Accessibility settings** and enable **Kido AutoPlay control**.
4. Return to the app and tap **Start Auto-play**.
5. Open Karate Kido in the standard Telegram Android app.
6. Tap **Stop Auto-play** in Kido AutoPlay when finished.

Android requires the user to explicitly enable the Accessibility service. The prototype only attempts to act while the foreground package is the standard Telegram Android package (`org.telegram.messenger`).

## Calibration

The current image detector uses a simple brown-color heuristic. It is not a robust trained vision model. The scan area and thresholds need to be calibrated against screenshots from the exact game version and device display.

Values to inspect in `app/src/main/java/com/example/kidoautoplay/BranchDetector.kt`:

- `ACTION_TOP_Y`: the detector starts acting only when the closest branch enters this lower, near-player zone. Increase it to react later; decrease it to react earlier.
- `ACTION_BOTTOM_Y`: lower edge of the decision zone.
- `TRUNK_HALF_WIDTH`, `OUTER_X`: horizontal search bounds around the tree trunk.
- `WOOD_RUN_MIN`: minimum contiguous wood-colored run.

Speed values are in `KidoAccessibilityService.kt`:

- `loopIntervalMs`: how often the service checks whether a new screenshot can be requested.
- `minimumTapIntervalMs`: minimum time between taps.
- `tapDurationMs`: duration of each simulated tap.
- `isWood()`: color threshold for branch pixels.

Tap coordinates are in `KidoAccessibilityService.kt` (`0.24`, `0.76`, and `0.89` screen fractions). These are provisional and may not match the game layout on every device.

## Project structure

```text
KidoAutoPlay-Android/
├── .github/
│   └── workflows/
│       └── android-build.yml
├── app/
│   ├── build.gradle.kts
│   └── src/main/
│       ├── AndroidManifest.xml
│       ├── java/com/example/kidoautoplay/
│       └── res/
├── build.gradle.kts
├── gradle.properties
├── settings.gradle.kts
├── .gitignore
└── README.md
```
