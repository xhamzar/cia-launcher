package com.cia.launcher

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView

class PinnedAdapter(
    items: List<PinnedApp>,
    private val onClick: (PinnedApp) -> Unit,
    private val onLongClick: (PinnedApp) -> Unit = {}
) : RecyclerView.Adapter<PinnedAdapter.Holder>() {

    private val data = items.toMutableList()

    fun submitList(newItems: List<PinnedApp>) {
        if (data.size == newItems.size &&
            data.indices.all {
                data[it].packageName == newItems[it].packageName &&
                    data[it].label == newItems[it].label
            }
        ) {
            return
        }
        val diff = DiffUtil.calculateDiff(object : DiffUtil.Callback() {
            override fun getOldListSize(): Int = data.size
            override fun getNewListSize(): Int = newItems.size
            override fun areItemsTheSame(oldPos: Int, newPos: Int): Boolean =
                data[oldPos].packageName == newItems[newPos].packageName
            override fun areContentsTheSame(oldPos: Int, newPos: Int): Boolean =
                data[oldPos].label == newItems[newPos].label &&
                    data[oldPos].icon === newItems[newPos].icon
        })
        data.clear()
        data.addAll(newItems)
        diff.dispatchUpdatesTo(this)
    }

    class Holder(v: View) : RecyclerView.ViewHolder(v) {
        val icon: ImageView = v.findViewById(R.id.pinned_icon)
        val label: TextView = v.findViewById(R.id.pinned_label)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val v = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_pinned_app, parent, false)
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
