package com.cia.launcher

import android.content.Context
import org.json.JSONArray

/**
 * In-memory cached list of home screen app shortcuts.
 */
object HomeShortcutsPrefs {

    private const val PREFS = "home_shortcuts_prefs"
    private const val KEY = "home_shortcuts_json"
    const val MAX_SHORTCUTS = 16

    @Volatile
    private var cache: List<String>? = null

    @Volatile
    var version: Long = 0L
        private set

    fun getShortcuts(context: Context): List<String> {
        cache?.let { return it }
        val json = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY, null)
        val parsed = if (json == null) emptyList() else try {
            val arr = JSONArray(json)
            List(arr.length()) { i -> arr.getString(i) }
        } catch (_: Exception) {
            emptyList()
        }
        cache = parsed
        return parsed
    }

    fun setShortcuts(context: Context, pkgs: List<String>) {
        val copy = pkgs.take(MAX_SHORTCUTS)
        cache = copy
        version++
        val arr = JSONArray()
        for (p in copy) arr.put(p)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY, arr.toString())
            .apply()
    }

    enum class AddResult { ADDED, ALREADY_EXISTS, FULL }

    fun addShortcut(context: Context, packageName: String): AddResult {
        val current = getShortcuts(context).toMutableList()
        if (packageName in current) return AddResult.ALREADY_EXISTS
        if (current.size >= MAX_SHORTCUTS) return AddResult.FULL
        current.add(packageName)
        setShortcuts(context, current)
        return AddResult.ADDED
    }

    fun removeShortcut(context: Context, packageName: String) {
        val current = getShortcuts(context).toMutableList()
        if (current.remove(packageName)) {
            setShortcuts(context, current)
        }
    }

    fun moveShortcut(context: Context, packageName: String, delta: Int): Boolean {
        val current = getShortcuts(context).toMutableList()
        val idx = current.indexOf(packageName)
        if (idx < 0) return false
        val target = idx + delta
        if (target !in current.indices) return false
        current.removeAt(idx)
        current.add(target, packageName)
        setShortcuts(context, current)
        return true
    }

    fun contains(context: Context, packageName: String): Boolean =
        getShortcuts(context).contains(packageName)

    fun clearAll(context: Context) {
        cache = emptyList()
        version++
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY)
            .apply()
    }
}
