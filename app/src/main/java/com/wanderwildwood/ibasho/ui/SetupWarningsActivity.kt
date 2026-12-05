package com.wanderwildwood.ibasho.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.core.view.isVisible
import com.wanderwildwood.ibasho.R
import com.wanderwildwood.ibasho.data.Settings
import com.wanderwildwood.ibasho.data.SettingsRepository
import com.wanderwildwood.ibasho.databinding.ActivitySetupWarningsBinding
import com.wanderwildwood.ibasho.permissions.LocationPermission
import com.wanderwildwood.ibasho.permissions.globalAppPermissions
import com.wanderwildwood.ibasho.permissions.isMissingGlobalAppPermission
import com.wanderwildwood.ibasho.services.ServerConnectivityCheckService
import com.wanderwildwood.ibasho.ui.UiUtil.Companion.setupEdgeToEdgeAppBar
import com.wanderwildwood.ibasho.ui.UiUtil.Companion.setupEdgeToEdgeScrollView
import com.wanderwildwood.ibasho.ui.settings.FMDServerActivity
import com.wanderwildwood.ibasho.warnings.UploadStall
import com.wanderwildwood.ibasho.warnings.isBackgroundRestricted
import com.wanderwildwood.ibasho.warnings.isMuditaKompakt
import com.wanderwildwood.ibasho.warnings.openKompaktHelp
import com.wanderwildwood.ibasho.warnings.openAppSettings
import com.wanderwildwood.ibasho.warnings.shouldWarnUnifiedPushRequired
import com.wanderwildwood.ibasho.warnings.uploadStall
import java.text.DateFormat


class SetupWarningsActivity : FmdActivity() {

    private lateinit var viewBinding: ActivitySetupWarningsBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        viewBinding = ActivitySetupWarningsBinding.inflate(layoutInflater)
        setContentView(viewBinding.root)

