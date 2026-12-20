package com.cia.launcher

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView

class HomeShortcutsAdapter(
    private val onClick: (PinnedApp) -> Unit,
    private val onLongClick: (PinnedApp) -> Unit
) : RecyclerView.Adapter<HomeShortcutsAdapter.Holder>() {

    private val data = mutableListOf<PinnedApp>()

    fun submitList(items: List<PinnedApp>) {
        if (data.size == items.size &&
            data.indices.all {
                data[it].packageName == items[it].packageName &&
                    data[it].label == items[it].label &&
                    data[it].icon === items[it].icon
            }
        ) {
            return
        }
        val diff = DiffUtil.calculateDiff(object : DiffUtil.Callback() {
            override fun getOldListSize(): Int = data.size
            override fun getNewListSize(): Int = items.size
            override fun areItemsTheSame(oldPos: Int, newPos: Int): Boolean =
                data[oldPos].packageName == items[newPos].packageName
            override fun areContentsTheSame(oldPos: Int, newPos: Int): Boolean =
                data[oldPos].label == items[newPos].label &&
                    data[oldPos].icon === items[newPos].icon
        })
        data.clear()
        data.addAll(items)
        diff.dispatchUpdatesTo(this)
    }

    class Holder(v: View) : RecyclerView.ViewHolder(v) {
        val icon: ImageView = v.findViewById(R.id.home_shortcut_icon)
        val label: TextView = v.findViewById(R.id.home_shortcut_label)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val v = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_home_shortcut, parent, false)
        return Holder(v)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val app = data[position]
        holder.icon.setImageDrawable(app.icon)
        holder.icon.contentDescription = app.label
        holder.label.text = app.label
        holder.itemView.setOnClickListener { onClick(app) }
        holder.itemView.setOnLongClickListener {
            onLongClick(app)
            true
        }
    }

    override fun getItemCount(): Int = data.size
}
