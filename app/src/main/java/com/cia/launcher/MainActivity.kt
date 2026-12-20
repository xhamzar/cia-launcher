package com.cia.launcher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Looper
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : AppCompatActivity() {

    private lateinit var clockHeader: View
    private lateinit var clockView: TextView
    private lateinit var dateView: TextView
    private lateinit var batteryPill: View
    private lateinit var batteryText: TextView
    private lateinit var wallpaperView: ImageView
    private lateinit var wallpaperDimView: View
    private lateinit var taskbarView: View
    private lateinit var homeShortcutsGrid: RecyclerView
    private lateinit var homeShortcutsAdapter: HomeShortcutsAdapter

    private var taskbarJob: Job? = null
    private var homeShortcutsJob: Job? = null
    private var wallpaperJob: Job? = null
    private var wallpaperBitmap: Bitmap? = null
    private var loadedWallpaperUri: String? = null
    private var wallpaperLoadedOnce = false

    // Lightweight state keys prevent redundant background re-resolution on every Home resume.
    private var lastTaskbarKey: String? = null
    private var lastShortcutsKey: String? = null
    private var lastClock24h: Boolean? = null

    private val idLocale = Locale("in", "ID")
    private val clock24Format = SimpleDateFormat("HH:mm", idLocale)
    private val clock12Format = SimpleDateFormat("hh:mm a", idLocale)
    private val dateFormat = SimpleDateFormat("EEEE, d MMMM", idLocale)
    private val reusableDate = Date()

    private val pickWallpaper =
        registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri != null) {
                applyPickedWallpaper(uri)
            }
        }

    private data class TaskbarSlot(
        val btnId: Int,
        val prefKey: String,
        val defaultLabel: String,
        val defaultPkgs: List<String>,
        val defaultLabelKeys: List<String>
    )

    private val slots = listOf(
        TaskbarSlot(
            R.id.btn_files, "files", "File Saya",
            listOf(
                "com.google.android.documentsui",
                "com.samsung.android.myfiles",
                "com.android.documentsui"
            ),
            listOf("filesaya", "files", "myfiles", "filemanager", "pengelola")
        ),
        TaskbarSlot(
            R.id.btn_chrome, "chrome", "Chrome",
            listOf("com.android.chrome"),
            listOf("chrome", "browser")
        ),
        TaskbarSlot(
            R.id.btn_camera, "camera", "Kamera",
            listOf(
                "com.sec.android.app.camera",
                "com.android.camera",
                "com.google.android.GoogleCamera",
                "org.lineageos.snap"
            ),
            listOf("kamera", "camera")
        ),
        TaskbarSlot(
            R.id.btn_slot4, "slot4", "Pesan",
            listOf(
                "com.google.android.apps.messaging",
                "com.samsung.android.messaging",
                "com.android.messaging",
                "com.android.dialer"
            ),
            listOf("pesan", "messages", "telepon", "phone")
        )
    )

    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val pkg = intent?.data?.schemeSpecificPart
            AppRepository.invalidate(pkg)
            lastTaskbarKey = null
            lastShortcutsKey = null
            setupTaskbarIcons()
            loadHomeShortcuts()
        }
    }

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            updateBatteryStatus()
        }
    }

    private val timeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            updateClock()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        // Remove default window background to avoid full-screen overdraw behind wallpaperView.
        window.setBackgroundDrawable(null)
        setContentView(R.layout.activity_main)

        clockHeader = findViewById(R.id.clock_header)
        clockView = findViewById(R.id.clock)
        dateView = findViewById(R.id.date)
        batteryPill = findViewById(R.id.battery_pill)
        batteryText = findViewById(R.id.battery_text)
        wallpaperView = findViewById(R.id.wallpaper)
        wallpaperDimView = findViewById(R.id.wallpaper_dim)
        taskbarView = findViewById(R.id.taskbar)
        homeShortcutsGrid = findViewById(R.id.home_shortcuts_grid)

        applyEdgeToEdgeInsets()
        updateClock()
        updateBatteryStatus()
        applyWallpaperDim()

        homeShortcutsAdapter = HomeShortcutsAdapter(
            onClick = { app -> launchOrToast(app.launchIntent, app.packageName) },
            onLongClick = { app -> showHomeShortcutMenu(app) }
        )
        homeShortcutsGrid.layoutManager = GridLayoutManager(this, 4)
        homeShortcutsGrid.setItemViewCacheSize(16)
        homeShortcutsGrid.adapter = homeShortcutsAdapter

        findViewById<ImageButton>(R.id.btn_start).setOnClickListener {
            openStartMenu()
        }

        setupHomeGestures()
        loadWallpaper()
        setupTaskbarIcons()
        loadHomeShortcuts()

        // Warm PackageManager snapshot during idle time so first Start Menu / Drawer tap is instant.
        Looper.myQueue().addIdleHandler {
            lifecycleScope.launch(Dispatchers.IO) {
                AppRepository.prewarm(packageManager)
            }
            false
        }
    }

    override fun onStart() {
        super.onStart()
        val pkgFilter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        }
        registerReceiver(packageReceiver, pkgFilter)
        registerReceiver(batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val timeFilter = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        registerReceiver(timeReceiver, timeFilter)
    }

    override fun onStop() {
        try {
            unregisterReceiver(packageReceiver)
        } catch (_: Exception) {
        }
        try {
            unregisterReceiver(batteryReceiver)
        } catch (_: Exception) {
        }
        try {
            unregisterReceiver(timeReceiver)
        } catch (_: Exception) {
        }
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        updateClock()
        applyWallpaperDim()
        updateBatteryStatus()
        // Only reload taskbar/shortcuts if packages or prefs actually changed.
        setupTaskbarIcons()
        loadHomeShortcuts()
        loadWallpaper()
    }

    override fun onPause() {
        super.onPause()
        taskbarJob?.cancel()
        homeShortcutsJob?.cancel()
    }

    override fun onDestroy() {
        wallpaperJob?.cancel()
        wallpaperBitmap?.recycle()
        wallpaperBitmap = null
        super.onDestroy()
    }

    @Deprecated("Back is disabled on the home screen")
    override fun onBackPressed() {
        // Launcher home: ignore back press.
    }

    private fun applyEdgeToEdgeInsets() {
        val density = resources.displayMetrics.density
        val baseClockTop = (56 * density).toInt()
        val baseTaskbarBottom = (18 * density).toInt()
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.home_root)) { _, insets ->
            val sb = insets.getInsets(WindowInsetsCompat.Type.statusBars()).top
            val nav = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom

            (clockHeader.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
                val target = sb + baseClockTop
                if (lp.topMargin != target) {
                    lp.topMargin = target
                    clockHeader.layoutParams = lp
                }
            }
            (taskbarView.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
                val target = nav + baseTaskbarBottom
                if (lp.bottomMargin != target) {
                    lp.bottomMargin = target
                    taskbarView.layoutParams = lp
                }
            }
            insets
        }
    }

    private fun setupHomeGestures() {
        val homeRoot = findViewById<View>(R.id.home_root)
        val vc = ViewConfiguration.get(this)
        val density = resources.displayMetrics.density
        val minDistance = 85 * density
        val minVelocity = vc.scaledMinimumFlingVelocity * 3

        val detector = GestureDetector(
            this,
            object : GestureDetector.SimpleOnGestureListener() {
                override fun onFling(
                    e1: MotionEvent?,
                    e2: MotionEvent,
                    velocityX: Float,
                    velocityY: Float
                ): Boolean {
                    val start = e1 ?: return false
                    if (start.rawY >= taskbarView.y) return false
                    val dy = e2.y - start.y
                    val dx = e2.x - start.x
                    if (abs(dy) <= abs(dx)) return false

                    if (dy < -minDistance && velocityY < -minVelocity) {
                        openStartMenu()
                        return true
                    }
                    if (dy > minDistance && velocityY > minVelocity) {
                        handleSwipeDown()
                        return true
                    }
                    return false
                }

                override fun onDoubleTap(e: MotionEvent): Boolean {
                    if (e.rawY >= taskbarView.y) return false
                    handleDoubleTap()
                    return true
                }

                override fun onLongPress(e: MotionEvent) {
                    if (e.rawY >= taskbarView.y) return
                    showHomeOptionsMenu()
                }
            }
        )

        homeRoot.setOnTouchListener { v, event ->
            if (event.actionMasked == MotionEvent.ACTION_UP) v.performClick()
            detector.onTouchEvent(event)
            true
        }

        var touchStartedOnEmpty = false
        homeShortcutsGrid.setOnTouchListener { v, event ->
            if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                touchStartedOnEmpty = homeShortcutsGrid.findChildViewUnder(event.x, event.y) == null
            }
            if (touchStartedOnEmpty) {
                if (event.actionMasked == MotionEvent.ACTION_UP) v.performClick()
                detector.onTouchEvent(event)
                if (event.actionMasked == MotionEvent.ACTION_UP ||
                    event.actionMasked == MotionEvent.ACTION_CANCEL
                ) {
                    touchStartedOnEmpty = false
                }
                true
            } else {
                false
            }
        }
    }

    private fun openStartMenu() {
        if (supportFragmentManager.findFragmentByTag("start_menu") != null) return
        StartMenuSheet().show(supportFragmentManager, "start_menu")
    }

    private fun openDrawer(focusSearch: Boolean) {
        val intent = Intent(this, AppDrawerActivity::class.java)
        intent.putExtra(AppDrawerActivity.EXTRA_FOCUS_SEARCH, focusSearch)
        startActivity(intent)
        overridePendingTransition(R.anim.slide_in_up, R.anim.stay)
    }

    private fun handleSwipeDown() {
        when (LauncherPrefs.getSwipeDownAction(this)) {
            LauncherPrefs.ACTION_NOTIFICATIONS -> SystemActionsHelper.expandNotifications(this)
            LauncherPrefs.ACTION_SEARCH -> openDrawer(focusSearch = true)
        }
    }

    private fun handleDoubleTap() {
        when (LauncherPrefs.getDoubleTapAction(this)) {
            LauncherPrefs.ACTION_START_MENU -> openStartMenu()
            LauncherPrefs.ACTION_DRAWER -> openDrawer(focusSearch = false)
        }
    }

    private fun loadHomeShortcuts() {
        val key = "${AppRepository.dataVersion}|${HomeShortcutsPrefs.version}|${HiddenAppsPrefs.version}"
        if (key == lastShortcutsKey) return
        lastShortcutsKey = key

        homeShortcutsJob?.cancel()
        homeShortcutsJob = lifecycleScope.launch {
            val pm = packageManager
            val hidden = HiddenAppsPrefs.getHidden(this@MainActivity)
            val pkgs = HomeShortcutsPrefs.getShortcuts(this@MainActivity)
            if (pkgs.isEmpty()) {
                homeShortcutsAdapter.submitList(emptyList())
                return@launch
            }
            val apps = withContext(Dispatchers.IO) {
                AppRepository.resolveMultiple(pm, pkgs, hidden)
            }
            homeShortcutsAdapter.submitList(apps)
        }
    }

    private fun showHomeShortcutMenu(app: PinnedApp) {
        val pkg = app.packageName ?: return
        val sheet = AppContextSheet.newInstance(
            packageName = pkg,
            label = app.label,
            source = AppContextSheet.Source.HOME_SHORTCUT
        )
        sheet.onChanged = {
            lastShortcutsKey = null
            loadHomeShortcuts()
        }
        sheet.show(supportFragmentManager, "app_context")
    }

    private fun setupTaskbarIcons() {
        val slotCount = LauncherPrefs.getTaskbarSlotCount(this)
        val key = "${AppRepository.dataVersion}|${TaskbarPrefs.version}|${HiddenAppsPrefs.version}|$slotCount"
        if (key == lastTaskbarKey) return
        lastTaskbarKey = key

        taskbarJob?.cancel()
        val activeSlots = slots.take(slotCount)
        if (slotCount < slots.size) {
            findViewById<ImageButton>(R.id.btn_slot4).visibility = View.GONE
        }

        taskbarJob = lifecycleScope.launch {
            val pm = packageManager
            val hidden = HiddenAppsPrefs.getHidden(this@MainActivity)
            val apps = withContext(Dispatchers.IO) {
                activeSlots.map { slot ->
                    val customPkg = TaskbarPrefs.getCustomPackage(this@MainActivity, slot.prefKey)
                        ?.takeIf { it !in hidden }
                    val app = customPkg?.let { AppRepository.resolveCustom(pm, it) }
                        ?: AppRepository.resolveSlot(
                            pm, slot.defaultLabel, slot.defaultPkgs, slot.defaultLabelKeys
                        )?.takeIf { it.packageName !in hidden }
                    slot to app
                }
            }
            apps.forEach { (slot, app) -> bindTaskbarButton(slot, app) }
        }
    }

    private fun bindTaskbarButton(slot: TaskbarSlot, app: PinnedApp?) {
        val btn = findViewById<ImageButton>(slot.btnId)
        if (app == null) {
            btn.visibility = View.GONE
            return
        }
        btn.visibility = View.VISIBLE
        btn.setImageDrawable(app.icon)
        btn.contentDescription = app.label
        btn.setOnClickListener { launchOrToast(app.launchIntent, app.packageName) }
        btn.setOnLongClickListener {
            showSlotMenu(slot, app)
            true
        }
    }

    private fun showSlotMenu(slot: TaskbarSlot, app: PinnedApp) {
        val pkg = app.packageName ?: return
        val hasCustom = TaskbarPrefs.getCustomPackage(this, slot.prefKey) != null
        val sheet = AppContextSheet.newInstance(
            packageName = pkg,
            label = app.label,
            source = AppContextSheet.Source.TASKBAR,
            hasCustomTaskbar = hasCustom
        )
        sheet.onTaskbarChange = { showAppPickerForSlot(slot) }
        sheet.onTaskbarReset = {
            TaskbarPrefs.clearCustomPackage(this, slot.prefKey)
            lastTaskbarKey = null
            setupTaskbarIcons()
        }
        sheet.onChanged = {
            lastShortcutsKey = null
            loadHomeShortcuts()
        }
        sheet.show(supportFragmentManager, "app_context")
    }

    private fun showAppPickerForSlot(slot: TaskbarSlot) {
        val dialog = AppPickerDialog()
        dialog.onAppPicked = { packageName, _ ->
            TaskbarPrefs.setCustomPackage(this, slot.prefKey, packageName)
            lastTaskbarKey = null
            setupTaskbarIcons()
        }
        dialog.show(supportFragmentManager, "app_picker")
    }

    private fun showAddHomeShortcutPicker() {
        val dialog = AppPickerDialog()
        dialog.onAppPicked = { packageName, label ->
            when (HomeShortcutsPrefs.addShortcut(this, packageName)) {
                HomeShortcutsPrefs.AddResult.ADDED -> {
                    lastShortcutsKey = null
                    loadHomeShortcuts()
                    Toast.makeText(
                        this,
                        getString(R.string.home_shortcut_added, label),
                        Toast.LENGTH_SHORT
                    ).show()
                }
                HomeShortcutsPrefs.AddResult.ALREADY_EXISTS -> Toast.makeText(
                    this,
                    getString(R.string.home_shortcut_exists, label),
                    Toast.LENGTH_SHORT
                ).show()
                HomeShortcutsPrefs.AddResult.FULL -> Toast.makeText(
                    this,
                    R.string.home_shortcut_full,
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
        dialog.show(supportFragmentManager, "app_picker")
    }

    private fun showHomeOptionsMenu() {
        if (supportFragmentManager.findFragmentByTag("home_options") != null) return
        val sheet = HomeOptionsSheet()
        sheet.onAddShortcut = { showAddHomeShortcutPicker() }
        sheet.onChangeWallpaper = {
            pickWallpaper.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
        sheet.onResetWallpaper = {
            resetWallpaper()
        }
        sheet.onOpenSettings = {
            startActivity(Intent(this, LauncherSettingsActivity::class.java))
        }
        sheet.show(supportFragmentManager, "home_options")
    }

    private fun applyPickedWallpaper(uri: Uri) {
        try {
            contentResolver.takePersistableUriPermission(
                uri, Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        } catch (_: Exception) {
        }
        lifecycleScope.launch {
            val savedPath = withContext(Dispatchers.IO) { copyWallpaperToInternal(uri) }
            val valueToSave = savedPath ?: uri.toString()
            WallpaperPrefs.setWallpaperUri(this@MainActivity, valueToSave)
            loadedWallpaperUri = null
            loadWallpaper()
            Toast.makeText(this@MainActivity, R.string.wallpaper_set, Toast.LENGTH_SHORT).show()
        }
    }

    private fun copyWallpaperToInternal(uri: Uri): String? {
        return try {
            val outFile = File(filesDir, "custom_wallpaper.jpg")
            contentResolver.openInputStream(uri)?.use { input ->
                outFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            }
            if (outFile.exists() && outFile.length() > 0) outFile.toURI().toString() else null
        } catch (_: Exception) {
            null
        }
    }

    private fun resetWallpaper() {
        WallpaperPrefs.clearWallpaperUri(this)
        File(filesDir, "custom_wallpaper.jpg").delete()
        loadedWallpaperUri = null
        wallpaperBitmap?.recycle()
        wallpaperBitmap = null
        wallpaperView.setImageResource(R.drawable.wallpaper)
        Toast.makeText(this, R.string.wallpaper_reset_done, Toast.LENGTH_SHORT).show()
    }

    private fun applyWallpaperDim() {
        val targetAlpha = LauncherPrefs.getWallpaperDim(this) / 100f
        if (wallpaperDimView.alpha != targetAlpha) {
            wallpaperDimView.alpha = targetAlpha
        }
    }

    private fun loadWallpaper() {
        val uriStr = WallpaperPrefs.getWallpaperUri(this)
        if (wallpaperLoadedOnce && uriStr == loadedWallpaperUri) return
        wallpaperLoadedOnce = true
        loadedWallpaperUri = uriStr
        wallpaperJob?.cancel()
        if (uriStr == null) {
            wallpaperBitmap?.recycle()
            wallpaperBitmap = null
            wallpaperView.setImageResource(R.drawable.wallpaper)
            return
        }
        wallpaperJob = lifecycleScope.launch {
            val bmp = withContext(Dispatchers.IO) { decodeWallpaper(uriStr) }
            if (bmp != null) {
                wallpaperBitmap?.recycle()
                wallpaperBitmap = bmp
                wallpaperView.setImageDrawable(BitmapDrawable(resources, bmp))
            } else {
                WallpaperPrefs.clearWallpaperUri(this@MainActivity)
                loadedWallpaperUri = null
                wallpaperView.setImageResource(R.drawable.wallpaper)
            }
        }
    }

    /** Decode wallpaper in RGB_565 (50% less RAM, faster GPU upload — wallpapers are opaque). */
    private fun decodeWallpaper(uriStr: String): Bitmap? {
        return try {
            val uri = Uri.parse(uriStr)
            val metrics = resources.displayMetrics
            val targetW = metrics.widthPixels.coerceAtLeast(1)
            val targetH = metrics.heightPixels.coerceAtLeast(1)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, bounds)
            }
            val w = bounds.outWidth
            val h = bounds.outHeight
            if (w <= 0 || h <= 0) return null
            var sample = 1
            while (w / (sample * 2) >= targetW && h / (sample * 2) >= targetH) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, opts)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun updateClock() {
        val is24h = LauncherPrefs.isClock24h(this)
        reusableDate.time = System.currentTimeMillis()
        val timeText = (if (is24h) clock24Format else clock12Format).format(reusableDate)
        if (clockView.text != timeText || lastClock24h != is24h) {
            clockView.text = timeText
            lastClock24h = is24h
        }
        val dateText = dateFormat.format(reusableDate)
        if (dateView.text != dateText) {
            dateView.text = dateText
        }
    }

    private fun updateBatteryStatus() {
        if (!LauncherPrefs.isShowBattery(this)) {
            if (batteryPill.visibility != View.GONE) batteryPill.visibility = View.GONE
            return
        }
        val label = SystemActionsHelper.getBatteryLabel(this)
        if (label == null) {
            if (batteryPill.visibility != View.GONE) batteryPill.visibility = View.GONE
        } else {
            if (batteryPill.visibility != View.VISIBLE) batteryPill.visibility = View.VISIBLE
            if (batteryText.text != label) batteryText.text = label
        }
    }

    private fun launchOrToast(intent: Intent?, packageName: String? = null) {
        launchAppSafely(this, intent, packageName)
    }
}
