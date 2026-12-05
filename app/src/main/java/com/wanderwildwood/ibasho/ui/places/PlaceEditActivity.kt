package com.wanderwildwood.ibasho.ui.places

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.mudita.mmd.components.buttons.OutlinedButtonMMD
import com.mudita.mmd.components.text.TextMMD
import com.mudita.mmd.components.text_field.TextFieldMMD
import com.mudita.mmd.components.top_app_bar.TopAppBarMMD
import com.wanderwildwood.ibasho.R
import com.wanderwildwood.ibasho.family.FamilyLogic.Seen
import com.wanderwildwood.ibasho.family.FamilyRepository
import com.wanderwildwood.ibasho.family.HomeLogic
import com.wanderwildwood.ibasho.family.NamedPlace
import com.wanderwildwood.ibasho.family.PlacesLogic
import com.wanderwildwood.ibasho.family.PlacesRepository
import com.wanderwildwood.ibasho.ui.FmdActivity
import com.wanderwildwood.ibasho.ui.PagedColumn
import com.wanderwildwood.ibasho.ui.family.ageText
import com.wanderwildwood.ibasho.ui.family.sizeText
import com.wanderwildwood.ibasho.ui.theme.AppTheme
import com.wanderwildwood.ibasho.ui.theme.rememberArmedFlag
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Adds or changes one named place: its name, its center and its size. The center comes from
 * where this phone is now or where someone in the family was last, so nobody has to type
 * coordinates; typing them is there for when neither will do. No map is drawn.
 */
class PlaceEditActivity : FmdActivity() {

    companion object {
        private const val EXTRA_ID = "id"
        private const val EXTRA_LAT = "lat"
        private const val EXTRA_LON = "lon"
        private const val EXTRA_FROM = "from"
        private const val EXTRA_FROM_MILLIS = "fromMillis"

        fun add(context: Context): Intent = Intent(context, PlaceEditActivity::class.java)

        fun edit(context: Context, id: String): Intent =
            Intent(context, PlaceEditActivity::class.java).putExtra(EXTRA_ID, id)

        /** A new place around where [person] was at [millis], from their own screen. */
        fun addAt(context: Context, person: String, lat: Double, lon: Double, millis: Long): Intent =
            Intent(context, PlaceEditActivity::class.java)
                .putExtra(EXTRA_LAT, lat)
                .putExtra(EXTRA_LON, lon)
                .putExtra(EXTRA_FROM, person)
                .putExtra(EXTRA_FROM_MILLIS, millis)
    }

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val repo = PlacesRepository.getInstance(this)
        val existing = intent.getStringExtra(EXTRA_ID)?.let { repo.place(it) }
        if (intent.hasExtra(EXTRA_ID) && existing == null) {
            // Deleted meanwhile (another screen of the app): nothing left to change.
            finish()
            return
        }
        val start = when {
            existing != null -> Start(existing, Center(existing.lat, existing.lon, From.SAVED, "", 0L))
            intent.hasExtra(EXTRA_LAT) -> Start(
                null,
                Center(
                    intent.getDoubleExtra(EXTRA_LAT, 0.0),
                    intent.getDoubleExtra(EXTRA_LON, 0.0),
                    From.PERSON,
                    intent.getStringExtra(EXTRA_FROM).orEmpty(),
                    intent.getLongExtra(EXTRA_FROM_MILLIS, 0L),
                ),
            )
            else -> Start(null, null)
        }
        setContent {
            AppTheme {
                Scaffold(topBar = {
                    TopAppBarMMD(
                        title = {
                            TextMMD(stringResource(if (existing != null) R.string.place_change_title else R.string.place_add_title))
                        },
                        navigationIcon = {
                            IconButton(onClick = { finish() }) {
                                Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.back))
                            }
                        },
                    )
                }) { pad ->
                    Box(Modifier.padding(pad)) { EditScreen(start) { finish() } }
                }
            }
        }
    }
}

private enum class From { SAVED, ME_NOW, ME_KNOWN, PERSON, TYPED }

/** The chosen center and where it came from, said back in words. */
private data class Center(val lat: Double, val lon: Double, val from: From, val who: String, val millis: Long)

private data class Start(val place: NamedPlace?, val center: Center?)

