package com.clickdot.app

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.*

class MainActivity : Activity() {
    private lateinit var content: FrameLayout
    private lateinit var tabBtns: List<Button>
    private lateinit var editorView: View
    private lateinit var editor: EditText
    private lateinit var status: TextView
    private lateinit var nameLabel: TextView
    private lateinit var btnDot: Button
    private lateinit var btnRun: Button
    private var curName: String? = null
    private var tab = 0
    private val cb: () -> Unit = { refreshEditor() }

    // ---------- helpers ----------
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun bg(fill: Int, r: Int, stroke: Int = Color.BLACK, sw: Int = 2) = GradientDrawable().apply {
        setColor(fill); cornerRadius = dp(r).toFloat(); if (sw > 0) setStroke(dp(sw), stroke)
    }
    private fun btn(text: String, dark: Boolean, f: () -> Unit) = Button(this).apply {
        this.text = text; isAllCaps = false; textSize = 14f; stateListAnimator = null
        setTextColor(if (dark) Color.WHITE else Color.BLACK)
        background = bg(if (dark) Color.BLACK else Color.WHITE, 16)
        setOnClickListener { f() }
    }
    private fun tv(s: String, size: Float = 14f, color: Int = Color.BLACK, bold: Boolean = false) = TextView(this).apply {
        text = s; textSize = size; setTextColor(color); if (bold) setTypeface(null, Typeface.BOLD)
        textAlignment = View.TEXT_ALIGNMENT_VIEW_START
    }
    private fun card() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(14), dp(16), dp(14))
        background = bg(Color.WHITE, 20)
    }
    private fun lp(top: Int = 0) = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(top) }
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
    private fun scroll(inner: LinearLayout) = ScrollView(this).apply {
        addView(inner.apply { setPadding(0, dp(4), 0, dp(12)); layoutDirection = View.LAYOUT_DIRECTION_RTL })
    }

    // ---------- permission state ----------
    private fun a11yOn(): Boolean {
        val s = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        return s.split(':').any { it.startsWith(packageName) && it.endsWith("ClickService") }
    }
    private fun overlayOn() = Settings.canDrawOverlays(this)
    private fun notifOn() = Build.VERSION.SDK_INT < 33 ||
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    private fun batteryOn() = (getSystemService(POWER_SERVICE) as PowerManager).isIgnoringBatteryOptimizations(packageName)
    private fun ready() = a11yOn() && overlayOn()

    // ---------- lifecycle ----------
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.WHITE)
            setPadding(dp(16), dp(14), dp(16), dp(12)); layoutDirection = View.LAYOUT_DIRECTION_LTR
        }
        val icon = ImageView(this).apply { setImageResource(R.drawable.ic_fg); background = bg(Color.BLACK, 12, Color.BLACK, 0) }
        root.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(icon, LinearLayout.LayoutParams(dp(38), dp(38)))
            addView(tv("PyAutoGUI", 19f, bold = true).apply { typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD); setPadding(dp(12), 0, 0, 0) })
        })

        val names = listOf("المحرر", "المحفوظات", "الأذونات", "الشرح")
        tabBtns = names.mapIndexed { i, n -> btn(n, false) { showTab(i) }.apply { textSize = 13f; setPadding(0, 0, 0, 0) } }
        root.addView(LinearLayout(this).apply {
            tabBtns.forEach { addView(it, LinearLayout.LayoutParams(0, dp(42), 1f).apply { marginStart = dp(3); marginEnd = dp(3) }) }
        }, lp(12))

        content = FrameLayout(this)
        root.addView(content, LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = dp(12) })
        setContentView(root)

        buildEditor()
        showTab(if (ready()) 0 else 2)
    }

    override fun onResume() {
        super.onResume(); State.add(cb); refreshEditor()
        if (tab == 1 || tab == 2) showTab(tab)
    }
    override fun onPause() { saveDraft(); State.remove(cb); super.onPause() }

    private fun saveDraft() {
        getSharedPreferences("p", MODE_PRIVATE).edit()
            .putString("code", editor.text.toString()).putString("name", curName).apply()
    }

    // ---------- tabs ----------
    private fun showTab(i: Int) {
        tab = i
        tabBtns.forEachIndexed { k, bt ->
            bt.setTextColor(if (k == i) Color.WHITE else Color.BLACK)
            bt.background = bg(if (k == i) Color.BLACK else Color.WHITE, 14)
        }
        content.removeAllViews()
        content.addView(when (i) { 0 -> editorView; 1 -> savedView(); 2 -> permsView(); else -> helpView() },
            FrameLayout.LayoutParams(-1, -1))
    }

    // ---------- editor ----------
    private fun buildEditor() {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        nameLabel = tv("", 12f, Color.DKGRAY).apply { typeface = Typeface.MONOSPACE; setPadding(dp(4), 0, 0, dp(6)) }
        col.addView(nameLabel)
        val prefs = getSharedPreferences("p", MODE_PRIVATE)
        curName = prefs.getString("name", null)
        editor = EditText(this).apply {
            setText(prefs.getString("code", SAMPLE))
            typeface = Typeface.MONOSPACE; textSize = 14f; setTextColor(Color.BLACK)
            gravity = Gravity.TOP or Gravity.START; setHorizontallyScrolling(true)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                    InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            setPadding(dp(14), dp(12), dp(14), dp(12)); background = bg(Color.WHITE, 20)
        }
        col.addView(editor, LinearLayout.LayoutParams(-1, 0, 1f))
        status = tv("", 12f, Color.DKGRAY).apply { typeface = Typeface.MONOSPACE; setPadding(dp(4), dp(8), 0, dp(8)) }
        col.addView(status)

        btnDot = btn("", false) { toggleDot() }
        btnRun = btn("", true) { toggleRun() }
        val ins = btn("+ إحداثيات", false) { insertCoords() }
        val r1 = LinearLayout(this)
        listOf(btnDot, ins, btnRun).forEach { r1.addView(it, LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginStart = dp(4); marginEnd = dp(4) }) }
        col.addView(r1)
        val r2 = LinearLayout(this)
        listOf(btn("حفظ باسم", false) { saveDialog() }, btn("إدراج نقطة", false) { pickPoint() }, btn("ملف جديد", false) { newFile() }).forEach {
            r2.addView(it, LinearLayout.LayoutParams(0, dp(44), 1f).apply { marginStart = dp(4); marginEnd = dp(4); topMargin = dp(8) })
        }
        col.addView(r2)
        editorView = col
    }

    private fun refreshEditor() {
        if (!::status.isInitialized) return
        status.text = "X: ${State.x}  Y: ${State.y}" + if (State.status.isNotEmpty()) "  ·  ${State.status}" else ""
        btnDot.text = if (State.overlayOn) "إخفاء النقطة" else "إظهار النقطة"
        btnRun.text = if (State.running) "■ إيقاف" else "▶ تشغيل"
        nameLabel.text = "الملف: ${curName ?: "بدون اسم"}"
    }

    private fun toggleDot() {
        if (State.overlayOn) { stopService(Intent(this, OverlayService::class.java)); return }
        if (!overlayOn()) { toast("اسمح بالظهور فوق التطبيقات أولاً"); showTab(2); return }
        startForegroundService(Intent(this, OverlayService::class.java))
    }

    private fun insertCoords() {
        val at = editor.selectionStart.coerceAtLeast(0)
        editor.text.insert(at, "pyautogui.click(${State.x}, ${State.y})\n")
        toast("اتضافت (${State.x}, ${State.y})")
    }

    private fun toggleRun() {
        if (State.running) { ClickService.instance?.stopClicking(); return }
        val svc = ClickService.instance
        if (svc == null || !overlayOn()) { toast("كمّل الأذونات الأول"); showTab(2); return }
        if (!State.overlayOn) startForegroundService(Intent(this, OverlayService::class.java))
        saveDraft()
        svc.runScript(editor.text.toString())
        moveTaskToBack(true)
    }

    private fun saveDialog() {
        val et = EditText(this).apply { setText(curName ?: ""); hint = "اسم السكربت"; setSingleLine(); setPadding(dp(20), dp(14), dp(20), dp(14)) }
        AlertDialog.Builder(this).setTitle("حفظ باسم").setView(et)
            .setPositiveButton("حفظ") { _, _ ->
                val n = et.text.toString().trim()
                if (n.isEmpty()) { toast("اكتب اسم"); return@setPositiveButton }
                val updated = Store.save(this, n, editor.text.toString())
                curName = n; refreshEditor(); toast(if (updated) "اتحدّث «$n»" else "اتحفظ «$n»")
            }.setNegativeButton("إلغاء", null).show()
    }

    private fun insertPoint(name: String) {
        val at = editor.selectionStart.coerceAtLeast(0)
        editor.text.insert(at, "pyautogui.click(\"$name\")\n")
        toast("اتضاف click(\"$name\")")
    }

    private fun pickPoint() {
        val pts = Store.points(this)
        if (pts.isEmpty()) { toast("مفيش نقط محفوظة. اضغط على النقطة البيضاء عشان تحفظ مكان"); return }
        AlertDialog.Builder(this).setTitle("اختار نقطة")
            .setItems(pts.map { "${it.name}   (${it.x}, ${it.y})" }.toTypedArray()) { _, i -> insertPoint(pts[i].name) }
            .setNegativeButton("إلغاء", null).show()
    }

    private fun newFile() {
        editor.setText(""); curName = null; refreshEditor(); toast("ملف جديد")
    }

    // ---------- saved ----------
    private fun savedView(): View {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val pts = Store.points(this)
        col.addView(tv("النقط المحفوظة (${pts.size})", 16f, bold = true))
        if (pts.isEmpty()) col.addView(tv("لسه مفيش نقط. شغّل النقطة البيضاء، حركها، واضغط عليها عشان تحفظ مكانها باسم.", 13f, Color.DKGRAY), lp(8))
        for (p in pts) {
            val c = card()
            c.addView(tv(p.name, 16f, bold = true))
            c.addView(tv("X: ${p.x}   Y: ${p.y}", 13f, Color.DKGRAY).apply { typeface = Typeface.MONOSPACE })
            val row = LinearLayout(this)
            listOf(
                btn("إدراج في الكود", true) { showTab(0); insertPoint(p.name) },
                btn("حذف", false) {
                    AlertDialog.Builder(this).setTitle("حذف «${p.name}»؟")
                        .setPositiveButton("حذف") { _, _ -> Store.deletePoint(this, p.name); showTab(1) }
                        .setNegativeButton("إلغاء", null).show()
                }
            ).forEach { row.addView(it, LinearLayout.LayoutParams(0, dp(42), 1f).apply { marginStart = dp(3); marginEnd = dp(3) }) }
            c.addView(row, lp(10))
            col.addView(c, lp(10))
        }
        val list = Store.all(this)
        col.addView(tv("الأكواد المحفوظة (${list.size})", 16f, bold = true), lp(22))
        if (list.isEmpty()) col.addView(tv("لسه مفيش أكواد محفوظة. اكتب كود في المحرر واضغط «حفظ باسم».", 13f, Color.DKGRAY), lp(10))
        for ((name, code) in list) {
            val c = card()
            c.addView(tv(name, 16f, bold = true))
            val lines = code.lines().count { it.isNotBlank() && !it.trim().startsWith("import") && !it.trim().startsWith("#") }
            c.addView(tv("$lines أمر", 12f, Color.DKGRAY))
            val row = LinearLayout(this)
            val open = { editor.setText(code); curName = name; refreshEditor() }
            listOf(
                btn("فتح", false) { open(); showTab(0) },
                btn("▶ تشغيل", true) { open(); showTab(0); toggleRun() },
                btn("حذف", false) {
                    AlertDialog.Builder(this).setTitle("حذف «$name»؟")
                        .setPositiveButton("حذف") { _, _ -> Store.delete(this, name); if (curName == name) curName = null; showTab(1) }
                        .setNegativeButton("إلغاء", null).show()
                }
            ).forEach { row.addView(it, LinearLayout.LayoutParams(0, dp(42), 1f).apply { marginStart = dp(3); marginEnd = dp(3) }) }
            c.addView(row, lp(10))
            col.addView(c, lp(10))
        }
        return scroll(col)
    }

    // ---------- permissions ----------
    private fun permRow(col: LinearLayout, title: String, hint: String, state: String?, action: String, f: () -> Unit) {
        val c = card()
        val head = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        head.addView(tv(title, 15f, bold = true), LinearLayout.LayoutParams(0, -2, 1f))
        if (state != null) head.addView(tv(state, 14f, Color.BLACK, true))
        c.addView(head)
        c.addView(tv(hint, 12f, Color.DKGRAY), lp(4))
        val done = state?.startsWith("✔") == true
        c.addView(btn(action, !done, f), lp(10).apply { height = dp(44) })
        col.addView(c, lp(10))
    }

    private fun permsView(): View {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(tv(if (ready()) "✔ جاهز للتشغيل" else "كمّل الخطوات بالترتيب", 17f, bold = true))
        col.addView(tv("كل خطوة بتفتح صفحة الإعدادات، فعّل وارجع للتطبيق وهيتحدّث الوضع لوحده.", 12f, Color.DKGRAY), lp(4))

        if (Build.VERSION.SDK_INT >= 33) permRow(col, "1) السماح بالإعدادات المقيّدة",
            "اضغط الزر ← ⋮ (فوق على الشمال) ← «السماح بالإعدادات المقيّدة». لو مش ظاهر، جرّب الخطوة 2 مرة (هتتمنع) وارجع هنا.",
            null, "فتح صفحة التطبيق") {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        }
        permRow(col, "2) إمكانية الوصول", "بتخلي التطبيق يضغط على الشاشة. ادخل «التطبيقات المثبّتة» ← «نقطة النقر» ← شغّلها.",
            if (a11yOn()) "✔ مفعّل" else "✖ مقفول", "فتح إمكانية الوصول") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        permRow(col, "3) الظهور فوق التطبيقات", "عشان النقطة البيضاء تفضل ظاهرة فوق أي تطبيق.",
            if (overlayOn()) "✔ مسموح" else "✖ مقفول", "فتح الإعداد") {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        }
        permRow(col, "4) الإشعارات", "عشان يظهر إشعار «نقطة النقر» اللي بتوقّف منه السكربت.",
            if (notifOn()) "✔ مسموح" else "✖ محظور", "السماح بالإشعارات") {
            if (Build.VERSION.SDK_INT >= 33 && !notifOn()) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
            else startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
        }
        permRow(col, "5) البطارية (اختياري)", "لو السكربتات الطويلة بتقف لوحدها، اختار «غير مقيّد» للتطبيق.",
            if (batteryOn()) "✔ غير مقيّد" else "—", "فتح إعداد البطارية") {
            startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }
        return scroll(col)
    }

    override fun onRequestPermissionsResult(code: Int, p: Array<out String>, r: IntArray) {
        super.onRequestPermissionsResult(code, p, r); if (tab == 2) showTab(2)
    }

    // ---------- help ----------
    private fun helpView(): View {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fun section(title: String, body: String, mono: Boolean = false) {
            val c = card()
            c.addView(tv(title, 16f, bold = true))
            c.addView(tv(body, 14f, Color.DKGRAY).apply {
                setLineSpacing(0f, 1.25f)
                if (mono) { typeface = Typeface.MONOSPACE; layoutDirection = View.LAYOUT_DIRECTION_LTR }
            }, lp(8))
            col.addView(c, lp(10))
        }
        section("التطبيق بيعمل إيه؟", "بيضغط على الشاشة مكانك أوتوماتيك. إنت بتحدد المكان بالنقطة البيضاء، والتطبيق بيكتبلك الكود.")
        section("٣ خطوات بس",
            "١) من تبويب «الأذونات» فعّل كل الخطوات.\n\n" +
            "٢) في «المحرر» اضغط «إظهار النقطة»، اقفل التطبيق، وحرّك النقطة على المكان اللي عايز تضغط عليه. ارجع واضغط «+ إحداثيات».\n\n" +
            "٣) اضغط «▶ تشغيل».\n\n" +
            "للإيقاف: زر «■ إيقاف» أو إشعار «نقطة النقر».")
        section("حفظ مكان باسم",
            "١) حرّك النقطة على المكان.\n" +
            "٢) اضغط عليها ضغطة واحدة: هتظهر الإحداثيات وخانة الاسم.\n" +
            "٣) اكتب اسم (مثلاً: زر الشراء) واضغط «حفظ».\n\n" +
            "هتلاقيه في تبويب «المحفوظات». في الكود اكتب اسمه بدل الأرقام، أو اضغط «إدراج نقطة» في المحرر.")
        section("الأوامر",
            "pyautogui.click(540, 1200)\n  ← اضغط على إحداثيات\n\npyautogui.click(\"زر الشراء\")\n  ← اضغط على نقطة محفوظة\n\ntime.sleep(2)\n  ← استنى ثانيتين\n\n" +
            "click() من غير أي حاجة = اضغط مكان النقطة.", true)
        section("التكرار",
            "for i in range(10):\n    pyautogui.click(\"زر الشراء\")\n    time.sleep(1)\n\n" +
            "ده بيضغط 10 مرات. ولو عايز بلا نهاية استخدم while True: بدل for.", true)
        section("حفظ الأكواد",
            "اضغط «حفظ باسم» واكتب اسم. هتلاقيه في تبويب «المحفوظات» وتقدر تفتحه أو تشغّله أو تحذفه.")
        section("ملاحظات",
            "• كل سطر لازم يكون في الأوامر اللي فوق، وأي حاجة تانية بتظهر لك كخطأ مع رقم السطر.\n" +
            "• لو Play Protect سألك وقت التثبيت: «تفاصيل أكثر» ← «تثبيت على أي حال».")
        return scroll(col)
    }

    companion object {
        const val SAMPLE = "import pyautogui\nimport time\n\n# اضغط \"+ إحداثيات\" لإضافة مكان النقطة\nfor i in range(5):\n    pyautogui.click(540, 1200)\n    time.sleep(1)\n"
    }
}
