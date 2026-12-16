package com.karatekido.bot.service

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import com.karatekido.bot.core.KarateKidoEngine
import com.karatekido.bot.overlay.FloatingControlView

class KarateKidoAccessibilityService : AccessibilityService() {
    
    companion object {
        private var instance: KarateKidoAccessibilityService? = null
        val getInstance: KarateKidoAccessibilityService?
            get() = instance
    }
    
    private lateinit var engine: KarateKidoEngine
    private lateinit var gestureHelper: GestureHelper
    private var floatingView: FloatingControlView? = null
    
    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        
        gestureHelper = GestureHelper(this)
        engine = KarateKidoEngine(gestureHelper)
    }
    
    fun showFloatingControls() {
        if (floatingView == null) {
            floatingView = FloatingControlView(this)
            floatingView?.setEngine(engine)
            // Add view to window manager
        }
    }
    
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Handle game events if necessary
    }
    
    override fun onInterrupt() {
        engine.stop()
    }
    
    override fun onDestroy() {
        super.onDestroy()
        instance = null
    }
}
