package com.wanderwildwood.ibasho.ui.join

import android.app.Activity
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings as AndroidSettings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import com.mudita.mmd.components.buttons.ButtonMMD
import com.mudita.mmd.components.buttons.OutlinedButtonMMD
import com.mudita.mmd.components.text.TextMMD
import com.mudita.mmd.components.text_field.TextFieldMMD
import com.wanderwildwood.ibasho.R
import com.wanderwildwood.ibasho.data.EncryptedSettingsRepository
import com.wanderwildwood.ibasho.data.RegistrationTokenRepository
import com.wanderwildwood.ibasho.data.Settings
import com.wanderwildwood.ibasho.data.SettingsRepository
import com.wanderwildwood.ibasho.family.FamilyRepository
import com.wanderwildwood.ibasho.family.InviteLink
import com.wanderwildwood.ibasho.family.SteadySharing
import com.wanderwildwood.ibasho.net.FMD_SERVER_PROTO_V2
import com.wanderwildwood.ibasho.net.FmdServerApiV2RepoSpec
import com.wanderwildwood.ibasho.net.FmdServerApiV2Repository
import com.wanderwildwood.ibasho.net.ServerError
import com.wanderwildwood.ibasho.permissions.BatteryOptimizationsPermission
import com.wanderwildwood.ibasho.permissions.LocationPermission
import com.wanderwildwood.ibasho.permissions.UnusedAppRestrictionsPermission
import com.wanderwildwood.ibasho.push.PushChoice
import com.wanderwildwood.ibasho.services.ServerConnectivityCheckService
import com.wanderwildwood.ibasho.ui.FmdActivity
import com.wanderwildwood.ibasho.ui.MainActivity
import com.wanderwildwood.ibasho.ui.PagedColumn
import com.wanderwildwood.ibasho.ui.common.FmdTopAppBar
import com.wanderwildwood.ibasho.ui.family.CheckRow
import com.wanderwildwood.ibasho.ui.openLink
import com.wanderwildwood.ibasho.ui.theme.AppTheme
import com.wanderwildwood.ibasho.utils.log
import com.wanderwildwood.ibasho.warnings.isBackgroundRestricted
import com.wanderwildwood.ibasho.warnings.isMuditaKompakt
import com.wanderwildwood.ibasho.warnings.openAppSettings
import com.wanderwildwood.ibasho.warnings.openKompaktHelp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

/**
 * Joining a family from an invite, the way Life360's "join a circle" works (decided 2026-12-05:
 * as easy as possible to set up). The invite link fills in the server and its registration
 * token; the person types only their name. The phone makes a strong password itself and keeps
 * it; then each permission the family needs is asked once, on its own page, with one tap to the
 * page that grants it, and a page already granted is skipped. It ends on sharing with everyone
 * here, ticked, and lands on the family.
 *
 * Opened by the invite link (`…/whereabouts/join#…` or `ibasho://join#…`), or from the welcome
 * screen, where the invite can be pasted.
 */
class JoinActivity : FmdActivity() {

    // Bumped each time the screen comes back, so a permission granted on the phone's own
    // settings page is seen at once.
    private var resumed by mutableIntStateOf(0)

