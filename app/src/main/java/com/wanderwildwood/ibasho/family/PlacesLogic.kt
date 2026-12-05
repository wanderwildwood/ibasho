package com.wanderwildwood.ibasho.family

import androidx.annotation.Keep
import java.util.Calendar
import java.util.TimeZone
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

/** A place the family named on this phone: "Home", "School". Stored as JSON, hence kept whole. */
@Keep
data class NamedPlace(
    val id: String,
    val name: String,
    val lat: Double,
    val lon: Double,
    /** Meters from the center that still count as being there. */
    val radius: Int,
)

/**
 * Where this phone last judged one person to be, kept between looks.
 *
 * [placeId] is null when they were last seen outside every named place. [since] is the time of the
 * first place of theirs this phone saw inside, or 0 when that is not known (it was already inside
 * when this phone first looked, or too long had passed between two looks to say when they came).
 * [lastFix] is when the newest place judged was taken.
 */
@Keep
data class Presence(val placeId: String?, val since: Long, val lastFix: Long)

/** What changed for one person at one look: for arrive and leave notes. */
sealed interface PlaceChange {
    val placeId: String

    data class Arrived(override val placeId: String) : PlaceChange
    data class Left(override val placeId: String) : PlaceChange
}

/**
 * The decisions behind named places, kept free of Android so they can be tested.
 *
 * Places live on this phone only (decided 2026-12-05; sharing them across the family needs the
 * server, see docs/SERVER-TODO-1205.md). "Since" is this phone's own bookkeeping: the time of the
 * first place it saw inside, honest about not knowing rather than guessing.
 */
object PlacesLogic {

    /** The sizes offered, in meters. A few plain choices instead of a slider. */
    val RADII = listOf(100, 150, 300, 500, 1000)

    /** 100 m (330 ft), the smallest: a house or a school, not the block around it (12-05). */
    const val DEFAULT_RADIUS = 100

    /**
     * The size one step smaller ([by] -1) or larger (+1) than [radius], kept within [RADII]: the
     * place editor's two buttons, so the five sizes fit on its one page (12-05). A size not in
     * the list (from an older version) steps from the nearest one.
     */
    fun stepSize(radius: Int, by: Int): Int {
        val here = RADII.indices.minBy { kotlin.math.abs(RADII[it] - radius) }
        return RADII[(here + by).coerceIn(0, RADII.lastIndex)]
    }

    /**
     * A place whose accuracy is worse than this says nothing about being inside or out: the last
     * judgment stands until a better one comes.
     */
    const val USELESS_ACCURACY_M = 1000f

    /**
     * Two looks further apart than this cannot say when someone came: they may have arrived any
     * time in between, so "since" is left unknown rather than set too late.
     */
    const val SINCE_GAP_MILLIS = 90 * 60_000L

    const val MAX_NAME_LENGTH = 40

    /**
     * Once inside, someone stays inside until this far from the center, so a place taken at the
     * edge does not flip them in and out at every look.
     */
    fun exitRadius(radius: Int): Double = radius + max(50.0, radius / 4.0)

    /**
     * Which place someone at [lat], [lon] is in, or null. [current] is the place they were in at the
     * last look: they stay there while inside its wider exit circle. Otherwise the nearest center
     * whose circle holds them wins, so two overlapping places do not fight.
     */
    fun placeFor(places: List<NamedPlace>, lat: Double, lon: Double, current: String?): String? {
        if (current != null) {
            val p = places.firstOrNull { it.id == current }
            if (p != null && HomeLogic.distanceMeters(p.lat, p.lon, lat, lon) <= exitRadius(p.radius)) return current
        }
        return places
            .map { it to HomeLogic.distanceMeters(it.lat, it.lon, lat, lon) }
            .filter { (p, d) -> d <= p.radius }
            .minByOrNull { it.second }
            ?.first?.id
    }

    data class Step(val presence: Presence?, val change: PlaceChange?)

