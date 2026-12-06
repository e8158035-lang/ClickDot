package com.clickdot.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** حفظ السكربتات بأسماء داخل الجهاز (بدون إنترنت). */
object Store {
    private fun prefs(c: Context) = c.getSharedPreferences("scripts", Context.MODE_PRIVATE)

    fun all(c: Context): List<Pair<String, String>> {
        val arr = try { JSONArray(prefs(c).getString("list", "[]")) } catch (e: Exception) { JSONArray() }
        return (0 until arr.length()).map { arr.getJSONObject(it).let { o -> o.getString("n") to o.getString("c") } }
    }

    private fun write(c: Context, l: List<Pair<String, String>>) {
        val arr = JSONArray()
        l.forEach { arr.put(JSONObject().put("n", it.first).put("c", it.second)) }
        prefs(c).edit().putString("list", arr.toString()).apply()
    }

    /** يرجع true لو الاسم كان موجود واتحدّث. */
    fun save(c: Context, name: String, code: String): Boolean {
        val l = all(c).toMutableList()
        val i = l.indexOfFirst { it.first == name }
        if (i >= 0) l[i] = name to code else l.add(0, name to code)
        write(c, l)
        return i >= 0
    }

    fun delete(c: Context, name: String) = write(c, all(c).filter { it.first != name })

    // ---------- النقط المحفوظة (اسم + X + Y) ----------
    data class Pt(val name: String, val x: Int, val y: Int)

    fun points(c: Context): List<Pt> {
        val arr = try { JSONArray(prefs(c).getString("points", "[]")) } catch (e: Exception) { JSONArray() }
        return (0 until arr.length()).map { arr.getJSONObject(it).let { o -> Pt(o.getString("n"), o.getInt("x"), o.getInt("y")) } }
    }

    private fun writePts(c: Context, l: List<Pt>) {
        val arr = JSONArray()
        l.forEach { arr.put(JSONObject().put("n", it.name).put("x", it.x).put("y", it.y)) }
        prefs(c).edit().putString("points", arr.toString()).apply()
    }

    fun clean(name: String) = name.replace("\"", "").replace("'", "").trim()

    /** يرجع true لو الاسم كان موجود واتحدّث. */
    fun savePoint(c: Context, name: String, x: Int, y: Int): Boolean {
        val l = points(c).toMutableList()
        val i = l.indexOfFirst { it.name == name }
        if (i >= 0) l[i] = Pt(name, x, y) else l.add(0, Pt(name, x, y))
        writePts(c, l)
        return i >= 0
    }

    fun deletePoint(c: Context, name: String) = writePts(c, points(c).filter { it.name != name })
}
