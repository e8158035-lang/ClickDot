package com.clickdot.app

class StopEx : RuntimeException()
class ScriptError(msg: String, val line: Int = 0) : RuntimeException(msg)

/** مفسّر بسيط: pyautogui.click و time.sleep فقط (+ for / while True للتكرار). */
class Interp(private val svc: ClickService) {
    private class Node(val no: Int, val text: String, val kids: MutableList<Node> = mutableListOf())

    private val reFor = Regex("^for\\s+\\w+\\s+in\\s+range\\(\\s*(\\d+)\\s*\\)\\s*:$")
    private val reWhile = Regex("^while\\s+True\\s*:$")
    private val reClickName = Regex("^(?:pyautogui\\.)?click\\(\\s*([\"'])(.+?)\\1\\s*\\)$")
    private val points = Store.points(svc).associateBy { it.name }
    private val reClick = Regex("^(?:pyautogui\\.)?click\\(\\s*(?:(-?\\d+(?:\\.\\d+)?)\\s*,\\s*(-?\\d+(?:\\.\\d+)?)\\s*)?\\)$")
    private val reSleep = Regex("^(?:time\\.)?sleep\\(\\s*(\\d+(?:\\.\\d+)?)\\s*\\)$")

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

        reFor.matchEntire(t)?.let { m ->
            if (n.kids.isEmpty()) throw ScriptError("الحلقة فاضية")
            repeat(m.groupValues[1].toInt()) { exec(n.kids) }
            return
        }
        if (reWhile.matches(t)) {
            if (n.kids.isEmpty()) throw ScriptError("الحلقة فاضية")
            while (true) { exec(n.kids); svc.sleepMs(10) }
        }
        reClickName.matchEntire(t)?.let { m ->
            val p = points[m.groupValues[2]] ?: throw ScriptError("النقطة «${m.groupValues[2]}» مش محفوظة")
            svc.gesture(listOf(p.x.toFloat() to p.y.toFloat()), 40)
            svc.sleepMs(100)
            return
        }
        reClick.matchEntire(t)?.let { m ->
            val x = m.groupValues[1].ifEmpty { State.x.toString() }.toFloat()
            val y = m.groupValues[2].ifEmpty { State.y.toString() }.toFloat()
            svc.gesture(listOf(x to y), 40)
            svc.sleepMs(100)
            return
        }
        reSleep.matchEntire(t)?.let { m ->
            svc.sleepMs((m.groupValues[1].toDouble() * 1000).toLong())
            return
        }
        throw ScriptError("الأمر ده مش مدعوم. المتاح: click(x, y) أو click(\"اسم\") و time.sleep(ثواني)")
    }
}
