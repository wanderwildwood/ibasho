package com.wanderwildwood.ibasho.ui.family

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.format.DateFormat
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mudita.mmd.components.buttons.OutlinedButtonMMD
import com.mudita.mmd.components.checkbox.CheckboxMMD
import com.mudita.mmd.components.radio_button.RadioButtonMMD
import com.mudita.mmd.components.text.TextMMD
import com.wanderwildwood.ibasho.R
import com.wanderwildwood.ibasho.data.SettingsRepository
import com.wanderwildwood.ibasho.family.FamilyLogic
import com.wanderwildwood.ibasho.family.FamilyLogic.Seen
import com.wanderwildwood.ibasho.family.FamilyRepository
import com.wanderwildwood.ibasho.family.HomeLogic
import com.wanderwildwood.ibasho.family.SteadyLogic
import com.wanderwildwood.ibasho.family.SteadySharing
import com.wanderwildwood.ibasho.push.ConnectionPause
import com.wanderwildwood.ibasho.ui.FmdActivity
import com.wanderwildwood.ibasho.ui.Notices
import com.wanderwildwood.ibasho.ui.PagedColumn
import com.wanderwildwood.ibasho.ui.common.FmdTopAppBar
import com.wanderwildwood.ibasho.ui.settings.AddAccountActivity
import com.wanderwildwood.ibasho.ui.settings.FMDServerActivity
import com.wanderwildwood.ibasho.ui.theme.AppTheme
import com.wanderwildwood.ibasho.ui.theme.rememberArmedFlag
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

/**
 * Family: whether this phone shares its last place, with whom, and the last place of each person
 * who shares with this phone. Loads when opened and when pulled down; nothing runs in the
 * background from here. See docs/PLAN-family.md.
 */
class FamilyActivity : FmdActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            AppTheme {
                Scaffold(
                    topBar = { FmdTopAppBar(R.string.family_title) { finish() } },
                    floatingActionButton = {
                        FloatingActionButton(
                            onClick = { startActivity(Intent(this@FamilyActivity, MapActivity::class.java)) },
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                        ) {
                            Icon(
                                painterResource(R.drawable.ic_location),
                                contentDescription = stringResource(R.string.family_map),
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                    },
                ) { pad ->
                    Box(modifier = Modifier.padding(pad)) { FamilyScreen() }
                }
            }
        }
    }
}

private sealed interface Load {
    data object Looking : Load
    data class Done(val look: FamilyRepository.Look) : Load
    data object Failed : Load
}

