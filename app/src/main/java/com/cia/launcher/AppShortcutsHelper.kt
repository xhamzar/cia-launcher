package com.cia.launcher

import android.content.Context
import android.content.pm.LauncherApps
import android.os.Process
import android.widget.Toast

/**
 * Safely queries and launches built-in Android App Shortcuts via [LauncherApps].
 * Android restricts shortcut host access to the active default Home launcher.
 */
object AppShortcutsHelper {

    fun hasHostPermission(context: Context): Boolean {
        return try {
            val la = context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as? LauncherApps
            la?.hasShortcutHostPermission() == true
        } catch (_: Exception) {
            false
        }
    }

    /** Load up to [limit] shortcuts for [packageName]. Call on Dispatchers.IO. */
    fun loadShortcuts(
        context: Context,
        packageName: String,
        limit: Int = 4,
        hasPermission: Boolean? = null
    ): List<AppShortcutItem> {
        val la = context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as? LauncherApps
            ?: return emptyList()
        val allowed = hasPermission ?: try {
            la.hasShortcutHostPermission()
        } catch (_: Exception) {
            false
        }
        if (!allowed) return emptyList()
        return try {
            val query = LauncherApps.ShortcutQuery().apply {
                setPackage(packageName)
                setQueryFlags(
                    LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or
                        LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or
                        LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED
                )
            }
            val list = la.getShortcuts(query, Process.myUserHandle()).orEmpty()
            val dpi = context.resources.displayMetrics.densityDpi
            list.asSequence()
                .filter { it.isEnabled && (!it.shortLabel.isNullOrBlank() || !it.longLabel.isNullOrBlank()) }
                .sortedWith(compareBy({ !it.isPinned }, { !it.isDynamic }, { it.rank }))
                .take(limit)
                .map { info ->
                    val label = (info.shortLabel ?: info.longLabel).toString()
                    val icon = try {
                        la.getShortcutIconDrawable(info, dpi)
                    } catch (_: Exception) {
                        null
                    }
                    AppShortcutItem(
                        id = info.id,
                        label = label,
                        icon = icon,
                        shortcutInfo = info
                    )
                }
                .toList()
        } catch (_: SecurityException) {
            emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun launchShortcut(context: Context, item: AppShortcutItem): Boolean {
        val la = context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as? LauncherApps
            ?: return false
        return try {
            RecentAppsPrefs.record(context, item.shortcutInfo.`package`)
            la.startShortcut(item.shortcutInfo, null, null)
            true
        } catch (_: Exception) {
            Toast.makeText(context, R.string.app_not_found, Toast.LENGTH_SHORT).show()
            false
        }
    }
}
