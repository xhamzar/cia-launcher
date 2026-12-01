package com.cia.launcher

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.appcompat.app.AlertDialog

/**
 * Shared actions for launching apps, opening App Info, and uninstalling via PackageInstaller.
 */

fun launchAppSafely(context: Context, intent: Intent?, packageName: String?): Boolean {
    val resolved = intent ?: packageName?.let {
        try {
            context.packageManager.getLaunchIntentForPackage(it)
        } catch (_: Exception) {
            null
        }
    }
    if (resolved == null) {
        Toast.makeText(context, R.string.app_not_found, Toast.LENGTH_SHORT).show()
        return false
    }
    return try {
        RecentAppsPrefs.record(context, packageName)
        resolved.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(resolved)
        true
    } catch (_: Exception) {
        Toast.makeText(context, R.string.app_not_found, Toast.LENGTH_SHORT).show()
        false
    }
}

fun openAppInfo(context: Context, packageName: String) {
    try {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:$packageName")
        }
        context.startActivity(intent)
    } catch (_: Exception) {
        Toast.makeText(context, R.string.app_not_found, Toast.LENGTH_SHORT).show()
    }
}

/** System apps and the launcher itself cannot be uninstalled. */
fun isUninstallable(context: Context, packageName: String): Boolean {
    if (packageName == context.packageName) return false
    return try {
        val ai = context.packageManager.getApplicationInfo(packageName, 0)
        ai.flags and ApplicationInfo.FLAG_SYSTEM == 0
    } catch (_: Exception) {
        false
    }
}

fun confirmUninstall(context: Context, packageName: String, label: String) {
    AlertDialog.Builder(context, R.style.Theme_CiaLauncher_Dialog)
        .setTitle(R.string.uninstall_confirm_title)
        .setMessage(context.getString(R.string.uninstall_confirm_msg, label))
        .setPositiveButton(R.string.uninstall) { _, _ ->
            try {
                val callbackIntent = Intent("${context.packageName}.UNINSTALL_RESULT").apply {
                    setPackage(context.packageName)
                }
                val sender = PendingIntent.getBroadcast(
                    context,
                    0,
                    callbackIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                ).intentSender
                context.packageManager.packageInstaller.uninstall(packageName, sender)
            } catch (e: Exception) {
                android.util.Log.e("CiaLauncher", "Uninstall failed", e)
                Toast.makeText(context, "Gagal: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
        .setNegativeButton(R.string.cancel, null)
        .show()
}