        setupEdgeToEdgeAppBar(viewBinding.appBar)
        setupEdgeToEdgeScrollView(viewBinding.scrollView)
    }

    override fun onResume() {
        super.onResume()

        // For simplicity, we always show all warnings/recommendations.
        // Easier for developers (no big if-else tree), and
        // more transparent for users (why did this suddenly disappear?).
        setupRecommPush(this)
        setupRecommConnectivity(this)
        setupWarnBackgroundRestricted(this)
        setupWarnUploadStall(this)
        setupPermissionsList(
            this,
            viewBinding.permissionsRequiredTitle,
            viewBinding.permissionsRequiredList,
            // Location first: while sharing it is the one that stops everything (hunt 12-05).
            listOfNotNull(LocationPermission().takeIf { isSharing(this) }) + globalAppPermissions()
        )
    }

    private fun setupRecommPush(context: Context) {
        val shouldNudge = shouldWarnUnifiedPushRequired(context)

        viewBinding.push.icCheck.isVisible = !shouldNudge
        // A tick beside "Missing UnifiedPush" read as a fault: a plain title when all is well.
        viewBinding.push.title.setText(if (shouldNudge) R.string.missing_push_title else R.string.missing_push_title_ok)
        viewBinding.push.description.setText(
            if (shouldNudge) R.string.missing_push_description else R.string.missing_push_description_ok
        )
        viewBinding.push.button.isVisible = shouldNudge

        viewBinding.push.button.setOnClickListener {
            val intent = Intent(this, FMDServerActivity::class.java)
            startActivity(intent)
        }
    }

    private fun setupWarnBackgroundRestricted(context: Context) {
        val shouldNudge = isBackgroundRestricted(context)

        viewBinding.backgroundRestricted.icCheck.isVisible = !shouldNudge
        viewBinding.backgroundRestricted.title.setText(
            if (shouldNudge) R.string.background_restricted_title else R.string.background_restricted_title_ok
        )
        viewBinding.backgroundRestricted.backgroundRestrictedButton.isVisible = shouldNudge

        viewBinding.backgroundRestricted.backgroundRestrictedText.setText(
            if (shouldNudge) R.string.background_restricted_text else R.string.background_restricted_text_ok
        )
        // A Kompakt's App info has no Battery page, so "Open settings" would lead nowhere.
        if (shouldNudge && isMuditaKompakt(context)) {
            viewBinding.backgroundRestricted.backgroundRestrictedText.setText(
                R.string.background_restricted_text_kompakt
            )
            viewBinding.backgroundRestricted.backgroundRestrictedButton.setText(
                R.string.kompakt_help_button
            )
        }
        viewBinding.backgroundRestricted.backgroundRestrictedButton.setOnClickListener {
            if (isMuditaKompakt(context)) openKompaktHelp(context) else openAppSettings(context)
        }
    }

    private fun setupWarnUploadStall(context: Context) {
        val row = viewBinding.uploadStall
        val stall = uploadStall(context)
        val settings = SettingsRepository.getInstance(context)

        // "Since when": the last location that arrived, or failing that, when the job first ran
        // (no location has ever arrived) or last ran (it stopped running).
        val lastUpload =
            (settings.get(Settings.SET_FMDSERVER_LAST_LOCATION_UPLOAD_TIME) as Number).toLong()
        val lastJob =
            (settings.get(Settings.SET_FMDSERVER_LAST_UPLOAD_JOB_MILLIS) as Number).toLong()
        val firstJob =
            (settings.get(Settings.SET_FMDSERVER_FIRST_UPLOAD_JOB_MILLIS) as Number).toLong()
        val since = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(
            when {
                lastUpload > 0L -> lastUpload
                stall == UploadStall.NO_FIX && firstJob > 0L -> firstJob
                else -> lastJob
            }
        )

        // "Reaching the server" only once one has: a just-joined phone has sent nothing.
        val noneYet = stall == UploadStall.NONE && settings.serverAccountExists() && lastUpload <= 0L
        row.uploadStallText.text = when (stall) {
            UploadStall.NONE -> getString(
                when {
                    !settings.serverAccountExists() -> R.string.upload_stall_off
                    noneYet && sharingNeedsLocation(context) -> R.string.upload_stall_none_yet_no_location
                    noneYet -> R.string.upload_stall_none_yet
                    else -> R.string.upload_stall_ok
                }
            )
            UploadStall.NOT_RUNNING -> getString(
                if (isMuditaKompakt(context)) R.string.upload_stall_not_running_kompakt
                else R.string.upload_stall_not_running,
                since
            )
            UploadStall.NO_FIX -> getString(R.string.upload_stall_no_fix, since)
        }

        row.icCheck.isVisible = stall == UploadStall.NONE && !noneYet
        row.uploadStallButton.isVisible = stall != UploadStall.NONE
        row.uploadStallButton.setText(
            if (stall == UploadStall.NOT_RUNNING && isMuditaKompakt(context)) R.string.kompakt_help_button
            else R.string.background_restricted_button
        )
        row.uploadStallButton.setOnClickListener {
            when {
                stall == UploadStall.NOT_RUNNING && isMuditaKompakt(context) -> openKompaktHelp(context)
                stall == UploadStall.NOT_RUNNING -> openAppSettings(context)
                // No fix: the location sources are chosen on the server screen.
                else -> startActivity(Intent(this, FMDServerActivity::class.java))
            }
        }
    }

    private fun setupRecommConnectivity(context: Context) {
        val shouldNudge =
            ServerConnectivityCheckService.shouldNudgeAboutConnectivityCheck(context)

        viewBinding.connectivity.icCheck.isVisible = !shouldNudge
        viewBinding.connectivity.title.setText(
            if (shouldNudge) R.string.server_connectivity_check_not_enabled_title else R.string.server_connectivity_check_title_ok
        )
        viewBinding.connectivity.description.setText(
            if (shouldNudge) R.string.server_connectivity_check_not_enabled_text else R.string.server_connectivity_check_text_ok
        )
        viewBinding.connectivity.recommendationConnCheckEnableButton.isVisible = shouldNudge

        viewBinding.connectivity.recommendationConnCheckEnableButton.setOnClickListener {
            val intent = Intent(this, FMDServerActivity::class.java)
            startActivity(intent)
        }
    }
}

fun shouldShowSetupWarnings(context: Context): Boolean =
    setupWarningsOtherThanLocation(context) || sharingNeedsLocation(context)

/** Every warning but location while sharing, which the main screen's "Your place" line names. */
fun setupWarningsOtherThanLocation(context: Context): Boolean {
    return ServerConnectivityCheckService.shouldNudgeAboutConnectivityCheck(context)
            || isMissingGlobalAppPermission(context)
            // Nothing works at all in this state, so it earns the warning triangle.
            || isBackgroundRestricted(context)
            // Neither is visible from the server, which just stops hearing from the phone.
            || uploadStall(context) != UploadStall.NONE
}

private fun isSharing(context: Context): Boolean =
    SettingsRepository.getInstance(context).get(Settings.SET_FAMILY_SHARING) as Boolean

/**
 * Sharing is on but this phone may not use its location (refused while joining, say): nothing
 * can be sent, and the family sees no place. Location is listed with the permissions below then.
 */
fun sharingNeedsLocation(context: Context): Boolean =
    isSharing(context) && !LocationPermission().isGranted(context)
