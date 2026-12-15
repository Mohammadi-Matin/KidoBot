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
import java.util.concurrent.Executors

class KidoAccessibilityService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private val visionExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "Kido-Vision").apply {
            priority = Thread.NORM_PRIORITY
        }
    }

    @Volatile private var screenshotPending = false
    @Volatile private var decisionPending = false
    @Volatile private var tapInProgress = false
    @Volatile private var lastTapAt = 0L

    // Faster capture loop and shorter tap spacing than the first prototype.
    // Actual speed is also limited by Android's screenshot/gesture scheduling.
    private val loopIntervalMs = 35L
    private val minimumTapIntervalMs = 80L
    private val tapDurationMs = 24L

    private val loop = object : Runnable {
        override fun run() {
            val enabled = getSharedPreferences(BotPrefs.PREFS, MODE_PRIVATE)
                .getBoolean(BotPrefs.RUNNING, false)

            if (enabled && isTelegramInForeground() &&
                !screenshotPending && !decisionPending && !tapInProgress
            ) {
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
        screenshotPending = true

        try {
            takeScreenshot(
                Display.DEFAULT_DISPLAY,
                mainExecutor,
                object : TakeScreenshotCallback {
                    override fun onSuccess(screenshot: ScreenshotResult) {
                        val hardwareBuffer = screenshot.hardwareBuffer
                        val colorSpace = screenshot.colorSpace

                        // Move bitmap conversion and computer vision off the main
                        // thread so the accessibility service remains responsive.
                        visionExecutor.execute {
                            var source: Bitmap? = null
                            var scaled: Bitmap? = null
                            try {
                                try {
                                    val hardwareBitmap = Bitmap.wrapHardwareBuffer(
                                        hardwareBuffer,
                                        colorSpace
                                    )
                                    source = hardwareBitmap?.copy(Bitmap.Config.ARGB_8888, false)
                                } finally {
                                    hardwareBuffer.close()
                                }

                                val sourceBitmap = source
                                if (sourceBitmap != null && isBotRunning()) {
                                    val screenWidth = sourceBitmap.width
                                    val screenHeight = sourceBitmap.height

                                    // Smaller image = faster pixel analysis. Nearest-neighbour
                                    // scaling preserves the hard edges used by the detector.
                                    val scaledWidth = 360
                                    val scaledHeight = (screenHeight *
                                        (scaledWidth.toFloat() / screenWidth)).toInt()
                                    scaled = Bitmap.createScaledBitmap(
                                        sourceBitmap,
                                        scaledWidth,
                                        scaledHeight,
                                        false
                                    )

                                    val safeSide = BranchDetector.findSafeSide(scaled!!)
                                    if (safeSide != null && isBotRunning()) {
                                        decisionPending = true
                                        handler.post {
                                            try {
                                                if (isBotRunning() && isTelegramInForeground()) {
                                                    performTap(
                                                        safeSide,
                                                        screenWidth,
                                                        screenHeight
                                                    )
                                                }
                                            } finally {
                                                decisionPending = false
                                            }
                                        }
                                    }
                                }
                            } catch (e: Exception) {
                                Log.e("KidoAutoPlay", "Screenshot processing failed", e)
                            } finally {
                                scaled?.recycle()
                                source?.recycle()
                                screenshotPending = false
                            }
                        }
                    }

                    override fun onFailure(errorCode: Int) {
                        Log.w("KidoAutoPlay", "Screenshot failed: $errorCode")
                        screenshotPending = false
                    }
                }
            )
        } catch (e: Exception) {
            screenshotPending = false
            Log.e("KidoAutoPlay", "Could not request screenshot", e)
        }
    }

    private fun performTap(
        side: BranchDetector.SafeSide,
        screenWidth: Int,
        screenHeight: Int
    ) {
        val now = SystemClock.elapsedRealtime()
        if (tapInProgress || now - lastTapAt < minimumTapIntervalMs) return

        val x = when (side) {
            BranchDetector.SafeSide.LEFT -> screenWidth * 0.24f
            BranchDetector.SafeSide.RIGHT -> screenWidth * 0.76f
        }
        val y = screenHeight * 0.89f
        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0, tapDurationMs)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()

        tapInProgress = true
        val dispatched = dispatchGesture(
            gesture,
            object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    tapInProgress = false
                }

                override fun onCancelled(gestureDescription: GestureDescription?) {
                    tapInProgress = false
                }
            },
            handler
        )

        if (dispatched) {
            lastTapAt = now
        } else {
            tapInProgress = false
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() {
        getSharedPreferences(BotPrefs.PREFS, MODE_PRIVATE)
            .edit().putBoolean(BotPrefs.RUNNING, false).apply()
    }

    override fun onDestroy() {
        handler.removeCallbacks(loop)
        visionExecutor.shutdownNow()
        super.onDestroy()
    }
}
