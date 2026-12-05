package com.wanderwildwood.ibasho.ui.places

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mudita.mmd.components.buttons.OutlinedButtonMMD
import com.mudita.mmd.components.text.TextMMD
import com.mudita.mmd.components.top_app_bar.TopAppBarMMD
import com.wanderwildwood.ibasho.R
import com.wanderwildwood.ibasho.family.FamilyRepository
import com.wanderwildwood.ibasho.family.HomeLogic
import com.wanderwildwood.ibasho.family.PlacesLogic
import com.wanderwildwood.ibasho.family.PlacesRepository
import com.wanderwildwood.ibasho.ui.DottedRule
import com.wanderwildwood.ibasho.ui.FmdActivity
import com.wanderwildwood.ibasho.ui.PagedColumn
import com.wanderwildwood.ibasho.ui.family.placesNow
import com.wanderwildwood.ibasho.ui.family.sizeText
import com.wanderwildwood.ibasho.ui.theme.AppTheme
import java.util.Locale

/**
 * The family's named places on this phone: one entry a place, with its size and who is there now
 * as far as the last look knows. A place opens in the editor; "Add a place" sits below the list.
 */
class PlacesActivity : FmdActivity() {

    /** Bumped each time the screen comes back, so a place saved or deleted in the editor shows. */
    private var resumes by mutableIntStateOf(0)

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            AppTheme {
                Scaffold(topBar = {
                    TopAppBarMMD(
                        title = { TextMMD(stringResource(R.string.places_title)) },
                        navigationIcon = {
                            IconButton(onClick = { finish() }) {
                                Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.back))
                            }
                        },
                    )
                }) { pad ->
                    Box(Modifier.padding(pad)) { PlacesScreen(resumes) }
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
private fun PlacesScreen(resumes: Int) {
    val context = LocalContext.current
    val repo = remember { PlacesRepository.getInstance(context) }
    val places = remember(resumes) { PlacesLogic.ordered(repo.places) }
    // Who is where, from the main screen's last look; this screen asks the server nothing.
    val who = remember(resumes) {
        val family = FamilyRepository.getInstance(context)
        // By the names the family sees (12-05), not the account names.
        placesNow(context, family.lastLook)
            .entries.groupBy({ it.value.place.id }, { family.shownName(it.key) })
            .mapValues { (_, names) -> names.sortedBy { it.lowercase(Locale.ROOT) } }
    }
    val miles = remember { HomeLogic.usesMiles(Locale.getDefault().country) }

    Column(Modifier.fillMaxSize()) {
        PagedColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(top = 4.dp, bottom = 4.dp),
            showCutRow = true,
        ) {
            if (places.isEmpty()) {
                item {
                    TextMMD(
                        stringResource(R.string.places_empty),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                    )
                }
            }
            places.forEachIndexed { i, place ->
                item {
                    if (i > 0) DottedRule(start = 20.dp)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { context.startActivity(PlaceEditActivity.edit(context, place.id)) }
                            .padding(horizontal = 20.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        TextMMD(place.name, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyLarge)
                        TextMMD(sizeText(place.radius, miles), style = MaterialTheme.typography.bodyMedium)
                        who[place.id]?.let { names ->
                            TextMMD(
                                if (names.size == 1) stringResource(R.string.places_is_here, names[0])
                                else stringResource(
                                    R.string.places_are_here,
                                    HomeLogic.joinNames(names, stringResource(R.string.home_and)),
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                }
            }
        }
        Column(
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            OutlinedButtonMMD(
                modifier = Modifier.fillMaxWidth(),
                onClick = { context.startActivity(PlaceEditActivity.add(context)) },
            ) { TextMMD(stringResource(R.string.places_add)) }
            TextMMD(stringResource(R.string.places_on_this_phone), style = MaterialTheme.typography.bodyMedium)
        }
    }
}
