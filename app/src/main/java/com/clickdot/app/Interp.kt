package com.clickdot.app

import android.accessibilityservice.AccessibilityService as AS
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

class StopEx : RuntimeException()
class ScriptError(msg: String, val line: Int = 0) : RuntimeException(msg)
private class BreakEx : RuntimeException()
private class ContinueEx : RuntimeException()

/** مفسّر مصغّر لأوامر PyAutoGUI (النسخة الممكنة على الأندرويد) + time.sleep + تحكم أساسي. */
class Interp(private val svc: ClickService) {
    private class Node(val no: Int, val text: String, val kids: MutableList<Node> = mutableListOf())
    private val vars = HashMap<String, Any>()
    private var cx = State.x.toDouble()
    private var cy = State.y.toDouble()
    private var pause = 0.1
    private val noFocus = "مفيش حقل نصي عليه تركيز — اضغط على الحقل بـ click ثم sleep قبل الكتابة"

    fun run(code: String) { try { exec(parse(code)) } finally { svc.releaseHold() } }

    // ---------- parsing ----------
    private fun stripComment(l: String): String {
        var q: Char? = null
        for (i in l.indices) {
            val c = l[i]
            if (q != null) { if (c == q && l[i - 1] != '\\') q = null }
            else if (c == '"' || c == '\'') q = c
            else if (c == '#') return l.substring(0, i)
        }
        return l
    }

    private fun parse(code: String): List<Node> {
        val root = mutableListOf<Node>()
        val stack = ArrayList<Pair<Int, MutableList<Node>>>()
        stack.add(-1 to root)
        code.replace("\t", "    ").lines().forEachIndexed { i, raw ->
            val t = stripComment(raw).trim()
            if (t.isEmpty()) return@forEachIndexed
            val ind = raw.length - raw.trimStart().length
            while (stack.size > 1 && ind <= stack.last().first) stack.removeAt(stack.size - 1)
            val n = Node(i + 1, t)
            stack.last().second.add(n)
            if (t.endsWith(":")) stack.add(ind to n.kids)
        }
        return root
    }

    // ---------- execution ----------
    private fun exec(nodes: List<Node>) {
        var i = 0
        while (i < nodes.size) {
            val n = nodes[i]
            if (svc.stopFlag) throw StopEx()
            try {
                val t = n.text
                if (t.startsWith("if ") && t.endsWith(":")) {
                    var done = truthy(ev(t.substring(3, t.length - 1)))
                    if (done) exec(n.kids)
                    while (i + 1 < nodes.size) {
                        val nx = nodes[i + 1]
                        if (nx.text.startsWith("elif ") && nx.text.endsWith(":")) {
                            i++
                            if (!done && truthy(ev(nx.text.substring(5, nx.text.length - 1)))) { done = true; exec(nx.kids) }
                        } else if (nx.text == "else:") { i++; if (!done) exec(nx.kids); break }
                        else break
                    }
                } else stmt(n)
            } catch (e: ScriptError) {
                if (e.line == 0) throw ScriptError("السطر ${n.no}: ${e.message}", n.no) else throw e
            }
            i++
        }
    }

    private fun runBody(n: Node): Boolean {   // false = break
        try { exec(n.kids) } catch (e: BreakEx) { return false } catch (e: ContinueEx) { }
        return true
    }

