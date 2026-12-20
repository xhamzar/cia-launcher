package com.cia.launcher

import android.content.Context

/**
 * In-memory cached taskbar slot customizations. Key -> package name of the chosen app.
 * No entry = use the default resolution.
 */
object TaskbarPrefs {

    private const val PREFS = "taskbar_prefs"
    private const val PREFIX = "taskbar_custom_"

    private val cache = HashMap<String, String?>()

    @Volatile
    var version: Long = 0L
        private set

    fun getCustomPackage(context: Context, slotKey: String): String? {
        synchronized(cache) {
            if (cache.containsKey(slotKey)) return cache[slotKey]
        }
        val value = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(PREFIX + slotKey, null)
        synchronized(cache) { cache[slotKey] = value }
        return value
    }

    fun setCustomPackage(context: Context, slotKey: String, packageName: String) {
        synchronized(cache) { cache[slotKey] = packageName }
        version++
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(PREFIX + slotKey, packageName)
            .apply()
    }

    fun clearCustomPackage(context: Context, slotKey: String) {
        synchronized(cache) { cache[slotKey] = null }
        version++
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .remove(PREFIX + slotKey)
            .apply()
    }
}