@Composable
private fun EditScreen(start: Start, done: () -> Unit) {
    val context = LocalContext.current
    val repo = remember { PlacesRepository.getInstance(context) }
    val family = remember { FamilyRepository.getInstance(context) }
    val scope = rememberCoroutineScope()

    var name by rememberSaveable { mutableStateOf(start.place?.name.orEmpty()) }
    var radius by rememberSaveable { mutableStateOf(start.place?.radius ?: PlacesLogic.DEFAULT_RADIUS) }
    // Kept as plain values so a turn of the screen or a trip to the keyboard keeps them.
    var cLat by rememberSaveable { mutableStateOf(start.center?.lat) }
    var cLon by rememberSaveable { mutableStateOf(start.center?.lon) }
    var cFrom by rememberSaveable { mutableStateOf(start.center?.from?.name) }
    var cWho by rememberSaveable { mutableStateOf(start.center?.who.orEmpty()) }
    var cMillis by rememberSaveable { mutableStateOf(start.center?.millis ?: 0L) }
    // The editor is one page (12-05): name, where, size, Save. Choosing where is its own page,
    // opened from "Change where" and left with the choice made, or with Back.
    var choosing by rememberSaveable { mutableStateOf(false) }
    var finding by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<Int?>(null) }
    // A new place with no center starts from where this phone is now, once.
    var looked by rememberSaveable { mutableStateOf(start.center != null) }

    fun setCenter(lat: Double, lon: Double, from: From, who: String = "", millis: Long = 0L) {
        cLat = lat
        cLon = lon
        cFrom = from.name
        cWho = who
        cMillis = millis
        problem = null
        choosing = false
    }

    fun findMe() {
        finding = true
        problem = null
        choosing = false
        scope.launch {
            when (val r = OneFix.get(context)) {
                is OneFix.Result.Fresh -> setCenter(r.lat, r.lon, From.ME_NOW)
                is OneFix.Result.Known -> setCenter(r.lat, r.lon, From.ME_KNOWN, millis = r.millis)
                OneFix.Result.NoPermission -> problem = R.string.place_no_permission
                OneFix.Result.Nothing -> problem = R.string.place_no_fix
            }
            finding = false
        }
    }

    LaunchedEffect(Unit) {
        if (!looked) {
            looked = true
            findMe()
        }
    }

    val miles = remember { HomeLogic.usesMiles(Locale.getDefault().country) }
    if (choosing) {
        BackHandler { choosing = false }
        WhereChooser(
            onMe = { findMe() },
            onPerson = { lat, lon, who, millis -> setCenter(lat, lon, From.PERSON, who, millis) },
            onTyped = { lat, lon -> setCenter(lat, lon, From.TYPED) },
        )
        return
    }

    val nameFocus = remember { FocusRequester() }
    // A problem shows next to what it is about: one about the name under the name field, one
    // about the center under "Where".
    val nameProblem = problem?.takeIf { it == R.string.place_needs_name || it == R.string.place_name_taken }
    val whereProblem = problem?.takeIf { nameProblem == null }

    PagedColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                TextFieldMMD(
                    modifier = Modifier.fillMaxWidth().focusRequester(nameFocus),
                    value = name,
                    onValueChange = { name = it.take(PlacesLogic.MAX_NAME_LENGTH); problem = null },
                    label = { TextMMD(stringResource(R.string.place_name)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                        imeAction = ImeAction.Done,
                    ),
                )
                nameProblem?.let { TextMMD(stringResource(it), fontWeight = FontWeight.Bold) }
            }
        }

        // Where, said in words, and one button to change it.
        item {
            val lat = cLat
            val lon = cLon
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Heading(R.string.place_where)
                if (finding) {
                    TextMMD(stringResource(R.string.place_finding), style = MaterialTheme.typography.bodyLarge)
                } else if (lat == null || lon == null) {
                    TextMMD(stringResource(R.string.place_where_none), style = MaterialTheme.typography.bodyLarge)
                } else {
                    val from = cFrom?.let { runCatching { From.valueOf(it) }.getOrNull() } ?: From.TYPED
                    TextMMD(
                        when (from) {
                            From.SAVED -> stringResource(R.string.place_where_saved)
                            From.ME_NOW -> stringResource(R.string.place_where_me_now)
                            From.ME_KNOWN -> stringResource(R.string.place_where_me_known, ageText(cMillis))
                            From.PERSON -> stringResource(R.string.place_where_person, cWho, ageText(cMillis))
                            From.TYPED -> stringResource(R.string.place_where_typed)
                        } + " " + HomeLogic.rounded(lat, lon),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
                whereProblem?.let { TextMMD(stringResource(it), fontWeight = FontWeight.Bold) }
                WideButton(R.string.place_change_where, enabled = !finding) { choosing = true }
            }
        }

        // The size, one step at a time: the five sizes as a list took a page of their own.
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Heading(R.string.place_size)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextMMD(
                        sizeText(radius, miles),
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    OutlinedButtonMMD(
                        modifier = Modifier.heightIn(min = 48.dp),
                        enabled = radius != PlacesLogic.RADII.first(),
                        onClick = { radius = PlacesLogic.stepSize(radius, -1) },
                    ) { TextMMD(stringResource(R.string.place_smaller)) }
                    Spacer(Modifier.width(8.dp))
                    OutlinedButtonMMD(
                        modifier = Modifier.heightIn(min = 48.dp),
                        enabled = radius != PlacesLogic.RADII.last(),
                        onClick = { radius = PlacesLogic.stepSize(radius, +1) },
                    ) { TextMMD(stringResource(R.string.place_larger)) }
                }
            }
        }

        item {
            WideButton(R.string.place_save, enabled = !finding) {
                val clean = PlacesLogic.cleanName(name)
                val lat = cLat
                val lon = cLon
                problem = when {
                    clean.isEmpty() -> R.string.place_needs_name
                    lat == null || lon == null -> R.string.place_needs_center
                    PlacesLogic.nameTaken(repo.places, clean, start.place?.id) -> R.string.place_name_taken
                    else -> null
                }
                if (problem == R.string.place_needs_name || problem == R.string.place_name_taken) {
                    runCatching { nameFocus.requestFocus() }
                }
                if (problem == null && lat != null && lon != null) {
                    repo.save(
                        NamedPlace(start.place?.id ?: repo.newId(), clean, lat, lon, radius),
                        family.lastLook,
                    )
                    done()
                }
            }
        }
        // Destructive actions go last, and ask in their own face (STYLE.md).
        start.place?.let { place ->
            item {
                var armed by rememberArmedFlag()
                OutlinedButtonMMD(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    onClick = {
                        if (armed) {
                            armed = false
                            repo.delete(place.id, family.lastLook)
                            done()
                        } else {
                            armed = true
                        }
                    },
                ) { TextMMD(stringResource(if (armed) R.string.place_delete_armed else R.string.place_delete)) }
            }
        }
    }
}

