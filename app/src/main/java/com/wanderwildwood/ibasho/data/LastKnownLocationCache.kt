package com.wanderwildwood.ibasho.data

import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.ToNumberPolicy

/**
 * How the last known location sits in the settings map, written and read back.
 *
 * A fix often lacks a field (a fused fix with no bearing, a tower fix with no altitude). Those
 * used to be written as NaN, which Gson writes as a bare `NaN` and reads back as the String
 * "NaN", not a number; the reader then failed its cast and the whole cached place was lost
 * after the next restart (upstream FMD issue 379; hunt 12-05). Now a missing field is left out
 * of the map, so the in-code default applies, and the reader takes a number in any form it
 * may have been saved in (a number, a numeric String, "NaN"), so files written before still read.
 */
object LastKnownLocationCache {

    /** The Gson the settings file is written and read with. */
    fun gson(): Gson = GsonBuilder()
        // Force Gson to parse numbers as either Long or Double.
        // When needed, we can cast Longs down to Ints.
        .setObjectToNumberStrategy(ToNumberPolicy.LONG_OR_DOUBLE)
        .serializeSpecialFloatingPointValues() // older files hold NaN
        .create()

    /** A settings value as a number, or null when it is missing, not a number, or NaN. */
    fun number(value: Any?): Double? = when (value) {
        is Number -> value.toDouble()
        is String -> value.trim().toDoubleOrNull()
        else -> null
    }?.takeUnless { it.isNaN() }

    /** The values to write for [loc]; a null value means the key is removed. */
    fun entries(loc: FmdLocation): List<Pair<Int, Any?>> = listOf(
        // historically stored as String
        Settings.SET_LAST_KNOWN_LOCATION_LAT to loc.lat.toString(),
        Settings.SET_LAST_KNOWN_LOCATION_LON to loc.lon.toString(),
        Settings.SET_LAST_KNOWN_LOCATION_ACCURACY to loc.accuracy?.takeUnless { it.isNaN() },
        Settings.SET_LAST_KNOWN_LOCATION_ALTITUDE to loc.altitude?.takeUnless { it.isNaN() },
        Settings.SET_LAST_KNOWN_LOCATION_BEARING to loc.bearing?.takeUnless { it.isNaN() },
        Settings.SET_LAST_KNOWN_LOCATION_SPEED to loc.speed?.takeUnless { it.isNaN() },
        Settings.SET_LAST_KNOWN_LOCATION_TIME to loc.timeMillis,
    )

    /**
     * The cached fix from [get] (a settings lookup), or null when there is none: no time, or no
     * latitude and longitude. A missing or unreadable optional field is just left unknown.
     */
    fun read(get: (Int) -> Any?, provider: String, batteryLevel: Int): FmdLocation? {
        val time = number(get(Settings.SET_LAST_KNOWN_LOCATION_TIME))?.toLong() ?: return null
        if (time <= 0L) return null
        val lat = number(get(Settings.SET_LAST_KNOWN_LOCATION_LAT)) ?: return null
        val lon = number(get(Settings.SET_LAST_KNOWN_LOCATION_LON)) ?: return null
        return FmdLocation(
            lat = lat,
            lon = lon,
            accuracy = number(get(Settings.SET_LAST_KNOWN_LOCATION_ACCURACY))?.toFloat(),
            altitude = number(get(Settings.SET_LAST_KNOWN_LOCATION_ALTITUDE)),
            bearing = number(get(Settings.SET_LAST_KNOWN_LOCATION_BEARING))?.toFloat(),
            speed = number(get(Settings.SET_LAST_KNOWN_LOCATION_SPEED))?.toFloat(),
            provider = provider,
            batteryLevel = batteryLevel,
            timeMillis = time,
        )
    }
}
