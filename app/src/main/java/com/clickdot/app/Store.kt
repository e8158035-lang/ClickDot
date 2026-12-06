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
}
