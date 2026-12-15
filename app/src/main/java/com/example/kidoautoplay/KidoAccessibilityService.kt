package com.example.kidoautoplay

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Bitmap
import android.graphics.Path
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Display
import android.view.accessibility.AccessibilityEvent

/**
 * Stable capture/tap loop based on the original working version.
 * Screenshot conversion and processing intentionally remain inside the
 * screenshot callback. v0.2 moved the HardwareBuffer work to another thread
 * and requested screenshots every 35 ms; that combination was unreliable.
 */
class KidoAccessibilityService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private var screenshotPending = false
    private var lastTapAt = 0L
    private var nextScreenshotAllowedAt = 0L

    // Keep requests above Android's screenshot rate-limit threshold. v0.2's
    // 35 ms interval repeatedly triggered ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT.
    private val loopIntervalMs = 120L
    private val minimumTapIntervalMs = 120L
    private val tapDurationMs = 35L
    private val screenshotRetryDelayMs = 120L

    private val loop = object : Runnable {
        override fun run() {
            val enabled = getSharedPreferences(BotPrefs.PREFS, MODE_PRIVATE)
                .getBoolean(BotPrefs.RUNNING, false)

            if (enabled && isTelegramInForeground() && !screenshotPending) {
                takeGameScreenshot()
            }
            handler.postDelayed(this, loopIntervalMs)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        handler.removeCallbacks(loop)
        handler.post(loop)
    }

    private fun isTelegramInForeground(): Boolean {
        val packageName = rootInActiveWindow?.packageName?.toString() ?: return false
        return packageName == "org.telegram.messenger" ||
            packageName.startsWith("org.telegram.messenger.")
    }

    private fun isBotRunning(): Boolean = getSharedPreferences(BotPrefs.PREFS, MODE_PRIVATE)
        .getBoolean(BotPrefs.RUNNING, false)

    private fun takeGameScreenshot() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return

        val now = SystemClock.elapsedRealtime()
        if (now < nextScreenshotAllowedAt) return

        screenshotPending = true
        try {
            takeScreenshot(
                Display.DEFAULT_DISPLAY,
                mainExecutor,
                object : TakeScreenshotCallback {
                    override fun onSuccess(screenshot: ScreenshotResult) {
                        var bitmap: Bitmap? = null
                        var scaled: Bitmap? = null
                        try {
                            val hardwareBuffer = screenshot.hardwareBuffer
                            try {
                                val hardwareBitmap = Bitmap.wrapHardwareBuffer(
                                    hardwareBuffer,
                                    screenshot.colorSpace
                                )
                                bitmap = hardwareBitmap?.copy(Bitmap.Config.ARGB_8888, false)
                            } finally {
                                hardwareBuffer.close()
                            }

                            val source = bitmap
                            if (source != null && isBotRunning()) {
                                val fullWidth = source.width
                                val fullHeight = source.height

                                // A little smaller than v0.1; the detector below
                                // uses bulk pixel access to compensate for speed.
                                val scaledWidth = 360
                                val scaledHeight = (fullHeight *
                                    (scaledWidth.toFloat() / fullWidth)).toInt()
                                scaled = Bitmap.createScaledBitmap(
                                    source,
                                    scaledWidth,
                                    scaledHeight,
                                    false
                                )

                                val safeSide = BranchDetector.findSafeSide(scaled!!)
                                val tapNow = SystemClock.elapsedRealtime()
                                if (safeSide != null &&
                                    tapNow - lastTapAt >= minimumTapIntervalMs &&
                                    isTelegramInForeground() && isBotRunning()
                                ) {
                                    val dispatched = tap(safeSide, fullWidth, fullHeight)
                                    if (dispatched) lastTapAt = tapNow
                                }
                            }
                        } catch (e: Exception) {
                            Log.e("KidoAutoPlay", "Screenshot processing failed", e)
                        } finally {
                            scaled?.recycle()
                            bitmap?.recycle()
                            screenshotPending = false
                        }
                    }

                    override fun onFailure(errorCode: Int) {
                        Log.w("KidoAutoPlay", "Screenshot failed: $errorCode")
                        if (errorCode == AccessibilityService.ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT) {
                            nextScreenshotAllowedAt =
                                SystemClock.elapsedRealtime() + screenshotRetryDelayMs
                        }
                        screenshotPending = false
                    }
                }
            )
        } catch (e: Exception) {
            screenshotPending = false
            Log.e("KidoAutoPlay", "Could not request screenshot", e)
        }
    }

    private fun tap(
        side: BranchDetector.SafeSide,
        screenWidth: Int,
        screenHeight: Int
    ): Boolean {
        val x = when (side) {
            BranchDetector.SafeSide.LEFT -> screenWidth * 0.24f
            BranchDetector.SafeSide.RIGHT -> screenWidth * 0.76f
        }
        val y = screenHeight * 0.89f
        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0, tapDurationMs)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        return dispatchGesture(gesture, null, null)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() {
        getSharedPreferences(BotPrefs.PREFS, MODE_PRIVATE)
            .edit().putBoolean(BotPrefs.RUNNING, false).apply()
    }

    override fun onDestroy() {
        handler.removeCallbacks(loop)
        super.onDestroy()
    }
}
