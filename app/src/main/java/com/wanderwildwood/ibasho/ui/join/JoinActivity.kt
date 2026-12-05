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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import com.mudita.mmd.components.buttons.ButtonMMD
import com.mudita.mmd.components.buttons.OutlinedButtonMMD
import com.mudita.mmd.components.text.TextMMD
import com.mudita.mmd.components.text_field.TextFieldMMD
import com.wanderwildwood.ibasho.R
import com.wanderwildwood.ibasho.data.Settings
import com.wanderwildwood.ibasho.data.SettingsRepository
import com.wanderwildwood.ibasho.family.FamilyRepository
import com.wanderwildwood.ibasho.family.InviteLink
import com.wanderwildwood.ibasho.family.SteadySharing
import com.wanderwildwood.ibasho.family.SteadyLogic
import com.wanderwildwood.ibasho.permissions.BatteryOptimizationsPermission
import com.wanderwildwood.ibasho.permissions.DoNotDisturbAccessPermission
import com.wanderwildwood.ibasho.permissions.LocationPermission
import com.wanderwildwood.ibasho.permissions.OverlayPermission
import com.wanderwildwood.ibasho.permissions.UnusedAppRestrictionsPermission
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
import kotlinx.coroutines.launch

/**
 * Joining a family from an invite, the way Life360's "join a circle" works (decided 2026-12-05:
 * as easy as possible to set up). The invite link fills in the server and its registration
 * token; the person types their name as the family should see it and a password of their own
 * (12-05: the phone no longer makes one). Then each permission the family needs is asked once,
 * on its own page, with one tap to the page that grants it, and a page already granted is
 * skipped. It ends on sharing with everyone here, ticked, and lands on the family.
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
        inviteFrom(intent)?.let {
            // Kept as the activity's intent too, so a recreated screen reads this newer link
            // rather than the one it was first opened with.
            setIntent(intent)
            linked = it
        }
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

private enum class Step { PASTE, NAME, PASSWORD, LOCATION, NOTIFICATIONS, BATTERY, UNUSED, DURASPEED, RING, SHARE }

/** Steps after the account is made, in order. A step whose need is already met is skipped. */
private val AFTER = listOf(
    Step.LOCATION, Step.NOTIFICATIONS, Step.BATTERY, Step.UNUSED, Step.DURASPEED, Step.RING, Step.SHARE,
)

/** What ringing a lost phone needs (RingCommand): to show over other apps, and Do Not Disturb access. */
private fun ringPermissions() = listOf(OverlayPermission(), DoNotDisturbAccessPermission())

private fun needed(context: Context, step: Step): Boolean = when (step) {
    Step.LOCATION -> !LocationPermission().isGranted(context)
    Step.NOTIFICATIONS -> !NotificationManagerCompat.from(context).areNotificationsEnabled()
    Step.BATTERY -> !BatteryOptimizationsPermission().isGranted(context) || isBackgroundRestricted(context)
    Step.UNUSED -> !UnusedAppRestrictionsPermission().isGranted(context)
    Step.DURASPEED -> isMuditaKompakt(context)
    Step.RING -> !ringPermissions().all { it.isGranted(context) }
    else -> true
}

