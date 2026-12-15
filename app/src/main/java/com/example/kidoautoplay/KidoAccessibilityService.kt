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

class KidoAccessibilityService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private var screenshotPending = false
    private var lastTapAt = 0L

    // Keep this conservative at first. Raise speed only after testing the detector.
    private val loopIntervalMs = 160L
    private val minimumTapIntervalMs = 150L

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
        // Standard Telegram Android package. Change this only if using a Telegram fork.
        return packageName == "org.telegram.messenger" ||
            packageName.startsWith("org.telegram.messenger.")
    }

    private fun takeGameScreenshot() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        screenshotPending = true

        takeScreenshot(
            Display.DEFAULT_DISPLAY,
            mainExecutor,
            object : TakeScreenshotCallback {
                override fun onSuccess(screenshot: ScreenshotResult) {
                    var bitmap: Bitmap? = null
                    try {
                        val hardwareBuffer = screenshot.hardwareBuffer
                        val hardwareBitmap = Bitmap.wrapHardwareBuffer(
                            hardwareBuffer,
                            screenshot.colorSpace
                        )
                        bitmap = hardwareBitmap?.copy(Bitmap.Config.ARGB_8888, false)
                        hardwareBuffer.close()

                        if (bitmap != null) {
                            // Work at a reduced width to keep analysis light.
                            val fullWidth = bitmap!!.width
                            val fullHeight = bitmap!!.height
                            val scaledWidth = 420
                            val scaledHeight = (fullHeight * (scaledWidth.toFloat() / fullWidth)).toInt()
                            val scaled = Bitmap.createScaledBitmap(bitmap!!, scaledWidth, scaledHeight, true)
                            val safeSide = BranchDetector.findSafeSide(scaled)
                            scaled.recycle()

                            val now = SystemClock.elapsedRealtime()
                            if (safeSide != null && now - lastTapAt >= minimumTapIntervalMs) {
                                tap(safeSide, fullWidth, fullHeight)
                                lastTapAt = now
                            }
                        }
                    } catch (e: Exception) {
                        Log.e("KidoAutoPlay", "Screenshot processing failed", e)
                    } finally {
                        bitmap?.recycle()
                        screenshotPending = false
                    }
                }

                override fun onFailure(errorCode: Int) {
                    Log.w("KidoAutoPlay", "Screenshot failed: $errorCode")
                    screenshotPending = false
                }
            }
        )
    }

    private fun tap(side: BranchDetector.SafeSide, screenWidth: Int, screenHeight: Int) {
        // Historic Karate Kido layout has left/right controls near the bottom.
        // Change TAP_Y if the current Telegram build uses full-screen side taps.
        val x = when (side) {
            BranchDetector.SafeSide.LEFT -> screenWidth * 0.24f
            BranchDetector.SafeSide.RIGHT -> screenWidth * 0.76f
        }
        val y = screenHeight * 0.89f

        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0, 40)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        dispatchGesture(gesture, null, null)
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
