package com.karatekido.bot.core

import android.util.Log
import com.karatekido.bot.service.GestureHelper

class KarateKidoEngine(
    private val gestureHelper: GestureHelper
) {
    private var currentState: GameStatus = GameStatus()
    private val engineThread: Thread
    
    var onStateChange: ((GameStatus) -> Unit)? = null
    
    init {
        engineThread = Thread({
            runEngineLoop()
        }, "KarateKidoEngineThread")
    }
    
    fun start(targetScore: Int) {
        if (currentState.state == BotState.RUNNING) return
        currentState = currentState.copy(state = BotState.RUNNING, targetScore = targetScore)
        notifyStateChange()
        if (!engineThread.isAlive) {
            engineThread.start()
        }
    }
    
    fun pause() {
        if (currentState.state == BotState.RUNNING) {
            currentState = currentState.copy(state = BotState.PAUSED)
            notifyStateChange()
        }
    }
    
    fun stop() {
        currentState = currentState.copy(state = BotState.IDLE)
        notifyStateChange()
        // Thread interruption would happen here or via loop condition check
    }
    
    private fun notifyStateChange() {
        onStateChange?.invoke(currentState)
    }
    
    private fun runEngineLoop() {
        while (currentState.state != BotState.IDLE) {
            if (currentState.state == BotState.RUNNING) {
                performAction()
                try {
                    Thread.sleep(100) // Small delay
                } catch (e: InterruptedException) {
                    break
                }
            } else if (currentState.state == BotState.PAUSED) {
                try {
                    Thread.sleep(500)
                } catch (e: InterruptedException) {
                    break
                }
            }
        }
    }
    
    private fun performAction() {
        // Basic logic simulation
        // In a real implementation, this would analyze the screen
        // and decide the next move.
        
        // Example: Random attack
        val actions = listOf("attack", "defend", "special")
        val randomAction = actions.random()
        
        val coord = GameCoordinates.getActionCoordinate(randomAction)
        if (coord != null) {
            gestureHelper.performGesture(coord.x, coord.y)
            Log.d("KarateKidoEngine", "Performed action: $randomAction at ${coord.x},${coord.y}")
        }
        
        // Update score mock
        val newScore = currentState.currentScore + 1
        if (newScore >= currentState.targetScore) {
            stop()
        } else {
            currentState = currentState.copy(currentScore = newScore)
            notifyStateChange()
        }
    }
}