@Composable
private fun JoinWizard(linked: InviteLink.Invite?, resumed: Int) {
    val activity = LocalContext.current as JoinActivity
    val settings = SettingsRepository.getInstance(activity)
    val joining by JoinRun.state.collectAsState()
    val busy = joining == JoinRun.State.Busy

    var server by rememberSaveable { mutableStateOf(linked?.server.orEmpty()) }
    var token by rememberSaveable { mutableStateOf(linked?.token.orEmpty()) }
    var from by rememberSaveable { mutableStateOf(linked?.from.orEmpty()) }
    // What was pasted, kept here so Back from the name page finds it still in the field.
    var pasted by rememberSaveable { mutableStateOf("") }
    // Where the wizard began, decided once: after a paste the server is filled in, and Back on
    // the name page should still go back to the paste page.
    val start by rememberSaveable { mutableStateOf(if (server.isEmpty()) Step.PASTE else Step.NAME) }
    // An account made by a join that was left before its last page picks up after the account:
    // the password page, then the permissions and sharing.
    var step by rememberSaveable {
        mutableStateOf(if (JoinRun.unfinished(activity) && !busy) Step.PASSWORD else start)
    }
    LaunchedEffect(Unit) {
        if (JoinRun.unfinished(activity) && !busy) {
            JoinRun.seen()
            if (JoinRun.needsAfterJoining(activity)) JoinRun.afterJoining(activity)
        }
    }
    // A second link before the account is made replaces the first.
    LaunchedEffect(linked) {
        if (linked != null && step <= Step.NAME && !settings.serverAccountExists() && !busy) {
            server = linked.server; token = linked.token; from = linked.from
            step = Step.NAME
        }
    }

    // Already in a family: an invite does not quietly move this phone to another one.
    if (step <= Step.NAME && !busy && joining != JoinRun.State.Joined && settings.serverAccountExists()) {
        AlreadyJoined(settings)
        return
    }

    // The location page opened again from the last page: its way on, and Back, go straight back
    // there rather than through the other permission pages a second time.
    var locationAgain by rememberSaveable { mutableStateOf(false) }

    fun nextAfter(current: Step) {
        if (current == Step.LOCATION && locationAgain) {
            locationAgain = false
            step = Step.SHARE
            return
        }
        val i = AFTER.indexOf(current)
        step = AFTER.drop(i + 1).firstOrNull { needed(activity, it) } ?: Step.SHARE
    }

    // Back walks back through the permission pages, but never to before the account was made.
    // On "You are in" it leaves the wizard for the main screen (12-05), which offers "Joining is
    // not finished. Tap to go on" until the last page is reached. While joining it waits.
    BackHandler {
        when (step) {
            Step.PASTE -> activity.finish()
            Step.NAME -> when {
                busy -> Unit
                start == Step.PASTE -> step = Step.PASTE
                else -> activity.finish()
            }
            Step.PASSWORD -> activity.land()
            Step.LOCATION -> if (locationAgain) nextAfter(Step.LOCATION) else {
                step = AFTER.take(AFTER.indexOf(step)).lastOrNull { needed(activity, it) } ?: Step.PASSWORD
            }
            else -> {
                val i = AFTER.indexOf(step)
                step = AFTER.take(i).lastOrNull { needed(activity, it) } ?: Step.PASSWORD
            }
        }
    }

    when (step) {
        Step.PASTE -> PasteStep(pasted, { pasted = it }) { invite ->
            server = invite.server; token = invite.token; from = invite.from; step = Step.NAME
        }
        Step.NAME -> NameStep(server, token, from, joining) { step = Step.PASSWORD }
        Step.PASSWORD -> PasswordStep(server) { nextAfter(Step.PASSWORD) }
        Step.LOCATION -> LocationStep(resumed) { nextAfter(Step.LOCATION) }
        Step.NOTIFICATIONS -> NotificationsStep(resumed) { nextAfter(Step.NOTIFICATIONS) }
        Step.BATTERY -> BatteryStep(resumed) { nextAfter(Step.BATTERY) }
        Step.UNUSED -> UnusedStep(resumed) { nextAfter(Step.UNUSED) }
        Step.DURASPEED -> DuraSpeedStep { nextAfter(Step.DURASPEED) }
        Step.RING -> RingStep(resumed) { nextAfter(Step.RING) }
        Step.SHARE -> ShareStep(resumed, onAllowLocation = { locationAgain = true; step = Step.LOCATION }) {
            JoinRun.finished(activity)
            activity.land()
        }
    }
}

