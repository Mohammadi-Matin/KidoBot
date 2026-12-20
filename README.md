<div align="center">

# 🥋 KarateKidoBot

**An Android autoplayer for *Karate Kido* (Gamee) inside Telegram.**
No root. No network access. Just screen pixels in, taps out.

[![Android Build](https://github.com/Mohammadi-Matin/KidoBot/actions/workflows/android-build.yml/badge.svg)](https://github.com/Mohammadi-Matin/KidoBot/actions/workflows/android-build.yml)
![Android 11+](https://img.shields.io/badge/Android-11%2B-3DDC84?logo=android&logoColor=white)
![Java 17](https://img.shields.io/badge/Java-17-ED8B00?logo=openjdk&logoColor=white)
![No INTERNET permission](https://img.shields.io/badge/permissions-no%20internet-blue)

English · [فارسی](README.fa.md)

</div>

---

KarateKidoBot is a native Android port of [dyigitpolat/KarateKidoBot](https://github.com/dyigitpolat/KarateKidoBot).
The original desktop decision algorithm is reused **unchanged**; only screen capture and input were replaced with Android
equivalents, and an optional look-ahead planner was added on top.

> [!NOTE]
> **Status:** the code compiles, passes its unit tests and a differential test against the original (see
> [Verification](#-verification)). Real-device behaviour (frame rate, tap latency, colours in your Telegram skin) depends on
> your phone, which is why the app has a built-in calibration screen.

## ✨ Features

- **Faithful port**: the original loop (danger window, hysteresis, 120/130 ms tap periods) is reproduced exactly and proven
  equivalent by a differential test.
- **Fast mode**: MediaProjection capture at 30–60 fps → about 8 taps/s, like the desktop bot.
- **Predictive planning**: reads branches high up the tree, where flying logs never reach, so chopped logs are no longer
  mistaken for branches.
- **Built-in calibration**: draws the probe lanes, danger window and tap targets over a real screenshot of your game.
- **Safe by design**: acts only while Telegram is in the foreground, stops when the game ends, **Volume Down** is an emergency stop.
- **Private**: no `INTERNET` permission. Frames stay in memory and are never stored or sent anywhere.
- **No dependencies**: plain Android framework APIs, no AndroidX, no WebView.
- **Shareable trace**: every tap and planner decision can be exported for debugging.

## 🧠 How it works

```
 screen ──► capture ──► PixelSource ──► decision logic ──► tap ──► Telegram
            (a11y screenshot         (original algorithm     (a11y gesture)
             or MediaProjection)      + optional TreePlanner)
```

The game's tree has two lanes (x = 920 and x = 994 in the original's 1920×1080 reference frame). If a branch-coloured pixel
(`RGB 163,90,47`) appears just above the player, the bot switches side; otherwise it keeps chopping. A marker pixel tells it
whether the game is running at all.

Layers: `core/` (pure Java, no Android) → `platform/` (screenshots, touch, engine, service) → `ui/`.

## 🚀 Quick start

### 1. Get the APK (no Android Studio needed)

1. Fork or upload this repository to GitHub (the `app/`, `.github/`, `gradle/` folders must be at the repo root, on `main`).
2. Open **Actions → Android Build → latest run** (it starts on every push, or press *Run workflow*).
3. When it is green, download the **`KarateKidoBot-Android-APK`** artifact, unzip it and copy `app-debug.apk` to your phone.
4. Install it (allow "install unknown apps" for your file manager or browser).

### 2. Enable the accessibility service

1. Open the app → **App info ("Allow restricted settings")** → ⋮ menu → **Allow restricted settings** *(Android 13+ only)*.
2. Open **Accessibility settings** → **KarateKidoBot** → turn it on. The main screen shows *Enabled*.

### 3. Calibrate (once per orientation)

The original coordinates belong to a 1920×1080 desktop layout, so a phone needs a one-time alignment:

1. Open Karate Kido in Telegram so the tree and the player are visible.
2. In the app: **Calibrate → Capture in 8 s**, switch to Telegram, wait, come back.
3. Line up the overlay with the tree using the sliders, then **Save**.

| Overlay | Meaning |
|---|---|
| 🟢 green line | left lane |
| 🔵 blue line | right lane |
| 🔴 thick red | danger window, should sit just above the player's head |
| thin line above it | look-ahead window |
| 🟡 yellow dots | pixels counted as wood |
| 🟣 magenta ring | "game is running" marker (the text below the image must say **MATCH**) |
| 🟠 orange crosses | tap positions |

### 4. Play

Press **Start bot**, switch to Telegram and start the game.

**Stopping:** *Stop bot* button · **Volume Down** · leaving Telegram (stops after 4 s) · game over (stops after 3 s without the marker).

## ⚙️ Modes

| | Slow mode (default) | Fast mode (recommended) |
|---|---|---|
| Capture | `AccessibilityService.takeScreenshot()` | MediaProjection (foreground service) |
| Frame rate | ~3 per second (Android limit) | 30–60 per second |
| Tapping | one tap per fresh frame, ~2–3 taps/s | original 120/130 ms periods, ~8 taps/s |
| Setup | nothing extra | consent dialog each time you switch it on ("Entire screen") |

**Turbo** (Calibrate screen): tap period as a percentage of the original, 100 = original, minimum 50. Lower values react faster than
the game was tuned for; raise it again if the bot starts dying.

### Predictive planning (on by default)

The original reads one small window right above the player, exactly where chopped logs fly. Predictive planning:

1. **Warm-up (~6 taps)** runs the plain original logic while it measures the tree size and any tap-to-screen delay.
2. **Reads segments 2–7 of the tree** and lets repeated readings vote, so a single bad frame cannot flip the result.
3. **Plans each tap** from that memory: always the side opposite the branch arriving now, and it moves early when a branch is two taps away.
4. **Waits up to 250 ms for a clean frame** instead of guessing, then falls back to the original logic.
5. **Self-checks**: detects ignored taps, re-checks alignment continuously, and discards its memory if the screen contradicts it.

The `Planner:` line in the app shows the phase, e.g. `PREDICTIVE next: .R..L.??` (`.` none, `L`/`R` branch side, `?` not read yet).

## 🛠 Troubleshooting

| Problem | Fix |
|---|---|
| Nothing is tapped in the game | Check `Telegram` and `Game marker` in the status card. If the app seen is not your Telegram (a fork), run **Calibrate → Capture** inside it once so the app learns its name. |
| Marker says *Not detected* | Re-align the overlay, raise colour tolerance, or your game skin differs from the original author's. |
| Taps don't reach the game | Use **Tap test** to check gestures independently of the bot. |
| Black frames or no reaction in fast mode | Turn fast mode off; slow mode stays available. Some privacy/passcode settings in Telegram use `FLAG_SECURE`, which cannot be captured. |
| Many back-offs | The device enforces a longer screenshot interval; the app adapts automatically. |
| Bot keeps dying | Set Turbo back to 100 and make sure Predictive planning is on. |
| Want to report a bug | **Share trace** on the main screen, then attach it to the issue. Logcat tag: `KarateKidoBot`. |

## 🔧 Build from source

Requires JDK 17 and the Android SDK (API 35).

```bash
./gradlew testDebugUnitTest assembleDebug
# APK: app/build/outputs/apk/debug/app-debug.apk
```

Tech stack: AGP 8.7.3 · Gradle 8.9 · compileSdk/targetSdk 35 · **minSdk 30** (`takeScreenshot()` only exists from Android 11).

## ✅ Verification

- All sources compile against the Android API with `-Xlint:all`.
- **31 JUnit tests** (algorithm boundaries, hysteresis, tap periods, coordinate mapping, back-off, game simulator).
- **Differential test** (`tools/differential-test/run.sh`): the original loop and the port press identical keys at identical times
  over 300 random runs × 2000 frames (123,907 presses).
- CI runs the tests before building the APK, so a failing test never produces an APK.

<details>
<summary>Simulator results for predictive planning (300-chop games)</summary>

| logs thrown on | original logic: games lost, avg chops | predictive: games lost, avg chops |
|---|---|---|
| 5 % of chops | 50 of 60, 159 | 1 of 60, 295 |
| 10 % | 60 of 60, 82 | 3 of 60, 285 |
| 25 % | 60 of 60, 26 | 12 of 60, 241 |

The simulator (`HybridSimTest`) models branch spacing, chop animation, tap and capture latency, ignored taps, flying logs and
HUD occlusion. It is a model, not the real game.

</details>

## 📁 Project layout

```
app/src/main/java/app/karatekido/bot/
├── core/        pure-Java algorithm: KarateKidoLogic, TreePlanner, HybridLogic, ScreenMapping, ...
├── platform/    Android glue: BotEngine, BotAccessibilityService, CaptureService, TouchExecutor, ...
└── ui/          MainActivity, CalibrationActivity, Ui helpers
app/src/test/              JUnit tests and the game simulator
original/BotDriver.java    the untouched original source
tools/differential-test/   original-vs-port equivalence test
docs/ANALYSIS.md           technical analysis of the original bot
.github/workflows/         CI: tests + debug APK
```

## ⚠️ Disclaimer & credits

- The decision algorithm comes from [dyigitpolat/KarateKidoBot](https://github.com/dyigitpolat/KarateKidoBot). The snapshot used
  here shipped without a licence file, so check with the original author before redistributing.
- Automated play may violate a game's rules or leaderboard terms. This project is for learning and experimentation; use it responsibly
  and at your own risk.
- Not affiliated with Telegram or Gamee.
