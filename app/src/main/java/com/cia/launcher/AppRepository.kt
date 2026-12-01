package com.cia.launcher

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.SystemClock
import android.util.LruCache

object AppRepository {

    const val TAB_ALL = 0
    const val TAB_SOCIAL = 1
    const val TAB_TOOLS = 2
    const val TAB_GAMES = 3

    private val SOCIAL_KEYS = listOf(
        "whatsapp", "telegram", "instagram", "facebook", "twitter",
        "tiktok", "musical.ly", "messenger", "line.", "viber", "wechat",
        "discord", "snapchat", "reddit", "threads", "pinterest", "messaging", "mms"
    )
    private val GAME_KEYS = listOf(
        "game", "mobile.legends", "tencent", "freefire", "genshin", "mihoyo",
        "minecraft", "roblox", "callofduty", "supercell", "gameloft",
        "pubg", "brawlstars", "clash", "ea.", ".games."
    )
    private val TOOL_KEYS = listOf(
        "settings", "calculator", "deskclock", "calendar", "camera",
        "documentsui", "myfiles", "filemanager", "contacts", "dialer",
        "gmail", "chrome", "vending", "maps", "keep", "drive",
        "clock", "soundrecorder", "compass", "notes", "browser", "gallery"
    )

    private data class SnapApp(
        val label: String,
        val normLabel: String,
        val packageName: String,
        val resolveInfo: ResolveInfo,
        val launchIntent: Intent?,
        val category: Int
    )

    private data class Snapshot(
        val apps: List<SnapApp>,
        val byPackage: Map<String, SnapApp>,
        val capturedAt: Long
    )

    private const val SNAPSHOT_TTL_MS = 60_000L
    private var snapshot: Snapshot? = null

    /** Drawable cache keyed by package name (transparent ARGB_8888, capped size). */
    private val iconCache = LruCache<String, Drawable>(64)

    @Synchronized
    fun invalidate() {
        snapshot = null
    }