/** A step: its words in a paged column, and its buttons fixed underneath, above the keyboard. */
@Composable
private fun Page(
    footer: @Composable ColumnScope.() -> Unit,
    content: LazyListScope.() -> Unit,
) {
    // The keyboard pushes the list up by pixels to keep the field in view; once it closes, the
    // page opens at its top again rather than mid-row with the heading out of sight.
    val state = rememberLazyListState()
    val keyboard = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    var hadKeyboard by remember { mutableStateOf(false) }
    LaunchedEffect(keyboard) {
        if (keyboard) hadKeyboard = true
        else if (hadKeyboard) {
            hadKeyboard = false
            state.scrollToItem(0)
        }
    }
    Column(modifier = Modifier.fillMaxSize()) {
        PagedColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            state = state,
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
private fun PasteStep(text: String, onText: (String) -> Unit, onInvite: (InviteLink.Invite) -> Unit) {
    val context = LocalContext.current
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
            if (clip.isNullOrBlank()) wrong = true else { onText(clip); use(clip) }
        }
        Main(R.string.setup_next, enabled = text.isNotBlank()) { use(text) }
    }) {
        item { Heading(stringResource(R.string.join_paste_title)) }
        item { Body(stringResource(R.string.join_paste_text)) }
        item {
            TextFieldMMD(
                modifier = Modifier.fillMaxWidth(),
                value = text,
                onValueChange = { onText(it); wrong = false },
                label = { TextMMD(stringResource(R.string.join_paste_field)) },
            )
        }
    }
}

