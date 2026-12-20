package com.cia.launcher

import android.graphics.drawable.Drawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Unified Windows 11 dark long-press menu for any app icon across Home,
 * Taskbar, Start Menu, and App Drawer. Displays native LauncherApps shortcuts
 * (when default launcher) alongside launcher-specific actions.
 */
class AppContextSheet : BottomSheetDialogFragment() {

    enum class Source {
        HOME_SHORTCUT,
        TASKBAR,
        START_PINNED,
        START_SUGGESTED,
        DRAWER
    }

    var onChanged: (() -> Unit)? = null
    var onTaskbarChange: (() -> Unit)? = null
    var onTaskbarReset: (() -> Unit)? = null
    var onLaunchTriggered: (() -> Unit)? = null

    private lateinit var packageNameArg: String
    private lateinit var labelArg: String
    private lateinit var sourceArg: Source
    private var hasCustomTaskbar = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val args = requireArguments()
        packageNameArg = args.getString(ARG_PKG).orEmpty()
        labelArg = args.getString(ARG_LABEL).orEmpty()
        sourceArg = Source.valueOf(args.getString(ARG_SOURCE) ?: Source.DRAWER.name)
        hasCustomTaskbar = args.getBoolean(ARG_CUSTOM_TASKBAR, false)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View = inflater.inflate(R.layout.sheet_app_context, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val ctx = requireContext()
        val baseBottomPad = (24 * resources.displayMetrics.density).toInt()
        ViewCompat.setOnApplyWindowInsetsListener(view) { v, insets ->
            val nav = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            v.setPadding(v.paddingLeft, v.paddingTop, v.paddingRight, baseBottomPad + nav)
            insets
        }

        val iconView = view.findViewById<ImageView>(R.id.ctx_app_icon)
        val nameView = view.findViewById<TextView>(R.id.ctx_app_name)
        val pkgView = view.findViewById<TextView>(R.id.ctx_app_pkg)
        val infoBtn = view.findViewById<ImageButton>(R.id.ctx_btn_info)
        val shortcutsGroup = view.findViewById<View>(R.id.ctx_shortcuts_group)
        val shortcutsList = view.findViewById<LinearLayout>(R.id.ctx_shortcuts_list)
        val shortcutsHint = view.findViewById<TextView>(R.id.ctx_shortcuts_hint)
        val actionsList = view.findViewById<LinearLayout>(R.id.ctx_actions_list)

        nameView.text = labelArg
        pkgView.text = packageNameArg
        // Instant paint from memory cache to prevent icon flash.
        AppRepository.getCachedIcon(packageNameArg)?.let { iconView.setImageDrawable(it) }

        infoBtn.setOnClickListener {
            openAppInfo(ctx, packageNameArg)
            dismiss()
        }

        // Single background pass for icon (if missing) + permission check + shortcuts.
        viewLifecycleOwner.lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                val icon = AppRepository.getCachedIcon(packageNameArg)
                    ?: AppRepository.loadIcon(ctx.packageManager, packageNameArg)
                val hasPerm = AppShortcutsHelper.hasHostPermission(ctx)
                val shortcuts = if (hasPerm) {
                    AppShortcutsHelper.loadShortcuts(ctx, packageNameArg, hasPermission = true)
                } else {
                    emptyList()
                }
                Triple(icon, hasPerm, shortcuts)
            }
            if (!isAdded) return@launch
            val (icon, hasPerm, shortcuts) = result
            if (icon != null) iconView.setImageDrawable(icon)

