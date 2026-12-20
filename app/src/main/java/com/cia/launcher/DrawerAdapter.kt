package com.cia.launcher

import android.content.pm.PackageManager
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed class DrawerItem {
    data class Section(val letter: Char) : DrawerItem()
    data class App(val entry: AppEntry, val showSubtitle: Boolean = false) : DrawerItem()
    data class Suggestion(val text: String, val sub: String, val query: String) : DrawerItem()
}

class DrawerAdapter(
    private val onAppClick: (AppEntry) -> Unit,
    private val onAppLongClick: (AppEntry) -> Unit = {},
    private val onSuggestionClick: (String) -> Unit,
    private val iconScope: CoroutineScope? = null
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    private var items: List<DrawerItem> = emptyList()
    var isGridMode: Boolean = false

    fun submit(newItems: List<DrawerItem>) {
        if (items.size == newItems.size && items == newItems) return
        val oldList = items
        val diff = DiffUtil.calculateDiff(object : DiffUtil.Callback() {
            override fun getOldListSize(): Int = oldList.size
            override fun getNewListSize(): Int = newItems.size
            override fun areItemsTheSame(oldPos: Int, newPos: Int): Boolean {
                val a = oldList[oldPos]
                val b = newItems[newPos]
                return when {
                    a is DrawerItem.Section && b is DrawerItem.Section -> a.letter == b.letter
                    a is DrawerItem.App && b is DrawerItem.App ->
                        a.entry.packageName == b.entry.packageName
                    a is DrawerItem.Suggestion && b is DrawerItem.Suggestion ->
                        a.query == b.query && a.text == b.text
                    else -> false
                }
            }
            override fun areContentsTheSame(oldPos: Int, newPos: Int): Boolean {
                val a = oldList[oldPos]
                val b = newItems[newPos]
                return when {
                    a is DrawerItem.Section && b is DrawerItem.Section -> a.letter == b.letter
                    a is DrawerItem.App && b is DrawerItem.App ->
                        a.showSubtitle == b.showSubtitle &&
                            a.entry.label == b.entry.label &&
                            a.entry.packageName == b.entry.packageName
                    a is DrawerItem.Suggestion && b is DrawerItem.Suggestion -> a == b
                    else -> false
                }
            }
        })
        items = newItems
        diff.dispatchUpdatesTo(this)
    }

    fun sectionPositionFor(letter: Char): Int? {
        items.forEachIndexed { i, it ->
            if (it is DrawerItem.Section && it.letter == letter) return i
        }
        return null
    }

    override fun getItemViewType(position: Int): Int = when (items[position]) {
        is DrawerItem.Section -> TYPE_SECTION
        is DrawerItem.App -> if (isGridMode) TYPE_APP_GRID else TYPE_APP_LIST
        is DrawerItem.Suggestion -> TYPE_SUGGESTION
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inf = LayoutInflater.from(parent.context)
        return when (viewType) {
            TYPE_SECTION -> SectionHolder(inf.inflate(R.layout.item_drawer_section, parent, false))
            TYPE_SUGGESTION -> SuggestionHolder(inf.inflate(R.layout.item_drawer_row, parent, false))
            TYPE_APP_GRID -> GridAppHolder(inf.inflate(R.layout.item_drawer_grid, parent, false))
            else -> AppHolder(inf.inflate(R.layout.item_drawer_row, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val it = items[position]) {
            is DrawerItem.Section -> (holder as SectionHolder).bind(it.letter)
            is DrawerItem.App -> when (holder) {
                is GridAppHolder -> holder.bind(it.entry, onAppClick, onAppLongClick, iconScope)
                is AppHolder -> holder.bind(
                    it.entry, it.showSubtitle, onAppClick, onAppLongClick, iconScope
                )
            }
            is DrawerItem.Suggestion ->
                (holder as SuggestionHolder).bind(it, onSuggestionClick)
        }
    }

    override fun getItemCount(): Int = items.size

    class SectionHolder(v: View) : RecyclerView.ViewHolder(v) {
        private val letter: TextView = v.findViewById(R.id.section_letter)
        fun bind(c: Char) {
            letter.text = c.toString()
        }
    }

    class AppHolder(v: View) : RecyclerView.ViewHolder(v) {
        private val icon: ImageView = v.findViewById(R.id.app_icon)
        private val name: TextView = v.findViewById(R.id.app_name)
        private val subtitle: TextView = v.findViewById(R.id.app_subtitle)
        fun bind(
            entry: AppEntry,
            showSubtitle: Boolean,
            onClick: (AppEntry) -> Unit,
            onLongClick: (AppEntry) -> Unit = {},
            iconScope: CoroutineScope? = null
        ) {
            bindAppIcon(icon, entry, iconScope)
            name.text = entry.label
            subtitle.visibility = if (showSubtitle) View.VISIBLE else View.GONE
            itemView.setOnClickListener { onClick(entry) }
            itemView.setOnLongClickListener {
                onLongClick(entry)
                true
            }
        }
    }

    class GridAppHolder(v: View) : RecyclerView.ViewHolder(v) {
        private val icon: ImageView = v.findViewById(R.id.app_icon)
        private val name: TextView = v.findViewById(R.id.app_name)
        fun bind(
            entry: AppEntry,
            onClick: (AppEntry) -> Unit,
            onLongClick: (AppEntry) -> Unit = {},
            iconScope: CoroutineScope? = null
        ) {
            bindAppIcon(icon, entry, iconScope)
            icon.contentDescription = entry.label
            name.text = entry.label
            itemView.setOnClickListener { onClick(entry) }
            itemView.setOnLongClickListener {
                onLongClick(entry)
                true
            }
        }
    }

    class SuggestionHolder(v: View) : RecyclerView.ViewHolder(v) {
        private val icon: ImageView = v.findViewById(R.id.app_icon)
        private val name: TextView = v.findViewById(R.id.app_name)
        private val subtitle: TextView = v.findViewById(R.id.app_subtitle)
        fun bind(s: DrawerItem.Suggestion, onClick: (String) -> Unit) {
            icon.tag = null
            icon.setImageResource(R.drawable.ic_search)
            name.text = s.text
            subtitle.text = s.sub
            subtitle.visibility = View.VISIBLE
            itemView.setOnClickListener { onClick(s.query) }
        }
    }

    companion object {
        const val TYPE_SECTION = 0
        const val TYPE_APP_LIST = 1
        const val TYPE_SUGGESTION = 2
        const val TYPE_APP_GRID = 3

        /** Instant cache-hit icon bind, falling back to non-blocking background decode with tag guard. */
        fun bindAppIcon(iconView: ImageView, entry: AppEntry, scope: CoroutineScope?) {
            val pkg = entry.packageName
            iconView.tag = pkg
            val immediate = entry.icon ?: AppRepository.getCachedIcon(pkg)
            if (immediate != null) {
                iconView.setImageDrawable(immediate)
                return
            }
            iconView.setImageResource(R.drawable.ic_app_generic)
            val s = scope ?: return
            val pm: PackageManager = iconView.context.packageManager
            s.launch {
                val loaded = withContext(Dispatchers.IO) {
                    AppRepository.loadIcon(pm, pkg)
                }
                if (loaded != null && iconView.tag == pkg) {
                    iconView.setImageDrawable(loaded)
                }
            }
        }
    }
}
