package com.wanderwildwood.ibasho.ui.home

import android.app.Dialog
import android.os.Bundle
import android.view.LayoutInflater
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.os.bundleOf
import androidx.core.view.children
import androidx.core.view.isVisible
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.FragmentManager
import com.wanderwildwood.ibasho.R
import com.wanderwildwood.ibasho.commands.availableCommands
import com.wanderwildwood.ibasho.ui.common.EInkAlertDialogBuilder
import com.wanderwildwood.ibasho.ui.setupPermissionsList


/**
 * One command in full: how to write it, what it does, and the permissions it asks for, each
 * with its way to allow it. A fragment, so it is still there after a rotation or after the
 * process was ended while the phone's own permission page was in front.
 */
class CommandDialogFragment : DialogFragment() {

    private val permissionLists = mutableListOf<LinearLayout>()

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val builder = EInkAlertDialogBuilder(requireContext())
        val keyword = requireArguments().getString(ARG_KEYWORD)
        val command = availableCommands(requireContext()).firstOrNull { it.keyword == keyword }
        if (command == null) {
            // No longer offered since it was opened.
            dismissAllowingStateLoss()
            return builder.create()
        }

        val activity = requireActivity() as AppCompatActivity
        val view = LayoutInflater.from(builder.context).inflate(R.layout.dialog_command, null)

        view.findViewById<TextView>(R.id.usage).text = command.usage
        view.findViewById<TextView>(R.id.description_short).setText(command.shortDescription)

        val long = view.findViewById<TextView>(R.id.description_long)
        val longDescription = command.longDescription
        long.isVisible = longDescription != null
        if (longDescription != null) long.setText(longDescription)

        val required = view.findViewById<LinearLayout>(R.id.permissions_required_list)
        setupPermissionsList(
            activity,
            view.findViewById(R.id.permissions_required_title),
            required,
            command.requiredPermissions,
        )
        val optional = view.findViewById<LinearLayout>(R.id.permissions_optional_list)
        setupPermissionsList(
            activity,
            view.findViewById(R.id.permissions_optional_title),
            optional,
            command.optionalPermissions,
        )
        permissionLists.clear()
        permissionLists.add(required)
        permissionLists.add(optional)

        return builder
            .setTitle(command.keyword)
            .setIcon(command.icon)
            .setView(view)
            .setPositiveButton(R.string.about_close, null)
            .create()
    }

    override fun onDestroy() {
        // Each permission line watches the activity to redraw itself; stop that with the dialog.
        permissionLists.flatMap { it.children.toList() }
            .filterIsInstance<PermissionView>()
            .forEach { requireActivity().lifecycle.removeObserver(it) }
        permissionLists.clear()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "CommandDialogFragment"
        private const val ARG_KEYWORD = "keyword"

        fun show(manager: FragmentManager, keyword: String) {
            // A second press before the first dialog is up must not stack another.
            if (manager.isStateSaved || manager.findFragmentByTag(TAG) != null) return
            CommandDialogFragment()
                .apply { arguments = bundleOf(ARG_KEYWORD to keyword) }
                .showNow(manager, TAG)
        }
    }
}
