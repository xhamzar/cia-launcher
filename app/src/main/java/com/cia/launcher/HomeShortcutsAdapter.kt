package com.cia.launcher

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

class HomeShortcutsAdapter(
    private val onClick: (PinnedApp) -> Unit,
    private val onLongClick: (PinnedApp) -> Unit
) : RecyclerView.Adapter<HomeShortcutsAdapter.Holder>() {

    private val data = mutableListOf<PinnedApp>()

    fun submitList(items: List<PinnedApp>) {
        data.clear()
        data.addAll(items)
        notifyDataSetChanged()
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
