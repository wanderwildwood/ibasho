package com.wanderwildwood.ibasho.family

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorManager
import android.hardware.TriggerEvent
import android.hardware.TriggerEventListener
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import com.wanderwildwood.ibasho.data.BackgroundLocationType
import com.wanderwildwood.ibasho.data.Settings
import com.wanderwildwood.ibasho.data.SettingsRepository
import com.wanderwildwood.ibasho.family.SteadyLogic.Motion
import com.wanderwildwood.ibasho.permissions.LocationPermission
import com.wanderwildwood.ibasho.push.ConnectionPause
import com.wanderwildwood.ibasho.services.ServerLocationUploadService
import com.wanderwildwood.ibasho.utils.NetworkUtils
import com.wanderwildwood.ibasho.utils.log
import java.util.concurrent.TimeUnit

/**
 * Steady sharing on the phone that shares: how often the regular upload runs (15, 30 or 60
 * minutes), and one upload soon after the phone starts moving.
 *
 * The move comes from the significant-motion sensor, a low-power one-shot trigger the phone's
 * sensor hub watches while the main processor sleeps. It only reaches a running app, so it works
 * while Whereabouts is alive (the built-in push connection keeps it so) and is armed again each
 * time the app starts. Phones without the sensor do not show the choice.
 */
object SteadySharing {
    private const val TAG = "SteadySharing"
    private const val REARM_WORK = "steady-motion-rearm"

    // Locations chosen when the regular upload was off and a pace is picked here: the GPS and the
    // phone's own fused provider (no Google services needed), as the setup guide suggests.
    private val TURN_ON_WITH = BackgroundLocationType.FUSED or BackgroundLocationType.GPS

    @Volatile
    private var armed = false

    fun uploadsOn(context: Context): Boolean = !BackgroundLocationType(
        (SettingsRepository.getInstance(context).get(Settings.SET_FMDSERVER_LOCATION_TYPE) as Number).toInt()
    ).isEmpty()

    fun intervalMinutes(context: Context): Long =
        (SettingsRepository.getInstance(context).get(Settings.SET_FMDSERVER_UPDATE_TIME) as Number).toLong()

    /** Sets the regular upload to every [minutes], turning it on if it was off. */
    fun setEvery(context: Context, minutes: Long) {
        val settings = SettingsRepository.getInstance(context)
        val wasOn = uploadsOn(context)
        settings.set(Settings.SET_FMDSERVER_UPDATE_TIME, minutes)
        if (!wasOn) {
            settings.set(Settings.SET_FMDSERVER_LOCATION_TYPE, BackgroundLocationType.BASE or TURN_ON_WITH)
            // Off until now: send a place at once, then keep the pace.
            ServerLocationUploadService.scheduleRecurring(context)
        } else {
            ServerLocationUploadService.scheduleJob(context, minutes)
        }
        sync(context)
    }

    @Volatile
    private var lastCatchUp = 0L

    /**
     * Sends this phone's place now when sharing is on and the regular upload is held back: never
     * sent yet (location was allowed only after joining) or long overdue. Called when the app
     * comes to the front and when location is allowed. Without this the first place could wait
     * the whole interval, while the family could neither see nor ask (hunt 12-05).
     */
    fun catchUp(context: Context) {
        val app = context.applicationContext
        val settings = SettingsRepository.getInstance(app)
        if (!(settings.get(Settings.SET_FAMILY_SHARING) as Boolean)) return
        if (!uploadsOn(app) || !settings.serverAccountExists() || ConnectionPause.isPaused(app)) return
        if (!NetworkUtils.isNetworkAvailable(app)) return
        val now = System.currentTimeMillis()
        val lastUpload = (settings.get(Settings.SET_FMDSERVER_LAST_LOCATION_UPLOAD_TIME) as Number).toLong()
        // The upload's locate needs location all the time, not only while the app is in use:
        // with less, a catch-up was sure to fail and still held off the next one for ten
        // minutes, the one after "Allow all the time" included (hunt 12-05).
        val canLocate = LocationPermission().isGranted(app)
        if (!SteadyLogic.catchUp(now, lastUpload, intervalMinutes(app), lastCatchUp, canLocate)) return
        lastCatchUp = now
        app.log().i(TAG, "Sharing on but nothing sent lately: uploading now")
        // The regular job, run now: it locates, uploads, and keeps the pace from here.
        ServerLocationUploadService.scheduleRecurring(app)
    }