/** What is typed: the name the others will see, and a password of the person's own. Joining happens here. */
@Composable
private fun NameStep(server: String, token: String, from: String, joining: JoinRun.State, onJoined: () -> Unit) {
    val context = LocalContext.current
    var name by rememberSaveable { mutableStateOf("") }
    // Kept only while this page is open: never saved anywhere (not even for a turn of the screen).
    var password by remember { mutableStateOf("") }
    var showPassword by rememberSaveable { mutableStateOf(false) }
    // The join runs outside this screen (JoinRun), so a screen turned or reopened while it runs
    // shows it still running and takes its answer.
    val busy = joining == JoinRun.State.Busy
    var problem by rememberSaveable { mutableStateOf<String?>(null) }
    val host = InviteLink.hostOf(server)

    LaunchedEffect(joining) {
        when (joining) {
            JoinRun.State.Joined -> {
                JoinRun.seen()
                password = ""
                onJoined()
            }
            is JoinRun.State.Failed -> {
                problem = joining.why
                JoinRun.seen()
            }
            else -> Unit
        }
    }

    fun join() {
        val names = JoinLogic.names(name)
        if (names == null) {
            problem = context.getString(R.string.join_name_wrong, InviteLink.NAME_MAX)
            return
        }
        val bad = JoinLogic.passwordProblem(password, name)
        if (bad != null) {
            problem = context.getString(
                when (bad) {
                    JoinLogic.PasswordProblem.EMPTY -> R.string.join_password_empty
                    JoinLogic.PasswordProblem.TOO_SHORT -> R.string.join_password_short
                    JoinLogic.PasswordProblem.SAME_AS_NAME -> R.string.join_password_is_name
                },
                JoinLogic.MIN_PASSWORD,
            )
            return
        }
        problem = null
        JoinRun.start(context, server, token, names.account, names.shown, password)
    }

    Page(footer = {
        problem?.let { TextMMD(it, fontWeight = FontWeight.Bold) }
        if (busy) TextMMD(stringResource(R.string.join_joining))
        Main(R.string.join_button, enabled = !busy && name.isNotBlank() && password.isNotEmpty()) { join() }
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
        // The server takes one word of letters, numbers and "-": say what it keeps.
        val names = JoinLogic.names(name)
        if (names != null && names.account != names.shown) {
            item { Body(stringResource(R.string.join_name_seen_as, names.account)) }
        }
        item {
            TextFieldMMD(
                modifier = Modifier.fillMaxWidth(),
                value = password,
                onValueChange = { password = it; problem = null },
                label = { TextMMD(stringResource(R.string.join_password_field)) },
                singleLine = true,
                enabled = !busy,
                visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            )
        }
        item {
            CheckRow(
                text = stringResource(R.string.join_password_show),
                checked = showPassword,
                enabled = !busy,
                onChange = { showPassword = it },
            )
        }
        item { Body(stringResource(R.string.join_password_note, JoinLogic.MIN_PASSWORD)) }
        item { Body(stringResource(R.string.join_privacy_text)) }
        item {
            Other(R.string.join_privacy_button) {
                openLink(context, "$server/privacy", context.getString(R.string.about_no_browser_address, "$host/privacy"))
            }
        }
    }
}

/** "You are in": the account is made; the permissions and sharing come next. */
@Composable
private fun PasswordStep(server: String, onNext: () -> Unit) {
    val context = LocalContext.current
    val settings = SettingsRepository.getInstance(context)
    // A join picked up again after the app was closed has no link: the address is the saved one.
    val shown = server.ifBlank { settings.get(Settings.SET_FMDSERVER_URL) as String }
    val account = settings.get(Settings.SET_FMDSERVER_ID) as String
    Page(footer = { Main(R.string.setup_next, onClick = onNext) }) {
        item { Heading(stringResource(R.string.join_password_title)) }
        item { Body(stringResource(R.string.join_in_text, account, InviteLink.hostOf(shown))) }
        item { Body(stringResource(R.string.join_in_next)) }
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
    // Approximate only: asking again only brings Android's "change to precise?" question, and
    // after two refusals nothing at all; the switch is on the app's settings page (hunt 12-05).
    val rough = resumed.let { perm.isApproximateOnly(activity) }
    AskStep(
        title = stringResource(R.string.join_location_title),
        text = stringResource(R.string.join_location_text),
        state = stringResource(
            when {
                fore && back -> R.string.join_location_all
                fore -> R.string.join_location_open_only
                rough -> R.string.join_location_rough
                else -> R.string.join_location_none
            }
        ),
        granted = fore && back,
        action = when {
            fore -> R.string.join_location_action_all
            rough -> R.string.join_open_settings
            else -> R.string.setup_allow
        },
        onAction = { if (!fore && rough) openAppSettings(activity) else perm.request(activity) },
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

/**
 * Ringing when lost, optional: without these two a ring from the server's web page fails and
 * nobody hears of it, so a phone joined the easy way could not be rung (hunt 12-05). Android
 * asks for each on its own page; "Allow" opens the next one still to do. "Not now" goes on.
 */
@Composable
private fun RingStep(resumed: Int, onNext: () -> Unit) {
    val activity = LocalContext.current as Activity
    val perms = ringPermissions()
    val granted = perms.map { p -> resumed.let { p.isGranted(activity) } }
    AskStep(
        title = stringResource(R.string.join_ring_title),
        text = stringResource(R.string.join_ring_text),
        state = stringResource(
            when {
                granted.all { it } -> R.string.join_ring_all
                granted.any { it } -> R.string.join_ring_half
                else -> R.string.join_ring_none
            }
        ),
        granted = granted.all { it },
        action = R.string.setup_allow,
        onAction = { perms.firstOrNull { !it.isGranted(activity) }?.request(activity) },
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

/**
 * The last step: sharing with everyone here now, ticked (decided 2026-12-05). With location
 * not allowed (refused, or "Not now" on its page) it says nothing is sent until it is, and offers
 * the location page again; the box stays ticked, so sharing starts once location is allowed.
 */
@Composable
private fun ShareStep(resumed: Int, onAllowLocation: () -> Unit, onDone: () -> Unit) {
    val context = LocalContext.current
    val canLocate = resumed.let { LocationPermission().isGranted(context) }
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
                // Everyone here now; anyone who joins later is ticked on a later look.
                repo.setEveryone(true)
                // Turns the regular upload on at the family pace when it was off; an upload goes
                // out at once.
                repo.setSharing(true)
                // Already on at another pace: the family pace, as before. (Setting the same pace
                // again would put off the upload just started.)
                if (SteadySharing.intervalMinutes(context) != SteadyLogic.FAMILY_PACE_MINUTES) {
                    SteadySharing.setEvery(context, SteadyLogic.FAMILY_PACE_MINUTES)
                }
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
            Body(
                stringResource(
                    when {
                        !share -> R.string.join_share_off_text
                        canLocate -> R.string.join_share_on_text
                        else -> R.string.join_share_no_location_text
                    }
                )
            )
        }
        if (share && !canLocate) item { Other(R.string.join_share_allow_location, enabled = !busy, onClick = onAllowLocation) }
    }
}
