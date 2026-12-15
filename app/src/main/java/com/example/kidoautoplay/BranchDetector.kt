package com.example.kidoautoplay

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.max

/**
 * Lightweight detector for the branch closest to the player.
 *
 * Compared with the first prototype, the decision window is lower on the screen.
 * This delays the side change until the branch is approximately one row above
 * the player instead of reacting while it is still two rows away.
 *
 * The exact vertical fractions can vary by device and game layout, so they are
 * intentionally kept together here for easy calibration.
 */
object BranchDetector {
    enum class SafeSide { LEFT, RIGHT }

    // Only react in the near-player zone. The old prototype stopped at 0.67f,
    // which caused it to choose the next side about one branch row too early.
    private const val ACTION_TOP_Y = 0.71f
    private const val ACTION_BOTTOM_Y = 0.82f

    // Search between the trunk and the outer part of each branch.
    private const val TRUNK_HALF_WIDTH = 0.085f
    private const val OUTER_X = 0.43f
    private const val WOOD_RUN_MIN = 0.095f
    private const val ROW_TOLERANCE = 2

    fun findSafeSide(bitmap: Bitmap): SafeSide? {
        val width = bitmap.width
        val height = bitmap.height
        if (width < 100 || height < 200) return null

        // Read pixels in one operation; repeated Bitmap.getPixel() calls were
        // one of the larger costs in the original detector.
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)

        val centerX = width / 2
        val leftStart = (centerX - width * TRUNK_HALF_WIDTH).toInt().coerceIn(0, width - 1)
        val leftEnd = (centerX - width * OUTER_X).toInt().coerceIn(0, width - 1)
        val rightStart = (centerX + width * TRUNK_HALF_WIDTH).toInt().coerceIn(0, width - 1)
        val rightEnd = (centerX + width * OUTER_X).toInt().coerceIn(0, width - 1)

        val minY = (height * ACTION_TOP_Y).toInt().coerceIn(0, height - 1)
        val maxY = (height * ACTION_BOTTOM_Y).toInt().coerceIn(minY, height - 1)
        val minRun = (width * WOOD_RUN_MIN).toInt().coerceAtLeast(24)

        var selectedY = -1
        var selectedLeft = 0
        var selectedRight = 0

        // The lowest branch inside the near-player window is the next one to
        // react to. Branches higher up are deliberately ignored.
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

        if (selectedY < 0) return null

        val leftDetected = selectedLeft >= minRun
        val rightDetected = selectedRight >= minRun

        return when {
            leftDetected && !rightDetected -> SafeSide.RIGHT
            rightDetected && !leftDetected -> SafeSide.LEFT
            leftDetected && rightDetected && selectedLeft > selectedRight * 1.20f -> SafeSide.RIGHT
            leftDetected && rightDetected && selectedRight > selectedLeft * 1.20f -> SafeSide.LEFT
            else -> null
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
            val from: Int
            val to: Int
            val step: Int

            if (direction < 0) {
                from = startX.coerceAtMost(width - 1)
                to = endX.coerceAtLeast(0)
                step = -1
            } else {
                from = startX.coerceAtLeast(0)
                to = endX.coerceAtMost(width - 1)
                step = 1
            }

            var run = 0
            var rowBest = 0
            var x = from
            while (if (step < 0) x >= to else x <= to) {
                if (isWood(pixels[row * width + x])) {
                    run++
                } else {
                    rowBest = max(rowBest, run)
                    run = 0
                }
                x += step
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
