package com.cia.launcher

import android.content.Context
import org.json.JSONArray

/**
 * In-memory cached recently launched apps for "Disarankan".
 */
object RecentAppsPrefs {

    private const val PREFS = "recent_apps_prefs"
    private const val KEY = "recent_apps_json"
    private const val MAX = 20

    private data class Entry(val packageName: String, val timestamp: Long)

    @Volatile
    private var cache: List<Entry>? = null

    @Volatile
    var version: Long = 0L
        private set

    fun record(context: Context, packageName: String?) {
        if (packageName.isNullOrEmpty()) return
        if (packageName == context.packageName) return
        val entries = getEntries(context).toMutableList()
        entries.removeAll { it.packageName == packageName }
        entries.add(0, Entry(packageName, System.currentTimeMillis()))
        while (entries.size > MAX) entries.removeAt(entries.size - 1)
        save(context, entries)
    }

    fun removeRecent(context: Context, packageName: String) {
        val entries = getEntries(context).toMutableList()
        if (entries.removeAll { it.packageName == packageName }) {
            save(context, entries)
        }
    }

    fun clearAll(context: Context) {
        cache = emptyList()
        version++
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY)
            .apply()
    }

    fun getRecent(context: Context): List<Pair<String, Long>> =
        getEntries(context).map { it.packageName to it.timestamp }

    private fun getEntries(context: Context): List<Entry> {
        cache?.let { return it }
        val json = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY, null)
        val parsed = if (json == null) emptyList() else try {
            val arr = JSONArray(json)
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                Entry(o.getString("pkg"), o.getLong("ts"))
            }
        } catch (_: Exception) {
            emptyList()
        }
        cache = parsed
        return parsed
    }

    private fun save(context: Context, entries: List<Entry>) {
        val copy = entries.toList()
        cache = copy
        version++
        val arr = JSONArray()
        for (e in copy) {
            val o = org.json.JSONObject()
            o.put("pkg", e.packageName)
            o.put("ts", e.timestamp)
            arr.put(o)
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY, arr.toString())
            .apply()
    }

    fun relativeTime(timestamp: Long): String {
        val diff = System.currentTimeMillis() - timestamp
        val minutes = diff / 60_000
        if (minutes < 1) return "baru saja"
        if (minutes < 60) return "$minutes menit lalu"
        val hours = minutes / 60
        if (hours < 24) return "$hours jam lalu"
        val days = hours / 24
        if (days < 7) return "$days hari lalu"
        val weeks = days / 7
        return "$weeks minggu lalu"
    }
}
