package com.wanderwildwood.ibasho.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mudita.mmd.components.buttons.OutlinedButtonMMD
import com.mudita.mmd.components.text.TextMMD
import com.wanderwildwood.ibasho.R
import com.wanderwildwood.ibasho.data.Settings
import com.wanderwildwood.ibasho.data.SettingsRepository
import com.wanderwildwood.ibasho.permissions.LocationPermission
import com.wanderwildwood.ibasho.permissions.Permission
import com.wanderwildwood.ibasho.permissions.globalAppPermissions
import com.wanderwildwood.ibasho.permissions.isMissingGlobalAppPermission
import com.wanderwildwood.ibasho.services.ServerConnectivityCheckService
import com.wanderwildwood.ibasho.ui.common.FmdTopAppBar
import com.wanderwildwood.ibasho.ui.settings.FMDServerActivity
import com.wanderwildwood.ibasho.ui.theme.AppTheme
import com.wanderwildwood.ibasho.warnings.UploadStall
import com.wanderwildwood.ibasho.warnings.isBackgroundRestricted
import com.wanderwildwood.ibasho.warnings.hasSpeedGuard
import com.wanderwildwood.ibasho.warnings.isMuditaKompakt
import com.wanderwildwood.ibasho.warnings.openAppSettings
import com.wanderwildwood.ibasho.warnings.openKompaktHelp
import com.wanderwildwood.ibasho.warnings.openSpeedGuard
import com.wanderwildwood.ibasho.warnings.shouldWarnUnifiedPushRequired
import com.wanderwildwood.ibasho.warnings.uploadStall
import java.text.DateFormat

/**
 * Setup warnings: the permissions Whereabouts needs, then what is recommended (push, the server
 * check, background use, regular uploads). Every item is always listed, with how it stands, so
 * nothing disappears without a word. A house page since 12-05 (was an XML screen): the shared
 * PagedColumn, whole rows to a page, its scrollbar and page arrows, no lines between rows.
 * Read again each time the screen comes back, so a permission granted elsewhere shows at once.
 */
class SetupWarningsActivity : FmdActivity() {

    private var resumes by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            AppTheme {
                Scaffold(topBar = { FmdTopAppBar(R.string.setup_warnings_title) { finish() } }) { pad ->
                    Box(modifier = Modifier.padding(pad)) { WarningsScreen(resumes) }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        resumes++
    }
}

/** One warning or recommendation: what it is, how it stands, and the one way to fix it. */
private data class Warning(
    val title: String,
    val text: String,
    val action: String? = null,
    val onAction: (() -> Unit)? = null,
)

@Composable
private fun WarningsScreen(resumes: Int) {
    val context = LocalContext.current
    val activity = context as Activity
    val permissions = remember(resumes) {
        // Location first: while sharing it is the one that stops everything (hunt 12-05).
        listOfNotNull(LocationPermission().takeIf { isSharing(context) }) + globalAppPermissions()
    }
    val recommended = remember(resumes) { recommendations(context) }

    PagedColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (permissions.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Heading(stringResource(R.string.missing_permissions_title))
                    TextMMD(stringResource(R.string.missing_permissions_description), style = MaterialTheme.typography.bodyLarge)
                }
            }
            permissions.forEach { p -> item { PermissionBlock(p, activity) } }
        }
        // The heading rides with the first recommendation, so a page never ends on it alone.
        recommended.forEachIndexed { i, w ->
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (i == 0) Heading(stringResource(R.string.setup_recommendations_title))
                    WarningBlock(w)
                }
            }
        }
    }
}

@Composable
private fun Heading(text: String) =
    TextMMD(text, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)

@Composable
private fun PermissionBlock(p: Permission, activity: Activity) {
    val context = LocalContext.current
    val granted = p.isGranted(context)
    WarningBlock(
        Warning(
            title = context.getString(p.name),
            text = listOfNotNull(
                p.description?.let { context.getString(it) },
                if (granted) context.getString(R.string.setup_allowed) else null,
            ).joinToString("\n"),
            action = if (granted) null else context.getString(R.string.grant),
            onAction = if (granted) null else ({ p.request(activity) }),
        )
    )
}

@Composable
private fun WarningBlock(w: Warning) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        TextMMD(w.title, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyLarge)
        TextMMD(w.text, style = MaterialTheme.typography.bodyLarge)
        if (w.action != null && w.onAction != null) {
            OutlinedButtonMMD(
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                onClick = w.onAction,
            ) { TextMMD(w.action) }
        }
    }
}

