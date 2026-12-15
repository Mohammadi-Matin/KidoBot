package com.example.kidoautoplay

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.max

/**
 * Detects the lowest visible branch and waits until it reaches the player's
 * head-level trigger line before choosing the opposite side.
 *
 * The tracking band is intentionally wider than the action band: branches
 * above the player are seen early, but they do not cause an early side change.
 */
object BranchDetector {
    enum class SafeSide { LEFT, RIGHT }

    // Track branches well before they reach the player so none disappear
    // simply because they are a little higher on the screen.
    private const val TRACK_TOP_Y = 0.22f
    private const val TRACK_BOTTOM_Y = 0.80f

    // Only switch when the lowest detected branch reaches this line.
    // Increase this slightly to switch later; decrease it to switch earlier.
    // This is an initial estimate and can be calibrated from a gameplay screenshot.
    private const val SWITCH_TRIGGER_Y = 0.44f

    private const val TRUNK_HALF_WIDTH = 0.09f
    private const val OUTER_X = 0.40f
    private const val WOOD_RUN_MIN = 0.105f
    private const val ROW_TOLERANCE = 4

    fun findSafeSide(bitmap: Bitmap): SafeSide? {
        val width = bitmap.width
        val height = bitmap.height
        if (width < 100 || height < 200) return null

        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)

        val centerX = width / 2
        val leftStart = (centerX - (width * TRUNK_HALF_WIDTH).toInt())
            .coerceIn(0, width - 1)
        val leftEnd = (centerX - (width * OUTER_X).toInt())
            .coerceIn(0, width - 1)
        val rightStart = (centerX + (width * TRUNK_HALF_WIDTH).toInt())
            .coerceIn(0, width - 1)
        val rightEnd = (centerX + (width * OUTER_X).toInt())
            .coerceIn(0, width - 1)

        val minY = (height * TRACK_TOP_Y).toInt().coerceIn(0, height - 1)
        val maxY = (height * TRACK_BOTTOM_Y).toInt().coerceIn(minY, height - 1)
        val triggerY = (height * SWITCH_TRIGGER_Y).toInt()
        val minRun = (width * WOOD_RUN_MIN).toInt().coerceAtLeast(20)

        var selectedY = -1
        var selectedLeft = 0
        var selectedRight = 0

        // The largest Y is the lowest/closest branch in the image.
        for (y in minY..maxY step 2) {
            val leftRun = maxRunAroundY(
                pixels, width, height, y, leftStart, leftEnd, direction = -1
            )
            val rightRun = maxRunAroundY(
                pixels, width, height, y, rightStart, rightEnd, direction = 1
            )

            if (max(leftRun, rightRun) >= minRun && y > selectedY) {
                selectedY = y
                selectedLeft = leftRun
                selectedRight = rightRun
            }
        }

        // We can see an upcoming branch in the tracking band, but wait until
        // it reaches head level before changing sides. This prevents the
        // one-branch-too-early behavior of the original wide action band.
        if (selectedY < triggerY) return null

        val leftDetected = selectedLeft >= minRun
        val rightDetected = selectedRight >= minRun

        return when {
            leftDetected && !rightDetected -> SafeSide.RIGHT
            rightDetected && !leftDetected -> SafeSide.LEFT
            leftDetected && rightDetected && selectedLeft > selectedRight * 1.35f -> SafeSide.RIGHT
            leftDetected && rightDetected && selectedRight > selectedLeft * 1.35f -> SafeSide.LEFT
            else -> null // Ambiguous frame: do not guess.
        }
    }

    private fun maxRunAroundY(
        pixels: IntArray,
        width: Int,
        height: Int,
        y: Int,
        startX: Int,
        endX: Int,
        direction: Int
    ): Int {
        var best = 0

        for (dy in -ROW_TOLERANCE..ROW_TOLERANCE step 2) {
            val row = (y + dy).coerceIn(0, height - 1)
            var run = 0
            var rowBest = 0

            if (direction < 0) {
                for (x in startX downTo endX) {
                    if (isWood(pixels[row * width + x])) {
                        run++
                    } else {
                        rowBest = max(rowBest, run)
                        run = 0
                    }
                }
            } else {
                for (x in startX..endX) {
                    if (isWood(pixels[row * width + x])) {
                        run++
                    } else {
                        rowBest = max(rowBest, run)
                        run = 0
                    }
                }
            }

            best = max(best, max(rowBest, run))
        }

        return best
    }

    private fun isWood(pixel: Int): Boolean {
        val r = Color.red(pixel)
        val g = Color.green(pixel)
        val b = Color.blue(pixel)
        return r > 75 && g > 30 && b < 145 &&
            r > g * 1.10f && r > b * 1.18f && r - g > 15
    }
}