    /** The invite the link brought, read again when a second link arrives while this is open. */
    private var linked by mutableStateOf<InviteLink.Invite?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        linked = inviteFrom(intent)
        setContent {
            AppTheme {
                Scaffold(topBar = {
                    FmdTopAppBar(R.string.join_title) { onBackPressedDispatcher.onBackPressed() }
                }) { pad ->
                    Box(modifier = Modifier.padding(pad).imePadding()) { JoinWizard(linked, resumed) }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        inviteFrom(intent)?.let { linked = it }
    }

    override fun onResume() {
        super.onResume()
        resumed++
    }

    private fun inviteFrom(intent: Intent?): InviteLink.Invite? {
        val text = intent?.dataString ?: intent?.getStringExtra(Intent.EXTRA_TEXT) ?: return null
        return InviteLink.parse(text)
    }

    /** Done: the family, as the first screen, with nothing of the wizard behind it. */
    fun land() {
        startActivity(
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        )
        finish()
    }
}

private enum class Step { PASTE, NAME, PASSWORD, LOCATION, NOTIFICATIONS, BATTERY, UNUSED, DURASPEED, SHARE }

/** Steps after the account is made, in order. A step whose need is already met is skipped. */
private val AFTER = listOf(Step.LOCATION, Step.NOTIFICATIONS, Step.BATTERY, Step.UNUSED, Step.DURASPEED, Step.SHARE)

private fun needed(context: Context, step: Step): Boolean = when (step) {
    Step.LOCATION -> !LocationPermission().isGranted(context)
    Step.NOTIFICATIONS -> !NotificationManagerCompat.from(context).areNotificationsEnabled()
    Step.BATTERY -> !BatteryOptimizationsPermission().isGranted(context) || isBackgroundRestricted(context)
    Step.UNUSED -> !UnusedAppRestrictionsPermission().isGranted(context)
    Step.DURASPEED -> isMuditaKompakt(context)
    else -> true
}

@Composable
private fun JoinWizard(linked: InviteLink.Invite?, resumed: Int) {
    val activity = LocalContext.current as JoinActivity
    val settings = SettingsRepository.getInstance(activity)

    var server by rememberSaveable { mutableStateOf(linked?.server.orEmpty()) }
    var token by rememberSaveable { mutableStateOf(linked?.token.orEmpty()) }
    var from by rememberSaveable { mutableStateOf(linked?.from.orEmpty()) }
    // Where the wizard began, decided once: after a paste the server is filled in, and Back on
    // the name page should still go back to the paste page.
    val start by rememberSaveable { mutableStateOf(if (server.isEmpty()) Step.PASTE else Step.NAME) }
    var step by rememberSaveable { mutableStateOf(start) }
    // A second link before the account is made replaces the first.
    LaunchedEffect(linked) {
        if (linked != null && step <= Step.NAME && !settings.serverAccountExists()) {
            server = linked.server; token = linked.token; from = linked.from
            step = Step.NAME
        }
    }

    // Already in a family: an invite does not quietly move this phone to another one.
    if (step <= Step.NAME && settings.serverAccountExists()) {
        AlreadyJoined(settings)
        return
    }

    fun nextAfter(current: Step) {
        val i = AFTER.indexOf(current)
        step = AFTER.drop(i + 1).firstOrNull { needed(activity, it) } ?: Step.SHARE
    }

    // Back walks back through the permission pages, but never to before the account was made:
    // from the password page it lands on the family, which is already there.
    BackHandler {
        when (step) {
            Step.PASTE -> activity.finish()
            Step.NAME -> if (start == Step.PASTE) {
                server = ""; token = ""; from = ""; step = Step.PASTE
            } else activity.finish()
            Step.PASSWORD -> activity.land()
            else -> {
                val i = AFTER.indexOf(step)
                step = AFTER.take(i).lastOrNull { needed(activity, it) } ?: Step.PASSWORD
            }
        }
    }

    when (step) {
        Step.PASTE -> PasteStep { invite ->
            server = invite.server; token = invite.token; from = invite.from; step = Step.NAME
        }
        Step.NAME -> NameStep(server, token, from) { step = Step.PASSWORD }
        Step.PASSWORD -> PasswordStep(server) { nextAfter(Step.PASSWORD) }
        Step.LOCATION -> LocationStep(resumed) { nextAfter(Step.LOCATION) }
        Step.NOTIFICATIONS -> NotificationsStep(resumed) { nextAfter(Step.NOTIFICATIONS) }
        Step.BATTERY -> BatteryStep(resumed) { nextAfter(Step.BATTERY) }
        Step.UNUSED -> UnusedStep(resumed) { nextAfter(Step.UNUSED) }
        Step.DURASPEED -> DuraSpeedStep { nextAfter(Step.DURASPEED) }
        Step.SHARE -> ShareStep { activity.land() }
    }
}

/** A step: its words in a paged column, and its buttons fixed underneath, above the keyboard. */
@Composable
private fun Page(
    footer: @Composable ColumnScope.() -> Unit,
    content: LazyListScope.() -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        PagedColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(start = 20.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
            showCutRow = true,
        )
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            content = footer,
        )
    }
}

