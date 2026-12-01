package com.cia.launcher

import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.widget.ImageButton
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.switchmaterial.SwitchMaterial

class LauncherSettingsActivity : AppCompatActivity() {

    private lateinit var tvDefaultStatus: TextView
    private lateinit var btnSetDefault: MaterialButton
    private lateinit var switchClock24h: SwitchMaterial
    private lateinit var switchShowBattery: SwitchMaterial
    private lateinit var seekWallpaperDim: SeekBar
    private lateinit var tvWallpaperDimSub: TextView
    private lateinit var tvHomeShortcutsCount: TextView
    private lateinit var tvTaskbarSlotsVal: TextView
    private lateinit var tvPinnedColsVal: TextView
    private lateinit var switchDrawerGrid: SwitchMaterial
    private lateinit var tvHiddenCount: TextView
    private lateinit var tvSwipeDownVal: TextView
    private lateinit var tvDoubleTapVal: TextView

    private val requestDefaultLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            refreshUi()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = ContextCompat.getColor(this, R.color.bg_deep)
        setContentView(R.layout.activity_launcher_settings)

        val toolbar = findViewById<View>(R.id.settings_toolbar)
        val scroll = findViewById<View>(R.id.settings_scroll)
        val density = resources.displayMetrics.density
        val baseTop = (6 * density).toInt()
        val baseBottom = (28 * density).toInt()
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.settings_root)) { _, insets ->
            val sb = insets.getInsets(WindowInsetsCompat.Type.statusBars()).top
            val nav = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            toolbar.setPadding(toolbar.paddingLeft, sb + baseTop, toolbar.paddingRight, toolbar.paddingBottom)
            scroll.setPadding(scroll.paddingLeft, scroll.paddingTop, scroll.paddingRight, baseBottom + nav)
            insets
        }

        findViewById<ImageButton>(R.id.btn_settings_back).setOnClickListener { finish() }

        tvDefaultStatus = findViewById(R.id.tv_default_status)
        btnSetDefault = findViewById(R.id.btn_set_default_launcher)
        switchClock24h = findViewById(R.id.switch_clock_24h)
        switchShowBattery = findViewById(R.id.switch_show_battery)
        seekWallpaperDim = findViewById(R.id.seek_wallpaper_dim)
        tvWallpaperDimSub = findViewById(R.id.tv_wallpaper_dim_sub)
        tvHomeShortcutsCount = findViewById(R.id.tv_home_shortcuts_count)
        tvTaskbarSlotsVal = findViewById(R.id.tv_taskbar_slots_val)
        tvPinnedColsVal = findViewById(R.id.tv_pinned_cols_val)
        switchDrawerGrid = findViewById(R.id.switch_drawer_grid)
        tvHiddenCount = findViewById(R.id.tv_hidden_count)
        tvSwipeDownVal = findViewById(R.id.tv_swipe_down_val)
        tvDoubleTapVal = findViewById(R.id.tv_double_tap_val)

        btnSetDefault.setOnClickListener {
            try {
                requestDefaultLauncher.launch(SystemActionsHelper.createDefaultLauncherIntent(this))
            } catch (_: Exception) {
                Toast.makeText(this, R.string.app_not_found, Toast.LENGTH_SHORT).show()
            }
        }

        findViewById<View>(R.id.row_clock_24h).setOnClickListener {
            switchClock24h.toggle()
        }
        switchClock24h.setOnCheckedChangeListener { _, isChecked ->
            LauncherPrefs.setClock24h(this, isChecked)
        }

        findViewById<View>(R.id.row_show_battery).setOnClickListener {
            switchShowBattery.toggle()
        }
        switchShowBattery.setOnCheckedChangeListener { _, isChecked ->
            LauncherPrefs.setShowBattery(this, isChecked)
        }

        seekWallpaperDim.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                tvWallpaperDimSub.text = getString(R.string.settings_wallpaper_dim_fmt, progress)
                if (fromUser) LauncherPrefs.setWallpaperDim(this@LauncherSettingsActivity, progress)
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        findViewById<View>(R.id.row_clear_home_shortcuts).setOnClickListener {
            if (HomeShortcutsPrefs.getShortcuts(this).isEmpty()) return@setOnClickListener
            HomeShortcutsPrefs.clearAll(this)
            Toast.makeText(this, R.string.home_shortcuts_cleared, Toast.LENGTH_SHORT).show()
            refreshUi()
        }

        findViewById<View>(R.id.row_taskbar_slots).setOnClickListener {
            val next = if (LauncherPrefs.getTaskbarSlotCount(this) == 3) 4 else 3
            LauncherPrefs.setTaskbarSlotCount(this, next)
            refreshUi()
        }

        findViewById<View>(R.id.row_pinned_cols).setOnClickListener {
            val next = if (LauncherPrefs.getPinnedColumns(this) == 4) 5 else 4
            LauncherPrefs.setPinnedColumns(this, next)
            refreshUi()
        }

        findViewById<View>(R.id.row_drawer_grid).setOnClickListener {
            switchDrawerGrid.toggle()
        }
        switchDrawerGrid.setOnCheckedChangeListener { _, isChecked ->
            LauncherPrefs.setDrawerGridMode(this, isChecked)
        }

        findViewById<View>(R.id.row_manage_hidden).setOnClickListener {
            val dialog = HiddenAppsDialog()
            dialog.onChanged = { refreshUi() }
            dialog.show(supportFragmentManager, "hidden_apps")
        }

        findViewById<View>(R.id.row_clear_recent).setOnClickListener {
            RecentAppsPrefs.clearAll(this)
            Toast.makeText(this, R.string.recent_cleared, Toast.LENGTH_SHORT).show()
        }

        findViewById<View>(R.id.row_swipe_down).setOnClickListener {
            val options = arrayOf(
                getString(R.string.gesture_notifications),
                getString(R.string.gesture_search),
                getString(R.string.gesture_none)
            )
            val keys = arrayOf(
                LauncherPrefs.ACTION_NOTIFICATIONS,
                LauncherPrefs.ACTION_SEARCH,
                LauncherPrefs.ACTION_NONE
            )
            val currentIdx = keys.indexOf(LauncherPrefs.getSwipeDownAction(this)).coerceAtLeast(0)
            AlertDialog.Builder(this, R.style.Theme_CiaLauncher_Dialog)
                .setTitle(R.string.settings_swipe_down)
                .setSingleChoiceItems(options, currentIdx) { dialog, which ->
                    LauncherPrefs.setSwipeDownAction(this, keys[which])
                    dialog.dismiss()
                    refreshUi()
                }
                .show()
        }

        findViewById<View>(R.id.row_double_tap).setOnClickListener {
            val options = arrayOf(
                getString(R.string.gesture_start_menu),
                getString(R.string.gesture_drawer),
                getString(R.string.gesture_none)
            )
            val keys = arrayOf(
                LauncherPrefs.ACTION_START_MENU,
                LauncherPrefs.ACTION_DRAWER,
                LauncherPrefs.ACTION_NONE
            )
            val currentIdx = keys.indexOf(LauncherPrefs.getDoubleTapAction(this)).coerceAtLeast(0)
            AlertDialog.Builder(this, R.style.Theme_CiaLauncher_Dialog)
                .setTitle(R.string.settings_double_tap)
                .setSingleChoiceItems(options, currentIdx) { dialog, which ->
                    LauncherPrefs.setDoubleTapAction(this, keys[which])
                    dialog.dismiss()
                    refreshUi()
                }
                .show()
        }

        findViewById<View>(R.id.row_reset_all).setOnClickListener {
            AlertDialog.Builder(this, R.style.Theme_CiaLauncher_Dialog)
                .setTitle(R.string.settings_reset_all)
                .setMessage(R.string.settings_reset_confirm_msg)
                .setPositiveButton(R.string.reset) { _, _ ->
                    LauncherPrefs.resetAll(this)
                    Toast.makeText(this, R.string.settings_reset_done, Toast.LENGTH_SHORT).show()
                    refreshUi()
                }
                .setNegativeButton(R.string.cancel, null)
                .show()
        }

        refreshUi()
    }

    override fun onResume() {
        super.onResume()
        refreshUi()
    }

    private fun refreshUi() {
        val isDefault = SystemActionsHelper.isDefaultLauncher(this)
        tvDefaultStatus.setText(
            if (isDefault) R.string.settings_default_active else R.string.settings_default_inactive
        )
        tvDefaultStatus.setTextColor(
            ContextCompat.getColor(
                this,
                if (isDefault) R.color.accent_blue else R.color.text_white
            )
        )
        btnSetDefault.visibility = if (isDefault) View.GONE else View.VISIBLE

        switchClock24h.isChecked = LauncherPrefs.isClock24h(this)
        switchShowBattery.isChecked = LauncherPrefs.isShowBattery(this)
        val dim = LauncherPrefs.getWallpaperDim(this)
        seekWallpaperDim.progress = dim
        tvWallpaperDimSub.text = getString(R.string.settings_wallpaper_dim_fmt, dim)

        val homeCount = HomeShortcutsPrefs.getShortcuts(this).size
        tvHomeShortcutsCount.text = getString(R.string.settings_clear_home_shortcuts_sub, homeCount)

        val slots = LauncherPrefs.getTaskbarSlotCount(this)
        tvTaskbarSlotsVal.text = getString(
            if (slots == 4) R.string.settings_taskbar_4 else R.string.settings_taskbar_3
        )

        val cols = LauncherPrefs.getPinnedColumns(this)
        tvPinnedColsVal.text = getString(
            if (cols == 5) R.string.settings_cols_5 else R.string.settings_cols_4
        )

        switchDrawerGrid.isChecked = LauncherPrefs.isDrawerGridMode(this)

        val hiddenCount = HiddenAppsPrefs.getHidden(this).size
        tvHiddenCount.text = getString(R.string.settings_manage_hidden_sub, hiddenCount)

        tvSwipeDownVal.text = when (LauncherPrefs.getSwipeDownAction(this)) {
            LauncherPrefs.ACTION_SEARCH -> getString(R.string.gesture_search)
            LauncherPrefs.ACTION_NONE -> getString(R.string.gesture_none)
            else -> getString(R.string.gesture_notifications)
        }
        tvDoubleTapVal.text = when (LauncherPrefs.getDoubleTapAction(this)) {
            LauncherPrefs.ACTION_DRAWER -> getString(R.string.gesture_drawer)
            LauncherPrefs.ACTION_NONE -> getString(R.string.gesture_none)
            else -> getString(R.string.gesture_start_menu)
        }
    }
}
