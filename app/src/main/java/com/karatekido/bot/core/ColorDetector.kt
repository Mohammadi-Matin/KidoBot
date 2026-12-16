package com.karatekido.bot.core

import android.graphics.Bitmap
import android.util.Log

object ColorDetector {
    
    private const val TAG = "ColorDetector"
    
    // Color thresholds for detecting game elements
    // Format: [R, G, B], tolerance
    private const val TOLERANCE = 30
    
    fun isRed(pixel: Int): Boolean {
        val r = (pixel shr 16) and 0xFF
        val g = (pixel shr 8) and 0xFF
        val b = pixel and 0xFF
        return r > 150 && g < 100 && b < 100
    }
    
    fun isGreen(pixel: Int): Boolean {
        val r = (pixel shr 16) and 0xFF
        val g = (pixel shr 8) and 0xFF
        val b = pixel and 0xFF
        return g > 150 && r < 100 && b < 100
    }
    
    fun isBlue(pixel: Int): Boolean {
        val r = (pixel shr 16) and 0xFF
        val g = (pixel shr 8) and 0xFF
        val b = pixel and 0xFF
        return b > 150 && r < 100 && g < 100
    }
    
    fun isColorMatch(pixel: Int, targetR: Int, targetG: Int, targetB: Int): Boolean {
        val r = (pixel shr 16) and 0xFF
        val g = (pixel shr 8) and 0xFF
        val b = pixel and 0xFF
        
        return kotlin.math.abs(r - targetR) < TOLERANCE &&
               kotlin.math.abs(g - targetG) < TOLERANCE &&
               kotlin.math.abs(b - targetB) < TOLERANCE
    }
    
    fun detectElement(bitmap: Bitmap, x: Int, y: Int): String {
        if (x < 0 || x >= bitmap.width || y < 0 || y >= bitmap.height) {
            return "OUT_OF_BOUNDS"
        }
        
        val pixel = bitmap.getPixel(x, y)
        
        return when {
            isRed(pixel) -> "RED"
            isGreen(pixel) -> "GREEN"
            isBlue(pixel) -> "BLUE"
            isColorMatch(pixel, 255, 255, 255) -> "WHITE"
            isColorMatch(pixel, 0, 0, 0) -> "BLACK"
            else -> "UNKNOWN"
        }
    }
}
