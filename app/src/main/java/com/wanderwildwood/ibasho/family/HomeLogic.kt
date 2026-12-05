package com.wanderwildwood.ibasho.family

import com.wanderwildwood.ibasho.family.FamilyLogic.Seen
import java.util.Locale
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The decisions behind the main screen, kept free of Android so they can be tested.
 *
 * Where someone is reads as a distance from this phone, not a street or a town: naming a place
 * from coordinates would mean asking a map service, and nothing here talks to anyone but the
 * family's own server (decided 2026-12-05). Named places the family sets up come later.
 */
object HomeLogic {

    /** Closer than this reads as "close to you" rather than a distance. */
    const val NEAR_METERS = 150.0

    /** This phone's own last place is used for distances only while it is this fresh. */
    const val SELF_FRESH_MILLIS = 6 * 3_600_000L

    /**
     * A fix may carry a time a little ahead of this phone's clock (satellite time against a clock
     * that drifts, or a fix stored a moment after the screen read the clock); up to this much
     * ahead it still counts. A clock set back by more still rejects it.
     */
    const val SELF_AHEAD_MILLIS = 2 * 60_000L

    /** Great-circle distance in meters (haversine, mean earth radius). */
    fun distanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6_371_008.8
        val p1 = Math.toRadians(lat1)
        val p2 = Math.toRadians(lat2)
        val dp = p2 - p1
        val dl = Math.toRadians(lon2 - lon1)
        val a = sin(dp / 2).pow(2) + cos(p1) * cos(p2) * sin(dl / 2).pow(2)
        return 2 * r * asin(sqrt(a.coerceIn(0.0, 1.0)))
    }

    sealed interface Distance {
        data object Near : Distance
        /** In tenths, so 12 is 1.2. */
        data class Miles(val tenths: Int) : Distance
        data class Km(val tenths: Int) : Distance
    }

    /** Miles where road signs use them, kilometers everywhere else. */
    fun usesMiles(country: String): Boolean = country.uppercase(Locale.ROOT) in setOf("US", "GB", "LR", "MM")

    fun distance(meters: Double, miles: Boolean): Distance {
        if (meters < NEAR_METERS) return Distance.Near
        return if (miles) Distance.Miles((meters / 1609.344 * 10).roundToInt().coerceAtLeast(1))
        else Distance.Km((meters / 100).roundToInt().coerceAtLeast(1))
    }

    /** "0.4", "12": a tenth below ten, whole numbers from ten up. */
    fun number(tenths: Int): String =
        if (tenths < 100) String.format(Locale.US, "%.1f", tenths / 10.0)
        else ((tenths + 5) / 10).toString()

    /** The place as plain coordinates, rounded to about a hundred meters. */
    fun rounded(lat: Double, lon: Double): String = String.format(Locale.US, "%.3f, %.3f", lat, lon)

    /** For this long after joining, someone with no place for this phone reads "no place sent yet". */
    const val NEW_HERE_MILLIS = 24 * 3_600_000L

    /**
     * Right after joining, everyone reads as not sharing until each one's phone sends its next
     * place (up to half an hour, or whenever an iPhone next sends). For the first day that reads
     * gentler: "No place sent to you yet". [joinedMillis] 0 means not known (an account logged
     * into, or made before this was kept), and then the plain words stay.
     */
    fun newHere(nowMillis: Long, joinedMillis: Long): Boolean =
        joinedMillis > 0 && nowMillis - joinedMillis in 0 until NEW_HERE_MILLIS

    /** Whether this phone's own last place, taken at [selfMillis], is fresh enough to measure from. */
    fun selfUsable(nowMillis: Long, selfMillis: Long): Boolean =
        selfMillis > 0 && nowMillis - selfMillis in -SELF_AHEAD_MILLIS..SELF_FRESH_MILLIS

    /**
     * The order on the main screen: people whose place this phone can see first, then everyone
     * else, each part by name, so a glance lands on the places.
     */
    fun order(rows: List<FamilyRepository.Row>, me: String): List<FamilyRepository.Row> =
        rows.filter { it.person.name != me }
            .sortedWith(compareBy({ it.seen !is Seen.Place }, { it.person.name.lowercase(Locale.ROOT) }))

    /** How long until the clock's next whole minute (the screens' "N min ago" ticks then). */
    fun untilNextMinute(nowMillis: Long): Long = 60_000L - Math.floorMod(nowMillis, 60_000L)

    /** "Tomas", "Tomas and Nina", "Ada, Tomas and Nina". */
    fun joinNames(names: List<String>, and: String): String = when (names.size) {
        0 -> ""
        1 -> names[0]
        else -> names.dropLast(1).joinToString(", ") + " $and " + names.last()
    }

    /** What the "Your place" line says. */
    sealed interface MyPlace {
        data object NotShared : MyPlace
        data object NoOneChosen : MyPlace
        data object Everyone : MyPlace
        data class SharedWith(val names: List<String>) : MyPlace

        /** Sharing is on, but this phone may not use its location, so nothing can be sent. */
        data object CannotSend : MyPlace

        /**
         * Sharing is on, but the connection is turned off under Finding this phone: nothing is
         * sent or answered, and the family sees it as paused (hunt 12-05).
         */
        data object ConnectionOff : MyPlace

        /** Sharing is on and can send, but the server has not taken a place from this phone yet. */
        data object NotSentYet : MyPlace

        /**
         * Sharing is on, nothing has been sent yet, and the regular upload is off, so nothing will
         * be until a pace is chosen (hunt 7: the line said it goes "as soon as it finds where it is").
         */
        data object NothingSet : MyPlace
    }

    /**
     * Whether the main screen shows "This phone needs attention" (at its top, under an unfinished
     * join: each of these warnings stops the phone from being found or seen). Location refused while
     * sharing is already said by the "Your place" line, which leads to the same screen; a second
     * row for it was one problem twice (hunt 12-05). Without that line (nothing loaded yet) the
     * attention row says it.
     */
    fun showAttention(otherWarnings: Boolean, sharingNeedsLocation: Boolean, placeLineShown: Boolean): Boolean =
        otherWarnings || (sharingNeedsLocation && !placeLineShown)

    /**
     * Whether the "Your place" line opens the main screen instead of following the people.
     * Only when it says nothing is sent: at the end of a long family it sat on the last page,
     * the one sign that the family sees nothing of this phone (hunt 12-05), the same reason
     * newcomer questions come first. "No one chosen" is a choice and stays at the end.
     */
    fun myPlaceFirst(mine: MyPlace): Boolean =
        mine == MyPlace.CannotSend || mine == MyPlace.ConnectionOff || mine == MyPlace.NothingSet

    /** Only people still on the server count; a name chosen once and gone since is left out. */
    fun myPlace(
        sharing: Boolean,
        chosen: Set<String>,
        present: List<String>,
        everyone: Boolean = false,
        canLocate: Boolean = true,
        sentOnce: Boolean = true,
        connectionOff: Boolean = false,
        uploadsOn: Boolean = true,
    ): MyPlace {
        if (!sharing) return MyPlace.NotShared
        // Before location: turning the connection on is what lets anything go at all.
        if (connectionOff) return MyPlace.ConnectionOff
        if (!canLocate) return MyPlace.CannotSend
        val names = present.filter { it in chosen }
        if (!everyone && names.isEmpty()) return MyPlace.NoOneChosen
        // "Shared with" only once a place has gone; until then the line says so (hunt 12-05).
        if (!sentOnce) return if (uploadsOn) MyPlace.NotSentYet else MyPlace.NothingSet
        return if (everyone) MyPlace.Everyone else MyPlace.SharedWith(names)
    }
}
