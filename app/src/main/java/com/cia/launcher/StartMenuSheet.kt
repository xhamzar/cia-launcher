package com.cia.launcher

import android.content.Intent
import android.os.Bundle
import android.view.GestureDetector
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.NestedScrollView
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

class StartMenuSheet : BottomSheetDialogFragment() {

    private lateinit var pinnedGrid: RecyclerView
    private lateinit var pinnedLayoutManager: GridLayoutManager
    private lateinit var pinnedAdapter: PinnedAdapter
    private lateinit var pinnedEmpty: TextView
    private lateinit var suggestedList: LinearLayout
    private lateinit var suggestedEmpty: TextView
    private lateinit var footerHiddenBtn: ImageButton
    private lateinit var footerStatusText: TextView

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View = inflater.inflate(R.layout.sheet_start_menu, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val ctx = requireContext()
        val footer = view.findViewById<View>(R.id.start_footer)
        val baseFooterBottom = (14 * resources.displayMetrics.density).toInt()
        ViewCompat.setOnApplyWindowInsetsListener(footer) { v, insets ->
            val nav = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            v.setPadding(v.paddingLeft, v.paddingTop, v.paddingRight, baseFooterBottom + nav)
            insets
        }

        pinnedGrid = view.findViewById(R.id.pinned_grid)
        pinnedEmpty = view.findViewById(R.id.pinned_empty)
        pinnedLayoutManager = GridLayoutManager(ctx, LauncherPrefs.getPinnedColumns(ctx))
        pinnedGrid.layoutManager = pinnedLayoutManager
        pinnedAdapter = PinnedAdapter(
            emptyList(),
            onClick = { app -> launchApp(app) },
            onLongClick = { app -> showContextMenu(app, AppContextSheet.Source.START_PINNED) }
        )
        pinnedGrid.adapter = pinnedAdapter

        view.findViewById<View>(R.id.btn_add_pin).setOnClickListener {
            showPinPicker()
        }
        view.findViewById<View>(R.id.btn_all_pinned).setOnClickListener {
            openDrawer(focusSearch = false)
        }
        view.findViewById<View>(R.id.search_fake).setOnClickListener {
            openDrawer(focusSearch = true)
        }
        view.findViewById<View>(R.id.btn_more_suggested).setOnClickListener {
            openDrawer(focusSearch = false)
        }

        suggestedList = view.findViewById(R.id.suggested_list)
        suggestedEmpty = view.findViewById(R.id.suggested_empty)
        footerHiddenBtn = view.findViewById(R.id.footer_btn_hidden)
        footerStatusText = view.findViewById(R.id.footer_default_status)

        footerHiddenBtn.setOnClickListener {
            val dialog = HiddenAppsDialog()
            dialog.onChanged = { loadContent() }
            dialog.show(childFragmentManager, "hidden_apps")
        }
        view.findViewById<View>(R.id.footer_btn_drawer).setOnClickListener {
            openDrawer(focusSearch = false)
        }
        val openSettings = View.OnClickListener {
            startActivity(Intent(ctx, LauncherSettingsActivity::class.java))
            dismiss()
        }
        view.findViewById<View>(R.id.footer_btn_settings).setOnClickListener(openSettings)
        view.findViewById<View>(R.id.footer_profile_btn).setOnClickListener(openSettings)

        setupSwipeUpToDrawer(view)
        loadContent()
    }

    override fun onResume() {
        super.onResume()
        loadContent()
    }

    private fun loadContent() {
        view ?: return
        val ctx = requireContext()
        val desiredCols = LauncherPrefs.getPinnedColumns(ctx)
        if (pinnedLayoutManager.spanCount != desiredCols) {
            pinnedLayoutManager.spanCount = desiredCols
        }

        footerHiddenBtn.visibility =
            if (HiddenAppsPrefs.getHidden(ctx).isEmpty()) View.GONE else View.VISIBLE

        val isDefault = SystemActionsHelper.isDefaultLauncher(ctx)
        footerStatusText.setText(
            if (isDefault) R.string.status_default_short else R.string.status_non_default_short
        )
        footerStatusText.setTextColor(
            ContextCompat.getColor(
                ctx,
                if (isDefault) R.color.accent_blue else R.color.text_gray
            )
        )

        viewLifecycleOwner.lifecycleScope.launch {
            val pm = ctx.packageManager
            val hidden = HiddenAppsPrefs.getHidden(ctx)

            var pinnedPkgs = PinnedPrefs.getPinned(ctx)
            if (pinnedPkgs == null) {
                pinnedPkgs = withContext(Dispatchers.IO) {
                    AppRepository.defaultPinnedPkgs(pm)
                }
                PinnedPrefs.setPinned(ctx, pinnedPkgs)
            }

            val pinned = withContext(Dispatchers.IO) {
                AppRepository.pinnedApps(pm, pinnedPkgs, hidden)
            }
            if (!isAdded) return@launch
            pinnedAdapter.submitList(pinned)
            pinnedEmpty.visibility = if (pinned.isEmpty()) View.VISIBLE else View.GONE

            val recent = withContext(Dispatchers.IO) {
                AppRepository.recentApps(ctx, pm, hidden)
            }
            if (!isAdded) return@launch
            suggestedList.removeAllViews()
            if (recent.isEmpty()) {
                suggestedEmpty.visibility = View.VISIBLE
            } else {
                suggestedEmpty.visibility = View.GONE
                for (s in recent) {
                    addSuggested(suggestedList, s.name, s.time, s.app)
                }
            }
        }
    }

