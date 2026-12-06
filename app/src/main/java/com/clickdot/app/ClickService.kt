package com.clickdot.app

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class ClickService : AccessibilityService() {
    companion object { var instance: ClickService? = null }

    private val h = Handler(Looper.getMainLooper())
    @Volatile var stopFlag = false

    private fun ui(f: () -> Unit) { h.post { f() } }

    fun tapSync(x: Float, y: Float) {
        val latch = CountDownLatch(1)
        h.post {
            val p = Path().apply { moveTo(x, y) }
            val g = GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(p, 0, 40)).build()
            val ok = dispatchGesture(g, object : GestureResultCallback() {
                override fun onCompleted(d: GestureDescription?) { latch.countDown() }
                override fun onCancelled(d: GestureDescription?) { latch.countDown() }
            }, null)
            if (!ok) latch.countDown()
        }
        latch.await(2, TimeUnit.SECONDS)
    }

    fun sleepMs(ms: Long) {
        var left = ms
        while (left > 0) {
            if (stopFlag) throw StopEx()
            val s = minOf(left, 50L)
            Thread.sleep(s); left -= s
        }
    }

    fun runScript(code: String) {
        if (State.running) return
        stopFlag = false; State.running = true; State.status = "يعمل..."
        ui { State.notifyChange() }
        Thread {
            State.status = try {
                Interp(this).run(code)
                if (stopFlag) "تم الإيقاف" else "انتهى ✔"
            } catch (e: StopEx) { "تم الإيقاف" }
            catch (e: ScriptError) { "خطأ — ${e.message}" }
            catch (e: Exception) { "خطأ — ${e.message}" }
            State.running = false
            ui { State.notifyChange() }
        }.start()
    }

    fun stopClicking() { stopFlag = true }

    override fun onServiceConnected() { instance = this }
    override fun onUnbind(intent: android.content.Intent?): Boolean { stopFlag = true; instance = null; return super.onUnbind(intent) }
    override fun onAccessibilityEvent(e: AccessibilityEvent?) {}
    override fun onInterrupt() {}
}