            if (shortcuts.isNotEmpty()) {
                shortcutsGroup.visibility = View.VISIBLE
                shortcutsHint.visibility = View.GONE
                shortcutsList.removeAllViews()
                for (sc in shortcuts) {
                    addRow(
                        shortcutsList,
                        sc.icon ?: ContextCompat.getDrawable(ctx, R.drawable.ic_shortcut),
                        sc.label
                    ) {
                        if (AppShortcutsHelper.launchShortcut(ctx, sc)) {
                            onLaunchTriggered?.invoke()
                        }
                        dismiss()
                    }
                }
            } else if (!hasPerm) {
                shortcutsGroup.visibility = View.GONE
                shortcutsHint.visibility = View.VISIBLE
            }
        }

        populateActions(actionsList)
    }

    private fun populateActions(container: LinearLayout) {
        val ctx = requireContext()
        container.removeAllViews()

        if (sourceArg == Source.TASKBAR) {
            addResRow(container, R.drawable.ic_swap, getString(R.string.taskbar_change)) {
                dismiss()
                onTaskbarChange?.invoke()
            }
            if (hasCustomTaskbar) {
                addResRow(container, R.drawable.ic_back, getString(R.string.taskbar_reset)) {
                    dismiss()
                    onTaskbarReset?.invoke()
                }
            }
        }

        if (sourceArg == Source.START_PINNED) {
            val pinnedList = PinnedPrefs.getPinned(ctx).orEmpty()
            val idx = pinnedList.indexOf(packageNameArg)
            if (idx > 0) {
                addResRow(container, R.drawable.ic_arrow_left, getString(R.string.move_left)) {
                    PinnedPrefs.movePin(ctx, packageNameArg, -1)
                    onChanged?.invoke()
                    dismiss()
                }
            }
            if (idx >= 0 && idx < pinnedList.size - 1) {
                addResRow(container, R.drawable.ic_arrow_right, getString(R.string.move_right)) {
                    PinnedPrefs.movePin(ctx, packageNameArg, 1)
                    onChanged?.invoke()
                    dismiss()
                }
            }
        }

        if (sourceArg == Source.HOME_SHORTCUT) {
            val homeList = HomeShortcutsPrefs.getShortcuts(ctx)
            val idx = homeList.indexOf(packageNameArg)
            if (idx > 0) {
                addResRow(container, R.drawable.ic_arrow_left, getString(R.string.move_left)) {
                    HomeShortcutsPrefs.moveShortcut(ctx, packageNameArg, -1)
                    onChanged?.invoke()
                    dismiss()
                }
            }
            if (idx >= 0 && idx < homeList.size - 1) {
                addResRow(container, R.drawable.ic_arrow_right, getString(R.string.move_right)) {
                    HomeShortcutsPrefs.moveShortcut(ctx, packageNameArg, 1)
                    onChanged?.invoke()
                    dismiss()
                }
            }
        }

        val isPinned = PinnedPrefs.isPinned(ctx, packageNameArg)
        addResRow(
            container,
            R.drawable.ic_pin,
            getString(if (isPinned) R.string.unpin_app else R.string.pin_app)
        ) {
            if (isPinned) {
                PinnedPrefs.removePin(ctx, packageNameArg)
                Toast.makeText(ctx, getString(R.string.app_unpinned, labelArg), Toast.LENGTH_SHORT).show()
            } else {
                PinnedPrefs.addPin(ctx, packageNameArg)
                Toast.makeText(ctx, getString(R.string.app_pinned, labelArg), Toast.LENGTH_SHORT).show()
            }
            onChanged?.invoke()
            dismiss()
        }

        val onHome = HomeShortcutsPrefs.contains(ctx, packageNameArg)
        addResRow(
            container,
            R.drawable.ic_home_add,
            getString(if (onHome) R.string.remove_from_home else R.string.add_to_home)
        ) {
            if (onHome) {
                HomeShortcutsPrefs.removeShortcut(ctx, packageNameArg)
                Toast.makeText(
                    ctx,
                    getString(R.string.home_shortcut_removed, labelArg),
                    Toast.LENGTH_SHORT
                ).show()
            } else {
                when (HomeShortcutsPrefs.addShortcut(ctx, packageNameArg)) {
                    HomeShortcutsPrefs.AddResult.ADDED -> Toast.makeText(
                        ctx,
                        getString(R.string.home_shortcut_added, labelArg),
                        Toast.LENGTH_SHORT
                    ).show()
                    HomeShortcutsPrefs.AddResult.ALREADY_EXISTS -> Toast.makeText(
                        ctx,
                        getString(R.string.home_shortcut_exists, labelArg),
                        Toast.LENGTH_SHORT
                    ).show()
                    HomeShortcutsPrefs.AddResult.FULL -> Toast.makeText(
                        ctx,
                        R.string.home_shortcut_full,
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
            onChanged?.invoke()
            dismiss()
        }

        if (sourceArg == Source.START_SUGGESTED) {
            addResRow(container, R.drawable.ic_close, getString(R.string.remove_from_recent)) {
                RecentAppsPrefs.removeRecent(ctx, packageNameArg)
                Toast.makeText(
                    ctx,
                    getString(R.string.recent_removed, labelArg),
                    Toast.LENGTH_SHORT
                ).show()
                onChanged?.invoke()
                dismiss()
            }
        }

        if (sourceArg == Source.DRAWER && packageNameArg != ctx.packageName) {
            addResRow(container, R.drawable.ic_eye, getString(R.string.hide_app)) {
                HiddenAppsPrefs.hide(ctx, packageNameArg)
                Toast.makeText(
                    ctx,
                    getString(R.string.app_hidden, labelArg),
                    Toast.LENGTH_SHORT
                ).show()
                onChanged?.invoke()
                dismiss()
            }
        }

        addResRow(container, R.drawable.ic_info, getString(R.string.app_info)) {
            openAppInfo(ctx, packageNameArg)
            dismiss()
        }

        if (isUninstallable(ctx, packageNameArg)) {
            addResRow(
                container,
                R.drawable.ic_trash,
                getString(R.string.uninstall_app),
                isDanger = true
            ) {
                dismiss()
                confirmUninstall(ctx, packageNameArg, labelArg)
            }
        }
    }

    private fun addResRow(
        parent: LinearLayout,
        iconRes: Int,
        label: String,
        isDanger: Boolean = false,
        onClick: () -> Unit
    ) {
        addRow(parent, ContextCompat.getDrawable(requireContext(), iconRes), label, isDanger, onClick)
    }

    private fun addRow(
        parent: LinearLayout,
        icon: Drawable?,
        label: String,
        isDanger: Boolean = false,
        onClick: () -> Unit
    ) {
        val row = layoutInflater.inflate(R.layout.item_context_row, parent, false)
        val iv = row.findViewById<ImageView>(R.id.ctx_row_icon)
        val tv = row.findViewById<TextView>(R.id.ctx_row_label)
        iv.setImageDrawable(icon)
        tv.text = label
        if (isDanger) {
            tv.setTextColor(ContextCompat.getColor(requireContext(), R.color.danger_red))
        }
        row.setOnClickListener { onClick() }
        parent.addView(row)
    }

    companion object {
        private const val ARG_PKG = "pkg"
        private const val ARG_LABEL = "label"
        private const val ARG_SOURCE = "source"
        private const val ARG_CUSTOM_TASKBAR = "custom_taskbar"

        fun newInstance(
            packageName: String,
            label: String,
            source: Source,
            hasCustomTaskbar: Boolean = false
        ): AppContextSheet = AppContextSheet().apply {
            arguments = Bundle().apply {
                putString(ARG_PKG, packageName)
                putString(ARG_LABEL, label)
                putString(ARG_SOURCE, source.name)
                putBoolean(ARG_CUSTOM_TASKBAR, hasCustomTaskbar)
            }
        }
    }
}
