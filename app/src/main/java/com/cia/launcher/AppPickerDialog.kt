package com.cia.launcher

import android.app.Dialog
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.EditText
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.DialogFragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Fast searchable app picker used to customize taskbar slots, pinned apps,
 * and home screen shortcuts. Returns both packageName and label to avoid
 * any main-thread PackageManager lookup by the caller.
 */
class AppPickerDialog : DialogFragment() {

    var onAppPicked: ((packageName: String, label: String) -> Unit)? = null

    private lateinit var adapter: PickerAdapter
    private var allApps: List<AppEntry> = emptyList()

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val view = LayoutInflater.from(requireContext())
            .inflate(R.layout.dialog_app_picker, null)
        val list = view.findViewById<RecyclerView>(R.id.picker_list)
        val search = view.findViewById<EditText>(R.id.picker_search)

        adapter = PickerAdapter(lifecycleScope) { entry ->
            onAppPicked?.invoke(entry.packageName, entry.label)
            dismiss()
        }
        list.layoutManager = LinearLayoutManager(requireContext())
        list.setHasFixedSize(true)
        list.setItemViewCacheSize(16)
        list.adapter = adapter

        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                filter(s?.toString().orEmpty())
            }
        })

        val hidden = HiddenAppsPrefs.getHidden(requireContext())
        // Instant paint if snapshot is already cached.
        AppRepository.peekCachedEntries(hidden)?.let { cached ->
            allApps = cached
            adapter.submit(cached)
        }
        lifecycleScope.launch {
            val apps = withContext(Dispatchers.IO) {
                AppRepository.loadAllFast(requireContext().packageManager, hidden)
            }
            allApps = apps
            filter(search.text?.toString().orEmpty())
        }

        return AlertDialog.Builder(requireContext(), R.style.Theme_CiaLauncher_Dialog)
            .setView(view)
            .create()
    }

    private fun filter(query: String) {
        val q = query.trim().lowercase()
        adapter.submit(
            if (q.isEmpty()) allApps
            else allApps.filter { it.lowerLabel.contains(q) }
        )
    }

    private class PickerAdapter(
        private val iconScope: CoroutineScope,
        private val onClick: (AppEntry) -> Unit
    ) : RecyclerView.Adapter<DrawerAdapter.AppHolder>() {

        private var items: List<AppEntry> = emptyList()

        fun submit(newItems: List<AppEntry>) {
            if (items.size == newItems.size && items === newItems) return
            val old = items
            val diff = DiffUtil.calculateDiff(object : DiffUtil.Callback() {
                override fun getOldListSize(): Int = old.size
                override fun getNewListSize(): Int = newItems.size
                override fun areItemsTheSame(o: Int, n: Int): Boolean =
                    old[o].packageName == newItems[n].packageName
                override fun areContentsTheSame(o: Int, n: Int): Boolean =
                    old[o].label == newItems[n].label
            })
            items = newItems
            diff.dispatchUpdatesTo(this)
        }

        override fun onCreateViewHolder(
            parent: ViewGroup,
            viewType: Int
        ): DrawerAdapter.AppHolder {
            val v = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_drawer_row, parent, false)
            return DrawerAdapter.AppHolder(v)
        }

        override fun onBindViewHolder(holder: DrawerAdapter.AppHolder, position: Int) {
            holder.bind(items[position], false, onClick, iconScope = iconScope)
        }

        override fun getItemCount(): Int = items.size
    }
}
