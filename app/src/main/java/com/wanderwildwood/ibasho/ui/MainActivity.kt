package com.wanderwildwood.ibasho.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mudita.mmd.components.buttons.ButtonMMD
import com.mudita.mmd.components.buttons.OutlinedButtonMMD
import com.mudita.mmd.components.text.TextMMD
import com.mudita.mmd.components.top_app_bar.TopAppBarMMD
import com.wanderwildwood.ibasho.R
import com.wanderwildwood.ibasho.data.FmdLocation
import com.wanderwildwood.ibasho.data.Settings
import com.wanderwildwood.ibasho.data.SettingsRepository
import com.wanderwildwood.ibasho.family.FamilyLogic.Seen
import com.wanderwildwood.ibasho.family.AskLogic
import com.wanderwildwood.ibasho.family.FamilyAsks
import com.wanderwildwood.ibasho.family.FamilyRepository
import com.wanderwildwood.ibasho.family.HomeLogic
import com.wanderwildwood.ibasho.family.SteadySharing
import com.wanderwildwood.ibasho.net.MinRequiredVersionResult
import com.wanderwildwood.ibasho.net.ServerCommandDownloader
import com.wanderwildwood.ibasho.net.isMinRequiredVersion
import com.wanderwildwood.ibasho.push.ConnectionPause
import com.wanderwildwood.ibasho.push.PushChoice
import com.wanderwildwood.ibasho.ui.common.EInkAlertDialogBuilder
import com.wanderwildwood.ibasho.ui.family.FamilyActivity
import com.wanderwildwood.ibasho.ui.family.rememberMinuteClock
import com.wanderwildwood.ibasho.ui.family.AtPlace
import com.wanderwildwood.ibasho.ui.family.PersonActivity
import com.wanderwildwood.ibasho.ui.family.askLineText
import com.wanderwildwood.ibasho.ui.family.atPlaceText
import com.wanderwildwood.ibasho.ui.family.FollowUpAsks
import com.wanderwildwood.ibasho.ui.family.placesNow
import com.wanderwildwood.ibasho.ui.family.seenLine
import com.wanderwildwood.ibasho.ui.family.stateText
import com.wanderwildwood.ibasho.ui.family.whereText
import com.wanderwildwood.ibasho.ui.join.InviteActivity
import com.wanderwildwood.ibasho.ui.join.JoinActivity
import com.wanderwildwood.ibasho.ui.join.JoinRun
import com.wanderwildwood.ibasho.permissions.LocationPermission
import com.wanderwildwood.ibasho.ui.settings.AddAccountActivity
import com.wanderwildwood.ibasho.ui.settings.FMDServerActivity
import com.wanderwildwood.ibasho.ui.settings.SettingsActivity
import com.wanderwildwood.ibasho.ui.setup.SetupGuideActivity
import com.wanderwildwood.ibasho.ui.theme.AppTheme
import com.wanderwildwood.ibasho.warnings.showDialogMissingUnifiedPush
import com.wanderwildwood.ibasho.ui.protov2wizard.ProtoV2WizardActivity
import java.util.Locale

/**
 * The first screen: the family, one entry a person, with where each one was last (decided
 * 2026-12-05: Family is the main screen). Finding this phone, the screen that used to open
 * here, is a row in Settings. Without a server account it greets a new install and leads into
 * the setup guide instead.
 *
 * Loads when opened, when it comes back after a minute away, and when pulled down or asked.
 * Nothing runs in the background from here.
 */
class MainActivity : FmdActivity() {

    /** Bumped each time the screen comes back, so what may have changed meanwhile is read again. */
    private var resumes by mutableIntStateOf(0)

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val settings = SettingsRepository.getInstance(this)

        // The crash screen may have run in its own process: read the flag from disk, or the two
        // could pass the person back and forth.
        settings.load()
        if ((settings.get(Settings.SET_APP_CRASHED_LOG_ENTRY) as Number).toInt() == 1) {
            startActivity(Intent(this, CrashedActivity::class.java))
            finish()
            return
        }

        // An install already set up is counted as done rather than walked through what it has.
        if (!(settings.get(Settings.SET_SETUP_GUIDE_DONE) as Boolean) &&
            (settings.serverAccountExists() || settings.get(Settings.SET_FIRST_TIME_CONTACT_ADDED) as Boolean)
        ) {
            settings.set(Settings.SET_SETUP_GUIDE_DONE, true)
        }

