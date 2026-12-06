package com.clickdot.app

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.*

class MainActivity : Activity() {
    private lateinit var editor: EditText
    private lateinit var status: TextView
    private lateinit var btnDot: Button
    private lateinit var btnRun: Button
    private val cb: () -> Unit = { refresh() }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun bg(fill: Int, r: Int, stroke: Int = Color.BLACK, sw: Int = 2) = GradientDrawable().apply {
        setColor(fill); cornerRadius = dp(r).toFloat(); setStroke(dp(sw), stroke)
    }
    private fun btn(dark: Boolean, f: () -> Unit) = Button(this).apply {
        isAllCaps = false; textSize = 14f; stateListAnimator = null
        setTextColor(if (dark) Color.WHITE else Color.BLACK)
        background = bg(if (dark) Color.BLACK else Color.WHITE, 16)
        setOnClickListener { f() }
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.WHITE)
            setPadding(dp(16), dp(16), dp(16), dp(16)); layoutDirection = View.LAYOUT_DIRECTION_LTR
        }
        val icon = ImageView(this).apply { setImageResource(R.drawable.ic_fg); background = bg(Color.BLACK, 12, Color.BLACK, 0) }
        val title = TextView(this).apply {
            text = "PyAutoGUI"; textSize = 20f; setTextColor(Color.BLACK); setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
            setPadding(dp(12), 0, 0, 0)
        }
        root.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(icon, LinearLayout.LayoutParams(dp(40), dp(40))); addView(title)
        })

        editor = EditText(this).apply {
            setText(getSharedPreferences("p", MODE_PRIVATE).getString("code", SAMPLE))
            typeface = Typeface.MONOSPACE; textSize = 14f; setTextColor(Color.BLACK)
            gravity = Gravity.TOP or Gravity.START; setHorizontallyScrolling(true)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                    InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            setPadding(dp(14), dp(12), dp(14), dp(12)); background = bg(Color.WHITE, 20)
        }
        root.addView(editor, LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = dp(12) })

        status = TextView(this).apply {
            textSize = 12f; setTextColor(Color.DKGRAY); typeface = Typeface.MONOSPACE; setPadding(dp(4), dp(8), 0, dp(8))
        }
        root.addView(status)

        btnDot = btn(false) { toggleDot() }
        val btnIns = btn(false) { insertCoords() }.apply { text = "+ إحداثيات" }
        btnRun = btn(true) { toggleRun() }
        val row = LinearLayout(this)
        for (v in listOf(btnDot, btnIns, btnRun))
            row.addView(v, LinearLayout.LayoutParams(0, dp(50), 1f).apply { marginEnd = dp(6); marginStart = dp(6) })
        root.addView(row)
        setContentView(root)
    }

    private fun toggleDot() {
        if (State.overlayOn) { stopService(Intent(this, OverlayService::class.java)); return }
        if (!Settings.canDrawOverlays(this)) { needOverlay(); return }
        startForegroundService(Intent(this, OverlayService::class.java))
    }

    private fun needOverlay() {
        toast("اسمح بالظهور فوق التطبيقات ثم ارجع")
        startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
    }

    private fun insertCoords() {
        val s = "pyautogui.click(${State.x}, ${State.y})\n"
        val at = editor.selectionStart.coerceAtLeast(0)
        editor.text.insert(at, s)
        toast("اتضافت (${State.x}, ${State.y})")
    }

    private fun toggleRun() {
        if (State.running) { ClickService.instance?.stopClicking(); return }
        val svc = ClickService.instance ?: run {
            toast("فعّل خدمة «نقطة النقر» من إمكانية الوصول")
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); return
        }
        if (!Settings.canDrawOverlays(this)) { needOverlay(); return }
        if (!State.overlayOn) startForegroundService(Intent(this, OverlayService::class.java))
        save()
        svc.runScript(editor.text.toString())
        moveTaskToBack(true)
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
    private fun save() { getSharedPreferences("p", MODE_PRIVATE).edit().putString("code", editor.text.toString()).apply() }

    private fun refresh() {
        status.text = "X: ${State.x}  Y: ${State.y}" + if (State.status.isNotEmpty()) "  ·  ${State.status}" else ""
        btnDot.text = if (State.overlayOn) "إخفاء النقطة" else "إظهار النقطة"
        btnRun.text = if (State.running) "■ إيقاف" else "▶ تشغيل"
    }

    override fun onResume() { super.onResume(); State.add(cb); refresh() }
    override fun onPause() { save(); State.remove(cb); super.onPause() }

    companion object {
        const val SAMPLE = "import pyautogui\nimport time\n\n# اضغط \"+ إحداثيات\" لإضافة مكان النقطة\nfor i in range(5):\n    pyautogui.click(540, 1200)\n    time.sleep(1)\n"
    }
}
