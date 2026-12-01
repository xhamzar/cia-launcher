package com.cia.launcher

import android.content.Context

/**
 * Central preferences for Cia Launcher appearance, layout, and gestures.
 */
object LauncherPrefs {

    private const val PREFS = "launcher_prefs"

    private const val KEY_CLOCK_24H = "clock_24h"
    private const val KEY_SHOW_BATTERY = "show_battery"
    private const val KEY_WALLPAPER_DIM = "wallpaper_dim"
    private const val KEY_TASKBAR_SLOTS = "taskbar_slots"
    private const val KEY_PINNED_COLS = "pinned_cols"
    private const val KEY_DRAWER_GRID = "drawer_grid"
    private const val KEY_SWIPE_DOWN = "swipe_down_action"
    private const val KEY_DOUBLE_TAP = "double_tap_action"

    const val ACTION_NOTIFICATIONS = "notifications"
    const val ACTION_SEARCH = "search"
    const val ACTION_START_MENU = "start_menu"
    const val ACTION_DRAWER = "drawer"
    const val ACTION_NONE = "none"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isClock24h(context: Context): Boolean =
        prefs(context).getBoolean(KEY_CLOCK_24H, true)

    fun setClock24h(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean(KEY_CLOCK_24H, value).apply()
    }

    fun isShowBattery(context: Context): Boolean =
        prefs(context).getBoolean(KEY_SHOW_BATTERY, true)

    fun setShowBattery(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean(KEY_SHOW_BATTERY, value).apply()
    }

    fun getWallpaperDim(context: Context): Int =
        prefs(context).getInt(KEY_WALLPAPER_DIM, 15).coerceIn(0, 60)

    fun setWallpaperDim(context: Context, percent: Int) {
        prefs(context).edit().putInt(KEY_WALLPAPER_DIM, percent.coerceIn(0, 60)).apply()
    }

    fun getTaskbarSlotCount(context: Context): Int =
        prefs(context).getInt(KEY_TASKBAR_SLOTS, 3).let { if (it == 4) 4 else 3 }

    fun setTaskbarSlotCount(context: Context, count: Int) {
        prefs(context).edit().putInt(KEY_TASKBAR_SLOTS, if (count == 4) 4 else 3).apply()
    }

    fun getPinnedColumns(context: Context): Int =
        prefs(context).getInt(KEY_PINNED_COLS, 4).let { if (it == 5) 5 else 4 }

    fun setPinnedColumns(context: Context, cols: Int) {
        prefs(context).edit().putInt(KEY_PINNED_COLS, if (cols == 5) 5 else 4).apply()
    }

    fun isDrawerGridMode(context: Context): Boolean =
        prefs(context).getBoolean(KEY_DRAWER_GRID, false)

    fun setDrawerGridMode(context: Context, grid: Boolean) {
        prefs(context).edit().putBoolean(KEY_DRAWER_GRID, grid).apply()
    }

    fun getSwipeDownAction(context: Context): String =
        prefs(context).getString(KEY_SWIPE_DOWN, ACTION_NOTIFICATIONS) ?: ACTION_NOTIFICATIONS

    fun setSwipeDownAction(context: Context, action: String) {
        prefs(context).edit().putString(KEY_SWIPE_DOWN, action).apply()
    }

    fun getDoubleTapAction(context: Context): String =
        prefs(context).getString(KEY_DOUBLE_TAP, ACTION_START_MENU) ?: ACTION_START_MENU

    fun setDoubleTapAction(context: Context, action: String) {
        prefs(context).edit().putString(KEY_DOUBLE_TAP, action).apply()
    }

    fun resetAll(context: Context) {
        prefs(context).edit().clear().apply()
    }
}
