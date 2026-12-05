package com.wanderwildwood.ibasho.ui.family

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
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
import com.wanderwildwood.ibasho.family.FamilyLogic.Seen
import com.wanderwildwood.ibasho.family.FamilyNotes
import com.wanderwildwood.ibasho.family.FamilyRepository
import com.wanderwildwood.ibasho.family.PlacesRepository
import com.wanderwildwood.ibasho.ui.FmdActivity
import com.wanderwildwood.ibasho.ui.PagedColumn
import com.wanderwildwood.ibasho.ui.common.FmdTopAppBar
import com.wanderwildwood.ibasho.ui.places.PlaceEditActivity
import com.wanderwildwood.ibasho.ui.theme.AppTheme
import com.wanderwildwood.ibasho.warnings.isMuditaKompakt
import com.wanderwildwood.ibasho.warnings.openKompaktHelp
import java.util.Locale

/**
 * Arrive and leave notes: on or off, the low-battery heads-up, and whom they are about. A settings
 * page: whole rows to a page, no lines between them.
 */
class NotesActivity : FmdActivity() {

    /** Bumped each time the screen comes back, so a place named in the editor shows. */
    private var resumes by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            AppTheme {
                Scaffold(topBar = { FmdTopAppBar(R.string.notes_title) { finish() } }) { pad ->
                    Box(modifier = Modifier.padding(pad)) { NotesScreen(resumes) }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        resumes++
    }
}

@Composable
private fun NotesScreen(resumes: Int) {
    val context = LocalContext.current
    val repo = remember { FamilyRepository.getInstance(context) }

    if (!repo.isAvailable()) {
        TextMMD(
            stringResource(R.string.family_needs_account),
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
        )
        return
    }

    var on by remember { mutableStateOf(FamilyNotes.isOn(context)) }
    var battery by remember { mutableStateOf(FamilyNotes.batteryOn(context)) }
    var muted by remember { mutableStateOf(FamilyNotes.muted(context)) }
    var mutedPlaces by remember { mutableStateOf(FamilyNotes.mutedPlaces(context)) }
    var look by remember { mutableStateOf(repo.lastLook) }
    val hasPlaces = remember(resumes) { PlacesRepository.getInstance(context).places.isNotEmpty() }
    val kompakt = remember { isMuditaKompakt(context) }

    // The people come from the last look; with none yet (opened straight from Settings), one look.
    LaunchedEffect(Unit) {
        if (look == null) look = runCatching { repo.look() }.getOrNull()
    }
    val people = look?.rows.orEmpty()
        .filter { it.seen is Seen.Place }
        .sortedBy { it.shown.lowercase(Locale.ROOT) }

    PagedColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            SwitchRow(stringResource(R.string.notes_on), on, enabled = true) {
                on = it
                FamilyNotes.setOn(context, it)
            }
        }
        item { TextMMD(stringResource(R.string.notes_on_note), style = MaterialTheme.typography.bodyMedium) }
        if (!on) return@PagedColumn

        item {
            SwitchRow(stringResource(R.string.notes_battery_row), battery, enabled = true) {
                battery = it
                FamilyNotes.setBatteryOn(context, it)
            }
        }
        item { TextMMD(stringResource(R.string.notes_battery_row_note), style = MaterialTheme.typography.bodyMedium) }

        if (!hasPlaces) {
            item { TextMMD(stringResource(R.string.notes_no_places), style = MaterialTheme.typography.bodyLarge) }
            item {
                OutlinedButtonMMD(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    onClick = { context.startActivity(PlaceEditActivity.add(context)) },
                ) { TextMMD(stringResource(R.string.notes_name_place)) }
            }
        }

        if (look != null && people.isEmpty()) {
            item { TextMMD(stringResource(R.string.notes_no_one), style = MaterialTheme.typography.bodyLarge) }
        }
        if (people.isNotEmpty()) {
            item {
                TextMMD(
                    stringResource(R.string.notes_who),
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
            for (row in people) {
                val name = row.person.name
                item(key = name) {
                    CheckRow(row.shown, name !in muted, enabled = true) { tell ->
                        FamilyNotes.setMuted(context, name, !tell)
                        muted = FamilyNotes.muted(context)
                    }
                }
            }
            item {
                TextMMD(
                    stringResource(R.string.notes_places),
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
            for (place in PlacesRepository.getInstance(context).places) {
                item(key = "place-${place.id}") {
                    CheckRow(place.name, place.id !in mutedPlaces, enabled = true) { tell ->
                        FamilyNotes.setMutedPlace(context, place.id, !tell)
                        mutedPlaces = FamilyNotes.mutedPlaces(context)
                    }
                }
            }
        }

        if (kompakt) {
            item { TextMMD(stringResource(R.string.notes_kompakt), style = MaterialTheme.typography.bodyMedium) }
            item {
                OutlinedButtonMMD(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    onClick = { openKompaktHelp(context) },
                ) { TextMMD(stringResource(R.string.kompakt_help_button)) }
            }
        }
    }
}