    private fun stmt(n: Node) {
        val t = n.text
        if (t.startsWith("import ") || t.startsWith("from ") || t == "pass") return
        if (t == "break") throw BreakEx()
        if (t == "continue") throw ContinueEx()

        val fm = Regex("^for\\s+(\\w+)\\s+in\\s+range\\((.*)\\)\\s*:$").matchEntire(t)
        if (fm != null) {
            if (n.kids.isEmpty()) throw ScriptError("الحلقة فاضية")
            val a = splitArgs(fm.groupValues[2]).map { num(ev(it), "range").toInt() }
            val r: IntProgression = when (a.size) {
                1 -> 0 until a[0]
                2 -> a[0] until a[1]
                3 -> { if (a[2] == 0) throw ScriptError("step مينفعش صفر"); if (a[2] > 0) (a[0] until a[1] step a[2]) else (a[0] downTo a[1] + 1 step -a[2]) }
                else -> throw ScriptError("range تقبل 1 إلى 3 أرقام")
            }
            for (v in r) { vars[fm.groupValues[1]] = v.toDouble(); if (!runBody(n)) break }
            return
        }
        val wm = Regex("^while\\s+(.+):$").matchEntire(t)
        if (wm != null) {
            if (n.kids.isEmpty()) throw ScriptError("الحلقة فاضية")
            val c = wm.groupValues[1]
            while (truthy(ev(c))) { if (!runBody(n)) break; svc.sleepMs(10) }
            return
        }
        if (t.endsWith(":")) throw ScriptError("غير مدعوم (المتاح: if/elif/else و for … in range و while)")

        Regex("^(?:pyautogui\\.)?(PAUSE|FAILSAFE|MINIMUM_DURATION|DARWIN_CATCH_UP_TIME)\\s*=(?!=)\\s*(.+)$").matchEntire(t)?.let { m ->
            if (m.groupValues[1] == "PAUSE") pause = num(ev(m.groupValues[2]), "PAUSE")
            return
        }
        Regex("^(\\w+)\\s*,\\s*(\\w+)\\s*=\\s*(?:\\w+\\.)?(size|position)\\(\\)$").matchEntire(t)?.let { m ->
            if (m.groupValues[3] == "size") { val (w, h) = svc.screen(); vars[m.groupValues[1]] = w.toDouble(); vars[m.groupValues[2]] = h.toDouble() }
            else { vars[m.groupValues[1]] = cx; vars[m.groupValues[2]] = cy }
            return
        }
        Regex("^([A-Za-z_]\\w*)\\s*([+\\-*/])=\\s*(.+)$").matchEntire(t)?.let { m ->
            val cur = vars[m.groupValues[1]] ?: throw ScriptError("متغير غير معروف: ${m.groupValues[1]}")
            vars[m.groupValues[1]] = ev("${fmt(cur)}${m.groupValues[2]}(${m.groupValues[3]})"); return
        }
        Regex("^([A-Za-z_]\\w*)\\s*=(?!=)\\s*(.+)$").matchEntire(t)?.let { m ->
            vars[m.groupValues[1]] = ev(m.groupValues[2]); return
        }
        val cm = Regex("^(?:(\\w+)\\.)?(\\w+)\\s*\\((.*)\\)$").matchEntire(t)
        if (cm != null) {
            val pos = mutableListOf<Any>(); val kw = HashMap<String, Any>()
            for (a in splitArgs(cm.groupValues[3])) {
                val km = Regex("^\\s*([A-Za-z_]\\w*)\\s*=(?!=)\\s*(.+)$").matchEntire(a)
                if (km != null) kw[km.groupValues[1]] = ev(km.groupValues[2]) else pos.add(ev(a))
            }
            command(cm.groupValues[1], cm.groupValues[2], pos, kw)
            return
        }
        throw ScriptError("سطر غير مفهوم")
    }

