package com.wanderwildwood.ibasho.permissions

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.provider.Settings
import android.content.Context
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.os.Build
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import com.wanderwildwood.ibasho.R


class PostNotificationsPermission : Permission() {
    @get:StringRes
    override val name = R.string.perm_post_notification_name

    @get:StringRes
    override val description = R.string.Permission_POST_NOTIFICATIONS

    override fun isGranted(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context, Manifest.permission.POST_NOTIFICATIONS
            ) == PERMISSION_GRANTED
        } else {
            true
        }
    }

    override fun request(activity: Activity) {
        // The settings page, not a request: Android ignores a request for this from an app targeting below 33.
        activity.startActivity(
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, activity.packageName)
        )
    }
}
