package com.wanderwildwood.ibasho.ui.home

import android.os.Bundle
import com.wanderwildwood.ibasho.ui.paging.turnsAPageOnSwipe
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.wanderwildwood.ibasho.R
import com.wanderwildwood.ibasho.commands.availableCommands
import com.wanderwildwood.ibasho.ui.TaggedFragment


class CommandListFragment : TaggedFragment() {

    override fun getStaticTag() = "CommandListFragment"

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        return inflater.inflate(R.layout.fragment_command_list, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        // On the activity's manager: the activity puts a fresh list in after a rotation, and the
        // dialog must not go with the old one.
        val commandListAdapter = CommandListAdapter { command ->
            CommandDialogFragment.show(parentFragmentManager, command.keyword)
        }
        val recyclerView = view.findViewById<RecyclerView>(R.id.recycler_commands)
        recyclerView.turnsAPageOnSwipe()
        recyclerView.adapter = commandListAdapter

        commandListAdapter.submitList(availableCommands(view.context))
    }

    override fun onResume() {
        super.onResume()
        // Back from a permission page: the rows' warnings are read again.
        view?.findViewById<RecyclerView>(R.id.recycler_commands)?.adapter?.notifyDataSetChanged()
    }
}
