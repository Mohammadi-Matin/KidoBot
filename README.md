# KarateKidoBot - Android port

Native Android port of [dyigitpolat/KarateKidoBot](https://github.com/dyigitpolat/KarateKidoBot), a bot for the
**Karate Kido** game (Gamee) inside **Telegram**. The original desktop decision algorithm is reused
unchanged; only screenshot capture and input were replaced by Android equivalents.
No root, no MediaProjection, no WebView, no network permission.

> **Read this first - honest expectations**
> * The original's pixel coordinates belong to the author's **1920x1080 desktop** layout. On a phone the
>   game is laid out differently, so a **one-time calibration** (built into the app) is required.
> * Android allows only about **3 screenshots per second**; the original looped at screen-capture speed and tapped every
>   120-130 ms. The port therefore taps **once per fresh frame** (roughly 2-3 taps/s). It is safe, but slower than the desktop bot.
> * This code was compiled and unit-tested against the Android API, but **has not been run on a physical device** by the author of
>   this port. See [Verification status](#verification-status).

## Get the APK (no Android Studio needed)

1. Create a new GitHub repository and upload the **contents** of this project (so `app/`, `.github/`, `gradle/`, ... are at the repo root)
   to the `main` branch. Tip: the `.github` folder is hidden in Finder/Explorer; with git it is simply `git add -A`.
2. Open **Actions** -> **Android Build** -> latest run (it starts automatically on push; or press *Run workflow*).
3. When it is green, scroll to **Artifacts** and download **`KarateKidoBot-Android-APK`**. Unzip it to get `app-debug.apk`.
4. Copy it to the phone and install it (allow "install unknown apps" for your file manager/browser).

If the run is red, open the failed step: compile errors and test failures stop the job before the APK is built.

## First-time setup on the phone (Android 11+)

1. Open the app. Tap **App info ("Allow restricted settings")** -> three-dot menu -> **Allow restricted settings**
   (Android 13+ blocks accessibility for sideloaded apps until you do this).
2. Tap **Accessibility settings** -> **KarateKidoBot** -> turn it on. The main screen should say *ENABLED*.
3. **Calibrate** (once per orientation):
   * Open Karate Kido in Telegram so the tree and player are visible.
   * In the app: **Calibrate** -> **Capture in 8 s**, switch to Telegram, wait, come back.
   * Green = left lane, blue = right lane (x=920 / x=994 of the original), thick red = danger window (should sit just above the
     player's head), thin line above = look-ahead window, yellow dots = pixels counted as wood, magenta ring = "game running" marker
     (the line below the image must say **MATCH**), orange crosses = tap positions.
   * Adjust scale / X / Y offset until the lanes line up with the tree, set tap positions, **Save**.
4. Press **Start Bot**, switch to Telegram, start the game. The bot acts only while Telegram is in the foreground **and** the marker pixel matches.

**Stopping:** Stop Bot button, **Volume Down** (emergency stop), leaving Telegram (stops after 4 s), or game over (stops after 3 s without the marker).

## Fast mode (recommended)

Accessibility screenshots are capped by Android at ~3 per second, which limits the bot to ~3 taps/s. **Fast mode** captures the
screen with MediaProjection instead (a new frame whenever the screen changes, typically 30-60 per second) and runs the original loop
body on every frame with the original 120/130 ms tap periods, i.e. the desktop bot's speed (~8 taps/s).

1. Main screen -> **Fast mode** -> in the system dialog choose **Entire screen** -> *Start now*. A notification
   ("KarateKidoBot fast mode") appears; Android requires it for screen capture.
2. Press **Start Bot**, switch to Telegram, play. Turn Fast mode off from the same button (or the notification / status-bar chip).
3. Optional **Turbo** slider in Calibrate: tap period as % of the original (100 = original, minimum 50 = twice as fast). Lower values
   react faster than the author tuned the game for; if the bot starts dying, raise it again.

Fast mode needs the one-time consent dialog every time it is switched on (Android 14+ makes the token single use). If frames are black
or the bot does nothing, turn Fast mode off: the slow screenshot mode remains available and unchanged.

## Predictive planning (look-ahead) - handles flying logs

The original reads one small "danger window" right above the player. That is exactly where chopped logs fly, so a
flying log is sometimes mistaken for a branch and the bot jumps to the wrong side. **Predictive planning** (on by default,
toggle on the main screen) avoids this:

1. **Warm-up (about 6 taps): the plain original logic.** Meanwhile the bot measures the tree by itself: segment height from how far
   the branches move per tap, where they rest, and (by comparing with the original danger window) any constant delay between a tap and
   what the screen shows. Nothing depends on your phone's scale.
2. **Then it reads branches high up the tree**: slots 2 to 7 of the 8 segments on screen (slot 0 = the one about to be chopped), where
   flying logs do not reach. Every segment is read several times as it travels down and the readings **vote**, so one bad frame cannot
   change the result. Flying logs give long runs of wood, a branch only a short one, which is used to tell them apart. At the very top
   (timer bar) only "branch seen" counts, never "nothing seen", because the HUD can hide a branch.
3. **Each tap is planned from that memory**: the side is always the one opposite the branch arriving now, and if a branch arrives within
   two taps the bot already stands on the safe side. The original press timing (120/130 ms) is unchanged.
4. **It only reads the tree when it is calm, judged from the image itself** (the branches moved after the tap and then stopped), not
   from timing, so frame rate and device latency do not matter. If it is not sure about the next segment (previous tap not yet seen to take
   effect, memory just disagreed with the screen, too few readings) it **waits up to 250 ms for a clean frame** instead of guessing,
   then falls back to the original logic for that tap.
5. **Self-checks:** a frame that matches the memory shifted by one chop means the game ignored a tap, so the count is corrected; the
   alignment with the original danger window is re-checked continuously; if the memory keeps contradicting the screen it is discarded and
   the original logic takes over for another warm-up.

The status line `Planner:` shows the phase (`learning tree size`, `warm-up n/6`, then `PREDICTIVE next: .R..L.??`, one character per upcoming
segment: `.` none, `L`/`R` branch side, `?` not read yet). Works in fast and slow mode. With Turbo below about 90 % the bot has fewer clean
frames to learn from; if predictive mode keeps falling back to warm-up, leave Turbo at 100.

**Trace for debugging:** main screen -> **Share trace** / **Copy trace**. It lists every tap (side, original-logic or planned, what the
planner expected 8 segments ahead, what the danger window saw) plus events (tree size learned, alignment, ignored taps, waits). After a lost
game, send it and the exact failing situation can be read off instead of guessed.

Measured in a simulator (`HybridSimTest`: tree, chop animation, tap and capture latency, ignored taps, logs flying across the sensor
columns, HUD hiding the top of the tree), 300-chop games:

| logs thrown on | original logic: games lost, avg chops | predictive: games lost, avg chops |
|---|---|---|
| 5 % of chops | 50 of 60, 159 | 1 of 60, 295 |
| 10 % | 60 of 60, 82 | 3 of 60, 285 |
| 25 % | 60 of 60, 26 | 12 of 60, 241 |

In these runs every predictive loss at 10 % and 25 % happened in the first chops, while the original logic is still in charge (warm-up).
The simulator was built from your screenshot (branches exactly two segments apart, thin branches vs. long log pieces) but is still a model:
real behaviour on your phone is unverified.

## How the original algorithm maps to the port

| Original (`BotDriver.java`) | Port |
|---|---|
| `state` 0/1, `prev1`, `prev2`, `press` | `core/KarateKidoLogic` (same names/semantics) |
| `isWood`, `checkDanger` (y 583..622), `checkFast` (y 436..585), columns 920/994 | same code, same ranges, `core/OriginalConstants` |
| 250 ms hysteresis, 130/120 ms periods, strict `>` | identical |
| `press = now` after the 20 ms key hold | `press = now + 20` (`KEY_HOLD_MS`) |
| marker (1000,133) == (44,55,64) | `isGameMarker` |
| `getPixelColor(x,y)` on a 1920x1080 image | `PixelSource` -> `BitmapPixelSource` + `ScreenMapping` |
| `Robot.keyPress(LEFT/RIGHT)` | tap gesture on the left/right side (`TouchExecutor`) |

Layers: `core/` (pure Java, no Android) -> `platform/` (`HybridLogic`/`TreePlanner` in core; `ScreenshotProvider`, `CaptureService`/`FastCapture`/`ImagePixelSource`, `TouchExecutor`, `BotEngine`, `BotAccessibilityService`) -> `ui/`.

### Deliberate changes (all documented, none touch the decision rules)

1. **Colour tolerance** (default 10 per channel; set 0 for the original's exact match). Screenshots are resampled by the game's canvas
   scaling, so exact matching is fragile.
2. **Coordinate mapping.** Reference 1920x1080 coordinates are mapped to the screenshot (default: fit height, centred), adjustable by calibration.
3. **Slow mode only:** **one tap per fresh frame** instead of tapping at 120-130 ms intervals without new information (blind taps could let an unseen
   branch reach the player). The 120/130 ms periods and 250 ms hysteresis are still evaluated exactly as in the original.
4. **Platform safety stops**: Telegram left the foreground, marker lost for 3 s after having been seen (game over), marker never seen
   within 60 s, repeated screenshot/gesture failures.
5. Unused reads of pixels `p` and `q` in the original were dropped.
6. The original does not detect the player; neither does the port (side = state variable).

## Android version restrictions

* **minSdk 30 (Android 11), not 26.** `AccessibilityService.takeScreenshot()` - the only non-root screenshot API besides
  MediaProjection - exists from API 30. On 8-10 the app could install but never see the screen, so it is not offered there.
  (Supporting 26-29 would require MediaProjection and a foreground service.)
* Slow-mode screenshots are rate limited (~333 ms); fast mode uses MediaProjection (foreground service + notification) and is not. The port starts at 340 ms, widens on `ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT`,
  retries with exponential delay, and gives up after 20 consecutive failures.
* Android 13+: *Allow restricted settings* is required for sideloaded accessibility apps.
* Windows flagged `FLAG_SECURE` cannot be captured. Telegram may do this with some passcode/privacy settings.
* Android 15 edge-to-edge is handled (insets padding). Rotation is handled per screenshot; layouts are stored per orientation.
* The accessibility service reads only the foreground package name. `canRetrieveWindowContent` is needed for that call; no text is read.
  Enabling an accessibility service can make some WebViews build accessibility trees, which may cost a little performance.

## Project layout

```
app/src/main/java/app/karatekido/bot/{core,platform,ui}
app/src/main/res, AndroidManifest.xml     accessibility config: res/xml/accessibility_service_config.xml
app/src/test/java/...                     31 JUnit tests
original/BotDriver.java                   the untouched original source
tools/differential-test/                  original-vs-port equivalence test (run.sh)
docs/ANALYSIS.md                          technical analysis of the original
.github/workflows/android-build.yml       CI: tests + debug APK + artifact
```

## Verification status

Done in the authoring environment (JDK 21, real `android.jar` API 30 stubs, `aapt`):
* All Java sources **compile** against the Android API with `-Xlint:all`, no warnings.
* **31 unit tests pass** (including the game simulator) (algorithm boundaries, hysteresis, periods, mapping, back-off).
* **Differential test**: original loop (mechanically adapted to a fake `Robot` + simulated clock) vs. the port: identical key presses and
  timing over 300 random runs x 2000 frames (123,907 presses). It also caught and fixed one fidelity bug (`press` timestamp).
* Manifest and resources **link** with `aapt` against the framework; accessibility attributes resolve.
* Workflow passes `actionlint`; AGP 8.7.3 / Gradle 8.9 / JDK 17 / API 35 match Google's compatibility table.

**Not done** (environment blocked Gradle/Google Maven downloads and has no device):
* No Gradle build and no APK were produced here - the first real build happens in GitHub Actions.
* No run on a device or emulator (fast mode's real frame rate and tap latency included): game-marker colour, lane positions, tap behaviour and actual speed in Telegram are **unverified**.

## Troubleshooting

* *Calibration works but nothing is tapped in the game*: look at the main screen while the bot runs.
  `app seen:` must be your Telegram. If it shows another package (Telegram fork), open the game in that app,
  run **Calibrate -> Capture** inside it (the app learns the package), then Start again.
  `marker pixel now` must be close to rgb(44,55,64); if not, the bot deliberately does not tap (re-align in Calibrate, raise tolerance).
  Use **Tap test** to check that taps reach the game independently of the bot.

* *Marker says NO MATCH* after aligning lanes: raise tolerance, or the game skin differs from the original author's; re-align scale/offsets.
* *Bot never taps*: Telegram not recognised (add its package to `TelegramPackages`), service not enabled, or marker not matching.
* *Many back-offs*: the device enforces a longer screenshot interval; it adapts automatically.
* Logcat tag: `KarateKidoBot`.

## Credits and notes

Algorithm by the author of the original repository (no licence file was included in the provided snapshot; check with the author before
redistributing publicly). Automated play may violate a game's rules or leaderboard terms; use responsibly.