@Composable
private fun FamilyScreen() {
    val context = LocalContext.current
    val repo = remember { FamilyRepository.getInstance(context) }
    val scope = rememberCoroutineScope()

    if (!repo.isAvailable()) {
        NoAccount()
        return
    }

    var load by remember { mutableStateOf<Load>(Load.Looking) }
    // A look out now. The last look's rows stay on screen meanwhile: swapping them for "Looking…"
    // shortened the list, and the page came back at a spot no page turn reaches, with rows cut
    // off above (hunt 7, after Trust their new key).
    var looking by remember { mutableStateOf(true) }
    var sharing by remember { mutableStateOf(repo.isSharing) }
    var busy by remember { mutableStateOf(false) }
    var failedChange by remember { mutableStateOf(false) }
    var reloads by remember { mutableStateOf(0) }
    var steady by remember { mutableStateOf(Steady.read(context)) }
    // Ticks each minute and each time the screen comes back: the ages, and whether the
    // connection was turned off under Finding this phone meanwhile.
    val clock = rememberMinuteClock()
    // Bumped when the connection-off line turns the connection on, so it is read again at once
    // (a look that finds nothing new leaves [load] equal, and would not).
    var connectionTurned by remember { mutableStateOf(0) }
    val connectionOff = remember(clock, load, connectionTurned) { ConnectionPause.isPaused(context) }

    LaunchedEffect(reloads) {
        looking = true
        load = try {
            Load.Done(repo.look()).also { sharing = repo.isSharing }
        } catch (e: Exception) {
            Load.Failed
        }
        looking = false
    }
    val list = rememberLazyListState()

    /**
     * After trusting [name]'s new key their row grows shorter. A page that opened part-way into
     * it would then open at no page edge, so it opens at the row's top instead: where a page
     * turn from above reaches it (hunt 7).
     */
    suspend fun openAtRowOf(name: String) {
        val row = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == personKey(name) } ?: return
        if (row.offset < 0) list.scrollToItem(row.index)
    }

    /** Runs a change, then looks again so the screen shows what the server now holds. */
    fun change(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        failedChange = false
        scope.launch {
            try {
                action()
            } catch (e: Exception) {
                failedChange = true
            }
            sharing = repo.isSharing
            // Turning sharing on can turn the regular upload on too (hunt 7).
            steady = Steady.read(context)
            busy = false
            reloads++
        }
    }

    PagedColumn(
        modifier = Modifier.fillMaxSize(),
        state = list,
        contentPadding = PaddingValues(start = 20.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        // A pull while it is still looking would start the look over: it waits instead.
        onPullAtTop = { if (!looking && !busy) reloads++ },
        // Whole-row pages: the top of this screen is settings (STYLE.md), and a cut "Every
        // 15 min" read as a broken row (hunt 12-05). The people below page whole too.
    ) {
        // Every item has a key, so rows coming and going above the page (a look, "Saving...")
        // leave the page where it is.
        item(key = "top:share") {
            SwitchRow(
                text = stringResource(R.string.family_share_my_place),
                checked = sharing,
                enabled = !busy,
                onChange = { on -> change { repo.setSharing(on) } },
            )
        }
        item(key = "top:share-text") {
            TextMMD(
                stringResource(
                    when {
                        !sharing -> R.string.family_share_off_text
                        // The switch says on, but nothing goes while the connection is off; the
                        // family sees sharing as paused (hunt 12-05). The line leads to its switch.
                        connectionOff -> R.string.family_share_connection_off_text
                        else -> R.string.family_share_on_text
                    }
                ),
                // A tap turns the connection on, as its switch on This phone does (12-05).
                modifier = if (sharing && connectionOff) {
                    Modifier.clickable {
                        ConnectionPause.setPaused(context, false)
                        Notices.say(context, R.string.connection_turned_on)
                        connectionTurned++
                        reloads++
                    }
                } else Modifier,
            )
        }
        // "Everyone here" ticks the people here now; it is shown once they are known, and someone
        // who joins later is ticked on the next look (everyone shares at once).
        val looked = load as? Load.Done
        val present = looked?.look?.rows.orEmpty().map { it.person.name }
        if (sharing && looked != null && present.any { it != looked.look.me }) item(key = "top:everyone") {
            CheckRow(
                text = stringResource(R.string.family_share_everyone),
                checked = FamilyLogic.everyoneChosen(looked.look.me, present, repo.chosen),
                enabled = !busy,
                onChange = { on -> change { repo.tryTicks(null, on) } },
            )
        }
        // "Let family ask where I am" is a row on the Settings list (12-05). Here, only a word
        // when nobody can ask this phone: asking turned off there, or no push connection.
        if (sharing) {
            val askOn = looked?.look?.askingAllowed ?: repo.askingAllowed
            val note = when {
                !askOn -> R.string.family_let_ask_off_note
                looked?.look?.hasPush == false -> R.string.family_let_ask_no_push
                else -> null
            }
            if (note != null) item(key = "top:ask-note") {
                TextMMD(stringResource(note), style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (sharing) {
            // "Only when asked" is true only while someone can ask (hunt 6).
            val askable = (looked?.look?.askingAllowed ?: repo.askingAllowed) && looked?.look?.hasPush != false
            steadyItems(steady, askable, onSteady = { steady = it })
        }
        if (busy) item(key = "top:saving") { TextMMD(stringResource(R.string.family_saving)) }
        if (failedChange) item(key = "top:change-failed") { TextMMD(stringResource(R.string.family_change_failed)) }
        // A look again with rows on screen: said here, where "Saving..." was, the rows stay.
        if (looking && !busy && load !is Load.Looking) item(key = "top:looking-again") {
            TextMMD(stringResource(R.string.family_looking))
        }

        when (val l = load) {
            Load.Looking -> item(key = "top:looking") { TextMMD(stringResource(R.string.family_looking)) }
            Load.Failed -> item(key = "top:failed") { TextMMD(stringResource(R.string.family_load_failed)) }
            is Load.Done -> {
                if (l.look.rows.isEmpty()) {
                    item(key = "top:empty") { TextMMD(stringResource(R.string.family_empty)) }
                }
                for (row in l.look.rows) {
                    item(key = personKey(row.person.name)) {
                        PersonRow(
                            row = row,
                            sharing = sharing,
                            busy = busy,
                            prints = repo.fingerprintsOf(row.person),
                            newHere = HomeLogic.newHere(clock, repo.joinedMillis),
                            now = clock,
                            onChoose = { on -> change { repo.tryTicks(row.person.name, on) } },
                            // The key on screen, the one they compared, is the one trusted.
                            onTrust = {
                                change {
                                    repo.acceptNewKey(row.person.name, row.person.publicKey64)
                                    openAtRowOf(row.person.name)
                                }
                            },
                        )
                    }
                }
                // The other side of checking a key: what someone reads out to a person whose
                // phone says their key changed.
                repo.myFingerprint?.let { fp -> item(key = "end:my-key") { TextMMD(stringResource(R.string.family_my_key, fp)) } }
                item(key = "end:pull-hint") { TextMMD(stringResource(R.string.family_pull_hint)) }
            }
        }
    }
}

/** A person's row's key in the list; the "top:" and "end:" keys can never be one. */
private fun personKey(name: String) = "person:$name"

/** What steady sharing shows: the pace in force and the move upload. */
private data class Steady(
    val uploadsOn: Boolean,
    val interval: Long,
    val motion: Boolean,
    val motionSensor: Boolean,
    /** The server has taken a place from this phone; until then nobody can ask it. */
    val sentOnce: Boolean,
) {
    companion object {
        fun read(context: android.content.Context) = Steady(
            SteadySharing.uploadsOn(context),
            SteadySharing.intervalMinutes(context),
            SteadySharing.motionOn(context),
            SteadySharing.hasMotionSensor(context),
            SettingsRepository.getInstance(context).firstPlaceSent(),
        )
    }
}

/**
 * How often this phone sends its place, while it shares: three plain paces, and an upload soon
 * after it starts moving where the phone has the sensor for it (or the choice is already on, so
 * it can be turned off).
 */
private fun LazyListScope.steadyItems(steady: Steady, askable: Boolean, onSteady: (Steady) -> Unit) {
    val chosen = SteadyLogic.chosen(steady.uploadsOn, steady.interval)
    // The heading and its three choices are one row, so a page never ends on the heading alone
    // with the choices on the next (hunt 12-05). About 240 dp: it fits any page.
    item(key = "top:every") {
        val context = LocalContext.current
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TextMMD(
                stringResource(R.string.steady_heading),
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(top = 6.dp),
            )
            for (minutes in SteadyLogic.EVERY_MINUTES) {
                val pick = {
                    SteadySharing.setEvery(context, minutes)
                    onSteady(Steady.read(context))
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .semantics { role = Role.RadioButton; selected = chosen == minutes }
                        .clickable(onClick = pick),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButtonMMD(selected = chosen == minutes, onClick = pick, modifier = Modifier.clearAndSetSemantics {})
                    TextMMD(
                        stringResource(
                            when (minutes) {
                                15L -> R.string.steady_every_15
                                30L -> R.string.steady_every_30
                                else -> R.string.steady_every_60
                            }
                        ),
                        modifier = Modifier.padding(start = 8.dp),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = if (chosen == minutes) FontWeight.Bold else FontWeight.Normal,
                    )
                }
            }
        }
    }
    if (chosen == null) {
        item(key = "top:steady-now") {
            TextMMD(
                when {
                    steady.uploadsOn -> stringResource(R.string.steady_now_other, steady.interval.toInt())
                    SteadyLogic.offLine(askable, steady.sentOnce) == SteadyLogic.OffLine.ONLY_WHEN_ASKED ->
                        stringResource(R.string.steady_now_off)
                    else -> stringResource(R.string.steady_now_off_no_ask)
                },
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
    item(key = "top:steady-note") { TextMMD(stringResource(R.string.steady_note), style = MaterialTheme.typography.bodyMedium) }
    if (steady.motionSensor || steady.motion) {
        item(key = "top:motion") {
            val context = LocalContext.current
            SwitchRow(
                text = stringResource(R.string.steady_motion),
                checked = steady.motion,
                // It rides on the regular upload: with that off there is nothing to send.
                enabled = steady.uploadsOn || steady.motion,
                onChange = { on ->
                    SteadySharing.setMotionOn(context, on)
                    onSteady(Steady.read(context))
                },
            )
        }
        item(key = "top:motion-note") { TextMMD(stringResource(R.string.steady_motion_note), style = MaterialTheme.typography.bodyMedium) }
    }
}

@Composable
private fun NoAccount() {
    val context = LocalContext.current
    Column(
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        TextMMD(stringResource(R.string.family_needs_account))
        OutlinedButtonMMD(
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                val settings = SettingsRepository.getInstance(context)
                val target = if (settings.serverAccountExists()) FMDServerActivity::class.java
                else AddAccountActivity::class.java
                context.startActivity(Intent(context, target))
            },
        ) { TextMMD(stringResource(R.string.family_server_settings)) }
    }
}

@Composable
internal fun CheckRow(text: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .semantics { role = Role.Checkbox; toggleableState = ToggleableState(checked) }
            .clickable(enabled = enabled) { onChange(!checked) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CheckboxMMD(
            checked,
            onCheckedChange = if (enabled) onChange else null,
            modifier = Modifier.padding(end = 12.dp).clearAndSetSemantics {},
        )
        TextMMD(text, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun PersonRow(
    row: FamilyRepository.Row,
    sharing: Boolean,
    busy: Boolean,
    prints: FamilyRepository.Prints?,
    newHere: Boolean,
    now: Long,
    onChoose: (Boolean) -> Unit,
    onTrust: () -> Unit,
) {
    val context = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        TextMMD(row.shown, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyLarge)
        TextMMD(seenText(row.seen, newHere, now))
        val seen = row.seen
        if (seen is Seen.Place) {
            OutlinedButtonMMD(
                modifier = Modifier.fillMaxWidth(),
                onClick = { openInMap(context, row.shown, seen) },
            ) { TextMMD(stringResource(R.string.family_open_in_map)) }
        }
        // Whom to share with is asked only once sharing is on: a box that cannot be ticked
        // looks the same as one that can on a black-and-white screen.
        if (sharing) {
            CheckRow(
                text = stringResource(R.string.family_share_with_them),
                checked = row.chosen,
                enabled = !busy,
                onChange = onChoose,
            )
        }
        // A changed key: the keys to compare come first, then Trust, as on the person's screen
        // (the text above them ends "the new sharing key below"; hunt 7).
        if (row.keyChanged || row.seen == Seen.KeyChanged) {
            TextMMD(stringResource(R.string.family_key_changed_text))
            KeyLines(prints)
            ArmedTrustButton(enabled = !busy, onTrust = onTrust)
        } else {
            KeyLines(prints)
        }
    }
}

/**
 * Someone's key, to compare in person. After a change, the new key the server holds now (the one
 * to check with them before trusting it) and the one this phone saw first.
 */
@Composable
internal fun KeyLines(prints: FamilyRepository.Prints?) {
    if (prints == null) return
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (prints.firstSeen == null) {
            TextMMD(stringResource(R.string.family_fingerprint, prints.now))
        } else {
            TextMMD(stringResource(R.string.family_fingerprint_new, prints.now))
            TextMMD(stringResource(R.string.family_fingerprint_first, prints.firstSeen))
        }
    }
}

/** Trusting a new key is deliberate: the first tap changes the words, the second acts. It stays armed until the next other touch, Back or leaving. */
@Composable
internal fun ArmedTrustButton(enabled: Boolean, onTrust: () -> Unit) {
    var armed by rememberArmedFlag()
    OutlinedButtonMMD(
        modifier = Modifier.fillMaxWidth(),
        enabled = enabled,
        onClick = {
            if (armed) {
                armed = false
                onTrust()
            } else {
                armed = true
            }
        },
    ) {
        TextMMD(stringResource(if (armed) R.string.family_trust_armed else R.string.family_trust))
    }
}

/** "just now", "12 min ago", "3 h ago", or the date and time for anything older. */
@Composable
internal fun ageText(unixMillis: Long, now: Long = System.currentTimeMillis()): String =
    when (val a = FamilyLogic.age(now, unixMillis)) {
        FamilyLogic.Age.JustNow -> stringResource(R.string.family_age_just_now)
        is FamilyLogic.Age.Minutes -> stringResource(R.string.family_age_minutes, a.n)
        is FamilyLogic.Age.Hours -> stringResource(R.string.family_age_hours, a.n)
        is FamilyLogic.Age.Date -> {
            val ctx = LocalContext.current
            DateFormat.getMediumDateFormat(ctx).format(Date(a.millis)) + " " +
                DateFormat.getTimeFormat(ctx).format(Date(a.millis))
        }
    }

@Composable
private fun seenText(seen: Seen, newHere: Boolean, now: Long): String = when (seen) {
    is Seen.Place -> {
        val age = ageText(seen.unixMillis, now)
        val battery = seen.battery?.takeIf { it in 1..100 }
        if (battery != null) stringResource(R.string.family_seen_place_battery, age, battery)
        else stringResource(R.string.family_seen_place, age)
    }
    // Right after joining, the same gentler words as the main screen.
    Seen.NotSharing -> stringResource(if (newHere) R.string.family_seen_not_sent_yet else R.string.family_seen_not_sharing)
    Seen.Paused -> stringResource(R.string.family_seen_paused)
    Seen.NotSetUp -> stringResource(R.string.family_seen_not_set_up)
    Seen.KeyChanged -> stringResource(R.string.family_seen_key_changed)
    Seen.Unreadable -> stringResource(R.string.family_seen_unreadable)
}

/** Hands the place to whatever map app the phone has. Nothing else learns of it from here. */
internal fun openInMap(context: android.content.Context, name: String, place: Seen.Place) {
    context.startActivity(android.content.Intent(context, MapActivity::class.java))
}