    private fun familySharing(context: Context): Boolean =
        SettingsRepository.getInstance(context).get(Settings.SET_FAMILY_SHARING) as Boolean

    fun hasMotionSensor(context: Context): Boolean = motionSensor(context) != null

    private fun motionSensor(context: Context): Sensor? =
        context.getSystemService(SensorManager::class.java)?.getDefaultSensor(Sensor.TYPE_SIGNIFICANT_MOTION)

    fun motionOn(context: Context): Boolean =
        SettingsRepository.getInstance(context).get(Settings.SET_STEADY_MOTION) as Boolean

    fun setMotionOn(context: Context, on: Boolean) {
        SettingsRepository.getInstance(context).set(Settings.SET_STEADY_MOTION, on)
        sync(context)
    }

    /** Listens for the next move when it should, and stops listening when it should not. */
    fun sync(context: Context) {
        val app = context.applicationContext
        val settings = SettingsRepository.getInstance(app)
        // The move upload belongs to sharing my place: with sharing off it stops listening (its
        // choice is hidden then, so it could not be turned off there; hunt 12-05).
        val wanted = motionOn(app) && uploadsOn(app) && familySharing(app) &&
            settings.serverAccountExists() && !ConnectionPause.isPaused(app)
        if (wanted) arm(app) else disarm(app)
    }

    private val listener = object : TriggerEventListener() {
        override fun onTrigger(event: TriggerEvent?) {
            armed = false
            val ctx = appContext ?: return
            onMoved(ctx)
        }
    }

    @Volatile
    private var appContext: Context? = null

    private fun arm(context: Context) {
        if (armed) return
        val sensor = motionSensor(context) ?: return
        appContext = context
        val sm = context.getSystemService(SensorManager::class.java) ?: return
        armed = sm.requestTriggerSensor(listener, sensor)
        context.log().d(TAG, "Listening for a move: $armed")
    }

    private fun disarm(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(REARM_WORK)
        if (!armed) return
        val sensor = motionSensor(context) ?: return
        context.getSystemService(SensorManager::class.java)?.cancelTriggerSensor(listener, sensor)
        armed = false
    }

    private fun onMoved(context: Context) {
        val settings = SettingsRepository.getInstance(context)
        // Nothing to send to, or uploads switched off since it was armed: stay off.
        if (!settings.serverAccountExists() || !uploadsOn(context) || !familySharing(context)) {
            sync(context)
            return
        }
        val now = System.currentTimeMillis()
        val decision = SteadyLogic.onMotion(
            now,
            (settings.get(Settings.SET_FMDSERVER_LAST_LOCATION_UPLOAD_TIME) as Number).toLong(),
            (settings.get(Settings.SET_STEADY_MOTION_LAST) as Number).toLong(),
            online = NetworkUtils.isNetworkAvailable(context),
        )
        val rearmAt = when (decision) {
            is Motion.UploadNow -> {
                context.log().i(TAG, "Moved: uploading once")
                settings.set(Settings.SET_STEADY_MOTION_LAST, now)
                ServerLocationUploadService.enqueueUpload(context)
                decision.rearmAt
            }
            is Motion.Wait -> {
                context.log().d(TAG, "Moved, but too soon after the last upload, or no network")
                decision.rearmAt
            }
        }
        // Listen again only after the gap: while walking the sensor would fire again at once.
        val work = OneTimeWorkRequestBuilder<RearmWorker>()
            .setInitialDelay((rearmAt - now).coerceAtLeast(0L), TimeUnit.MILLISECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(REARM_WORK, ExistingWorkPolicy.REPLACE, work)
    }

    /** Arms the move listener again after the gap. */
    class RearmWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
        override fun doWork(): Result {
            sync(applicationContext)
            return Result.success()
        }
    }
}