@Composable
private fun Heading(text: String) =
    TextMMD(text, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyLarge)

@Composable
private fun Body(text: String) = TextMMD(text, style = MaterialTheme.typography.bodyLarge)

@Composable
private fun Main(@StringRes label: Int, enabled: Boolean = true, onClick: () -> Unit) =
    ButtonMMD(modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = enabled, onClick = onClick) {
        TextMMD(stringResource(label))
    }

@Composable
private fun Other(@StringRes label: Int, enabled: Boolean = true, onClick: () -> Unit) =
    OutlinedButtonMMD(modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = enabled, onClick = onClick) {
        TextMMD(stringResource(label))
    }

@Composable
private fun AlreadyJoined(settings: SettingsRepository) {
    val activity = LocalContext.current as JoinActivity
    val name = settings.get(Settings.SET_FMDSERVER_ID) as String
    val host = InviteLink.hostOf(settings.get(Settings.SET_FMDSERVER_URL) as String)
    Page(footer = { Main(R.string.join_to_family) { activity.land() } }) {
        item { Heading(stringResource(R.string.join_already_title)) }
        item { Body(stringResource(R.string.join_already_text, name, host)) }
    }
}

/** No link: the whole invite message pasted in, or the link alone. */
@Composable
private fun PasteStep(onInvite: (InviteLink.Invite) -> Unit) {
    val context = LocalContext.current
    var text by rememberSaveable { mutableStateOf("") }
    var wrong by rememberSaveable { mutableStateOf(false) }
    fun use(s: String) {
        val invite = InviteLink.parse(s)
        if (invite == null) wrong = true else onInvite(invite)
    }
    Page(footer = {
        if (wrong) TextMMD(stringResource(R.string.join_paste_wrong), fontWeight = FontWeight.Bold)
        Other(R.string.join_paste_button) {
            val clip = (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                .primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()
            if (clip.isNullOrBlank()) wrong = true else { text = clip; use(clip) }
        }
        Main(R.string.setup_next, enabled = text.isNotBlank()) { use(text) }
    }) {
        item { Heading(stringResource(R.string.join_paste_title)) }
        item { Body(stringResource(R.string.join_paste_text)) }
        item {
            TextFieldMMD(
                modifier = Modifier.fillMaxWidth(),
                value = text,
                onValueChange = { text = it; wrong = false },
                label = { TextMMD(stringResource(R.string.join_paste_field)) },
            )
        }
    }
}

/** The one thing typed: the name the others will see. Joining happens here. */
@Composable
private fun NameStep(server: String, token: String, from: String, onJoined: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by rememberSaveable { mutableStateOf("") }
    // Not saveable: a recreated screen has lost the call that was running, so it starts idle.
    var busy by remember { mutableStateOf(false) }
    var problem by rememberSaveable { mutableStateOf<String?>(null) }
    val host = InviteLink.hostOf(server)

    fun join() {
        val clean = InviteLink.cleanName(name)
        if (clean == null) {
            problem = context.getString(R.string.join_name_wrong, InviteLink.NAME_MAX)
            return
        }
        busy = true
        problem = null
        scope.launch {
            problem = register(context, server, token, clean)
            busy = false
            if (problem == null) onJoined()
        }
    }

    Page(footer = {
        problem?.let { TextMMD(it, fontWeight = FontWeight.Bold) }
        if (busy) TextMMD(stringResource(R.string.join_joining))
        Main(R.string.join_button, enabled = !busy && name.isNotBlank()) { join() }
    }) {
        item {
            Heading(
                if (from.isNotEmpty()) stringResource(R.string.join_from_title, from)
                else stringResource(R.string.join_title_plain)
            )
        }
        item { Body(stringResource(R.string.join_name_text, host)) }
        item {
            TextFieldMMD(
                modifier = Modifier.fillMaxWidth(),
                value = name,
                onValueChange = { name = it; problem = null },
                label = { TextMMD(stringResource(R.string.join_name_field)) },
                singleLine = true,
                enabled = !busy,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
            )
        }
        // The server takes letters, numbers and "-" only: say what the others will see.
        val seenAs = InviteLink.cleanName(name)
        if (seenAs != null && seenAs != name.trim()) {
            item { Body(stringResource(R.string.join_name_seen_as, seenAs)) }
        }
        item { Body(stringResource(R.string.join_privacy_text)) }
        item {
            Other(R.string.join_privacy_button) {
                openLink(context, "$server/privacy", context.getString(R.string.about_no_browser_address, "$host/privacy"))
            }
        }
    }
}

/**
 * Makes the account with a password the phone makes itself, and keeps that password. Returns
 * null when it worked, or the words saying why not.
 */
private suspend fun register(context: Context, server: String, token: String, name: String): String? {
    val settings = SettingsRepository.getInstance(context)
    val password = InviteLink.makePassword()
    // The API reads the address from settings, as the server screen sets it. Put back if
    // joining fails, so a later setup without an invite starts from what was there.
    val before = settings.get(Settings.SET_FMDSERVER_URL) as String
    settings.set(Settings.SET_FMDSERVER_URL, server)
    val error: ServerError? = withContext(Dispatchers.IO) {
        suspendCancellableCoroutine { cont ->
            FmdServerApiV2Repository.getInstance(FmdServerApiV2RepoSpec(context)).register(
                name, password, token,
                { cont.resume(null) },
                { cont.resume(it) },
            )
        }
    }
    if (error != null) {
        context.log().w("Join", "Joining failed: ${error.statusCode} ${error.message}")
        settings.set(Settings.SET_FMDSERVER_URL, before)
        return when {
            error.statusCode == 401 -> context.getString(R.string.join_error_token)
            // The server answers a name it already has (or cannot take) with 400; the app's own
            // request is otherwise always well formed.
            error.statusCode == 400 ->
                context.getString(R.string.join_error_name, name)
            error.statusCode == null -> context.getString(R.string.join_error_reach, InviteLink.hostOf(server))
            else -> context.getString(R.string.join_error_other, error.statusCode)
        }
    }
    if (!settings.serverAccountExists()) {
        settings.set(Settings.SET_FMDSERVER_URL, before)
        return context.getString(R.string.server_login_no_user_id)
    }
    // The token made an account, so it is good: kept for this phone's own invites.
    RegistrationTokenRepository.getInstance(context).set(server, token)

    EncryptedSettingsRepository.getInstance(context).setAccountPassword(password)
    // What a registration through the server screen sets up, without its nudges.
    settings.set(Settings.SET_FMD_CRYPT_PROTO, FMD_SERVER_PROTO_V2)
    settings.set(Settings.SET_FMD_SERVER_LAST_CONNECTIVITY_UNIX_TIME, System.currentTimeMillis())
    settings.set(Settings.SET_SETUP_MODE, Settings.VAL_SETUP_SERVER)
    settings.set(Settings.SET_SETUP_GUIDE_DONE, true)
    // A phone in a family already talks to its server every half hour, so the daily-ish check
    // that the server is still there costs no privacy; on by default here, unlike a plain setup.
    if ((settings.get(Settings.SET_FMD_SERVER_CONNECTIVITY_CHECK_INTERVAL_HOURS) as Number).toLong() <= 0L) {
        settings.set(Settings.SET_FMD_SERVER_CONNECTIVITY_CHECK_INTERVAL_HOURS, CONNECTIVITY_CHECK_HOURS)
    }
    ServerConnectivityCheckService.scheduleJob(context)
    if (PushChoice.get(context) == PushChoice.BUILT_IN) PushChoice.useBuiltIn(context)
    return null
}

/** The password, shown once, with where it matters. */
@Composable
private fun PasswordStep(server: String, onNext: () -> Unit) {
    val context = LocalContext.current
    val password = EncryptedSettingsRepository.getInstance(context).getAccountPassword()
    Page(footer = { Main(R.string.setup_next, onClick = onNext) }) {
        item { Heading(stringResource(R.string.join_password_title)) }
        item { Body(stringResource(R.string.join_password_text)) }
        item { TextMMD(password, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge) }
        item { Body(stringResource(R.string.join_password_where, InviteLink.hostOf(server))) }
        item { Body(stringResource(R.string.join_password_again)) }
    }
}

/** One permission page: what it is for, where it stands, one tap to grant it, and on. */
@Composable
private fun AskStep(
    title: String,
    text: String,
    state: String,
    granted: Boolean,
    @StringRes action: Int,
    onAction: () -> Unit,
    onNext: () -> Unit,
) {
    // The way on is the strong button: "Allow" until it is granted, then "Next"; "Not now" is
    // the quiet one beneath.
    Page(footer = {
        if (granted) {
            Main(R.string.setup_next, onClick = onNext)
        } else {
            Main(action, onClick = onAction)
            Other(R.string.join_not_now, onClick = onNext)
        }
    }) {
        item { Heading(title) }
        item { Body(text) }
        item { TextMMD(state, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyLarge) }
    }
}

@Composable
private fun LocationStep(resumed: Int, onNext: () -> Unit) {
    val activity = LocalContext.current as Activity
    val perm = LocationPermission()
    val fore = resumed.let { perm.isForegroundGranted(activity) }
    val back = resumed.let { perm.isBackgroundGranted(activity) }
    AskStep(
        title = stringResource(R.string.join_location_title),
        text = stringResource(R.string.join_location_text),
        state = stringResource(
            when {
                fore && back -> R.string.join_location_all
                fore -> R.string.join_location_open_only
                else -> R.string.join_location_none
            }
        ),
        granted = fore && back,
        action = if (fore) R.string.join_location_action_all else R.string.setup_allow,
        onAction = { perm.request(activity) },
        onNext = onNext,
    )
}

@Composable
private fun NotificationsStep(resumed: Int, onNext: () -> Unit) {
    val activity = LocalContext.current as Activity
    val on = resumed.let { NotificationManagerCompat.from(activity).areNotificationsEnabled() }
    AskStep(
        title = stringResource(R.string.join_notes_title),
        text = stringResource(R.string.join_notes_text),
        state = stringResource(if (on) R.string.setup_allowed else R.string.join_notes_off),
        granted = on,
        action = R.string.join_open_settings,
        onAction = {
            if (Build.VERSION.SDK_INT >= 33) {
                activity.requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 42034)
            } else {
                activity.startActivity(
                    Intent(AndroidSettings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(AndroidSettings.EXTRA_APP_PACKAGE, activity.packageName)
                )
            }
        },
        onNext = onNext,
    )
}

@Composable
private fun BatteryStep(resumed: Int, onNext: () -> Unit) {
    val activity = LocalContext.current as Activity
    val unrestricted = resumed.let { BatteryOptimizationsPermission().isGranted(activity) }
    val restricted = resumed.let { isBackgroundRestricted(activity) }
    AskStep(
        title = stringResource(R.string.join_battery_title),
        text = stringResource(R.string.join_battery_text),
        state = stringResource(
            when {
                restricted -> R.string.join_battery_restricted
                unrestricted -> R.string.setup_allowed
                else -> R.string.join_battery_optimized
            }
        ),
        granted = unrestricted && !restricted,
        action = if (!unrestricted) R.string.setup_allow else R.string.join_open_settings,
        onAction = {
            when {
                !unrestricted -> BatteryOptimizationsPermission().request(activity)
                // A Kompakt's App info has no Battery page; DuraSpeed's page is the next step.
                isMuditaKompakt(activity) -> openKompaktHelp(activity)
                else -> openAppSettings(activity)
            }
        },
        onNext = onNext,
    )
}

/** Android's "remove permissions if unused" would take location back from an app that is never opened. */
@Composable
private fun UnusedStep(resumed: Int, onNext: () -> Unit) {
    val activity = LocalContext.current as Activity
    val kept = resumed.let { UnusedAppRestrictionsPermission().isGranted(activity) }
    AskStep(
        title = stringResource(R.string.join_unused_title),
        text = stringResource(R.string.join_unused_text),
        state = stringResource(if (kept) R.string.join_unused_off else R.string.join_unused_on),
        granted = kept,
        action = R.string.join_open_settings,
        onAction = { UnusedAppRestrictionsPermission().request(activity) },
        onNext = onNext,
    )
}

/** DuraSpeed's switch cannot be read by another app, so this page is shown once and trusted. */
@Composable
private fun DuraSpeedStep(onNext: () -> Unit) {
    val context = LocalContext.current
    Page(footer = {
        Other(R.string.kompakt_help_button) { openKompaktHelp(context) }
        Main(R.string.setup_next, onClick = onNext)
    }) {
        item { Heading(stringResource(R.string.join_duraspeed_title)) }
        item { Body(stringResource(R.string.join_duraspeed_text)) }
        item { Body(stringResource(R.string.join_duraspeed_note)) }
    }
}

/** The last step: sharing with everyone here now, ticked (decided 2026-12-05). */
@Composable
private fun ShareStep(onDone: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var share by rememberSaveable { mutableStateOf(true) }
    // Not saveable: a recreated screen has lost the call that was running, so it starts idle.
    var busy by remember { mutableStateOf(false) }
    var failed by rememberSaveable { mutableStateOf(false) }

    fun finish() {
        if (!share || failed) {
            onDone()
            return
        }
        busy = true
        scope.launch {
            try {
                val repo = FamilyRepository.getInstance(context)
                // Everyone here now; anyone who joins later is asked about first.
                repo.setEveryone(true)
                repo.setSharing(true)
                // Steady sharing at a family pace; an upload goes out at once.
                SteadySharing.setEvery(context, SHARE_EVERY_MINUTES)
                onDone()
            } catch (e: Exception) {
                context.log().w("Join", "Turning sharing on failed: ${e.message}")
                failed = true
            }
            busy = false
        }
    }

    Page(footer = {
        if (busy) TextMMD(stringResource(R.string.family_saving))
        if (failed) TextMMD(stringResource(R.string.join_share_failed), fontWeight = FontWeight.Bold)
        Main(if (failed) R.string.join_finish_anyway else R.string.setup_finish, enabled = !busy) { finish() }
    }) {
        item { Heading(stringResource(R.string.join_share_title)) }
        item {
            CheckRow(
                text = stringResource(R.string.join_share_everyone),
                checked = share,
                enabled = !busy,
                onChange = { share = it; failed = false },
            )
        }
        item {
            Body(stringResource(if (share) R.string.join_share_on_text else R.string.join_share_off_text))
        }
    }
}

/** How often a joined phone checks that its server is still there. */
private const val CONNECTIVITY_CHECK_HOURS = 12L

/** How often a phone that joins from an invite sends its place: Life360-like, kind to the battery. */
private const val SHARE_EVERY_MINUTES = 30L