    private fun getSnapshot(pm: PackageManager, force: Boolean = false): Snapshot {
        val now = SystemClock.uptimeMillis()
        snapshot?.let { if (!force && now - it.capturedAt < SNAPSHOT_TTL_MS) return it }
        val main = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val list = try {
            pm.queryIntentActivities(main, 0).mapNotNull { ri ->
                try {
                    val label = ri.loadLabel(pm)?.toString()?.trim().orEmpty()
                    if (label.isEmpty()) return@mapNotNull null
                    val pkg = ri.activityInfo.packageName
                    val appInfo = ri.activityInfo.applicationInfo
                    SnapApp(
                        label = label,
                        normLabel = normalize(label),
                        packageName = pkg,
                        resolveInfo = ri,
                        launchIntent = pm.getLaunchIntentForPackage(pkg),
                        category = resolveCategory(pkg, appInfo)
                    )
                } catch (_: Exception) {
                    null
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
        return Snapshot(list, list.associateBy { it.packageName }, now).also { snapshot = it }
    }

    private fun resolveCategory(packageName: String, appInfo: ApplicationInfo?): Int {
        val pkg = packageName.lowercase()
        if (SOCIAL_KEYS.any { pkg.contains(it) }) return TAB_SOCIAL
        if (GAME_KEYS.any { pkg.contains(it) }) return TAB_GAMES
        if (TOOL_KEYS.any { pkg.contains(it) }) return TAB_TOOLS
        return when (appInfo?.category) {
            ApplicationInfo.CATEGORY_GAME -> TAB_GAMES
            ApplicationInfo.CATEGORY_SOCIAL -> TAB_SOCIAL
            ApplicationInfo.CATEGORY_PRODUCTIVITY,
            ApplicationInfo.CATEGORY_MAPS,
            ApplicationInfo.CATEGORY_NEWS -> TAB_TOOLS
            else -> TAB_ALL
        }
    }

    private fun iconFor(pm: PackageManager, app: SnapApp): Drawable {
        synchronized(iconCache) {
            iconCache.get(app.packageName)?.let { return it }
        }
        val d = try {
            app.resolveInfo.loadIcon(pm).toCleanCachedDrawable()
        } catch (_: Exception) {
            app.resolveInfo.loadIcon(pm)
        }
        synchronized(iconCache) { iconCache.put(app.packageName, d) }
        return d
    }

    /**
     * Rasterize/cap drawable to ARGB_8888 (max 144x144) so adaptive/round icons
     * preserve crisp transparent corners over dark surfaces and wallpaper.
     */
    private fun Drawable.toCleanCachedDrawable(): Drawable {
        val maxDim = 144
        if (this is BitmapDrawable && bitmap != null && !bitmap.isRecycled) {
            if (bitmap.width <= maxDim && bitmap.height <= maxDim) return this
        }
        val w = (if (intrinsicWidth > 0) intrinsicWidth else 128).coerceAtMost(maxDim)
        val h = (if (intrinsicHeight > 0) intrinsicHeight else 128).coerceAtMost(maxDim)
        return try {
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            setBounds(0, 0, w, h)
            draw(canvas)
            BitmapDrawable(Resources.getSystem(), bmp)
        } catch (_: Exception) {
            this
        }
    }

    private fun toPinned(pm: PackageManager, designLabel: String, app: SnapApp): PinnedApp =
        PinnedApp(designLabel, app.packageName, iconFor(pm, app), app.launchIntent)

    private fun normalize(s: String): String =
        s.lowercase().replace(Regex("[^a-z0-9]"), "")

    fun resolveApp(pm: PackageManager, designLabel: String, vararg pkgs: String): PinnedApp? {
        val snap = getSnapshot(pm)
        for (pkg in pkgs) {
            val app = snap.byPackage[pkg] ?: continue
            if (app.launchIntent == null) continue
            return toPinned(pm, designLabel, app)
        }
        return null
    }

    fun resolveAppByLabel(
        pm: PackageManager,
        designLabel: String,
        vararg labelKeys: String
    ): PinnedApp? {
        val keys = labelKeys.map { normalize(it) }
        if (keys.isEmpty()) return null
        val snap = getSnapshot(pm)
        for (key in keys) {
            snap.apps.firstOrNull { it.normLabel == key && it.launchIntent != null }
                ?.let { return toPinned(pm, designLabel, it) }
        }
        for (key in keys) {
            snap.apps.firstOrNull {
                it.launchIntent != null &&
                    (it.normLabel.startsWith(key) || key.startsWith(it.normLabel))
            }?.let { return toPinned(pm, designLabel, it) }
        }
        for (key in keys) {
            snap.apps.firstOrNull { it.launchIntent != null && it.normLabel.contains(key) }
                ?.let { return toPinned(pm, designLabel, it) }
        }
        return null
    }

    fun resolveSlot(
        pm: PackageManager,
        designLabel: String,
        pkgs: List<String>,
        labelKeys: List<String>
    ): PinnedApp? =
        resolveApp(pm, designLabel, *pkgs.toTypedArray())
            ?: resolveAppByLabel(pm, designLabel, *labelKeys.toTypedArray())

    fun resolveCustom(pm: PackageManager, packageName: String): PinnedApp? {
        val snap = getSnapshot(pm)
        val app = snap.byPackage[packageName] ?: return null
        if (app.launchIntent == null) return null
        return toPinned(pm, app.label, app)
    }

    fun resolveMultiple(
        pm: PackageManager,
        pkgs: List<String>,
        hidden: Set<String> = emptySet()
    ): List<PinnedApp> =
        pkgs.mapNotNull { pkg ->
            if (pkg in hidden) null else resolveCustom(pm, pkg)
        }

    private data class PinnedSlot(
        val label: String,
        val pkgs: List<String>,
        val labelKeys: List<String>
    )

    fun defaultPinnedPkgs(pm: PackageManager): List<String> {
        val slots = listOf(
            PinnedSlot("Chrome", listOf("com.android.chrome"), listOf("chrome")),
            PinnedSlot("YouTube", listOf("com.google.android.youtube"), listOf("youtube")),
            PinnedSlot("WhatsApp", listOf("com.whatsapp", "com.whatsapp.w4b"), listOf("whatsapp")),
            PinnedSlot("Instagram", listOf("com.instagram.android"), listOf("instagram")),
            PinnedSlot(
                "File Saya",
                listOf(
                    "com.google.android.documentsui",
                    "com.samsung.android.myfiles",
                    "com.android.documentsui"
                ),
                listOf("filesaya", "files", "myfiles", "filemanager", "pengelola")
            ),
            PinnedSlot(
                "Foto",
                listOf("com.google.android.apps.photos", "com.samsung.android.gallery3d"),
                listOf("foto", "photos", "gallery", "galeri")
            ),
            PinnedSlot("Play Store", listOf("com.android.vending"), listOf("playstore")),
            PinnedSlot("Spotify", listOf("com.spotify.music"), listOf("spotify")),
            PinnedSlot(
                "Kalender",
                listOf("com.google.android.calendar", "com.samsung.android.calendar"),
                listOf("kalender", "calendar")
            ),
            PinnedSlot(
                "Kamera",
                listOf(
                    "com.sec.android.app.camera",
                    "com.android.camera",
                    "com.google.android.GoogleCamera",
                    "org.lineageos.snap"
                ),
                listOf("kamera", "camera")
            ),
            PinnedSlot("Gmail", listOf("com.google.android.gm"), listOf("gmail")),
            PinnedSlot(
                "Pengaturan",
                listOf("com.android.settings"),
                listOf("pengaturan", "settings", "setelan")
            )
        )
        return slots.mapNotNull { s ->
            resolveSlot(pm, s.label, s.pkgs, s.labelKeys)?.packageName
        }
    }

    fun pinnedApps(
        pm: PackageManager,
        pinnedPkgs: List<String>,
        hidden: Set<String> = emptySet()
    ): List<PinnedApp> = resolveMultiple(pm, pinnedPkgs, hidden)

    fun recentApps(
        context: android.content.Context,
        pm: PackageManager,
        hidden: Set<String> = emptySet(),
        limit: Int = 6
    ): List<SuggestedApp> {
        val recent = RecentAppsPrefs.getRecent(context)
        val out = mutableListOf<SuggestedApp>()
        for ((pkg, ts) in recent) {
            if (out.size >= limit) break
            if (pkg in hidden) continue
            val app = resolveCustom(pm, pkg) ?: continue
            out.add(SuggestedApp(app.label, RecentAppsPrefs.relativeTime(ts), app))
        }
        return out
    }

    fun loadAll(
        pm: PackageManager,
        hidden: Set<String> = emptySet()
    ): List<AppEntry> {
        val snap = getSnapshot(pm)
        return snap.apps
            .filter { it.packageName !in hidden }
            .map { s ->
                AppEntry(
                    label = s.label,
                    packageName = s.packageName,
                    icon = iconFor(pm, s),
                    launchIntent = s.launchIntent,
                    category = s.category
                )
            }.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })
    }

    fun categoryOf(entry: AppEntry): Int = entry.category

    fun launchIntentFor(pm: PackageManager, vararg pkgs: String): Intent? {
        for (pkg in pkgs) {
            try {
                pm.getLaunchIntentForPackage(pkg)?.let { return it }
            } catch (_: Exception) {
            }
        }
        return null
    }
}
