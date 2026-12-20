package com.cia.launcher

import android.content.Intent
import android.content.pm.ShortcutInfo
import android.graphics.drawable.Drawable

/** A launchable app resolved from PackageManager. */
data class AppEntry(
    val label: String,
    val packageName: String,
    val icon: Drawable?,
    val launchIntent: Intent?,
    val category: Int = AppRepository.TAB_ALL,
    val lowerLabel: String = label.lowercase()
)

/** A slot on the Start Menu pinned grid, Taskbar, or Home Screen. */
data class PinnedApp(
    val label: String,
    val packageName: String?,
    val icon: Drawable,
    val launchIntent: Intent?
)

/** A "Disarankan" row: display name + time + the real backing app. */
data class SuggestedApp(
    val name: String,
    val time: String,
    val app: PinnedApp
)

/** A native Android app shortcut returned by LauncherApps. */
data class AppShortcutItem(
    val id: String,
    val label: String,
    val icon: Drawable?,
    val shortcutInfo: ShortcutInfo
)