    // ---------- PyAutoGUI commands ----------
    private fun command(mod: String, name: String, p: List<Any>, kw: Map<String, Any>) {
        fun a(i: Int, n: String): Any? = kw[n] ?: p.getOrNull(i)
        fun d(i: Int, n: String, def: Double): Double = a(i, n)?.let { num(it, n) } ?: def
        fun req(i: Int, n: String): Double = num(a(i, n) ?: throw ScriptError("الباراميتر $n ناقص"), n)
        fun s(v: Double) = (v * 1000).toLong()
        val (sw, sh) = svc.screen()

        if (mod == "time" && name != "sleep") throw ScriptError("time.$name غير مدعومة (المتاح time.sleep)")

        when (name) {
            "sleep" -> { svc.sleepMs(s(req(0, "seconds"))); return }
            "print", "alert" -> { svc.say(p.joinToString(" ") { fmt(it) }); return }
            "size", "position" -> return

            "click", "leftClick", "doubleClick", "tripleClick", "rightClick" -> {
                val xo = a(0, "x"); val yo = a(1, "y")
                if ((xo == null) != (yo == null)) throw ScriptError("لازم x و y مع بعض")
                val x = xo?.let { num(it, "x") } ?: cx
                val y = yo?.let { num(it, "y") } ?: cy
                var clicks = when (name) { "doubleClick" -> 2; "tripleClick" -> 3; else -> 1 }
                var button = if (name == "rightClick") "right" else "left"
                val interval: Double
                if (name == "click" || name == "leftClick") {
                    clicks = d(2, "clicks", 1.0).toInt(); interval = d(3, "interval", 0.0)
                    (a(4, "button") as? String)?.let { button = it }
                } else {
                    interval = d(2, "interval", 0.0)
                    (a(3, "button") as? String)?.let { button = it }
                }
                if (button == "middle") throw ScriptError("الزر الأوسط مش موجود في الأندرويد")
                cx = x; cy = y
                repeat(clicks) {
                    if (it > 0) svc.sleepMs(max(s(interval), 60L))
                    svc.gesture(listOf(x.toFloat() to y.toFloat()), if (button == "right") 650 else 40)
                }
            }
            "moveTo" -> {
                cx = req(0, "x"); cy = req(1, "y"); val du = d(2, "duration", 0.0)
                if (svc.isHeld) svc.holdMove(cx.toFloat(), cy.toFloat(), s(du)) else svc.sleepMs(s(du))
            }
            "move", "moveRel" -> {
                cx += req(0, "xOffset"); cy += req(1, "yOffset"); val du = d(2, "duration", 0.0)
                if (svc.isHeld) svc.holdMove(cx.toFloat(), cy.toFloat(), s(du)) else svc.sleepMs(s(du))
            }
            "dragTo", "drag", "dragRel" -> {
                val rel = name != "dragTo"
                val x = req(0, if (rel) "xOffset" else "x"); val y = req(1, if (rel) "yOffset" else "y")
                val tx = if (rel) cx + x else x; val ty = if (rel) cy + y else y
                if ((a(3, "button") as? String) == "right") throw ScriptError("السحب بالزر الأيمن غير مدعوم")
                svc.gesture(listOf(cx.toFloat() to cy.toFloat(), tx.toFloat() to ty.toFloat()), max(s(d(2, "duration", 0.5)), 300L))
                cx = tx; cy = ty
            }
            "mouseDown" -> {
                a(0, "x")?.let { cx = num(it, "x") }; a(1, "y")?.let { cy = num(it, "y") }
                svc.down(cx.toFloat(), cy.toFloat())
            }
            "mouseUp" -> {
                val xo = a(0, "x"); val yo = a(1, "y")
                if (xo != null && yo != null) { cx = num(xo, "x"); cy = num(yo, "y"); svc.holdMove(cx.toFloat(), cy.toFloat(), 300) }
                svc.releaseHold()
            }
            "scroll", "vscroll", "hscroll" -> {
                val n = req(0, "clicks")
                val x = a(1, "x")?.let { num(it, "x") } ?: (sw / 2.0)
                val y = a(2, "y")?.let { num(it, "y") } ?: (sh / 2.0)
                val dist = min(sh * 0.15 * abs(n), sh * 0.8)
                if (n != 0.0) {
                    val sg = if (n > 0) 1.0 else -1.0
                    val pts = if (name == "hscroll") listOf((x + sg * dist / 2).toFloat() to y.toFloat(), (x - sg * dist / 2).toFloat() to y.toFloat())
                    else listOf(x.toFloat() to (y - sg * dist / 2).toFloat(), x.toFloat() to (y + sg * dist / 2).toFloat())
                    svc.gesture(pts, 350)
                }
            }
            "write", "typewrite" -> {
                val txt = (a(0, "message") as? String) ?: throw ScriptError("write(\"نص\")")
                val iv = d(1, "interval", 0.0)
                if (iv <= 0.0) typeOrFail(txt)
                else for (ch in txt) { typeOrFail(ch.toString()); svc.sleepMs(s(iv)) }
            }
            "press" -> {
                val key = (a(0, "keys") as? String)?.lowercase() ?: throw ScriptError("press(\"enter\")")
                val cnt = d(1, "presses", 1.0).toInt(); val iv = d(2, "interval", 0.0)
                repeat(cnt) { if (it > 0) svc.sleepMs(s(iv)); pressKey(key) }
            }
            "hotkey" -> {
                val keys = p.map { it.toString().lowercase() }.map { if (it == "command" || it == "cmd") "ctrl" else it }.toSet()
                val ok = when (keys) {
                    setOf("ctrl", "a") -> svc.nodeAct("selectall")
                    setOf("ctrl", "c") -> svc.nodeAct("copy")
                    setOf("ctrl", "v") -> svc.nodeAct("paste")
                    setOf("ctrl", "x") -> svc.nodeAct("cut")
                    setOf("alt", "tab") -> svc.globalAct(AS.GLOBAL_ACTION_RECENTS)
                    setOf("alt", "f4") -> svc.globalAct(AS.GLOBAL_ACTION_BACK)
                    setOf("win", "d") -> svc.globalAct(AS.GLOBAL_ACTION_HOME)
                    else -> throw ScriptError("الاختصار غير مدعوم: ${keys.joinToString("+")}")
                }
                if (!ok) throw ScriptError(noFocus)
            }
            "keyDown", "keyUp" -> throw ScriptError("$name غير مدعومة (استخدم press أو hotkey)")
            "screenshot", "locateOnScreen", "locateCenterOnScreen", "locateAllOnScreen", "pixel", "pixelMatchesColor", "locate" ->
                throw ScriptError("$name مش متاحة على الأندرويد (التطبيق مبيقراش محتوى الشاشة)")
            else -> throw ScriptError("أمر غير مدعوم: $name")
        }
        svc.sleepMs(s(pause))
    }

