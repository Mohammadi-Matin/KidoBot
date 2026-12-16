# Technical analysis of the original KarateKidoBot

Source: `original/BotDriver.java` (the only source file; 168 lines, Java 8, Eclipse project, no dependencies).

## What it does, derived from the code

A `while(true)` loop. Each iteration:

1. `Robot.createScreenCapture(1920x1080)` -> `BufferedImage b`.
2. `fast = checkFast(state)`  (evaluated with the state from the previous iteration).
3. `state == 0` (left): if `checkDanger(0) == 1` **and** `now - prev2 > 250 ms` -> `state = 1; prev1 = now; fast = 0`.
4. `state == 1` (right): if `checkDanger(1) == 1` **and** `now - prev1 > 250 ms` -> `state = 0; prev2 = now; fast = 0`.
   (A second `if`, not `else if`: it re-tests the state that step 3 may just have set.)
5. `valid` = pixel (1000,133) is exactly RGB(44,55,64).
6. `period = 130 ms`, or `120 ms` if `fast == 1`.
7. If `valid` and `now - press > period`: press the arrow key of the current side for 20 ms, then `press = now` (stamped **after** the 20 ms sleep).
   If not `valid`: release both keys.

Helpers:

| Helper | Meaning |
|---|---|
| `isWood(c)` | exactly RGB(163,90,47) |
| `checkDanger(s)` | any wood pixel in column x=920 (s=0) / x=994 (s=1), y = 583..622 |
| `checkFast(s)` | 1 unless wood in the same column, y = 436..585 (look-ahead) |

`p` and `q` (pixels at (920,623), (994,623)) are read but never used.

**The player is never detected.** The side is the `state` variable; every key press puts the player on that side.

## Desktop-only parts and their Android replacement

| Original | Problem on Android | Replacement |
|---|---|---|
| `Robot.createScreenCapture` of a hard-coded 1920x1080 region | no AWT; phone resolution differs | `AccessibilityService.takeScreenshot()` + `ScreenMapping` (reference -> screen) |
| `BufferedImage.getRGB` / `java.awt.Color` | no AWT | `PixelSource` interface, `BitmapPixelSource` (`Bitmap.getPixel`) |
| `Robot.keyPress/keyRelease` arrow keys | no keyboard in the game | `AccessibilityService.dispatchGesture()` tap on the left/right half |
| `Instant`/`Duration` | available, but simplified | plain millisecond arithmetic, same strict `>` comparisons |
| busy loop at screen-capture speed | screenshots limited to ~1 per 333 ms | one tap per fresh frame, adaptive pacing (`CaptureBackoff`) |
| `System.out` | - | Logcat + in-app log |

## Reused unchanged

All decision logic: constants, scan ranges, state machine, hysteresis, periods, validity check
(`core/OriginalConstants`, `core/KarateKidoLogic`). Proven equivalent by `tools/differential-test`.