    /**
     * Judges one new place of someone's, taken at [fixMillis], against what was known before.
     * The same place seen twice, an older one, or one too vague to say changes nothing.
     */
    fun step(
        prev: Presence?,
        places: List<NamedPlace>,
        lat: Double,
        lon: Double,
        accuracy: Float?,
        fixMillis: Long,
    ): Step {
        if (prev != null && fixMillis <= prev.lastFix) return Step(prev, null)
        if (accuracy != null && accuracy.isFinite() && accuracy > USELESS_ACCURACY_M) return Step(prev, null)
        val known = prev?.placeId?.takeIf { id -> places.any { it.id == id } }
        val now = placeFor(places, lat, lon, known)
        if (prev == null) {
            // The first look: wherever they are, this phone did not see them come.
            return Step(Presence(now, 0L, fixMillis), null)
        }
        if (now == known) return Step(prev.copy(placeId = now, lastFix = fixMillis), null)
        val since = if (now != null && fixMillis - prev.lastFix <= SINCE_GAP_MILLIS) fixMillis else 0L
        val change = when {
            now != null -> PlaceChange.Arrived(now)
            known != null -> PlaceChange.Left(known)
            else -> null
        }
        return Step(Presence(now, since, fixMillis), change)
    }

    /**
     * After the places themselves change: judges the same last place again. Someone found in a
     * different place than before is there "since" unknown, since the place was drawn around them
     * rather than seen reached. No arrive or leave note comes of it.
     */
    fun rejudge(prev: Presence, places: List<NamedPlace>, lat: Double, lon: Double): Presence {
        val known = prev.placeId?.takeIf { id -> places.any { it.id == id } }
        val now = placeFor(places, lat, lon, known)
        return if (now == prev.placeId) prev else Presence(now, 0L, prev.lastFix)
    }

    enum class Day { TODAY, YESTERDAY, EARLIER }

    /** Whether [sinceMillis] falls on today, yesterday or before, on this phone's calendar. */
    fun day(nowMillis: Long, sinceMillis: Long, zone: TimeZone): Day {
        // java.util.Calendar rather than java.time: the app still installs on Android 7.
        fun startOfDay(millis: Long): Calendar = Calendar.getInstance(zone).apply {
            timeInMillis = millis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val today = startOfDay(nowMillis)
        val then = startOfDay(sinceMillis)
        if (!then.before(today)) return Day.TODAY
        today.add(Calendar.DAY_OF_MONTH, -1)
        return if (!then.before(today)) Day.YESTERDAY else Day.EARLIER
    }

    /** A size as people read it: feet and miles where road signs use miles, else meters. */
    sealed interface Size {
        data class Feet(val n: Int) : Size
        data class Miles(val tenths: Int) : Size
        data class Meters(val n: Int) : Size
        data class Km(val tenths: Int) : Size
    }

    fun size(meters: Int, miles: Boolean): Size = when {
        miles && meters < 400 -> Size.Feet(((meters * 3.28084) / 10).roundToInt() * 10)
        miles -> Size.Miles((meters / 160.9344).roundToInt())
        meters < 1000 -> Size.Meters(meters)
        else -> Size.Km((meters / 100.0).roundToInt())
    }

    /** "37.3875, -122.0840" (also with spaces only, or a geo: link); null if not a place on earth. */
    fun parseCoordinates(text: String): Pair<Double, Double>? {
        val t = text.trim().removePrefix("geo:").substringBefore('?').trim()
        val parts = t.split(Regex("[,;\\s]+")).filter { it.isNotEmpty() }
        if (parts.size != 2) return null
        val lat = parts[0].toDoubleOrNull() ?: return null
        val lon = parts[1].toDoubleOrNull() ?: return null
        if (!lat.isFinite() || !lon.isFinite()) return null
        if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return null
        return lat to lon
    }

    /** The name as saved: trimmed, inner runs of spaces made one, cut at [MAX_NAME_LENGTH]. */
    fun cleanName(name: String): String =
        name.trim().replace(Regex("\\s+"), " ").take(MAX_NAME_LENGTH).trim()

    /** True when another place already has this name, ignoring case. */
    fun nameTaken(places: List<NamedPlace>, name: String, exceptId: String?): Boolean =
        places.any { it.id != exceptId && it.name.lowercase(Locale.ROOT) == name.lowercase(Locale.ROOT) }

    /** Places in the order the list shows them: by name. */
    fun ordered(places: List<NamedPlace>): List<NamedPlace> =
        places.sortedBy { it.name.lowercase(Locale.ROOT) }
}
