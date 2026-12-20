package com.cia.launcher

import android.content.Context
import org.json.JSONArray

/**
 * In-memory cached ordered list of pinned app package names.
 * Null (never set) = first run; the caller computes defaults and saves via [setPinned].
 */
object PinnedPrefs {

    private const val PREFS = "pinned_prefs"
    private const val KEY = "pinned_pkgs_json"

    @Volatile
    private var loaded = false

    @Volatile
    private var cache: List<String>? = null

    @Volatile
    var version: Long = 0L
        private set

    fun getPinned(context: Context): List<String>? {
        if (loaded) return cache
        val json = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY, null)
        val parsed = if (json == null) null else try {
            val arr = JSONArray(json)
            List(arr.length()) { i -> arr.getString(i) }
        } catch (_: Exception) {
            null
        }
        cache = parsed
        loaded = true
        return parsed
    }

    fun setPinned(context: Context, pkgs: List<String>) {
        val copy = pkgs.toList()
        cache = copy
        loaded = true
        version++
        val arr = JSONArray()
        for (p in copy) arr.put(p)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY, arr.toString())
            .apply()
    }

    fun addPin(context: Context, packageName: String) {
        val current = getPinned(context)?.toMutableList() ?: mutableListOf()
        if (packageName !in current) {
            current.add(packageName)
            setPinned(context, current)
        }
    }

    fun removePin(context: Context, packageName: String) {
        val current = getPinned(context)?.toMutableList() ?: return
        if (current.remove(packageName)) {
            setPinned(context, current)
        }
    }

    fun movePin(context: Context, packageName: String, delta: Int): Boolean {
        val current = getPinned(context)?.toMutableList() ?: return false
        val idx = current.indexOf(packageName)
        if (idx < 0) return false
        val target = idx + delta
        if (target !in current.indices) return false
        current.removeAt(idx)
        current.add(target, packageName)
        setPinned(context, current)
        return true
    }

    fun isPinned(context: Context, packageName: String): Boolean =
        getPinned(context)?.contains(packageName) == true
}
