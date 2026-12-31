package com.wanderwildwood.ibasho.ui.home

import android.view.View
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import com.wanderwildwood.ibasho.R
import com.wanderwildwood.ibasho.commands.Command


class CommandListViewHolder(
    itemView: View,
    private val onOpen: (Command) -> Unit,
) : RecyclerView.ViewHolder(itemView) {

    fun bind(item: Command) {
        val context = itemView.context

        itemView.findViewById<TextView>(R.id.name).text = item.keyword
        itemView.findViewById<TextView>(R.id.description_short).text =
            context.getString(item.shortDescription)

        // Only what the command cannot run without; the optional ones wait in the dialog.
        itemView.findViewById<View>(R.id.needs_permission).isVisible =
            item.missingRequiredPermissions().isNotEmpty()

        itemView.findViewById<View>(R.id.command_row).setOnClickListener { onOpen(item) }
    }
}
