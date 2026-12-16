package com.karatekido.bot.core

data class Coordinates(
    val x: Int,
    val y: Int
)

object GameCoordinates {
    // Preset coordinates for common game elements (normalized 0-1 or specific logic)
    // These would typically be populated based on screen resolution and game layout
    
    val ATTACK_BUTTON = Coordinates(900, 1800)
    val DEFEND_BUTTON = Coordinates(100, 1800)
    val SPECIAL_BUTTON = Coordinates(500, 1800)
    
    val PLAYER_POSITION = Coordinates(540, 960)
    val ENEMY_POSITION = Coordinates(540, 480)
    
    fun getActionCoordinate(action: String): Coordinates? {
        return when(action) {
            "attack" -> ATTACK_BUTTON
            "defend" -> DEFEND_BUTTON
            "special" -> SPECIAL_BUTTON
            else -> null
        }
    }
}