    private fun showPinPicker() {
        val dialog = AppPickerDialog()
        dialog.onAppPicked = { pkg ->
            val ctx = requireContext()
            val label = AppRepository.resolveCustom(ctx.packageManager, pkg)?.label ?: pkg
            if (PinnedPrefs.isPinned(ctx, pkg)) {
                Toast.makeText(ctx, getString(R.string.app_pinned, label), Toast.LENGTH_SHORT).show()
            } else {
                PinnedPrefs.addPin(ctx, pkg)
                Toast.makeText(ctx, getString(R.string.app_pinned, label), Toast.LENGTH_SHORT).show()
                loadContent()
            }
        }
        dialog.show(childFragmentManager, "pin_picker")
    }

    private fun showContextMenu(app: PinnedApp, source: AppContextSheet.Source) {
        val pkg = app.packageName ?: return
        val sheet = AppContextSheet.newInstance(
            packageName = pkg,
            label = app.label,
            source = source
        )
        sheet.onChanged = { loadContent() }
        sheet.onLaunchTriggered = { dismiss() }
        sheet.show(childFragmentManager, "app_context")
    }

    private fun openDrawer(focusSearch: Boolean) {
        val intent = Intent(requireContext(), AppDrawerActivity::class.java)
        intent.putExtra(AppDrawerActivity.EXTRA_FOCUS_SEARCH, focusSearch)
        startActivity(intent)
        requireActivity().overridePendingTransition(R.anim.slide_in_up, R.anim.stay)
        dismiss()
    }

    private fun setupSwipeUpToDrawer(root: View) {
        val scrollView = root.findViewById<NestedScrollView>(R.id.start_scroll) ?: return
        val vc = ViewConfiguration.get(requireContext())
        val density = resources.displayMetrics.density
        val minDistance = 95 * density
        val minVelocity = vc.scaledMinimumFlingVelocity * 3
        val detector = GestureDetector(
            requireContext(),
            object : GestureDetector.SimpleOnGestureListener() {
                override fun onFling(
                    e1: MotionEvent?,
                    e2: MotionEvent,
                    velocityX: Float,
                    velocityY: Float
                ): Boolean {
                    val start = e1 ?: return false
                    val dy = e2.y - start.y
                    val dx = e2.x - start.x
                    if (dy < -minDistance && abs(dy) > abs(dx) &&
                        velocityY < -minVelocity && !scrollView.canScrollVertically(1)
                    ) {
                        openDrawer(focusSearch = false)
                        return true
                    }
                    return false
                }
            }
        )
        val touchListener = View.OnTouchListener { _, event ->
            detector.onTouchEvent(event)
            false
        }
        scrollView.setOnTouchListener(touchListener)
        root.findViewById<View>(R.id.pinned_grid)?.setOnTouchListener(touchListener)
    }

    private fun addSuggested(
        parent: LinearLayout,
        name: String,
        time: String,
        app: PinnedApp
    ) {
        val ctx = requireContext()
        val row = layoutInflater.inflate(R.layout.item_suggested, parent, false)
        row.findViewById<TextView>(R.id.suggested_name).text = name
        row.findViewById<TextView>(R.id.suggested_time).text = time
        row.findViewById<ImageView>(R.id.suggested_icon).setImageDrawable(app.icon)

        val pinBtn = row.findViewById<ImageButton>(R.id.suggested_pin_btn)
        val pkg = app.packageName
        val updatePinTint = {
            val pinned = pkg != null && PinnedPrefs.isPinned(ctx, pkg)
            pinBtn.setColorFilter(
                ContextCompat.getColor(
                    ctx,
                    if (pinned) R.color.accent_blue else R.color.text_gray
                )
            )
            pinBtn.contentDescription = getString(if (pinned) R.string.unpin_app else R.string.pin_app)
        }
        updatePinTint()

        pinBtn.setOnClickListener {
            if (pkg == null) return@setOnClickListener
            if (PinnedPrefs.isPinned(ctx, pkg)) {
                PinnedPrefs.removePin(ctx, pkg)
                Toast.makeText(ctx, getString(R.string.app_unpinned, app.label), Toast.LENGTH_SHORT).show()
            } else {
                PinnedPrefs.addPin(ctx, pkg)
                Toast.makeText(ctx, getString(R.string.app_pinned, app.label), Toast.LENGTH_SHORT).show()
            }
            loadContent()
        }

        row.setOnClickListener { launchApp(app) }
        row.setOnLongClickListener {
            showContextMenu(app, AppContextSheet.Source.START_SUGGESTED)
            true
        }
        parent.addView(row)
    }

    private fun launchApp(app: PinnedApp) {
        if (launchAppSafely(requireContext(), app.launchIntent, app.packageName)) {
            dismiss()
        }
    }

    override fun onStart() {
        super.onStart()
        dialog?.window?.setDimAmount(0.55f)
        dialog?.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)?.let {
            it.layoutParams.height = (resources.displayMetrics.heightPixels * 0.88).toInt()
            it.requestLayout()
            BottomSheetBehavior.from(it).apply {
                state = BottomSheetBehavior.STATE_EXPANDED
                skipCollapsed = true
            }
        }
    }
}
