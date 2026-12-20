package com.cia.launcher

import android.content.Context

/**
 * In-memory cached central preferences for Cia Launcher appearance, layout, and gestures.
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

    @Volatile
    private var loaded = false
    @Volatile
    private var clock24h = true
    @Volatile
    private var showBattery = true
    @Volatile
    private var wallpaperDim = 15
    @Volatile
    private var taskbarSlots = 3
    @Volatile
    private var pinnedCols = 4
    @Volatile
    private var drawerGrid = false
    @Volatile
    private var swipeDown = ACTION_NOTIFICATIONS
    @Volatile
    private var doubleTap = ACTION_START_MENU

    @Volatile
    var version: Long = 0L
        private set

    private fun ensureLoaded(context: Context) {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            clock24h = p.getBoolean(KEY_CLOCK_24H, true)
            showBattery = p.getBoolean(KEY_SHOW_BATTERY, true)
            wallpaperDim = p.getInt(KEY_WALLPAPER_DIM, 15).coerceIn(0, 60)
            taskbarSlots = p.getInt(KEY_TASKBAR_SLOTS, 3).let { if (it == 4) 4 else 3 }
            pinnedCols = p.getInt(KEY_PINNED_COLS, 4).let { if (it == 5) 5 else 4 }
            drawerGrid = p.getBoolean(KEY_DRAWER_GRID, false)
            swipeDown = p.getString(KEY_SWIPE_DOWN, ACTION_NOTIFICATIONS) ?: ACTION_NOTIFICATIONS
            doubleTap = p.getString(KEY_DOUBLE_TAP, ACTION_START_MENU) ?: ACTION_START_MENU
            loaded = true
        }
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isClock24h(context: Context): Boolean {
        ensureLoaded(context)
        return clock24h
    }

    fun setClock24h(context: Context, value: Boolean) {
        ensureLoaded(context)
        if (clock24h == value) return
        clock24h = value
        version++
        prefs(context).edit().putBoolean(KEY_CLOCK_24H, value).apply()
    }

    fun isShowBattery(context: Context): Boolean {
        ensureLoaded(context)
        return showBattery
    }

    fun setShowBattery(context: Context, value: Boolean) {
        ensureLoaded(context)
        if (showBattery == value) return
        showBattery = value
        version++
        prefs(context).edit().putBoolean(KEY_SHOW_BATTERY, value).apply()
    }

    fun getWallpaperDim(context: Context): Int {
        ensureLoaded(context)
        return wallpaperDim
    }

    fun setWallpaperDim(context: Context, percent: Int) {
        ensureLoaded(context)
        val clamped = percent.coerceIn(0, 60)
        if (wallpaperDim == clamped) return
        wallpaperDim = clamped
        version++
        prefs(context).edit().putInt(KEY_WALLPAPER_DIM, clamped).apply()
    }

    fun getTaskbarSlotCount(context: Context): Int {
        ensureLoaded(context)
        return taskbarSlots
    }

    fun setTaskbarSlotCount(context: Context, count: Int) {
        ensureLoaded(context)
        val normalized = if (count == 4) 4 else 3
        if (taskbarSlots == normalized) return
        taskbarSlots = normalized
        version++
        prefs(context).edit().putInt(KEY_TASKBAR_SLOTS, normalized).apply()
    }

    fun getPinnedColumns(context: Context): Int {
        ensureLoaded(context)
        return pinnedCols
    }

    fun setPinnedColumns(context: Context, cols: Int) {
        ensureLoaded(context)
        val normalized = if (cols == 5) 5 else 4
        if (pinnedCols == normalized) return
        pinnedCols = normalized
        version++
        prefs(context).edit().putInt(KEY_PINNED_COLS, normalized).apply()
    }

    fun isDrawerGridMode(context: Context): Boolean {
        ensureLoaded(context)
        return drawerGrid
    }

    fun setDrawerGridMode(context: Context, grid: Boolean) {
        ensureLoaded(context)
        if (drawerGrid == grid) return
        drawerGrid = grid
        version++
        prefs(context).edit().putBoolean(KEY_DRAWER_GRID, grid).apply()
    }

    fun getSwipeDownAction(context: Context): String {
        ensureLoaded(context)
        return swipeDown
    }

    fun setSwipeDownAction(context: Context, action: String) {
        ensureLoaded(context)
        if (swipeDown == action) return
        swipeDown = action
        version++
        prefs(context).edit().putString(KEY_SWIPE_DOWN, action).apply()
    }

    fun getDoubleTapAction(context: Context): String {
        ensureLoaded(context)
        return doubleTap
    }

    fun setDoubleTapAction(context: Context, action: String) {
        ensureLoaded(context)
        if (doubleTap == action) return
        doubleTap = action
        version++
        prefs(context).edit().putString(KEY_DOUBLE_TAP, action).apply()
    }

    fun resetAll(context: Context) {
        synchronized(this) {
            clock24h = true
            showBattery = true
            wallpaperDim = 15
            taskbarSlots = 3
            pinnedCols = 4
            drawerGrid = false
            swipeDown = ACTION_NOTIFICATIONS
            doubleTap = ACTION_START_MENU
            loaded = true
            version++
        }
        prefs(context).edit().clear().apply()
    }
}
