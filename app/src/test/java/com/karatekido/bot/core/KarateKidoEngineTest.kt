package com.karatekido.bot.core

import org.junit.Test
import org.junit.Assert.*

class KarateKidoEngineTest {
    @Test
    fun testInitialStatus() {
        val status = GameStatus()
        assertEquals(BotState.IDLE, status.state)
    }
}
