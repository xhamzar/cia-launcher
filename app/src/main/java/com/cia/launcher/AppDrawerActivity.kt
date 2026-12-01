package com.cia.launcher

import android.app.SearchManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AppDrawerActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_FOCUS_SEARCH = "focus_search"
        const val TAB_COUNT = 4
    }

    private lateinit var searchInput: EditText
    private lateinit var clearBtn: ImageButton
    private lateinit var viewModeBtn: ImageButton
    private lateinit var appList: RecyclerView
    private lateinit var alphaIndex: LinearLayout
    private lateinit var alphaBubble: TextView
    private lateinit var hiddenBtn: ImageButton
    private lateinit var adapter: DrawerAdapter

    private var allApps: List<AppEntry> = emptyList()
    private var currentTab = AppRepository.TAB_ALL
    private var query = ""
    private var gridMode = false

    private val tabViews = mutableListOf<TextView>()
    private val alphaLetters = listOf('#') + ('A'..'Z')

    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            AppRepository.invalidate()
            reloadApps()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = ContextCompat.getColor(this, R.color.bg_deep)
        setContentView(R.layout.activity_app_drawer)

        searchInput = findViewById(R.id.search_input)
        clearBtn = findViewById(R.id.btn_clear_search)
        viewModeBtn = findViewById(R.id.btn_view_mode)
        appList = findViewById(R.id.app_list)
        alphaIndex = findViewById(R.id.alpha_index)
        alphaBubble = findViewById(R.id.alpha_bubble)
        hiddenBtn = findViewById(R.id.btn_hidden_apps)
        hiddenBtn.setOnClickListener { showHiddenApps() }

        val drawerRoot: DrawerRootLayout = findViewById(R.id.drawer_root)
        val density = resources.displayMetrics.density
        val baseTopPad = (12 * density).toInt()
        val baseListBottom = (24 * density).toInt()
        ViewCompat.setOnApplyWindowInsetsListener(drawerRoot) { v, insets ->
            val sb = insets.getInsets(WindowInsetsCompat.Type.statusBars()).top
            val nav = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            v.setPadding(v.paddingLeft, sb + baseTopPad, v.paddingRight, v.paddingBottom)
            appList.setPadding(
                appList.paddingLeft,
                appList.paddingTop,
                appList.paddingRight,
                baseListBottom + nav
            )
            insets
        }
        drawerRoot.exclusionView = alphaIndex
        drawerRoot.callbacks = object : DrawerRootLayout.Callbacks {
            override fun isAtTop(): Boolean = !appList.canScrollVertically(-1)
            override fun onPullDownClose() {
                finish()
                overridePendingTransition(0, 0)
            }
            override fun onSwipeTabLeft() = selectTab((currentTab + 1) % TAB_COUNT)
            override fun onSwipeTabRight() =
                selectTab((currentTab + TAB_COUNT - 1) % TAB_COUNT)
        }

        adapter = DrawerAdapter(
            onAppClick = { launchApp(it) },
            onAppLongClick = { showContextMenu(it) },
            onSuggestionClick = { webSearch(it) }
        )
        gridMode = LauncherPrefs.isDrawerGridMode(this)
        updateLayoutManagerAndIcon()
        appList.adapter = adapter

        viewModeBtn.setOnClickListener {
            gridMode = !gridMode
            LauncherPrefs.setDrawerGridMode(this, gridMode)
            updateLayoutManagerAndIcon()
            applyFilter()
        }

        tabViews.addAll(
            listOf(
                findViewById(R.id.tab_all),
                findViewById(R.id.tab_social),
                findViewById(R.id.tab_tools),
                findViewById(R.id.tab_games)
            )
        )
        tabViews.forEachIndexed { i, tv -> tv.setOnClickListener { selectTab(i) } }

        searchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                query = s?.toString().orEmpty()
                clearBtn.visibility = if (query.isEmpty()) View.GONE else View.VISIBLE
                updateLayoutManagerAndIcon()
                applyFilter()
            }
        })
        searchInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH && query.isNotBlank()) {
                webSearch(query.trim())
                true
            } else false
        }
        clearBtn.setOnClickListener { searchInput.text.clear() }

        if (intent.getBooleanExtra(EXTRA_FOCUS_SEARCH, false)) {
            searchInput.post {
                searchInput.requestFocus()
                val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
                imm.showSoftInput(searchInput, InputMethodManager.SHOW_IMPLICIT)
            }
        }

        buildAlphaIndex(emptySet())

        lifecycleScope.launch {
            val apps = withContext(Dispatchers.IO) { AppRepository.loadAll(packageManager) }
            allApps = apps
            applyFilter()
        }
    }

    private fun updateLayoutManagerAndIcon() {
        val useGrid = gridMode && query.trim().isEmpty()
        adapter.isGridMode = useGrid
        viewModeBtn.setImageResource(
            if (gridMode) R.drawable.ic_view_list else R.drawable.ic_view_grid
        )
        val density = resources.displayMetrics.density
        val padStart = (8 * density).toInt()
        val padEnd = ((if (useGrid || query.trim().isNotEmpty()) 8 else 36) * density).toInt()
        appList.setPadding(padStart, appList.paddingTop, padEnd, appList.paddingBottom)

        val currentLm = appList.layoutManager
        if (useGrid && currentLm !is GridLayoutManager) {
            appList.layoutManager = GridLayoutManager(this, 4)
        } else if (!useGrid && (currentLm == null || currentLm is GridLayoutManager)) {
            appList.layoutManager = LinearLayoutManager(this)
        }
    }

    override fun onResume() {
        super.onResume()
        findViewById<DrawerRootLayout>(R.id.drawer_root).resetGestureState()
        val latestGridMode = LauncherPrefs.isDrawerGridMode(this)
        if (latestGridMode != gridMode) {
            gridMode = latestGridMode
            updateLayoutManagerAndIcon()
        }
        updateHiddenButton()
        if (::adapter.isInitialized) reloadApps()
    }

    override fun onStart() {
        super.onStart()
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        }
        registerReceiver(packageReceiver, filter)
        registerReceiver(
            uninstallResultReceiver,
            IntentFilter("$packageName.UNINSTALL_RESULT"),
            Context.RECEIVER_NOT_EXPORTED
        )
    }

    override fun onStop() {
        try {
            unregisterReceiver(packageReceiver)
        } catch (_: Exception) {
        }
        try {
            unregisterReceiver(uninstallResultReceiver)
        } catch (_: Exception) {
        }
        super.onStop()
    }

    private fun reloadApps() {
        lifecycleScope.launch {
            val apps = withContext(Dispatchers.IO) { AppRepository.loadAll(packageManager) }
            allApps = apps
            if (::adapter.isInitialized) applyFilter()
        }
    }

    @Deprecated("Back closes the drawer with a slide-down animation")
    override fun onBackPressed() {
        finish()
        overridePendingTransition(R.anim.stay, R.anim.slide_out_down)
    }

    override fun onDestroy() {
        try {
            if (::adapter.isInitialized) adapter.submit(emptyList())
        } catch (_: Exception) {
        }
        allApps = emptyList()
        super.onDestroy()
    }

    private fun selectTab(tab: Int) {
        currentTab = tab
        tabViews.forEachIndexed { i, tv ->
            tv.background = ContextCompat.getDrawable(
                this,
                if (i == tab) R.drawable.bg_pill_selected else R.drawable.bg_pill
            )
            tv.setTypeface(null, if (i == tab) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
        }
        applyFilter()
    }

    private fun applyFilter() {
        val hidden = HiddenAppsPrefs.getHidden(this)
        var list = allApps.filter { it.packageName !in hidden }
        if (currentTab != AppRepository.TAB_ALL) {
            list = list.filter { AppRepository.categoryOf(it) == currentTab }
        }
        val q = query.trim()
        if (q.isEmpty()) {
            if (gridMode) {
                adapter.submit(list.map { DrawerItem.App(it) })
                alphaIndex.visibility = View.GONE
                alphaBubble.visibility = View.GONE
            } else {
                adapter.submit(buildSections(list))
                alphaIndex.visibility = View.VISIBLE
                buildAlphaIndex(list.map { sectionLetterOf(it.label) }.toSet())
            }
        } else {
            val lq = q.lowercase()
            val matches = list.filter { it.label.lowercase().contains(lq) }
            val items = mutableListOf<DrawerItem>()
            matches.forEach { items.add(DrawerItem.App(it, showSubtitle = true)) }
            items.add(DrawerItem.Suggestion("$q - Pencarian Google", "Pencarian", q))
            items.add(DrawerItem.Suggestion("$q download", "Pencarian", "$q download"))
            items.add(DrawerItem.Suggestion("$q apk", "Pencarian", "$q apk"))
            adapter.submit(items)
            alphaIndex.visibility = View.GONE
            alphaBubble.visibility = View.GONE
        }
    }

    private fun sectionLetterOf(label: String): Char {
        val c = label.firstOrNull()?.uppercaseChar() ?: '#'
        return if (c.isLetter()) c else '#'
    }

    private fun buildSections(list: List<AppEntry>): List<DrawerItem> {
        val out = mutableListOf<DrawerItem>()
        var last = ' '
        for (e in list) {
            val letter = sectionLetterOf(e.label)
            if (letter != last) {
                out.add(DrawerItem.Section(letter))
                last = letter
            }
            out.add(DrawerItem.App(e))
        }
        return out
    }

    private fun buildAlphaIndex(present: Set<Char>) {
        alphaIndex.removeAllViews()
        val accent = ContextCompat.getColor(this, R.color.accent_blue)
        val dim = Color.parseColor("#4A4F5A")
        for (c in alphaLetters) {
            val tv = TextView(this).apply {
                text = c.toString()
                textSize = 11f
                setTextColor(if (present.contains(c)) accent else dim)
                gravity = Gravity.CENTER
                setPadding(0, 3, 0, 3)
            }
            alphaIndex.addView(tv)
        }
        alphaIndex.setOnTouchListener { v, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                    val idx = (ev.y / v.height.coerceAtLeast(1) * alphaLetters.size).toInt()
                        .coerceIn(0, alphaLetters.size - 1)
                    val letter = alphaLetters[idx]
                    alphaBubble.text = letter.toString()
                    alphaBubble.visibility = View.VISIBLE
                    adapter.sectionPositionFor(letter)?.let { pos ->
                        (appList.layoutManager as? LinearLayoutManager)
                            ?.scrollToPositionWithOffset(pos, 0)
                            ?: appList.scrollToPosition(pos)
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    alphaBubble.visibility = View.GONE
                }
            }
            true
        }
    }

    private fun showContextMenu(entry: AppEntry) {
        val sheet = AppContextSheet.newInstance(
            packageName = entry.packageName,
            label = entry.label,
            source = AppContextSheet.Source.DRAWER
        )
        sheet.onChanged = {
            applyFilter()
            updateHiddenButton()
        }
        sheet.show(supportFragmentManager, "app_context")
    }

    private val uninstallResultReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val status = intent?.getIntExtra(
                PackageInstaller.EXTRA_STATUS,
                PackageInstaller.STATUS_FAILURE
            ) ?: PackageInstaller.STATUS_FAILURE
            when (status) {
                PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                    @Suppress("DEPRECATION")
                    val confirm = intent?.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                    if (confirm != null) startActivity(confirm)
                }
                PackageInstaller.STATUS_SUCCESS -> {
                    Toast.makeText(
                        this@AppDrawerActivity,
                        "Terhapus.",
                        Toast.LENGTH_SHORT
                    ).show()
                    AppRepository.invalidate()
                    reloadApps()
                }
                else -> {
                    val msg = intent?.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
                    Toast.makeText(
                        this@AppDrawerActivity,
                        "Gagal menghapus${if (msg != null) ": $msg" else ""}",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    private fun showHiddenApps() {
        val dialog = HiddenAppsDialog()
        dialog.onChanged = {
            applyFilter()
            updateHiddenButton()
        }
        dialog.show(supportFragmentManager, "hidden_apps")
    }

    private fun updateHiddenButton() {
        hiddenBtn.visibility =
            if (HiddenAppsPrefs.getHidden(this).isEmpty()) View.GONE else View.VISIBLE
    }

    private fun launchApp(entry: AppEntry) {
        launchAppSafely(this, entry.launchIntent, entry.packageName)
    }

    private fun webSearch(q: String) {
        try {
            val intent = Intent(Intent.ACTION_WEB_SEARCH)
            intent.putExtra(SearchManager.QUERY, q)
            startActivity(intent)
        } catch (_: Exception) {
            try {
                val view = Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse("https://www.google.com/search?q=" + Uri.encode(q))
                )
                startActivity(view)
            } catch (_: Exception) {
                Toast.makeText(this, R.string.app_not_found, Toast.LENGTH_SHORT).show()
            }
        }
    }
}