/** Push, the server check, background use and regular uploads, each with how it stands. */
private fun recommendations(context: Context): List<Warning> {
    fun openServer() = context.startActivity(Intent(context, FMDServerActivity::class.java))
    val kompakt = isMuditaKompakt(context)

    val push = shouldWarnUnifiedPushRequired(context)
    val pushRow = Warning(
        // A tick beside "Missing UnifiedPush" read as a fault: a plain title when all is well.
        context.getString(if (push) R.string.missing_push_title else R.string.missing_push_title_ok),
        context.getString(if (push) R.string.missing_push_description else R.string.missing_push_description_ok),
        if (push) context.getString(R.string.missing_push_set_up) else null,
        if (push) ({ openServer() }) else null,
    )

    val check = ServerConnectivityCheckService.shouldNudgeAboutConnectivityCheck(context)
    val checkRow = Warning(
        context.getString(if (check) R.string.server_connectivity_check_not_enabled_title else R.string.server_connectivity_check_title_ok),
        context.getString(if (check) R.string.server_connectivity_check_not_enabled_text else R.string.server_connectivity_check_text_ok),
        if (check) context.getString(R.string.Enable) else null,
        if (check) ({ openServer() }) else null,
    )

    val restricted = isBackgroundRestricted(context)
    val restrictedRow = Warning(
        context.getString(if (restricted) R.string.background_restricted_title else R.string.background_restricted_title_ok),
        context.getString(
            when {
                !restricted -> R.string.background_restricted_text_ok
                // A Kompakt's App info has no Battery page, so "Open settings" would lead nowhere.
                kompakt -> R.string.background_restricted_text_kompakt
                else -> R.string.background_restricted_text
            }
        ),
        if (restricted) context.getString(if (kompakt) R.string.kompakt_help_button else R.string.background_restricted_button) else null,
        if (restricted) ({ if (kompakt) openKompaktHelp(context) else openAppSettings(context) }) else null,
    )

    return listOf(pushRow, checkRow, restrictedRow, uploadRow(context, kompakt, ::openServer))
}

private fun uploadRow(context: Context, kompakt: Boolean, openServer: () -> Unit): Warning {
    val stall = uploadStall(context)
    val speedGuard = !kompakt && hasSpeedGuard(context)
    val settings = SettingsRepository.getInstance(context)
    // "Since when": the last location that arrived, or failing that, when the job first ran
    // (no location has ever arrived) or last ran (it stopped running).
    val lastUpload = (settings.get(Settings.SET_FMDSERVER_LAST_LOCATION_UPLOAD_TIME) as Number).toLong()
    val lastJob = (settings.get(Settings.SET_FMDSERVER_LAST_UPLOAD_JOB_MILLIS) as Number).toLong()
    val firstJob = (settings.get(Settings.SET_FMDSERVER_FIRST_UPLOAD_JOB_MILLIS) as Number).toLong()
    val since = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(
        when {
            lastUpload > 0L -> lastUpload
            stall == UploadStall.NO_FIX && firstJob > 0L -> firstJob
            else -> lastJob
        }
    )
    // "Reaching the server" only once one has: a just-joined phone has sent nothing.
    val noneYet = stall == UploadStall.NONE && settings.serverAccountExists() && lastUpload <= 0L
    val text = when (stall) {
        UploadStall.NONE -> context.getString(
            when {
                !settings.serverAccountExists() -> R.string.upload_stall_off
                noneYet && sharingNeedsLocation(context) -> R.string.upload_stall_none_yet_no_location
                noneYet -> R.string.upload_stall_none_yet
                else -> R.string.upload_stall_ok
            }
        )
        UploadStall.NOT_RUNNING -> context.getString(
            when {
                kompakt -> R.string.upload_stall_not_running_kompakt
                speedGuard -> R.string.upload_stall_not_running_kompaktos
                else -> R.string.upload_stall_not_running
            },
            since,
        )
        UploadStall.NO_FIX -> context.getString(R.string.upload_stall_no_fix, since)
    }
    val action: (() -> Unit)? = when (stall) {
        UploadStall.NONE -> null
        UploadStall.NOT_RUNNING -> when {
            kompakt -> ({ openKompaktHelp(context) })
            speedGuard -> ({ if (!openSpeedGuard(context)) openAppSettings(context) })
            else -> ({ openAppSettings(context) })
        }
        // No fix: the location sources are chosen on the server screen.
        UploadStall.NO_FIX -> openServer
    }
    return Warning(
        context.getString(R.string.upload_stall_title),
        text,
        action?.let {
            context.getString(
                when {
                    stall == UploadStall.NOT_RUNNING && kompakt -> R.string.kompakt_help_button
                    stall == UploadStall.NOT_RUNNING && speedGuard -> R.string.speedguard_button
                    else -> R.string.background_restricted_button
                }
            )
        },
        action,
    )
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
