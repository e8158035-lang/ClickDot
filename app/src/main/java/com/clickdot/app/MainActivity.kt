package com.clickdot.app

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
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
    private lateinit var coords: TextView
    private lateinit var code: TextView
    private lateinit var stA11y: TextView
    private lateinit var stOv: TextView
    private lateinit var btnDot: Button
    private lateinit var btnGo: Button
    private lateinit var etSleep: EditText
    private lateinit var etCount: EditText
    private val cb: () -> Unit = { refresh() }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun bg(fill: Int, r: Int, stroke: Int = Color.TRANSPARENT, sw: Int = 0) = GradientDrawable().apply {
        setColor(fill); cornerRadius = dp(r).toFloat(); if (sw > 0) setStroke(dp(sw), stroke)
    }
    private fun lp(top: Int = 0) = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(top) }
    private fun txt(s: String, size: Float, color: Int = Color.BLACK, bold: Boolean = false) = TextView(this).apply {
        text = s; textSize = size; setTextColor(color); if (bold) setTypeface(null, Typeface.BOLD)
        textAlignment = View.TEXT_ALIGNMENT_VIEW_START
    }
    private fun btn(s: String, dark: Boolean, f: () -> Unit) = Button(this).apply {
        text = s; isAllCaps = false; textSize = 15f; stateListAnimator = null
        setTextColor(if (dark) Color.WHITE else Color.BLACK)
        background = bg(if (dark) Color.BLACK else Color.WHITE, 16, Color.BLACK, 2)
        setOnClickListener { f() }
    }
    private fun card(dark: Boolean) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(16), dp(18), dp(16))
        background = bg(if (dark) Color.BLACK else Color.WHITE, 24, Color.BLACK, 2)
    }
    private fun field(hint: String, v: String) = EditText(this).apply {
        setText(v); this.hint = hint; inputType = InputType.TYPE_CLASS_NUMBER; textSize = 16f
        setPadding(dp(14), dp(10), dp(14), dp(10)); background = bg(Color.WHITE, 14, Color.BLACK, 2)
        setTextColor(Color.BLACK)
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(24), dp(20), dp(32))
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        // Header
        val icon = ImageView(this).apply {
            setImageResource(R.drawable.ic_fg); background = bg(Color.BLACK, 20)
        }
        val head = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(icon, LinearLayout.LayoutParams(dp(64), dp(64)))
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL; setPadding(dp(14), 0, dp(14), 0)
                addView(txt("نقطة النقر", 24f, bold = true))
                addView(txt("أتمتة النقر على الشاشة · تعمل أوفلاين", 13f, Color.DKGRAY))
            })
        }
        col.addView(head, lp())

        // Coordinates card
        val c1 = card(true)
        c1.addView(txt("الإحداثيات الحالية", 13f, Color.LTGRAY))
        coords = txt("", 30f, Color.WHITE, true); c1.addView(coords)
        code = txt("", 13f, Color.LTGRAY).apply { typeface = Typeface.MONOSPACE; layoutDirection = View.LAYOUT_DIRECTION_LTR; textAlignment = View.TEXT_ALIGNMENT_VIEW_START }
        c1.addView(code, lp(8))
        c1.addView(btn("نسخ كود PyAutoGUI", false) {
            (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("code", code.text))
            Toast.makeText(this, "تم النسخ", Toast.LENGTH_SHORT).show()
        }, lp(12).apply { height = dp(48) })
        col.addView(c1, lp(20))

        // Permissions
        val c2 = card(false)
        c2.addView(txt("1) الصلاحيات (مرة واحدة)", 16f, bold = true))
        stA11y = txt("", 13f, Color.DKGRAY); c2.addView(stA11y, lp(8))
        c2.addView(btn("تفعيل خدمة النقر (إمكانية الوصول)", true) {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }, lp(8).apply { height = dp(50) })
        stOv = txt("", 13f, Color.DKGRAY); c2.addView(stOv, lp(14))
        c2.addView(btn("السماح بالظهور فوق التطبيقات", true) {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        }, lp(8).apply { height = dp(50) })
        col.addView(c2, lp(16))

        // Dot
        val c3 = card(false)
        c3.addView(txt("2) حدّد المكان", 16f, bold = true))
        c3.addView(txt("أظهر النقطة البيضاء، اقفل التطبيق، وحرّكها بإصبعك لأي مكان. الإحداثيات تتحدث لوحدها.", 13f, Color.DKGRAY), lp(6))
        btnDot = btn("", true) { toggleDot() }
        c3.addView(btnDot, lp(10).apply { height = dp(50) })
        col.addView(c3, lp(16))

        // Run
        val c4 = card(false)
        c4.addView(txt("3) ابدأ النقر", 16f, bold = true))
        c4.addView(txt("الانتظار بين كل نقرة (ملي ثانية) — بديل sleep", 13f, Color.DKGRAY), lp(8))
        etSleep = field("1000", "1000"); c4.addView(etSleep, lp(6))
        c4.addView(txt("عدد النقرات (0 = بلا نهاية)", 13f, Color.DKGRAY), lp(10))
        etCount = field("0", "0"); c4.addView(etCount, lp(6))
        btnGo = btn("", true) { toggleClick() }
        c4.addView(btnGo, lp(14).apply { height = dp(54) })
        col.addView(c4, lp(16))

        col.addView(txt("للإيقاف: اسحب شريط الإشعارات واضغط على إشعار «نقطة النقر».", 12f, Color.GRAY), lp(14))
        setContentView(ScrollView(this).apply { addView(col); setBackgroundColor(Color.WHITE) })
    }

    private fun toggleDot() {
        if (State.overlayOn) { stopService(Intent(this, OverlayService::class.java)); return }
        if (!Settings.canDrawOverlays(this)) { toast("اسمح بالظهور فوق التطبيقات أولاً"); return }
        startForegroundService(Intent(this, OverlayService::class.java))
    }

    private fun toggleClick() {
        if (State.running) { ClickService.instance?.stopClicking(); return }
        val svc = ClickService.instance ?: run { toast("فعّل خدمة النقر من إمكانية الوصول أولاً"); return }
        if (!State.overlayOn) { toggleDot() }
        val sleep = (etSleep.text.toString().toLongOrNull() ?: 1000L).coerceAtLeast(50L)
        val count = etCount.text.toString().toIntOrNull() ?: 0
        svc.startClicking(sleep, count)
        moveTaskToBack(true)
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    private fun refresh() {
        coords.text = "X: ${State.x}    Y: ${State.y}"
        val s = (etSleep.text.toString().toLongOrNull() ?: 1000L) / 1000.0
        code.text = "pyautogui.click(${State.x}, ${State.y})\ntime.sleep($s)"
        stA11y.text = if (ClickService.instance != null) "✔ خدمة النقر مفعّلة" else "✖ خدمة النقر غير مفعّلة"
        stOv.text = if (Settings.canDrawOverlays(this)) "✔ الظهور فوق التطبيقات مسموح" else "✖ الظهور فوق التطبيقات غير مسموح"
        btnDot.text = if (State.overlayOn) "إخفاء النقطة" else "إظهار النقطة"
        btnGo.text = if (State.running) "إيقاف النقر" else "ابدأ النقر التلقائي"
    }

    override fun onResume() { super.onResume(); State.add(cb); refresh() }
    override fun onPause() { State.remove(cb); super.onPause() }
}
