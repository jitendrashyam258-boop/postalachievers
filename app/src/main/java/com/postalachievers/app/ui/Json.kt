package com.postalachievers.app.ui

import org.json.JSONArray
import org.json.JSONObject

fun JSONArray?.objs(): List<JSONObject> {
    if (this == null) return emptyList()
    val out = ArrayList<JSONObject>(length())
    for (i in 0 until length()) optJSONObject(i)?.let { out.add(it) }
    return out
}
fun JSONArray?.strings(): List<String> {
    if (this == null) return emptyList()
    return (0 until length()).mapNotNull { optString(it, null) }
}
/** String value or null when missing, JSON null or blank. */
fun JSONObject.s(k: String): String? = if (!has(k) || isNull(k)) null else optString(k).takeIf { it.isNotBlank() }
fun JSONObject.i(k: String): Int? = if (!has(k) || isNull(k)) null else optInt(k)
fun JSONObject.d(k: String): Double = if (!has(k) || isNull(k)) 0.0 else optDouble(k, 0.0)
fun JSONObject.b(k: String): Boolean = has(k) && !isNull(k) && optBoolean(k, false)
fun JSONObject.o(k: String): JSONObject? = if (!has(k) || isNull(k)) null else optJSONObject(k)
fun JSONObject.a(k: String): JSONArray? = if (!has(k) || isNull(k)) null else optJSONArray(k)

/** "2026-12-12 15:04:00" → "12 Dec 2026, 3:04 pm" */
fun niceDate(s: String?, withTime: Boolean = true): String {
    if (s.isNullOrBlank()) return ""
    return try {
        val inF = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US)
        val d = inF.parse(s) ?: return s
        java.text.SimpleDateFormat(if (withTime) "d MMM yyyy, h:mm a" else "d MMM yyyy", java.util.Locale("en", "IN")).format(d)
    } catch (e: Exception) { s }
}
fun ago(s: String?): String {
    if (s.isNullOrBlank()) return ""
    return try {
        val d = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US).parse(s) ?: return s
        val m = (System.currentTimeMillis() - d.time) / 60000
        when {
            m < 1 -> "just now"; m < 60 -> "${m}m ago"; m < 1440 -> "${m / 60}h ago"; m < 10080 -> "${m / 1440}d ago"
            else -> niceDate(s, false)
        }
    } catch (e: Exception) { s }
}
