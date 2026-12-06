package com.clickdot.app

import android.app.*
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.IBinder
import android.view.*
import android.widget.LinearLayout
import android.widget.TextView

class OverlayService : Service() {
    private lateinit var wm: WindowManager
    private lateinit var root: LinearLayout
    private lateinit var label: TextView
    private lateinit var lp: WindowManager.LayoutParams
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
        var sx = 0f; var sy = 0f; var ox = 0; var oy = 0
        root.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { sx = e.rawX; sy = e.rawY; ox = lp.x; oy = lp.y }
                MotionEvent.ACTION_MOVE -> {
                    lp.x = ox + (e.rawX - sx).toInt(); lp.y = oy + (e.rawY - sy).toInt()
                    wm.updateViewLayout(root, lp); sync()
                }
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

    override fun onDestroy() {
        State.remove(cb)
        if (created) wm.removeView(root)
        created = false; State.overlayOn = false; State.notifyChange()
        super.onDestroy()
    }
}
