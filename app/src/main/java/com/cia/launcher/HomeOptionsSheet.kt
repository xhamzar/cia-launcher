package com.cia.launcher

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.bottomsheet.BottomSheetDialogFragment

/**
 * Windows 11 dark sheet shown on long-pressing empty home screen space.
 */
class HomeOptionsSheet : BottomSheetDialogFragment() {

    var onAddShortcut: (() -> Unit)? = null
    var onChangeWallpaper: (() -> Unit)? = null
    var onResetWallpaper: (() -> Unit)? = null
    var onOpenSettings: (() -> Unit)? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View = inflater.inflate(R.layout.sheet_home_options, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val baseBottomPad = (24 * resources.displayMetrics.density).toInt()
        ViewCompat.setOnApplyWindowInsetsListener(view) { v, insets ->
            val nav = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            v.setPadding(v.paddingLeft, v.paddingTop, v.paddingRight, baseBottomPad + nav)
            insets
        }

        val hasCustomWallpaper = WallpaperPrefs.getWallpaperUri(requireContext()) != null
        val resetRow = view.findViewById<View>(R.id.opt_reset_wallpaper)
        resetRow.visibility = if (hasCustomWallpaper) View.VISIBLE else View.GONE

        view.findViewById<View>(R.id.opt_add_shortcut).setOnClickListener {
            dismiss()
            onAddShortcut?.invoke()
        }
        view.findViewById<View>(R.id.opt_change_wallpaper).setOnClickListener {
            dismiss()
            onChangeWallpaper?.invoke()
        }
        resetRow.setOnClickListener {
            dismiss()
            onResetWallpaper?.invoke()
        }
        view.findViewById<View>(R.id.opt_launcher_settings).setOnClickListener {
            dismiss()
            onOpenSettings?.invoke()
        }
    }
}
