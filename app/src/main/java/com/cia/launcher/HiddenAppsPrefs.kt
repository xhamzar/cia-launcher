package com.cia.launcher

import android.content.Context

/**
 * In-memory cached SharedPreferences for hidden app package names.
 * Basic hiding only — not encryption.
 */
object HiddenAppsPrefs {

    private const val PREFS = "hidden_apps_prefs"
    private const val KEY = "hidden_packages"

    @Volatile
    private var cache: Set<String>? = null

    @Volatile
    var version: Long = 0L
        private set

    fun getHidden(context: Context): Set<String> {
        cache?.let { return it }
        val loaded = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getStringSet(KEY, emptySet())
            ?.toSet()
            ?: emptySet()
        cache = loaded
        return loaded
    }

    fun isHidden(context: Context, packageName: String): Boolean =
        getHidden(context).contains(packageName)

    fun hide(context: Context, packageName: String) {
        val updated = getHidden(context).toMutableSet()
        if (updated.add(packageName)) {
            val immutable = updated.toSet()
            cache = immutable
            version++
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putStringSet(KEY, immutable).apply()
        }
    }

    fun unhide(context: Context, packageName: String) {
        val updated = getHidden(context).toMutableSet()
        if (updated.remove(packageName)) {
            val immutable = updated.toSet()
            cache = immutable
            version++
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putStringSet(KEY, immutable).apply()
        }
    }
}
