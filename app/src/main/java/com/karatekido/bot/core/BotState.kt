package com.karatekido.bot.core

enum class BotState {
    IDLE,
    RUNNING,
    PAUSED,
    ERROR
}

data class GameStatus(
    val state: BotState = BotState.IDLE,
    val currentScore: Int = 0,
    val targetScore: Int = 0,
    val message: String = ""
)