    private fun typeOrFail(t: String) { if (!svc.typeText(t)) throw ScriptError(noFocus) }

    private fun pressKey(key: String) {
        when (key) {
            "enter", "return" -> if (!svc.enter()) throw ScriptError(noFocus)
            "backspace", "delete" -> if (!svc.backspace()) throw ScriptError(noFocus)
            "space" -> typeOrFail(" ")
            "esc", "escape", "back", "browserback" -> svc.globalAct(AS.GLOBAL_ACTION_BACK)
            "home", "win", "winleft" -> svc.globalAct(AS.GLOBAL_ACTION_HOME)
            "recent", "recents", "apps" -> svc.globalAct(AS.GLOBAL_ACTION_RECENTS)
            "notifications" -> svc.globalAct(AS.GLOBAL_ACTION_NOTIFICATIONS)
            "quicksettings" -> svc.globalAct(AS.GLOBAL_ACTION_QUICK_SETTINGS)
            "lock" -> svc.globalAct(AS.GLOBAL_ACTION_LOCK_SCREEN)
            "screenshot", "printscreen" -> svc.globalAct(AS.GLOBAL_ACTION_TAKE_SCREENSHOT)
            else -> if (key.length == 1) typeOrFail(key) else throw ScriptError("الزر غير مدعوم: $key")
        }
    }

    // ---------- values ----------
    private fun num(v: Any?, what: String): Double = when (v) {
        is Double -> v
        is Boolean -> if (v) 1.0 else 0.0
        else -> throw ScriptError("$what لازم يكون رقم")
    }
    private fun truthy(v: Any): Boolean = when (v) { is Boolean -> v; is Double -> v != 0.0; is String -> v.isNotEmpty(); else -> false }
    private fun fmt(v: Any): String = if (v is Double && v == Math.floor(v) && abs(v) < 1e15) v.toLong().toString() else v.toString()

    private fun splitArgs(s: String): List<String> {
        if (s.isBlank()) return emptyList()
        val out = mutableListOf<String>(); var dp = 0; var st = 0; var q: Char? = null
        for (i in s.indices) {
            val c = s[i]
            if (q != null) { if (c == q && s[i - 1] != '\\') q = null }
            else when (c) {
                '"', '\'' -> q = c
                '(' -> dp++
                ')' -> dp--
                ',' -> if (dp == 0) { out.add(s.substring(st, i)); st = i + 1 }
            }
        }
        out.add(s.substring(st))
        return out.filterIndexed { i, x -> !(i == out.size - 1 && x.isBlank() && out.size > 1) }
    }

