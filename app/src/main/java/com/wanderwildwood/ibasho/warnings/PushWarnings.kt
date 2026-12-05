package com.wanderwildwood.ibasho.warnings

import android.content.Context
import com.wanderwildwood.ibasho.ui.common.EInkAlertDialogBuilder
import com.wanderwildwood.ibasho.R
import com.wanderwildwood.ibasho.data.SettingsRepository
import com.wanderwildwood.ibasho.push.PushChoice
import com.wanderwildwood.ibasho.ui.settings.FMDServerActivity
import com.wanderwildwood.ibasho.utils.Notifications


fun shouldWarnUnifiedPushRequired(context: Context): Boolean {
    val settings = SettingsRepository.getInstance(context)
    if (!settings.serverAccountExists()) {
        return false
    }

    return !PushChoice.isSetUp(context)
}

fun notifyWarnUnifiedPushRequired(context: Context) {
    val title = context.getString(R.string.missing_push_title)
    val text = context.getString(R.string.missing_push_description)

    Notifications.notify(
        context,
        title,
        text,
        Notifications.CHANNEL_SERVER,
        Notifications.ID_SERVER_PUSH_MISSING,
        cls = FMDServerActivity::class.java,
    )
}

/**
 * Push is not set up. Plain words and no link out: upstream's push help is about separate push
 * apps, and Whereabouts has its own connection (hunt 7). "Set up push" opens the Server screen.
 */
fun showDialogMissingUnifiedPush(context: Context, onRegisterClicked: (() -> Unit)?) {
    val builder = EInkAlertDialogBuilder(context)
        .setTitle(R.string.missing_push_title)
        .setMessage(R.string.missing_push_description)
        .setNegativeButton(android.R.string.cancel, { dialog, _ -> dialog.dismiss() })
        .setCancelable(false)

    if (onRegisterClicked != null) {
        builder.setPositiveButton(
            R.string.missing_push_set_up,
            { dialog, _ -> onRegisterClicked() })
    }

    builder.show()
}
