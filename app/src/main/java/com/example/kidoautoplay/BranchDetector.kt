package com.example.kidoautoplay

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.max

/**
 * Fast, color-based detector for the branch nearest to the player.
 *
 * The scan band is shifted slightly lower than the first working prototype.
 * This is intentionally a moderate adjustment, not the very narrow bottom
 * band used by the failed v0.2 build. Calibrate these fractions against a
 * screenshot from the target phone/game layout.
 */
object BranchDetector {
    enum class SafeSide { LEFT, RIGHT }

    // Previous working band was 0.32f..0.67f. Shift it down by one row's
    // approximate spacing while retaining overlap with the old detection area.
    private const val TOP_Y = 0.40f
    private const val BOTTOM_Y = 0.75f

    private const val TRUNK_HALF_WIDTH = 0.09f
    private const val OUTER_X = 0.40f
    private const val WOOD_RUN_MIN = 0.105f

    fun findSafeSide(bitmap: Bitmap): SafeSide? {
        val width = bitmap.width
        val height = bitmap.height
        if (width < 100 || height < 200) return null

        // Read pixels in one native call instead of calling getPixel() in the
        // innermost loop. This keeps the original detection logic but reduces
        // per-pixel overhead.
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

        val minY = (height * TOP_Y).toInt().coerceIn(0, height - 1)
        val maxY = (height * BOTTOM_Y).toInt().coerceIn(minY, height - 1)
        val minRun = (width * WOOD_RUN_MIN).toInt().coerceAtLeast(20)

        var selectedY = -1
        var selectedLeft = 0
        var selectedRight = 0

        // As in the original working version, select the lowest detected row.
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
            leftDetected && rightDetected && selectedLeft > selectedRight * 1.35f -> SafeSide.RIGHT
            leftDetected && rightDetected && selectedRight > selectedLeft * 1.35f -> SafeSide.LEFT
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

        for (dy in -4..4) {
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