        if (savedInstanceState == null && settings.serverAccountExists()) serverChecks()

        setContent {
            AppTheme {
                Scaffold(topBar = {
                    TopAppBarMMD(
                        title = { TextMMD(stringResource(R.string.app_name)) },
                        actions = {
                            IconButton(onClick = { showAboutDialog(this@MainActivity) }) {
                                Icon(painterResource(R.drawable.ic_info), stringResource(R.string.home_about))
                            }
                            IconButton(onClick = { open(SettingsActivity::class.java) }) {
                                Icon(
                                    painterResource(R.drawable.ic_settings),
                                    stringResource(R.string.home_settings),
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                        },
                    )
                }) { pad ->
                    Box(Modifier.padding(pad)) { HomeScreen(resumes) }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        resumes++
        // Location allowed from App info, say: the first place goes now, not in half an hour.
        SteadySharing.catchUp(this)
    }

    /** What opening the app always did for a phone with a server: kept from the old first screen. */
    private fun serverChecks() {
        isMinRequiredVersion(this) { result ->
            if (result is MinRequiredVersionResult.ServerOutdated) {
                val text = getString(R.string.server_version_upgrade_required_text)
                    .replace("{CURRENT}", result.actualVersion)
                    .replace("{MIN}", result.minRequiredVersion)
                EInkAlertDialogBuilder(this)
                    .setTitle(getString(R.string.server_version_upgrade_required_title))
                    .setMessage(text)
                    .setPositiveButton(getString(R.string.Ok), null)
                    .setCancelable(false)
                    .show()
            }
        }
        ServerCommandDownloader(this).download()
        // An ask whose push went astray is answered when the app opens.
        FamilyAsks.check(this)
        if (!PushChoice.isSetUp(this)) {
            showDialogMissingUnifiedPush(this) {
                startActivity(Intent(this, FMDServerActivity::class.java))
            }
        }
    }
}

@Composable
private fun HomeScreen(resumes: Int) {
    val context = LocalContext.current
    val settings = remember { SettingsRepository.getInstance(context) }
    val repo = remember { FamilyRepository.getInstance(context) }
    val account = remember(resumes) { settings.serverAccountExists() }
    val guideDone = remember(resumes) { settings.get(Settings.SET_SETUP_GUIDE_DONE) as Boolean }
    val available = remember(resumes) { repo.isAvailable() }
    when {
        !account && !guideDone -> Welcome()
        !account -> Notice(
            R.string.home_no_server_text,
            R.string.home_join_invite to { context.open(JoinActivity::class.java) },
            R.string.home_join_server to { context.open(AddAccountActivity::class.java) },
            R.string.Settings_This_Phone to { context.open(ThisPhoneActivity::class.java) },
        )
        // An account from before family sharing (protocol v1). The upgrade itself, then the
        // Server screen for anything else (hunt 7: "on the current protocol" said nothing of
        // what to do).
        !available -> Notice(
            R.string.home_needs_current_text,
            R.string.home_upgrade_account to { context.open(ProtoV2WizardActivity::class.java) },
            R.string.family_server_settings to { context.open(FMDServerActivity::class.java) },
        )
        else -> People(resumes)
    }
}

private fun Context.open(cls: Class<*>) = startActivity(Intent(this, cls))

/** Whether the server has taken a place from this phone at all. */
private fun firstPlaceSent(settings: SettingsRepository): Boolean = settings.firstPlaceSent()

/**
 * A new install, before the setup guide has run: what this is, and the ways in. Joining from an
 * invite comes first (the join slice, 2026-12-05): that is how most people arrive.
 */
@Composable
private fun Welcome() {
    val context = LocalContext.current
    Column(
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        TextMMD(
            stringResource(R.string.home_welcome_title),
            fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.bodyLarge,
        )
        TextMMD(stringResource(R.string.home_welcome_text), style = MaterialTheme.typography.bodyLarge)
        ButtonMMD(
            modifier = Modifier.fillMaxWidth(),
            onClick = { context.open(JoinActivity::class.java) },
        ) { TextMMD(stringResource(R.string.home_join_invite)) }
        TextMMD(stringResource(R.string.home_join_invite_note), style = MaterialTheme.typography.bodyLarge)
        OutlinedButtonMMD(
            modifier = Modifier.fillMaxWidth(),
            onClick = { context.open(SetupGuideActivity::class.java) },
        ) { TextMMD(stringResource(R.string.home_get_started)) }
    }
}

/** A short text and the buttons that lead on from it. */
@Composable
private fun Notice(text: Int, vararg buttons: Pair<Int, () -> Unit>) {
    Column(
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        TextMMD(stringResource(text), style = MaterialTheme.typography.bodyLarge)
        for ((label, action) in buttons) {
            OutlinedButtonMMD(modifier = Modifier.fillMaxWidth(), onClick = action) {
                TextMMD(stringResource(label))
            }
        }
    }
}

/** A look older than this is taken again when the screen comes back. */
private const val STALE_MILLIS = 60_000L

@Composable
private fun People(resumes: Int) {
    val context = LocalContext.current
    val settings = remember { SettingsRepository.getInstance(context) }
    val repo = remember { FamilyRepository.getInstance(context) }

    var look by remember { mutableStateOf(repo.lastLook) }
    var looking by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var reloads by remember { mutableIntStateOf(0) }
    // "Where are you now?": when the last round of asking began (0: none yet), and a tick for
    // each follow-up look, so a look that changed nothing still updates the lines.
    var askedAt by remember { mutableStateOf(0L) }
    var asking by remember { mutableStateOf(false) }
    var ticks by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()

    // A pull or a press while it is still looking waits for that look instead of starting over.
    fun again() {
        if (!looking) reloads++
    }

    /**
     * Asks every phone the server says can be asked; the others get their standing line ("updates
     * on its own"). Then a few short looks pick up the fresh places as they come.
     */
    fun askAll(l: FamilyRepository.Look) {
        if (asking || looking) return
        asking = true
        scope.launch {
            val rows = HomeLogic.order(l.rows, l.me)
            for (row in rows) {
                val keyChanged = row.keyChanged || row.seen == Seen.KeyChanged
                if (AskLogic.askable(row.person, keyChanged)) repo.ask(row.person.name)
                // A changed key: their entry already says so, and Trust is on their screen.
                else if (!keyChanged) AskLogic.standing(row.person)?.let { repo.noteStanding(row.person.name, it) }
            }
            asking = false
            askedAt = System.currentTimeMillis()
            // The lines read what was asked, which is not screen state: redraw them now, not
            // only at the first follow-up look 15 s later (final check 12-05).
            ticks++
        }
    }

    // A few short looks after asking, only while this screen is showing.
    FollowUpAsks(repo, askedAt) { l ->
        if (l != null) {
            look = l
            failed = false
        }
        ticks++
    }

    LaunchedEffect(resumes) {
        repo.lastLook?.let { look = it }
        if (System.currentTimeMillis() - repo.lastLookAt > STALE_MILLIS) again()
    }
    LaunchedEffect(reloads) {
        if (reloads == 0) return@LaunchedEffect
        looking = true
        try {
            look = repo.look()
            failed = false
        } catch (e: Exception) {
            failed = true
        }
        looking = false
    }

    // Ages tick each minute while the screen shows, and on each return (hunt 12-05: "15 min
    // ago" stayed put on a screen left open); a follow-up look after asking moves them too.
    // Each new look reads the clock again: this phone's own place may have been taken after the
    // last tick (hunt 6: a fresh fix read as "At 37.388, -122.082" until the next minute).
    val clock = rememberMinuteClock()
    val now = remember(clock, ticks, resumes, look) { System.currentTimeMillis() }
    val self: FmdLocation? = remember(now, look) {
        settings.getLastKnownLocation()?.takeIf { HomeLogic.selfUsable(now, it.timeMillis) }
    }
    val miles = remember { HomeLogic.usesMiles(Locale.getDefault().country) }
    val sharing = remember(resumes, look) { repo.isSharing }
    val chosen = remember(resumes, look) { repo.chosen }
    val everyone = remember(resumes, look) { repo.everyoneChosen }
    // Someone new on the server is asked about here, never shared with on their own (a
    // registration token in a forwarded invite must not be enough to see anyone's place).
    var answered by remember { mutableIntStateOf(0) }
    val newcomers = remember(resumes, look, answered) { if (sharing) repo.newcomers else emptyList() }
    val otherWarnings = remember(resumes) { setupWarningsOtherThanLocation(context) }
    val needsLocation = remember(resumes) { sharingNeedsLocation(context) }
    val canLocate = remember(resumes) { LocationPermission().isGranted(context) }
    val connectionOff = remember(resumes, clock) { ConnectionPause.isPaused(context) }
    val uploadsOn = remember(resumes, look) { SteadySharing.uploadsOn(context) }
    var sentSeen by remember { mutableIntStateOf(0) }
    val sentOnce = remember(resumes, look, sentSeen) { firstPlaceSent(settings) }
    // "Not sent yet" turns into "shared with ..." when the first upload lands: a minute or so
    // after location is allowed. Only the setting is read, while this screen is showing.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(sentOnce, sharing, canLocate) {
        if (sentOnce || !sharing || !canLocate) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            repeat(36) {
                delay(5_000)
                if (firstPlaceSent(settings)) {
                    sentSeen++
                    return@repeatOnLifecycle
                }
            }
        }
    }
    val unfinished = remember(resumes) { JoinRun.unfinished(context) }
    val atPlaces = remember(resumes, look) { placesNow(context, look) }

    Column(Modifier.fillMaxSize()) {
        PagedColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(top = 4.dp, bottom = 4.dp),
            onPullAtTop = { again() },
            showCutRow = true,
        ) {
            // No keys on these items: a keyed list keeps whichever item was on screen in view, so the
            // first look would open on its last line. Unkeyed, it stays at the top.
            val l = look
            // A join left before its last page: the permissions and sharing are still to do.
            if (unfinished) item {
                Line(stringResource(R.string.home_finish_join)) { context.open(JoinActivity::class.java) }
                DottedRule(start = 20.dp)
            }
            if (failed) item { Line(stringResource(R.string.home_load_failed)) }
            // Problems that stop the family seeing this phone come first, not after everyone
            // (hunt 12-05: on a long list they sat on the last page, unseen).
            if (HomeLogic.showAttention(otherWarnings, needsLocation, placeLineShown = l != null)) item {
                Line(stringResource(R.string.home_attention)) { context.open(SetupWarningsActivity::class.java) }
                DottedRule(start = 20.dp)
            }
            if (l == null) {
                if (looking) item { Line(stringResource(R.string.home_looking)) }
            } else {
                val rows = HomeLogic.order(l.rows, l.me)
                val mine = HomeLogic.myPlace(
                    sharing, chosen, rows.map { it.person.name }, everyone, canLocate, sentOnce, connectionOff, uploadsOn,
                )
                val mineFirst = HomeLogic.myPlaceFirst(mine)
                if (mineFirst) item {
                    MyPlaceLine(mine)
                    DottedRule(start = 20.dp)
                }
                if (rows.isEmpty()) item { Line(stringResource(R.string.home_empty)) }
                // Someone new is asked about first, on the first page: nothing is sealed to them
                // until someone here says yes, so a question at the end of the list could go
                // unseen for good (hunt 12-05).
                newcomers.forEachIndexed { k, name ->
                    item {
                        if (k > 0) DottedRule(start = 20.dp)
                        Newcomer(
                            name,
                            onShare = {
                                scope.launch {
                                    try {
                                        repo.setChosen(name, true)
                                    } catch (e: Exception) {
                                        failed = true
                                    }
                                    look = repo.lastLook
                                    answered++
                                }
                            },
                            onNotNow = { repo.notNow(name); answered++ },
                        )
                    }
                }
                rows.forEachIndexed { i, row ->
                    item {
                        if (i > 0 || newcomers.isNotEmpty()) DottedRule(start = 20.dp)
                        PersonEntry(
                            row, atPlaces[row.person.name], self, miles, now,
                            askLine = askLineText(repo, row, now),
                            newHere = HomeLogic.newHere(now, repo.joinedMillis),
                        ) {
                            context.startActivity(PersonActivity.intent(context, row.person.name))
                        }
                    }
                }
                item {
                    if (rows.isNotEmpty() || newcomers.isNotEmpty()) DottedRule(start = 20.dp)
                    if (!mineFirst) {
                        MyPlaceLine(mine)
                        DottedRule(start = 20.dp)
                    }
                    Line(stringResource(R.string.invite_title)) { context.open(InviteActivity::class.java) }
                }
            }
        }
        Column(
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            // Asks when the server can wake someone's phone; with an older server, or nobody who
            // can be asked, it looks again at what the server holds, as before.
            val canAsk = look?.rows.orEmpty().any { AskLogic.askable(it.person, it.keyChanged || it.seen == Seen.KeyChanged) }
            OutlinedButtonMMD(
                modifier = Modifier.fillMaxWidth(),
                onClick = { look?.takeIf { canAsk }?.let { askAll(it) } ?: again() },
            ) {
                TextMMD(
                    stringResource(
                        when {
                            asking -> R.string.home_asking
                            looking -> R.string.home_looking
                            else -> R.string.home_where_now
                        }
                    )
                )
            }
            TextMMD(
                stringResource(if (canAsk) R.string.home_where_now_ask_note else R.string.home_where_now_note),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

/** The "Your place" line; without location it leads to the permission, else to Sharing my place. */
@Composable
private fun MyPlaceLine(mine: HomeLogic.MyPlace) {
    val context = LocalContext.current
    val text = when (mine) {
        HomeLogic.MyPlace.CannotSend -> stringResource(R.string.home_my_place_no_location)
        HomeLogic.MyPlace.ConnectionOff -> stringResource(R.string.home_my_place_connection_off)
        HomeLogic.MyPlace.NotSentYet -> stringResource(R.string.home_my_place_not_sent)
        HomeLogic.MyPlace.NothingSet -> stringResource(R.string.home_my_place_nothing_set)
        HomeLogic.MyPlace.NotShared -> stringResource(R.string.home_my_place_off)
        HomeLogic.MyPlace.Everyone -> stringResource(R.string.home_my_place_everyone)
        HomeLogic.MyPlace.NoOneChosen -> stringResource(R.string.home_my_place_no_one)
        is HomeLogic.MyPlace.SharedWith -> stringResource(
            R.string.home_my_place_with,
            HomeLogic.joinNames(mine.names, stringResource(R.string.home_and)),
        )
    }
    Line(text) {
        // Without location the fix is the permission, on the warnings screen.
        // With the connection off, to its switch in the title bar of Finding this phone.
        when (mine) {
            HomeLogic.MyPlace.CannotSend -> context.open(SetupWarningsActivity::class.java)
            HomeLogic.MyPlace.ConnectionOff -> context.open(ThisPhoneActivity::class.java)
            else -> context.open(FamilyActivity::class.java)
        }
    }
}

/** Someone new here: a plain question and two answers, nothing shared until "Share". */
@Composable
private fun Newcomer(name: String, onShare: () -> Unit, onNotNow: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        TextMMD(stringResource(R.string.home_newcomer, name), style = MaterialTheme.typography.bodyLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButtonMMD(modifier = Modifier.weight(1f), onClick = onShare) {
                TextMMD(stringResource(R.string.home_newcomer_share))
            }
            OutlinedButtonMMD(modifier = Modifier.weight(1f), onClick = onNotNow) {
                TextMMD(stringResource(R.string.home_newcomer_not_now))
            }
        }
    }
}

/** One line of text in the list, tappable when [onClick] is given. */
@Composable
private fun Line(text: String, onClick: (() -> Unit)? = null) {
    val base = Modifier.fillMaxWidth()
    TextMMD(
        text,
        style = MaterialTheme.typography.bodyLarge,
        modifier = (if (onClick != null) base.clickable(onClick = onClick) else base)
            .padding(horizontal = 20.dp, vertical = 12.dp),
    )
}

/** One person: name, where, and how old that is. */
@Composable
private fun PersonEntry(
    row: FamilyRepository.Row,
    at: AtPlace?,
    self: FmdLocation?,
    miles: Boolean,
    now: Long,
    askLine: String?,
    newHere: Boolean,
    onOpen: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        TextMMD(row.person.name, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyLarge)
        val seen = row.seen
        if (seen is Seen.Place) {
            // Inside a named place, its name says more than a distance (Life360's "At Home").
            TextMMD(
                if (at != null) atPlaceText(at) else whereText(seen, self, miles),
                style = MaterialTheme.typography.bodyLarge,
            )
            TextMMD(seenLine(seen, now), style = MaterialTheme.typography.bodyMedium)
            if (row.keyChanged) {
                TextMMD(stateText(Seen.KeyChanged), style = MaterialTheme.typography.bodyMedium)
            }
        } else {
            TextMMD(stateText(seen, newHere), style = MaterialTheme.typography.bodyLarge)
        }
        // What asking found, unless it only repeats the line above.
        if (askLine != null && askLine != stateText(seen, newHere)) {
            TextMMD(askLine, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
