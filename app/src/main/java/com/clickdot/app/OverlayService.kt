package com.clickdot.app

import android.app.*
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.IBinder
import android.view.*
import android.widget.*
import kotlin.math.abs

class OverlayService : Service() {
    private lateinit var wm: WindowManager
    private lateinit var root: LinearLayout
    private lateinit var label: TextView
    private lateinit var lp: WindowManager.LayoutParams
    private var panel: View? = null
    private var created = false
    private var d = 1f
    private fun dp(v: Int) = (v * d).toInt()

    private val cb: () -> Unit = {
        if (created) {
            val nt = State.running
            val has = lp.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE != 0
            if (nt != has) {
                lp.flags = if (nt) lp.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                else lp.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
                wm.updateViewLayout(root, lp)
            }
            root.alpha = if (nt) 0.55f else 1f
            if (nt) hidePanel()
        }
    }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        if (i?.action == "STOP") {
            ClickService.instance?.stopClicking(); stopSelf(); return START_NOT_STICKY
        }
        startForeground(1, notification())
        if (!created) setup()
        return START_STICKY
    }

    private fun notification(): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("dot", "النقطة العائمة", NotificationManager.IMPORTANCE_LOW))
        val stop = PendingIntent.getService(this, 0, Intent(this, OverlayService::class.java).setAction("STOP"),
            PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, "dot").setSmallIcon(R.drawable.ic_fg)
            .setContentTitle("نقطة النقر تعمل").setContentText("اضغط لإيقاف النقر وإخفاء النقطة")
            .setContentIntent(stop).build()
    }

    private fun setup() {
        d = resources.displayMetrics.density
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        val dot = View(this).apply {
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.WHITE); setStroke(dp(3), Color.BLACK) }
            elevation = dp(6).toFloat()
        }
        label = TextView(this).apply {
            setTextColor(Color.WHITE); textSize = 11f; setPadding(dp(10), dp(3), dp(10), dp(3))
            background = GradientDrawable().apply { setColor(Color.BLACK); cornerRadius = dp(12).toFloat() }
        }
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            addView(dot, LinearLayout.LayoutParams(dp(48), dp(48)))
            addView(label, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(4) })
        }
        lp = WindowManager.LayoutParams(dp(120), -2, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT)
        lp.gravity = Gravity.TOP or Gravity.START
        lp.x = State.x - dp(60); lp.y = State.y - dp(24)
        var sx = 0f; var sy = 0f; var ox = 0; var oy = 0; var moved = false; var t0 = 0L
        val slop = dp(8)
        root.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { sx = e.rawX; sy = e.rawY; ox = lp.x; oy = lp.y; moved = false; t0 = System.currentTimeMillis() }
                MotionEvent.ACTION_MOVE -> {
                    if (!moved && (abs(e.rawX - sx) > slop || abs(e.rawY - sy) > slop)) moved = true
                    if (moved) {
                        lp.x = ox + (e.rawX - sx).toInt(); lp.y = oy + (e.rawY - sy).toInt()
                        wm.updateViewLayout(root, lp); sync()
                    }
                }
                MotionEvent.ACTION_UP -> if (!moved && System.currentTimeMillis() - t0 < 500) showPanel()
            }
            true
        }
        wm.addView(root, lp)
        created = true; State.overlayOn = true
        State.add(cb); sync()
    }

    private fun sync() {
        State.x = lp.x + dp(60); State.y = lp.y + dp(24)
        label.text = "X:${State.x}  Y:${State.y}"
        State.notifyChange()
    }

    // ---------- لوحة حفظ النقطة (بتظهر لما تضغط على النقطة) ----------
    private fun rounded(fill: Int, r: Int) = GradientDrawable().apply {
        setColor(fill); cornerRadius = dp(r).toFloat(); setStroke(dp(2), Color.BLACK)
    }

    private fun showPanel() {
        if (panel != null || State.running) return
        val px = State.x; val py = State.y
        val title = TextView(this).apply {
            text = "X: $px    Y: $py"; textSize = 20f; setTextColor(Color.BLACK)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        val et = EditText(this).apply {
            hint = "اسم النقطة"; setHintTextColor(Color.GRAY); setTextColor(Color.BLACK)
            setText("نقطة ${Store.points(this@OverlayService).size + 1}"); setSelectAllOnFocus(true); setSingleLine()
            setPadding(dp(14), dp(10), dp(14), dp(10)); background = rounded(Color.WHITE, 14)
        }
        fun save() {
            val n = Store.clean(et.text.toString())
            if (n.isEmpty()) { Toast.makeText(this, "اكتب اسم", Toast.LENGTH_SHORT).show(); return }
            val upd = Store.savePoint(this, n, px, py)
            Toast.makeText(this, if (upd) "اتحدّثت «$n»" else "اتحفظت «$n»  ($px, $py)", Toast.LENGTH_LONG).show()
            hidePanel()
        }
        fun b(t: String, dark: Boolean, f: () -> Unit) = Button(this).apply {
            text = t; isAllCaps = false; stateListAnimator = null
            setTextColor(if (dark) Color.WHITE else Color.BLACK); background = rounded(if (dark) Color.BLACK else Color.WHITE, 14)
            setOnClickListener { f() }
        }
        val row = LinearLayout(this).apply {
            addView(b("حفظ", true) { save() }, LinearLayout.LayoutParams(0, dp(46), 1f).apply { marginEnd = dp(6) })
            addView(b("إلغاء", false) { hidePanel() }, LinearLayout.LayoutParams(0, dp(46), 1f))
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(16), dp(18), dp(16))
            background = rounded(Color.WHITE, 24); layoutDirection = View.LAYOUT_DIRECTION_RTL
            addView(title)
            addView(et, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
            addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
        }
        val plp = WindowManager.LayoutParams(dp(310), -2, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT)
        plp.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL; plp.y = dp(90)
        plp.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN
        wm.addView(box, plp); panel = box
    }

    private fun hidePanel() {
        panel?.let { try { wm.removeView(it) } catch (e: Exception) { } }
        panel = null
    }

    override fun onDestroy() {
        State.remove(cb)
        hidePanel()
        if (created) wm.removeView(root)
        created = false; State.overlayOn = false; State.notifyChange()
        super.onDestroy()
    }
}
