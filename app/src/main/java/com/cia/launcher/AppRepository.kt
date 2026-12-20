package com.cia.launcher

import android.content.ComponentName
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
        val lowerLabel: String,
        val normLabel: String,
        val packageName: String,
        val resolveInfo: ResolveInfo,
        val launchIntent: Intent,
        val category: Int
    )

    private data class Snapshot(
        val apps: List<SnapApp>,
        val sortedEntries: List<AppEntry>,
        val byPackage: Map<String, SnapApp>,
        val capturedAt: Long,
        val packageSeq: Int
    )

    private const val SNAPSHOT_TTL_MS = 5 * 60_000L
    private const val ICON_MAX_PX = 112

    private val snapshotLock = Any()

    @Volatile
    private var snapshot: Snapshot? = null

    @Volatile
    var dataVersion: Long = 0L
        private set

    // Byte-bounded icon cache: min(1/16 of heap, 8 MB) — fits ~150-200 small ARGB_8888 icons
    // without thrashing on every drawer open while staying light on low-RAM phones.
    private val maxCacheBytes: Int =
        ((Runtime.getRuntime().maxMemory() / 16L).coerceIn(2L * 1024 * 1024, 8L * 1024 * 1024)).toInt()

    private val iconCache = object : LruCache<String, Drawable>(maxCacheBytes) {
        override fun sizeOf(key: String, value: Drawable): Int {
            return if (value is BitmapDrawable && value.bitmap != null) {
                value.bitmap.allocationByteCount.coerceAtLeast(1024)
            } else {
                16 * 1024
            }
        }
    }

    /** Force next query to rebuild snapshot. Only call when package changes are known. */
    fun invalidate(changedPackage: String? = null) {
        synchronized(snapshotLock) {
            snapshot = null
            dataVersion++
        }
        synchronized(iconCache) {
            if (changedPackage != null) {
                iconCache.remove(changedPackage)
            } else {
                iconCache.evictAll()
            }
        }
    }

    /** Fast check via PackageManager.getChangedPackages (API 26+) so we never re-scan needlessly. */
    private fun getSnapshot(pm: PackageManager, force: Boolean = false): Snapshot {
        val current = snapshot
        val now = SystemClock.uptimeMillis()
        if (!force && current != null) {
            if (now - current.capturedAt < SNAPSHOT_TTL_MS) {
                val changed = try {
                    pm.getChangedPackages(current.packageSeq)
                } catch (_: Exception) {
                    null
                }
                if (changed == null) {
                    return current
                }
                // Evict only changed packages instead of wiping the whole icon cache.
                synchronized(iconCache) {
                    for (pkg in changed.packageNames) iconCache.remove(pkg)
                }
            }
        }
        synchronized(snapshotLock) {
            val recheck = snapshot
            val recheckNow = SystemClock.uptimeMillis()
            if (!force && recheck != null && recheck !== current &&
                recheckNow - recheck.capturedAt < SNAPSHOT_TTL_MS
            ) {
                return recheck
            }

            val seq = try {
                pm.getChangedPackages(0)?.sequenceNumber ?: 0
            } catch (_: Exception) {
                0
            }

            val main = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val seen = HashSet<String>(128)
            val list = try {
                pm.queryIntentActivities(main, 0).mapNotNull { ri ->
                    try {
                        val ai = ri.activityInfo ?: return@mapNotNull null
                        val pkg = ai.packageName
                        if (!seen.add(pkg)) return@mapNotNull null
                        val label = ri.loadLabel(pm)?.toString()?.trim().orEmpty()
                        if (label.isEmpty()) return@mapNotNull null
                        // Build launch Intent directly instead of 100+ getLaunchIntentForPackage IPC calls.
                        val launchIntent = Intent(Intent.ACTION_MAIN)
                            .addCategory(Intent.CATEGORY_LAUNCHER)
                            .setComponent(ComponentName(pkg, ai.name))
                            .addFlags(
                                Intent.FLAG_ACTIVITY_NEW_TASK or
                                    Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
                            )
                        SnapApp(
                            label = label,
                            lowerLabel = label.lowercase(),
                            normLabel = normalize(label),
                            packageName = pkg,
                            resolveInfo = ri,
                            launchIntent = launchIntent,
                            category = resolveCategory(pkg, ai.applicationInfo)
                        )
                    } catch (_: Exception) {
                        null
                    }
                }
            } catch (_: Exception) {
                emptyList()
            }

            val sortedApps = list.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })
            val sortedEntries = sortedApps.map { s ->
                AppEntry(
                    label = s.label,
                    packageName = s.packageName,
                    icon = null,
                    launchIntent = s.launchIntent,
                    category = s.category,
                    lowerLabel = s.lowerLabel
                )
            }
            val built = Snapshot(
                apps = sortedApps,
                sortedEntries = sortedEntries,
                byPackage = sortedApps.associateBy { it.packageName },
                capturedAt = recheckNow,
                packageSeq = seq
            )
            snapshot = built
            dataVersion++
            return built
        }
    }

    /** Pre-warm snapshot on a background thread so first Start Menu / Drawer open is instant. */
    fun prewarm(pm: PackageManager) {
        getSnapshot(pm, force = false)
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

    /** Instant memory-only icon lookup (safe on main thread). */
    fun getCachedIcon(packageName: String): Drawable? =
        synchronized(iconCache) { iconCache.get(packageName) }

    /** Load & cache icon for a package name (call on Dispatchers.IO). */
    fun loadIcon(pm: PackageManager, packageName: String): Drawable? {
        getCachedIcon(packageName)?.let { return it }
        val app = getSnapshot(pm).byPackage[packageName] ?: return null
        return iconFor(pm, app)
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
     * Rasterize/cap drawable to ARGB_8888 (max 112x112) so adaptive/round icons
     * preserve crisp transparent corners over dark surfaces and wallpaper while
     * using ~40% less RAM per icon than 144x144.
     */
    private fun Drawable.toCleanCachedDrawable(): Drawable {
        if (this is BitmapDrawable && bitmap != null && !bitmap.isRecycled) {
            if (bitmap.width <= ICON_MAX_PX && bitmap.height <= ICON_MAX_PX) return this
        }
        val w = (if (intrinsicWidth > 0) intrinsicWidth else ICON_MAX_PX).coerceAtMost(ICON_MAX_PX)
        val h = (if (intrinsicHeight > 0) intrinsicHeight else ICON_MAX_PX).coerceAtMost(ICON_MAX_PX)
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
        s.lowercase().replace(NON_ALNUM_REGEX, "")

    private val NON_ALNUM_REGEX = Regex("[^a-z0-9]")

    fun resolveApp(pm: PackageManager, designLabel: String, vararg pkgs: String): PinnedApp? {
        val snap = getSnapshot(pm)
        for (pkg in pkgs) {
            val app = snap.byPackage[pkg] ?: continue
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
            snap.apps.firstOrNull { it.normLabel == key }
                ?.let { return toPinned(pm, designLabel, it) }
        }
        for (key in keys) {
            snap.apps.firstOrNull {
                it.normLabel.startsWith(key) || key.startsWith(it.normLabel)
            }?.let { return toPinned(pm, designLabel, it) }
        }
        for (key in keys) {
            snap.apps.firstOrNull { it.normLabel.contains(key) }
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

    /**
     * Fast cached sorted list of apps WITHOUT blocking to decode all icons upfront.
     * Uncached icons are populated lazily as rows bind (or via [getCachedIcon] immediately).
     */
    fun loadAllFast(
        pm: PackageManager,
        hidden: Set<String> = emptySet()
    ): List<AppEntry> {
        val snap = getSnapshot(pm)
        if (hidden.isEmpty()) return snap.sortedEntries
        return snap.sortedEntries.filter { it.packageName !in hidden }
    }

    /** Instant cached-only list if snapshot is already warm (returns null on cold start). */
    fun peekCachedEntries(hidden: Set<String> = emptySet()): List<AppEntry>? {
        val snap = snapshot ?: return null
        if (hidden.isEmpty()) return snap.sortedEntries
        return snap.sortedEntries.filter { it.packageName !in hidden }
    }

    fun loadAll(
        pm: PackageManager,
        hidden: Set<String> = emptySet()
    ): List<AppEntry> = loadAllFast(pm, hidden)

    fun categoryOf(entry: AppEntry): Int = entry.category

    fun launchIntentFor(pm: PackageManager, vararg pkgs: String): Intent? {
        for (pkg in pkgs) {
            val snapApp = snapshot?.byPackage?.get(pkg)
            if (snapApp != null) return snapApp.launchIntent
            try {
                pm.getLaunchIntentForPackage(pkg)?.let { return it }
            } catch (_: Exception) {
            }
        }
        return null
    }
}
