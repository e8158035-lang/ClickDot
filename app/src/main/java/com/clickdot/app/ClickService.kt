package com.clickdot.app

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent

class ClickService : AccessibilityService() {
    companion object { var instance: ClickService? = null }

    private val h = Handler(Looper.getMainLooper())
    private var interval = 1000L
    private var left = 0
    private var infinite = true

    private val tick = object : Runnable {
        override fun run() {
            if (!State.running) return
            tap(State.x.toFloat(), State.y.toFloat())          // pyautogui.click(x, y)
            if (!infinite) { left--; if (left <= 0) { stopClicking(); return } }
            h.postDelayed(this, interval)                       // time.sleep(interval)
        }
    }

    private fun tap(x: Float, y: Float) {
        val p = Path().apply { moveTo(x, y) }
        val g = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(p, 0, 40)).build()
        dispatchGesture(g, null, null)
    }

    fun startClicking(intervalMs: Long, count: Int) {
        interval = intervalMs; infinite = count <= 0; left = count
        State.running = true; State.notifyChange()
        h.postDelayed(tick, 400)
    }

    fun stopClicking() {
        h.removeCallbacks(tick)
        State.running = false; State.notifyChange()
    }

    override fun onServiceConnected() { instance = this }
    override fun onUnbind(intent: android.content.Intent?): Boolean { stopClicking(); instance = null; return super.onUnbind(intent) }
    override fun onAccessibilityEvent(e: AccessibilityEvent?) {}
    override fun onInterrupt() {}
}
