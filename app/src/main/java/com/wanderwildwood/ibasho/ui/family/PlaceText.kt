package com.wanderwildwood.ibasho.ui.family

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.wanderwildwood.ibasho.R
import com.wanderwildwood.ibasho.data.FmdLocation
import com.wanderwildwood.ibasho.family.FamilyLogic.Seen
import com.wanderwildwood.ibasho.family.HomeLogic
import com.wanderwildwood.ibasho.family.HomeLogic.Distance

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

/** "12 min ago · battery 82%". */
@Composable
internal fun seenLine(place: Seen.Place): String {
    val age = ageText(place.unixMillis)
    val battery = place.battery?.takeIf { it in 1..100 }
    return if (battery != null) stringResource(R.string.home_seen_battery, age, battery)
    else stringResource(R.string.home_seen, age)
}

/** One short line for someone whose place this phone cannot show. */
@Composable
internal fun stateText(seen: Seen): String = when (seen) {
    is Seen.Place -> ""
    Seen.NotSharing -> stringResource(R.string.home_not_sharing)
    Seen.Paused -> stringResource(R.string.home_paused)
    Seen.NotSetUp -> stringResource(R.string.home_not_set_up)
    Seen.KeyChanged -> stringResource(R.string.home_key_changed)
    Seen.Unreadable -> stringResource(R.string.home_unreadable)
}
