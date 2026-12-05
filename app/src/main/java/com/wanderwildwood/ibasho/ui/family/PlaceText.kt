package com.wanderwildwood.ibasho.ui.family

import android.content.Context
import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.wanderwildwood.ibasho.R
import com.wanderwildwood.ibasho.data.FmdLocation
import com.wanderwildwood.ibasho.family.FamilyLogic.Seen
import com.wanderwildwood.ibasho.family.FamilyRepository
import com.wanderwildwood.ibasho.family.NamedPlace
import com.wanderwildwood.ibasho.family.PlacesLogic
import com.wanderwildwood.ibasho.family.PlacesRepository
import com.wanderwildwood.ibasho.family.HomeLogic
import com.wanderwildwood.ibasho.family.HomeLogic.Distance
import java.util.Locale
import java.util.TimeZone
import java.util.Date

/**
 * Where someone is, in words: how far from this phone when this phone's own last place is fresh,
 * otherwise the rounded coordinates. No map service is asked (see HomeLogic).
 */
@Composable
internal fun whereText(place: Seen.Place, self: FmdLocation?, miles: Boolean): String {
    if (self == null) {
        return stringResource(R.string.home_at_coordinates, HomeLogic.rounded(place.lat, place.lon))
    }
    val meters = HomeLogic.distanceMeters(self.lat, self.lon, place.lat, place.lon)
    return when (val d = HomeLogic.distance(meters, miles)) {
        Distance.Near -> stringResource(R.string.home_near_you)
        is Distance.Miles -> stringResource(R.string.home_miles_from_you, HomeLogic.number(d.tenths))
        is Distance.Km -> stringResource(R.string.home_km_from_you, HomeLogic.number(d.tenths))
    }
}

/** "12 min ago · battery 82%", "Just now · battery 82%". */
@Composable
internal fun seenLine(place: Seen.Place, now: Long): String {
    val age = ageText(place.unixMillis, now)
    val battery = place.battery?.takeIf { it in 1..100 }
    val line = if (battery != null) stringResource(R.string.home_seen_battery, age, battery)
    else stringResource(R.string.home_seen, age)
    // "just now" stays lower case inside sentences ("Where this phone was, just now."); a line
    // that starts with it starts with a capital.
    return line.replaceFirstChar { it.titlecase(Locale.getDefault()) }
}

/** One short line for someone whose place this phone cannot show. */
@Composable
internal fun stateText(seen: Seen, newHere: Boolean = false): String = when (seen) {
    is Seen.Place -> ""
    Seen.NotSharing -> stringResource(if (newHere) R.string.home_not_sent_yet else R.string.home_not_sharing)
    Seen.Paused -> stringResource(R.string.home_paused)
    Seen.NotSetUp -> stringResource(R.string.home_not_set_up)
    Seen.KeyChanged -> stringResource(R.string.home_key_changed)
    Seen.Unreadable -> stringResource(R.string.home_unreadable)
}

/** Someone inside a named place: which, and since when ([Presence.since] 0 when unknown). */
internal data class AtPlace(val place: NamedPlace, val since: Long)

/** For each person in [look], the named place this phone last judged them to be in. */
internal fun placesNow(context: Context, look: FamilyRepository.Look?): Map<String, AtPlace> {
    if (look == null) return emptyMap()
    val repo = PlacesRepository.getInstance(context)
    val places = repo.places.associateBy { it.id }
    if (places.isEmpty()) return emptyMap()
    val out = mutableMapOf<String, AtPlace>()
    for (row in look.rows) {
        if (row.seen !is Seen.Place) continue
        val presence = repo.presenceOf(row.person.name) ?: continue
        val place = presence.placeId?.let { places[it] } ?: continue
        out[row.person.name] = AtPlace(place, presence.since)
    }
    return out
}

/** "At Home", "At school since 8:05 AM", "At Home since yesterday, 6:10 PM". */
@Composable
internal fun atPlaceText(at: AtPlace): String {
    if (at.since <= 0L) return stringResource(R.string.place_at, at.place.name)
    val ctx = LocalContext.current
    val time = DateFormat.getTimeFormat(ctx).format(Date(at.since))
    return when (PlacesLogic.day(System.currentTimeMillis(), at.since, TimeZone.getDefault())) {
        PlacesLogic.Day.TODAY -> stringResource(R.string.place_at_since, at.place.name, time)
        PlacesLogic.Day.YESTERDAY -> stringResource(R.string.place_at_since_yesterday, at.place.name, time)
        PlacesLogic.Day.EARLIER -> stringResource(
            R.string.place_at_since,
            at.place.name,
            DateFormat.getMediumDateFormat(ctx).format(Date(at.since)) + " " + time,
        )
    }
}

/** "Within 490 ft", "Within 150 m", "Within 0.6 mi". */
@Composable
internal fun sizeText(radius: Int, miles: Boolean): String =
    when (val s = PlacesLogic.size(radius, miles)) {
        is PlacesLogic.Size.Feet -> stringResource(R.string.place_within_feet, s.n)
        is PlacesLogic.Size.Miles -> stringResource(R.string.place_within_miles, HomeLogic.number(s.tenths))
        is PlacesLogic.Size.Meters -> stringResource(R.string.place_within_meters, s.n)
        is PlacesLogic.Size.Km -> stringResource(R.string.place_within_km, HomeLogic.number(s.tenths))
    }

/** "Accurate to 30 ft", "Accurate to 10 m": the same units as a place's size. */
@Composable
internal fun accuracyText(meters: Int, miles: Boolean): String =
    when (val s = PlacesLogic.size(meters, miles)) {
        is PlacesLogic.Size.Feet -> stringResource(R.string.person_accuracy_feet, s.n)
        is PlacesLogic.Size.Miles -> stringResource(R.string.person_accuracy_miles, HomeLogic.number(s.tenths))
        is PlacesLogic.Size.Meters -> stringResource(R.string.person_accuracy, s.n)
        is PlacesLogic.Size.Km -> stringResource(R.string.person_accuracy_km, HomeLogic.number(s.tenths))
    }
