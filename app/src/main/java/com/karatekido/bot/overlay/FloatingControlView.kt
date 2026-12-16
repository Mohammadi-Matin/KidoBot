package com.karatekido.bot.overlay

import android.content.Context
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import com.karatekido.bot.R
import com.karatekido.bot.core.KarateKidoEngine

class FloatingControlView(context: Context) : FrameLayout(context) {
    
    private var initialX: Int = 0
    private var initialY: Int = 0
    private var initialTouchX: Float = 0f
    private var initialTouchY: Float = 0f
    
    private var engine: KarateKidoEngine? = null
    
    init {
        LayoutInflater.from(context).inflate(R.layout.layout_floating_controls, this, true)
        
        setupDragListener()
        setupButtons()
    }
    
    fun setEngine(engine: KarateKidoEngine) {
        this.engine = engine
    }
    
    private fun setupDragListener() {
        this.setOnTouchListener { v, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = this.x.toInt()
                    initialY = this.y.toInt()
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - initialTouchX
                    val dy = event.rawY - initialTouchY
                    this.x = initialX + dx
                    this.y = initialY + dy
                    true
                }
                else -> false
            }
        }
    }
    
    private fun setupButtons() {
        findViewById<View>(R.id.btn_start)?.setOnClickListener {
            engine?.start(10) // Example target score
        }
        
        findViewById<View>(R.id.btn_stop)?.setOnClickListener {
            engine?.stop()
        }
    }
}
