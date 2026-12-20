package com.wanderwildwood.ibasho

import android.app.Application
import android.content.Context
import android.service.notification.StatusBarNotification
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.wanderwildwood.ibasho.data.AllowlistRepository
import com.wanderwildwood.ibasho.data.EncryptedSettingsRepository
import com.wanderwildwood.ibasho.data.Settings
import com.wanderwildwood.ibasho.data.SettingsRepository
import com.wanderwildwood.ibasho.data.UncaughtExceptionHandler.Companion.initUncaughtExceptionHandler
import com.wanderwildwood.ibasho.push.EmbeddedPush
import com.wanderwildwood.ibasho.push.EmbeddedPushStore
import com.wanderwildwood.ibasho.push.PushChoice
import com.wanderwildwood.ibasho.services.FmdBatteryLowService
import com.wanderwildwood.ibasho.services.ServerConnectivityCheckService
import com.wanderwildwood.ibasho.services.ServerLocationUploadService
import com.wanderwildwood.ibasho.services.unregisterWithUnifiedPush
import com.wanderwildwood.ibasho.utils.NetworkUtils.isNetworkAvailable
import com.wanderwildwood.ibasho.utils.Notifications
import com.wanderwildwood.ibasho.utils.log
import com.wanderwildwood.ibasho.warnings.notifyWarnUnifiedPushRequired
import kotlinx.coroutines.launch
import org.unifiedpush.android.connector.INSTANCE_DEFAULT
import org.unifiedpush.android.connector.UnifiedPush
import java.io.File


class FmdApplication : Application() {

    companion object {
        private val TAG = FmdApplication::class.java.simpleName

        private val TEMP_ALLOWLIST_FILENAME = "temporary_allowlist.json"
    }

    // Workaround to "pass" this from the NotificationListenerService to the CommandExecutionWorker.
    // The problem is that we cannot pass objects between them directly.
    // But we also cannot retrieve the notification in the worker by ID,
    // because notificationManager.activeNotifications only returns the notifications posted by our own app.
    //
    // Mark this as @Volatile to ensure that other threads can see changes (such as potential worker threads).
    @Volatile
    var latestStatusBarNotification: StatusBarNotification? = null

    override fun onCreate() {
        super.onCreate()

        // Dark mode is started by a provider, and Android starts a provider only in the app's
        // main process. The crash report screen runs in one of its own (":bug_report"), where
        // it stayed light; so it is started here as well. Starting it twice does nothing.
        com.wanderwildwood.ibasho.ui.theme.DarkMode.init(this)

        this.log().i(TAG, "Starting FmdApplication")

        Notifications.init(this)
        initUncaughtExceptionHandler(this)

        // The crash report screen's process only shows the report. Starting the services there
        // fails (WorkManager is set up only in the main process), so the report never shows, the
        // crash flag stays set, and every later start ends in the same crash.
        if (!isMainProcess()) return

        // The encrypted store could not be opened (the keystore lost its key) and was started
        // afresh: the server login kept in it is gone, and only logging in again brings it back.
        if (EncryptedSettingsRepository.getInstance(this).wasReset &&
            (SettingsRepository.getInstance(this).get(Settings.SET_FMDSERVER_ID) as String).isNotEmpty()
        ) {
            Notifications.notify(
                this,
                getString(R.string.server_login_lost_title),
                getString(R.string.server_login_lost_text),
                Notifications.CHANNEL_SECURITY,
            )
        }

        doUpdateMigrations(this)
        // Before anything looks or shares: a connection left off by 0.1.57 owes the server its
        // family pause (hunt 7).
        com.wanderwildwood.ibasho.push.ConnectionPause.migrate(this)

        restartServices()
    }

    private fun doUpdateMigrations(context: Context) {
        val settings = SettingsRepository.getInstance(context)

        ProcessLifecycleOwner.get().lifecycleScope.launch {
            settings.migrateSettings()
            AllowlistRepository.getInstance(context).migrateAllowlist()
        }

        // Cleanup old file
        val file = File(TEMP_ALLOWLIST_FILENAME)
        if (file.exists()) {
            file.delete()
        }

    }

    /** True in the app's own process, false in a side one such as the crash report's. */
    private fun isMainProcess(): Boolean {
        val name = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
            Application.getProcessName()
        } else {
            runCatching { File("/proc/self/cmdline").readText().trimEnd('\u0000') }.getOrNull()
        }
        // An unknown name counts as the main process, so the app always starts as before.
        return name == null || name == packageName
    }

    fun restartServices() {
        val settings = SettingsRepository.getInstance(this)
        if (settings.serverAccountUnreachable()) {
            // The server login is out of reach on this start, not gone: leave the jobs and the
            // push registration as they are rather than taking them down as if logged out.
            this.log().w(TAG, "Encrypted settings are shut on this start; services left as they are")
            return
        }
        if (settings.serverAccountExists() && com.wanderwildwood.ibasho.push.ConnectionPause.isPaused(this)) {
            // Turned off by hand: everything that talks to the server stops, and nothing is
            // unregistered, so turning it on again needs no setting up. See ConnectionPause.
            FmdBatteryLowService.cancelJob(this)
            ServerLocationUploadService.cancelJob(this)
            ServerConnectivityCheckService.cancelJob(this)
            EmbeddedPush.sync(this)
        } else if (settings.serverAccountExists()) {
            // Scheduling a job that is already running should be fine (?),
            // because they have the same, fixed JOB_ID.
            // Whereabouts: always, whether or not low battery sends a location. This periodic job
            // is also the watchdog that puts a lost location upload job back; the low-battery
            // setting is checked where the upload is made.
            FmdBatteryLowService.scheduleJobNow(this)
            ServerLocationUploadService.scheduleRecurring(this)
            ServerConnectivityCheckService.scheduleJob(this)

            restartPush()
        } else {
            FmdBatteryLowService.cancelJob(this)
            ServerLocationUploadService.cancelJob(this)
            ServerConnectivityCheckService.cancelJob(this)

            if (EmbeddedPushStore(this).debugWithoutAccount) {
                // A debug build testing push without an account (see DebugPushReceiver)
                restartPush()
            } else {
                unregisterWithUnifiedPush(this)
                EmbeddedPush.sync(this)
            }
        }
        // Each checks the account and the pause itself, and stops when either says so.
        com.wanderwildwood.ibasho.family.FamilyNotes.sync(this)
        com.wanderwildwood.ibasho.family.SteadySharing.sync(this)
    }

    private fun restartPush() {
        PushChoice.migrate(this)
        if (PushChoice.isSetUp(this)) {
            if (isNetworkAvailable(this)) {
                // Re-register with the saved distributor, to keep the registration fresh.
                // Doing this on each Application start is important, because e.g. UP library upgrades
                // can reset internal state. A re-registration resolves this automatically.
                this.log().i(TAG, "Renewing push registration")
                UnifiedPush.register(this, INSTANCE_DEFAULT, null, null)
            } else {
                this.log().i(TAG, "Skipping push renewal (no network)")
            }
        } else if (!PushChoice.registerIfPossible(this)) {
            // Another app is chosen, and there is none, or more than one to choose from.
            notifyWarnUnifiedPushRequired(this)
        }
        EmbeddedPush.sync(this)
    }
}
