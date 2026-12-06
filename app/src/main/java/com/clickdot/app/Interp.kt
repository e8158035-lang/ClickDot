package com.clickdot.app

class StopEx : RuntimeException()
class ScriptError(msg: String, val line: Int = 0) : RuntimeException(msg)

/** مفسّر مصغّر: pyautogui.click/doubleClick + time.sleep + for/while + متغيرات وعمليات حسابية. */
class Interp(private val svc: ClickService) {
    private class Node(val no: Int, val text: String, val kids: MutableList<Node> = mutableListOf())
    private val vars = HashMap<String, Double>()

    fun run(code: String) { exec(parse(code)) }

    private fun parse(code: String): List<Node> {
        val root = mutableListOf<Node>()
        val stack = ArrayList<Pair<Int, MutableList<Node>>>()
        stack.add(-1 to root)
        code.replace("\t", "    ").lines().forEachIndexed { i, raw ->
            val t = raw.substringBefore("#").trim()
            if (t.isEmpty()) return@forEachIndexed
            val ind = raw.length - raw.trimStart().length
            while (stack.size > 1 && ind <= stack.last().first) stack.removeAt(stack.size - 1)
            val n = Node(i + 1, t)
            stack.last().second.add(n)
            if (t.endsWith(":")) stack.add(ind to n.kids)
        }
        return root
    }

    private fun exec(nodes: List<Node>) {
        for (n in nodes) {
            if (svc.stopFlag) throw StopEx()
            try { stmt(n) }
            catch (e: ScriptError) {
                if (e.line == 0) throw ScriptError("السطر ${n.no}: ${e.message}", n.no) else throw e
            }
        }
    }

    private fun stmt(n: Node) {
        val t = n.text
        if (t.startsWith("import ") || t.startsWith("from ")) return
        Regex("^for\\s+(\\w+)\\s+in\\s+range\\((.*)\\)\\s*:$").matchEntire(t)?.let { m ->
            if (n.kids.isEmpty()) throw ScriptError("الحلقة فاضية")
            val a = splitArgs(m.groupValues[2]).map { ev(it).toInt() }
            val (s, e) = when (a.size) {
                1 -> 0 to a[0]; 2 -> a[0] to a[1]
                else -> throw ScriptError("range تقبل رقم أو رقمين")
            }
            for (i in s until e) { vars[m.groupValues[1]] = i.toDouble(); exec(n.kids) }
            return
        }
        if (Regex("^while\\s+True\\s*:$").matches(t)) {
            if (n.kids.isEmpty()) throw ScriptError("الحلقة فاضية")
            while (true) { exec(n.kids); svc.sleepMs(10) }
        }
        if (t.endsWith(":")) throw ScriptError("غير مدعوم (المتاح: for … in range و while True)")
        Regex("^(?:\\w+\\.)?(\\w+)\\s*\\((.*)\\)$").matchEntire(t)?.let { m ->
            val name = m.groupValues[1]
            val args = splitArgs(m.groupValues[2]).map { ev(it) }
            when (name) {
                "click", "doubleClick" -> {
                    val (x, y) = when (args.size) {
                        0 -> State.x.toFloat() to State.y.toFloat()
                        2 -> args[0].toFloat() to args[1].toFloat()
                        else -> throw ScriptError("$name(x, y)")
                    }
                    svc.tapSync(x, y)
                    if (name == "doubleClick") { svc.sleepMs(80); svc.tapSync(x, y) }
                }
                "sleep" -> {
                    if (args.size != 1) throw ScriptError("sleep(ثواني)")
                    svc.sleepMs((args[0] * 1000).toLong())
                }
                else -> throw ScriptError("أمر غير مدعوم: $name")
            }
            return
        }
        Regex("^(\\w+)\\s*=\\s*(.+)$").matchEntire(t)?.let { m ->
            vars[m.groupValues[1]] = ev(m.groupValues[2]); return
        }
        throw ScriptError("سطر غير مفهوم")
    }

    private fun splitArgs(s: String): List<String> {
        if (s.isBlank()) return emptyList()
        val out = mutableListOf<String>(); var d = 0; var st = 0
        for (i in s.indices) {
            when (s[i]) { '(' -> d++; ')' -> d--; ',' -> if (d == 0) { out.add(s.substring(st, i)); st = i + 1 } }
        }
        out.add(s.substring(st)); return out
    }

    private fun ev(s: String): Double {
        var i = 0
        fun ws() { while (i < s.length && s[i] == ' ') i++ }
        lateinit var expr: () -> Double
        fun atom(): Double {
            ws()
            if (i < s.length && s[i] == '(') {
                i++; val v = expr(); ws()
                if (i >= s.length || s[i] != ')') throw ScriptError("قوس ناقص")
                i++; return v
            }
            if (i < s.length && s[i] == '-') { i++; return -atom() }
            val st = i
            while (i < s.length && (s[i].isLetterOrDigit() || s[i] == '.' || s[i] == '_')) i++
            val tok = s.substring(st, i)
            if (tok.isEmpty()) throw ScriptError("تعبير غير صالح: ${s.trim()}")
            return tok.toDoubleOrNull() ?: vars[tok] ?: throw ScriptError("متغير غير معروف: $tok")
        }
        fun term(): Double {
            var v = atom()
            while (true) {
                ws()
                if (i < s.length && (s[i] == '*' || s[i] == '/')) {
                    val o = s[i++]; val r = atom(); v = if (o == '*') v * r else v / r
                } else return v
            }
        }
        expr = {
            var v = term()
            while (true) {
                ws()
                if (i < s.length && (s[i] == '+' || s[i] == '-')) {
                    val o = s[i++]; val r = term(); v = if (o == '+') v + r else v - r
                } else break
            }
            v
        }
        val r = expr(); ws()
        if (i < s.length) throw ScriptError("تعبير غير صالح: ${s.trim()}")
        return r
    }
}
