package com.wanderwildwood.ibasho.ui.family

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.mudita.mmd.components.buttons.OutlinedButtonMMD
import com.mudita.mmd.components.text.TextMMD
import com.mudita.mmd.components.top_app_bar.TopAppBarMMD
import com.wanderwildwood.ibasho.R
import com.wanderwildwood.ibasho.data.SettingsRepository
import com.wanderwildwood.ibasho.family.AskLogic
import com.wanderwildwood.ibasho.family.FamilyLogic.Seen
import com.wanderwildwood.ibasho.family.FamilyRepository
import com.wanderwildwood.ibasho.family.HomeLogic
import com.wanderwildwood.ibasho.ui.FmdActivity
import com.wanderwildwood.ibasho.ui.PagedColumn
import com.wanderwildwood.ibasho.ui.places.PlaceEditActivity
import com.wanderwildwood.ibasho.ui.theme.AppTheme
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

/**
 * One person, opened from the main screen: where they were last, a way to open it in a map, whether
 * this phone shares its place with them, and their key. Shows the main screen's last look at once
 * and looks again when pulled down or after a change.
 */
class PersonActivity : FmdActivity() {

    /** Bumped each time the screen comes back, so a place named in the editor shows at once. */
    private var resumes by mutableIntStateOf(0)

    override fun onResume() {
        super.onResume()
        resumes++
    }

    companion object {
        private const val EXTRA_NAME = "name"

        fun intent(context: Context, name: String): Intent =
            Intent(context, PersonActivity::class.java).putExtra(EXTRA_NAME, name)
    }

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val name = intent.getStringExtra(EXTRA_NAME)
        if (name.isNullOrEmpty()) {
            finish()
            return
        }
        // Opened from an old note or a recent task after the account went: there is nobody to
        // look at, so the main screen says what to do rather than "Could not reach the server".
        if (!FamilyRepository.getInstance(this).isAvailable()) {
            startActivity(
                Intent(this, com.wanderwildwood.ibasho.ui.MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            )
            finish()
            return
        }
        setContent {
            AppTheme {
                Scaffold(topBar = {
                    TopAppBarMMD(
                        // The name the family sees, as their last place carried it (12-05).
                        title = { TextMMD(FamilyRepository.getInstance(this@PersonActivity).shownName(name)) },
                        navigationIcon = {
                            IconButton(onClick = { finish() }) {
                                Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.back))
                            }
                        },
                    )
                }) { pad ->
                    Box(Modifier.padding(pad)) { PersonScreen(name, resumes) }
                }
            }
        }
    }
}