    private fun ev(s: String): Any = Expr(s).parse()

    private inner class Expr(private val s: String) {
        private var i = 0
        private fun ws() { while (i < s.length && s[i].isWhitespace()) i++ }
        private fun kw(w: String): Boolean {
            ws()
            if (s.startsWith(w, i) && (i + w.length >= s.length || !(s[i + w.length].isLetterOrDigit() || s[i + w.length] == '_'))) { i += w.length; return true }
            return false
        }
        fun parse(): Any { val v = orE(); ws(); if (i < s.length) throw ScriptError("تعبير غير صالح: ${s.trim()}"); return v }
        private fun orE(): Any { var v = andE(); while (kw("or")) { val r = andE(); v = truthy(v) || truthy(r) }; return v }
        private fun andE(): Any { var v = notE(); while (kw("and")) { val r = notE(); v = truthy(v) && truthy(r) }; return v }
        private fun notE(): Any = if (kw("not")) !truthy(notE()) else cmp()
        private fun cmp(): Any {
            val l = add(); ws()
            for (o in listOf("==", "!=", "<=", ">=", "<", ">")) if (s.startsWith(o, i)) { i += o.length; return compare(l, o, add()) }
            return l
        }
        private fun compare(l: Any, o: String, r: Any): Boolean {
            if (l is Double && r is Double) return when (o) { "==" -> l == r; "!=" -> l != r; "<=" -> l <= r; ">=" -> l >= r; "<" -> l < r; else -> l > r }
            if (o == "==") return l == r
            if (o == "!=") return l != r
            throw ScriptError("مقارنة غير صالحة")
        }
        private fun add(): Any {
            var v = term()
            while (true) {
                ws()
                if (i < s.length && (s[i] == '+' || s[i] == '-')) {
                    val o = s[i++]; val r = term()
                    v = if (o == '+') { if (v is String && r is String) (v as String) + (r as String) else num(v, "+") + num(r, "+") }
                    else num(v, "-") - num(r, "-")
                } else return v
            }
        }
        private fun term(): Any {
            var v = unary()
            while (true) {
                ws()
                if (i >= s.length) return v
                val c = s[i]
                if (c == '*' || c == '/' || c == '%') {
                    i++
                    var fl = false
                    if (c == '/' && i < s.length && s[i] == '/') { i++; fl = true }
                    val r = num(unary(), "العملية"); val l = num(v, "العملية")
                    v = when { c == '*' -> l * r; c == '%' -> l % r; fl -> Math.floor(l / r); else -> l / r }
                } else return v
            }
        }
        private fun unary(): Any { ws(); if (i < s.length && s[i] == '-') { i++; return -num(unary(), "-") }; return atom() }
        private fun atom(): Any {
            ws()
            if (i >= s.length) throw ScriptError("تعبير ناقص")
            val c = s[i]
            if (c == '(') {
                i++; val v = orE(); ws()
                if (i >= s.length || s[i] != ')') throw ScriptError("قوس ناقص")
                i++; return v
            }
            if (c == '"' || c == '\'') {
                i++; val sb = StringBuilder()
                while (i < s.length && s[i] != c) {
                    if (s[i] == '\\' && i + 1 < s.length) { i++; sb.append(when (s[i]) { 'n' -> '\n'; 't' -> '\t'; else -> s[i] }) } else sb.append(s[i])
                    i++
                }
                if (i >= s.length) throw ScriptError("نص غير مغلق")
                i++; return sb.toString()
            }
            val st = i
            while (i < s.length && (s[i].isLetterOrDigit() || s[i] == '.' || s[i] == '_')) i++
            val tok = s.substring(st, i)
            if (tok.isEmpty()) throw ScriptError("تعبير غير صالح: ${s.trim()}")
            return when (tok) {
                "True" -> true
                "False" -> false
                else -> tok.toDoubleOrNull() ?: vars[tok] ?: throw ScriptError("متغير غير معروف: $tok")
            }
        }
    }
}
