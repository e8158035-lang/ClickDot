package com.clickdot.app

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.DisplayMetrics
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class ClickService : AccessibilityService() {
    companion object { var instance: ClickService? = null }

    private val h = Handler(Looper.getMainLooper())
    @Volatile var stopFlag = false
    private var held: GestureDescription.StrokeDescription? = null
    private var hx = 0f
    private var hy = 0f
    val isHeld: Boolean get() = held != null

    private fun ui(f: () -> Unit) { h.post { f() } }

    private fun <T> onMain(f: () -> T): T? {
        val latch = CountDownLatch(1)
        var r: T? = null
        h.post { r = try { f() } catch (e: Exception) { null }; latch.countDown() }
        latch.await(3, TimeUnit.SECONDS)
        return r
    }

    private fun dispatchSync(sd: GestureDescription.StrokeDescription, ms: Long) {
        val latch = CountDownLatch(1)
        h.post {
            val ok = dispatchGesture(GestureDescription.Builder().addStroke(sd).build(),
                object : GestureResultCallback() {
                    override fun onCompleted(d: GestureDescription?) { latch.countDown() }
                    override fun onCancelled(d: GestureDescription?) { latch.countDown() }
                }, null)
            if (!ok) latch.countDown()
        }
        latch.await(ms + 2000, TimeUnit.MILLISECONDS)
    }

    fun gesture(pts: List<Pair<Float, Float>>, ms: Long) {
        val p = Path().apply {
            moveTo(pts[0].first, pts[0].second)
            for (q in pts.drop(1)) lineTo(q.first, q.second)
        }
        val d = ms.coerceIn(1L, 60000L)
        dispatchSync(GestureDescription.StrokeDescription(p, 0, d), d)
    }

    fun down(x: Float, y: Float) {
        releaseHold()
        val s = GestureDescription.StrokeDescription(Path().apply { moveTo(x, y) }, 0, 50, true)
        held = s; hx = x; hy = y; dispatchSync(s, 50)
    }

    fun holdMove(x: Float, y: Float, ms: Long) {
        val h0 = held ?: return
        val d = ms.coerceIn(1L, 60000L)
        val s = h0.continueStroke(Path().apply { moveTo(hx, hy); lineTo(x, y) }, 0, d, true)
        held = s; hx = x; hy = y; dispatchSync(s, d)
    }

    fun releaseHold() {
        val h0 = held ?: return
        held = null
        dispatchSync(h0.continueStroke(Path().apply { moveTo(hx, hy) }, 0, 50, false), 50)
    }

    fun screen(): Pair<Int, Int> {
        val dm = DisplayMetrics()
        @Suppress("DEPRECATION")
        (getSystemService(WINDOW_SERVICE) as WindowManager).defaultDisplay.getRealMetrics(dm)
        return dm.widthPixels to dm.heightPixels
    }

    private fun scan(n: AccessibilityNodeInfo, needFocus: Boolean): AccessibilityNodeInfo? {
        if (n.isEditable && (!needFocus || n.isFocused)) return n
        for (i in 0 until n.childCount) {
            val c = n.getChild(i) ?: continue
            scan(c, needFocus)?.let { return it }
        }
        return null
    }

    private fun focus(): AccessibilityNodeInfo? {
        val root = rootInActiveWindow ?: return null
        root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.let { return it }
        root.findFocus(AccessibilityNodeInfo.FOCUS_ACCESSIBILITY)?.takeIf { it.isEditable }?.let { return it }
        return scan(root, true) ?: scan(root, false)
    }

    private fun retry(f: () -> Boolean): Boolean {
        repeat(6) { if (f()) return true; Thread.sleep(300) }
        return false
    }

    private fun curText(n: AccessibilityNodeInfo): String =
        if (n.isShowingHintText) "" else (n.text?.toString() ?: "")

    private fun setText(n: AccessibilityNodeInfo, s: String): Boolean {
        val b = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, s) }
        val ok = n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b)
        val sel = Bundle().apply {
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, s.length)
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, s.length)
        }
        n.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, sel)
        return ok
    }

    fun typeText(s: String): Boolean = retry {
        onMain {
            val n = focus()
            if (n == null) false else setText(n, curText(n) + s)
        } ?: false
    }

    fun backspace(): Boolean = onMain {
        val n = focus()
        if (n == null) false else setText(n, curText(n).dropLast(1))
    } ?: false

    fun enter(): Boolean = onMain {
        val n = focus()
        if (n == null) false
        else if (Build.VERSION.SDK_INT >= 30)
            n.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
        else setText(n, curText(n) + "\n")
    } ?: false

    fun nodeAct(kind: String): Boolean = onMain {
        val n = focus()
        if (n == null) false else when (kind) {
            "copy" -> n.performAction(AccessibilityNodeInfo.ACTION_COPY)
            "paste" -> n.performAction(AccessibilityNodeInfo.ACTION_PASTE)
            "cut" -> n.performAction(AccessibilityNodeInfo.ACTION_CUT)
            else -> n.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, Bundle().apply {
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, 0)
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, curText(n).length)
            })
        }
    } ?: false

    fun globalAct(a: Int): Boolean = onMain { performGlobalAction(a) } ?: false

    fun say(s: String) { State.status = s; ui { State.notifyChange() } }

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