@Composable
private fun PersonScreen(name: String, resumes: Int) {
    val context = LocalContext.current
    val repo = remember { FamilyRepository.getInstance(context) }
    val settings = remember { SettingsRepository.getInstance(context) }
    val scope = rememberCoroutineScope()

    var look by remember { mutableStateOf(repo.lastLook) }
    var looking by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    // Looks at once only when the main screen has not looked yet.
    var reloads by remember { mutableIntStateOf(if (repo.lastLook == null) 1 else 0) }
    var busy by remember { mutableStateOf(false) }
    var failedChange by remember { mutableStateOf(false) }
    var sharing by remember { mutableStateOf(repo.isSharing) }
    var chosen by remember { mutableStateOf(repo.chosen) }
    var askedAt by remember { mutableStateOf(0L) }
    var asking by remember { mutableStateOf(false) }
    var ticks by remember { mutableIntStateOf(0) }

    LaunchedEffect(reloads) {
        if (reloads == 0) return@LaunchedEffect
        looking = true
        try {
            look = repo.look()
            failed = false
        } catch (e: Exception) {
            failed = true
        }
        sharing = repo.isSharing
        chosen = repo.chosen
        looking = false
    }

    // A few short looks after asking, only while this screen is showing.
    FollowUpAsks(repo, askedAt) { l ->
        if (l != null) {
            look = l
            failed = false
        }
        ticks++
    }

    /** Asks their phone for a fresh place, then looks a few times as it may come. */
    fun ask() {
        if (asking) return
        asking = true
        scope.launch {
            repo.ask(name)
            asking = false
            askedAt = System.currentTimeMillis()
            ticks++ // redraw the line at once with the answer just recorded (final check 12-05)
        }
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
            chosen = repo.chosen
            busy = false
            reloads++
        }
    }

    val row = look?.rows?.firstOrNull { it.person.name == name }
    // What the screen calls them; [name] stays the account, for the server and the ticks.
    val shown = row?.shown ?: repo.shownName(name)
    val list = rememberLazyListState()
    // Ages tick each minute while the screen shows, and when it comes back (hunt 12-05); each new
    // look reads the clock again, so a place taken since the last tick is not "in the future".
    val clock = rememberMinuteClock()
    val now = remember(clock, ticks, look) { System.currentTimeMillis() }
    val self = remember(look, now) {
        settings.getLastKnownLocation()
            ?.takeIf { HomeLogic.selfUsable(now, it.timeMillis) }
    }
    val miles = remember { HomeLogic.usesMiles(Locale.getDefault().country) }
    val at = remember(resumes, look) { placesNow(context, look)[name] }

    val askLine = row?.let { askLineText(repo, it, now) }
    val gentle = stringResource(R.string.person_not_sent_yet)

    PagedColumn(
        modifier = Modifier.fillMaxSize(),
        state = list,
        contentPadding = PaddingValues(start = 20.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        onPullAtTop = { if (!looking && !busy) reloads++ },
    ) {
        if (failed) item { TextMMD(stringResource(R.string.family_load_failed)) }
        if (row == null) {
            // "Looking…" only while a look is out: after a failed first look the line above
            // already says so, and "Looking…" stayed with nothing looking (hunt 12-05).
            when {
                looking -> item { TextMMD(stringResource(R.string.family_looking)) }
                look != null -> item { TextMMD(stringResource(R.string.person_gone, shown)) }
            }
            return@PagedColumn
        }
        val keyChanged = row.keyChanged || row.seen == Seen.KeyChanged
        val prints = repo.fingerprintsOf(row.person)
        val seen = row.seen
        if (seen is Seen.Place) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (at != null) TextMMD(atPlaceText(at), style = MaterialTheme.typography.bodyLarge)
                    // The distance still helps under a place's name; bare coordinates are already
                    // two lines down.
                    if (at == null || self != null) {
                        TextMMD(whereText(seen, self, miles), style = MaterialTheme.typography.bodyLarge)
                    }
                    TextMMD(seenLine(seen, now))
                    // The coordinates once: when this phone has no fresh place of its own the
                    // line above already reads "At 37.388, -122.085".
                    if (self != null || at != null) TextMMD(HomeLogic.rounded(seen.lat, seen.lon))
                    seen.accuracy?.takeIf { it > 0f && it.isFinite() }?.let {
                        TextMMD(accuracyText(it.roundToInt(), miles))
                    }
                }
            }
            item {
                OutlinedButtonMMD(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { openInMap(context, shown, seen) },
                ) { TextMMD(stringResource(R.string.family_open_in_map)) }
            }
            item {
                // Inside a named place, the button changes that place; elsewhere it names a new
                // one around where they are, so naming "school" is one tap from their screen.
                OutlinedButtonMMD(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        context.startActivity(
                            if (at != null) PlaceEditActivity.edit(context, at.place.id)
                            else PlaceEditActivity.addAt(context, shown, seen.lat, seen.lon, seen.unixMillis)
                        )
                    },
                ) {
                    TextMMD(
                        if (at != null) stringResource(R.string.person_change_place, at.place.name)
                        else stringResource(R.string.person_name_place)
                    )
                }
            }
        } else {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    TextMMD(
                        when {
                            seen == Seen.NotSharing && HomeLogic.newHere(now, repo.joinedMillis) -> gentle
                            // This screen is the check the main screen's "tap to check it" leads to.
                            seen == Seen.KeyChanged -> stringResource(R.string.person_key_changed)
                            else -> stateText(seen)
                        },
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    // The explanation with it, so page 1 is not half empty and "below" means
                    // the keys that follow (hunt 12-05).
                    if (seen == Seen.KeyChanged) TextMMD(stringResource(R.string.family_key_changed_text))
                }
            }
        }
        // A changed key: the keys to compare come first, then Trust, before anything else.
        if (keyChanged) {
            if (seen != Seen.KeyChanged) item { TextMMD(stringResource(R.string.family_key_changed_text)) }
            prints?.let { item { KeyLines(it) } }
            item { ArmedTrustButton(enabled = !busy, onTrust = {
                // The key on screen, the one they compared, is the one trusted (hunt 12-05).
                val shown = row.person.publicKey64
                change {
                    repo.acceptNewKey(name, shown)
                    // The key lines and Trust leave the middle of the list, so the page this
                    // was tapped on would open at no page edge, rows cut off above (hunt 7).
                    // Page 1 again: where they are now, the first thing to read once trusted.
                    list.scrollToItem(0)
                }
            }) }
        }

        // "Where are you now?" for this one person: a button when the server can wake their
        // phone, otherwise a plain line saying why not (an iPhone updates on its own). Nothing
        // while their key has changed: Trust above comes first, and asking returns after it.
        when {
            keyChanged -> Unit
            AskLogic.askable(row.person, keyChanged) -> {
                item {
                    OutlinedButtonMMD(
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !asking,
                        onClick = { ask() },
                    ) {
                        TextMMD(
                            if (asking) stringResource(R.string.home_asking)
                            else stringResource(R.string.person_ask, shown)
                        )
                    }
                }
                item {
                    TextMMD(askLine ?: stringResource(R.string.person_ask_note))
                }
            }
            AskLogic.standing(row.person) == AskLogic.Outcome.ON_ITS_OWN ->
                item { TextMMD(stringResource(R.string.ask_line_on_its_own)) }
            AskLogic.standing(row.person) == AskLogic.Outcome.ASKING_OFF ->
                item { TextMMD(stringResource(R.string.person_asking_off, shown)) }
            askLine != null && seen is Seen.Place -> item { TextMMD(askLine) }
        }

        item {
            // Ticking someone while sharing is off turns sharing on too: one tick is the whole
            // job for the person setting up (decided 2026-12-05, for an easy start).
            CheckRow(
                text = stringResource(R.string.person_share_with, shown),
                checked = sharing && name in chosen,
                enabled = !busy,
                onChange = { on ->
                    change {
                        // A tick the server refused is dropped without a word (12-05).
                        if (repo.tryTicks(name, on) && on && !repo.isSharing) repo.setSharing(true)
                    }
                },
            )
        }
        if (!sharing && (chosen - name).isNotEmpty()) {
            item { TextMMD(stringResource(R.string.person_share_turns_on)) }
        }
        if (busy) item { TextMMD(stringResource(R.string.family_saving)) }
        if (failedChange) item { TextMMD(stringResource(R.string.family_change_failed)) }

        if (!keyChanged) prints?.let { item { KeyLines(it) } }
    }
}