/**
 * Where the place is: where this phone is now, where someone in the family was last, or typed
 * coordinates. Its own page, so the editor stays one page; a choice goes straight back.
 */
@Composable
private fun WhereChooser(
    onMe: () -> Unit,
    onPerson: (Double, Double, String, Long) -> Unit,
    onTyped: (Double, Double) -> Unit,
) {
    val context = LocalContext.current
    val family = remember { FamilyRepository.getInstance(context) }
    val scope = rememberCoroutineScope()
    val look = family.lastLook
    val others = remember(look) {
        look?.rows.orEmpty()
            .filter { it.person.name != look?.me && it.seen is Seen.Place }
            .sortedBy { it.shown.lowercase(Locale.ROOT) }
    }
    var typing by rememberSaveable { mutableStateOf(false) }
    var typed by rememberSaveable { mutableStateOf("") }
    var typedBad by rememberSaveable { mutableStateOf(false) }
    val list = rememberLazyListState()
    val typedFocus = remember { FocusRequester() }
    // The typed-coordinates field's place in the list: the heading, "Where I am now", one
    // button per person, then the field. Keep in step with the items.
    val typedIndex = 2 + others.size
    // "Type the coordinates" opens the field at the top of the page with the keyboard up, so
    // what is typed and "Use these" stay above the keyboard (hunt 12-05).
    LaunchedEffect(typing) {
        if (!typing) return@LaunchedEffect
        list.scrollToItem(typedIndex)
        withFrameNanos { }
        runCatching { typedFocus.requestFocus() }
    }

    PagedColumn(
        modifier = Modifier.fillMaxSize(),
        state = list,
        contentPadding = PaddingValues(start = 20.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item { Heading(R.string.place_where_choose) }
        item { WideButton(R.string.place_use_me) { onMe() } }
        others.forEach { row ->
            val seen = row.seen as Seen.Place
            item {
                OutlinedButtonMMD(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    onClick = { onPerson(seen.lat, seen.lon, row.shown, seen.unixMillis) },
                ) { TextMMD(stringResource(R.string.place_use_person, row.shown)) }
            }
        }
        if (!typing) {
            item { WideButton(R.string.place_type) { typing = true } }
        } else {
            item {
                TextFieldMMD(
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(typedFocus)
                        // A tap back into the field later brings it up the same way.
                        .onFocusChanged { if (it.isFocused) scope.launch { list.scrollToItem(typedIndex) } },
                    value = typed,
                    onValueChange = { typed = it; typedBad = false },
                    label = { TextMMD(stringResource(R.string.place_type_label)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Done),
                )
            }
            if (typedBad) item { TextMMD(stringResource(R.string.place_type_bad), fontWeight = FontWeight.Bold) }
            item {
                WideButton(R.string.place_type_use, enabled = typed.isNotBlank()) {
                    val p = PlacesLogic.parseCoordinates(typed)
                    if (p == null) typedBad = true else onTyped(p.first, p.second)
                }
            }
        }
    }
}

@Composable
private fun Heading(text: Int) {
    TextMMD(
        stringResource(text),
        fontWeight = FontWeight.Bold,
        style = MaterialTheme.typography.bodyLarge,
        modifier = Modifier.padding(top = 6.dp),
    )
}

@Composable
private fun WideButton(text: Int, enabled: Boolean = true, onClick: () -> Unit) {
    OutlinedButtonMMD(
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        enabled = enabled,
        onClick = onClick,
    ) { TextMMD(stringResource(text)) }
}
