package com.wanderwildwood.ibasho.permissions

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.os.Build
import android.os.SystemClock
import androidx.annotation.StringRes
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.wanderwildwood.ibasho.R
import com.wanderwildwood.ibasho.family.SteadySharing
import com.wanderwildwood.ibasho.warnings.openAppSettings


class LocationPermission : Permission() {
    @get:StringRes
    override val name = R.string.perm_location_name

    @get:StringRes
    override val description = R.string.perm_location_description

    fun isForegroundGranted(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PERMISSION_GRANTED
    }

    fun isBackgroundGranted(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContextCompat.checkSelfPermission(
                context, Manifest.permission.ACCESS_BACKGROUND_LOCATION
            ) == PERMISSION_GRANTED
        } else true
    }

    override fun isGranted(context: Context): Boolean {
        return isForegroundGranted(context) && isBackgroundGranted(context)
    }

    val REQUEST_CODE = CODE

    override fun request(activity: Activity) {
        // We cannot request ACCESS_FINE_LOCATION and ACCESS_BACKGROUND_LOCATION at the same time
        // The must be granted one after the other.
        // Thus this method will usually be called twice (since calling it once will not get you both permissions).
        if (!isForegroundGranted(activity.applicationContext)) {
            foregroundAskedAt = SystemClock.elapsedRealtime()
            ActivityCompat.requestPermissions(
                activity,
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION),
                REQUEST_CODE
            )
            return
        }
        if (!isBackgroundGranted(activity.applicationContext)
            && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        ) {
            backgroundAskedAt = SystemClock.elapsedRealtime()
            ActivityCompat.requestPermissions(
                activity,
                arrayOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION),
                REQUEST_CODE
            )
        }
    }

    companion object {
        private const val CODE = 8050
        private const val SILENT_MS = 500L
        private var backgroundAskedAt = 0L
        private var foregroundAskedAt = 0L

        /**
         * Once location has been turned down twice (either step: while using the app, or "all
         * the time"), Android answers the request at once without showing anything, and the
         * Allow button looks dead. A refusal that comes back faster than anyone could press is
         * that case: open the app's own settings page, where Permissions > Location still
         * offers both.
         */
        fun onResult(
            activity: Activity, requestCode: Int, permissions: Array<out String>, results: IntArray,
        ) {
            if (requestCode != CODE) return
            val now = SystemClock.elapsedRealtime()
            val back = permissions.indexOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
            val fore = permissions.indexOf(Manifest.permission.ACCESS_FINE_LOCATION)
            val (i, askedAt) = when {
                back >= 0 -> back to backgroundAskedAt.also { backgroundAskedAt = 0L }
                fore >= 0 -> fore to foregroundAskedAt.also { foregroundAskedAt = 0L }
                else -> return
            }
            if (results.getOrNull(i) == PERMISSION_GRANTED) {
                // Sharing waited for this: send a place now, not at the next regular upload.
                SteadySharing.catchUp(activity)
                return
            }
            if (silentRefusal(askedAt, now)) openAppSettings(activity)
        }

        /** A refusal that came back too fast for anyone to have pressed: Android did not ask. */
        internal fun silentRefusal(askedAtMillis: Long, nowMillis: Long): Boolean =
            askedAtMillis > 0L && nowMillis - askedAtMillis in 0..SILENT_MS
    }
}
