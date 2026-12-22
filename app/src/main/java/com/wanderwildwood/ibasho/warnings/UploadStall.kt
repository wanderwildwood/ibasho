package com.wanderwildwood.ibasho.warnings

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import com.wanderwildwood.ibasho.data.BackgroundLocationType
import com.wanderwildwood.ibasho.data.Settings
import com.wanderwildwood.ibasho.data.SettingsRepository
import com.wanderwildwood.ibasho.utils.Utils

/**
 * Whether the regular uploads are still happening, and if not, which of two quite different
 * things is wrong. A phone that stops the app from running and a phone that runs it indoors
 * with no fix look the same from the server: nothing arrives. They need different answers.
 */
enum class UploadStall {
    /** Uploading, or not meant to be. */
    NONE,

    /** The upload job has not started for a long while: the phone is not letting it run. */
    NOT_RUNNING,

    /**
     * The job runs, but no location has reached the server in that time: no fix, or a server
     * that does not take the uploads (the time is stamped only when the server has taken one).
     */
    NO_FIX,
}

// Three missed uploads, and never less than three hours, so one bad hour is not an alarm.
private const val MISSED_UPLOADS = 3
private const val MIN_STALL_MILLIS = 3 * 60 * 60 * 1000L

fun uploadStall(context: Context): UploadStall {
    val settings = SettingsRepository.getInstance(context)
    if (!settings.serverAccountExists()) return UploadStall.NONE

    val locType = BackgroundLocationType(
        (settings.get(Settings.SET_FMDSERVER_LOCATION_TYPE) as Number).toInt()
    )
    if (locType.isEmpty()) return UploadStall.NONE

    val intervalMillis =
        (settings.get(Settings.SET_FMDSERVER_UPDATE_TIME) as Number).toLong() * 60 * 1000L
    val threshold = maxOf(MISSED_UPLOADS * intervalMillis, MIN_STALL_MILLIS)
    val now = System.currentTimeMillis()

    val lastJob = (settings.get(Settings.SET_FMDSERVER_LAST_UPLOAD_JOB_MILLIS) as Number).toLong()
    // Zero means the job has never been scheduled on this version; nothing to judge yet.
    if (lastJob == 0L) return UploadStall.NONE
    if (now - lastJob > threshold) return UploadStall.NOT_RUNNING

    val lastUpload =
        (settings.get(Settings.SET_FMDSERVER_LAST_LOCATION_UPLOAD_TIME) as Number).toLong()
    // -1 means the server has not taken a location yet on this install. Then the stall is
    // measured from the job's first run, so a fresh install is not "stalled" at once, but a
    // server that has never taken one is noticed too.
    val since = if (lastUpload > 0L) lastUpload
    else (settings.get(Settings.SET_FMDSERVER_FIRST_UPLOAD_JOB_MILLIS) as Number).toLong()
    if (since > 0L && now - since > threshold) return UploadStall.NO_FIX

    return UploadStall.NONE
}

/**
 * A Mudita Kompakt restricts installed apps in the background through DuraSpeed, MediaTek's
 * background manager. Its list, where switching an app on lets it run, has no way in from the
 * phone's Settings -- no menu entry, no search -- and will not open for another app, but its
 * App info page will, and that page has an Open button. The README has the rest.
 */
fun isMuditaKompakt(context: Context): Boolean = runCatching {
    // DuraSpeed itself, not the maker's name: KompaktOS also says "Mudita" and has no DuraSpeed,
    // and there the help button opened an App info page that closes at once. In <queries>.
    context.packageManager.getApplicationInfo("com.mediatek.duraspeed", 0)
    true
}.getOrDefault(false)

const val KOMPAKT_HELP_URL = "https://github.com/wanderwildwood/ibasho#on-a-mudita-kompakt"

fun openKompaktHelp(context: Context) {
    runCatching {
        context.startActivity(
            Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                .setData(Uri.parse("package:com.mediatek.duraspeed"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }.onFailure { Utils.openUrl(context, KOMPAKT_HELP_URL) }
}

private const val KOMPAKTOS_SETTINGS = "com.kompakt.service"

/** KompaktOS closes apps in the background with SpeedGuard, a page in its own Kompakt app. */
fun hasSpeedGuard(context: Context): Boolean = runCatching {
    context.packageManager.getApplicationInfo(KOMPAKTOS_SETTINGS, 0) // in <queries>
    true
}.getOrDefault(false)

/** Opens the Kompakt app; false when it will not open, so the caller can fall back. */
fun openSpeedGuard(context: Context): Boolean = runCatching {
    context.startActivity(
        context.packageManager.getLaunchIntentForPackage(KOMPAKTOS_SETTINGS)!!
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    )
    true
}.getOrDefault(false)
