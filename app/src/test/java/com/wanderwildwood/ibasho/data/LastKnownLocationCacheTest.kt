package com.wanderwildwood.ibasho.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The cached place survives a save and a reload, whatever fields the fix lacked (hunt 12-05). */
class LastKnownLocationCacheTest {

    private val gson = LastKnownLocationCache.gson()

    private fun fix(bearing: Float? = null, accuracy: Float? = 12f) = FmdLocation(
        lat = 37.3874, lon = -122.0846, accuracy = accuracy, altitude = null, bearing = bearing,
        speed = null, provider = "fused", batteryLevel = 80, timeMillis = 1_800_000_000_000L,
    )

    private fun store(loc: FmdLocation): Settings = Settings().also { s ->
        for ((k, v) in LastKnownLocationCache.entries(loc)) if (v == null) s.remove(k) else s[k] = v
    }

    private fun reload(s: Settings): Settings = gson.fromJson(gson.toJson(s, Settings::class.java), Settings::class.java)

    private fun read(s: Settings) = LastKnownLocationCache.read({ s.get(it) }, "cache", 50)

    @Test
    fun aFixWithNoBearingReadsBackAfterAReload() {
        val back = read(reload(store(fix(bearing = null))))
        assertNotNull(back)
        assertEquals(37.3874, back!!.lat, 1e-9)
        assertEquals(-122.0846, back.lon, 1e-9)
        assertEquals(12f, back.accuracy)
        assertNull(back.bearing)
        assertNull(back.altitude)
        assertEquals(1_800_000_000_000L, back.timeMillis)
    }

    @Test
    fun missingFieldsAreNotWrittenAsNaN() {
        val json = gson.toJson(store(fix(bearing = null, accuracy = null)), Settings::class.java)
        assertFalse(json, json.contains("NaN"))
    }

    @Test
    fun aFileFromBeforeWithBareOrQuotedNaNStillReads() {
        // What older versions wrote: bare NaN (read back by lenient Gson as the String "NaN"),
        // and a quoted "NaN" after a save of that map.
        for (nan in listOf("NaN", "\"NaN\"")) {
            val json = """{"502":"37.3874","503":"-122.0846","504":1800000000000,"506":12.0,"507":$nan,"508":$nan,"509":$nan}"""
            val s = gson.fromJson(json, Settings::class.java)
            // The cause: Gson hands NaN back as a String, which `as Number` could not take.
            assertTrue(s[Settings.SET_LAST_KNOWN_LOCATION_BEARING] is String)
            val back = read(s)
            assertNotNull(nan, back)
            assertNull(back!!.bearing)
            assertNull(back.speed)
            assertEquals(12f, back.accuracy)
        }
    }

    @Test
    fun aRealBearingIsKept() {
        assertEquals(90f, read(reload(store(fix(bearing = 90f))))!!.bearing)
    }

    @Test
    fun nothingCachedIsNull() {
        assertNull(read(Settings()))
    }

    @Test
    fun numbersInAnyForm() {
        assertEquals(3.0, LastKnownLocationCache.number(3L))
        assertEquals(2.5, LastKnownLocationCache.number("2.5"))
        assertNull(LastKnownLocationCache.number("NaN"))
        assertNull(LastKnownLocationCache.number(Double.NaN))
        assertNull(LastKnownLocationCache.number(""))
        assertNull(LastKnownLocationCache.number(null))
    }
}
