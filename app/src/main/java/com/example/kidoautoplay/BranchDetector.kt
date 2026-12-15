package com.example.kidoautoplay

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.max

/**
 * Heuristic detector. It assumes the pole is near the horizontal centre and
 * branches are brown horizontal shapes. These values MUST be calibrated against
 * a screenshot from the user's Telegram game screen.
 */
object BranchDetector {
    enum class SafeSide { LEFT, RIGHT }

    // Scan the middle/lower game area. Adjust after inspecting a real screenshot.
    private const val TOP_Y = 0.32f
    private const val BOTTOM_Y = 0.67f
    private const val TRUNK_HALF_WIDTH = 0.09f
    private const val OUTER_X = 0.40f
    private const val WOOD_RUN_MIN = 0.105f

    fun findSafeSide(bitmap: Bitmap): SafeSide? {
        val width = bitmap.width
        val height = bitmap.height
        if (width < 100 || height < 200) return null

        val centerX = width / 2
        val leftStart = centerX - (width * TRUNK_HALF_WIDTH).toInt()
        val leftEnd = centerX - (width * OUTER_X).toInt()
        val rightStart = centerX + (width * TRUNK_HALF_WIDTH).toInt()
        val rightEnd = centerX + (width * OUTER_X).toInt()

        val minY = (height * TOP_Y).toInt()
        val maxY = (height * BOTTOM_Y).toInt()
        val minRun = (width * WOOD_RUN_MIN).toInt().coerceAtLeast(20)

        var selectedY = -1
        var selectedLeft = 0
        var selectedRight = 0

        // The lowest detected branch is treated as the next branch approaching the player.
        for (y in minY..maxY step 2) {
            val leftRun = maxRunAroundY(bitmap, y, leftStart, leftEnd, -1)
            val rightRun = maxRunAroundY(bitmap, y, rightStart, rightEnd, +1)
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
            leftDetected && rightDetected && selectedLeft > selectedRight * 1.35f -> SafeSide.RIGHT
            leftDetected && rightDetected && selectedRight > selectedLeft * 1.35f -> SafeSide.LEFT
            else -> null // Uncertain: do not tap.
        }
    }

    private fun maxRunAroundY(
        bitmap: Bitmap,
        y: Int,
        startX: Int,
        endX: Int,
        direction: Int
    ): Int {
        var best = 0
        for (dy in -4..4) {
            val row = (y + dy).coerceIn(0, bitmap.height - 1)
            var run = 0
            var rowBest = 0

            if (direction < 0) {
                for (x in startX.coerceAtMost(bitmap.width - 1) downTo endX.coerceAtLeast(0)) {
                    if (isWood(bitmap.getPixel(x, row))) {
                        run++
                    } else {
                        rowBest = max(rowBest, run)
                        run = 0
                    }
                }
            } else {
                for (x in startX.coerceAtLeast(0)..endX.coerceAtMost(bitmap.width - 1)) {
                    if (isWood(bitmap.getPixel(x, row))) {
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
