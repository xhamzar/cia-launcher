package com.cia.launcher

import android.content.Context
import org.json.JSONArray

/**
 * Persists app shortcuts placed directly on the home screen canvas.
 */
object HomeShortcutsPrefs {

    private const val PREFS = "home_shortcuts_prefs"
    private const val KEY = "home_shortcuts_json"
    const val MAX_SHORTCUTS = 16

    fun getShortcuts(context: Context): List<String> {
        val json = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY, null) ?: return emptyList()
        return try {
            val arr = JSONArray(json)
            List(arr.length()) { i -> arr.getString(i) }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun setShortcuts(context: Context, pkgs: List<String>) {
        val arr = JSONArray()
        for (p in pkgs.take(MAX_SHORTCUTS)) arr.put(p)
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
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY)
            .apply()
    }
}
