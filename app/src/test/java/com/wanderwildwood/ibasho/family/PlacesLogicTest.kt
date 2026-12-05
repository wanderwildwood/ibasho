package com.wanderwildwood.ibasho.family

import com.wanderwildwood.ibasho.family.PlacesLogic.Day
import com.wanderwildwood.ibasho.family.PlacesLogic.Size
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class PlacesLogicTest {

    // Made-up places around Mountain View.
    private val home = NamedPlace("h", "Home", 37.3952, -122.0905, 150)
    private val school = NamedPlace("s", "School", 37.3874, -122.0846, 150)
    private val places = listOf(home, school)

    /** A point [meters] due north of [p]'s center. */
    private fun north(p: NamedPlace, meters: Double) = (p.lat + meters / 111_195.0) to p.lon

    private val t0 = 1_800_000_000_000L
    private val min = 60_000L

    @Test fun insideAndOutsideByRadius() {
        val (a, b) = north(home, 140.0)
        assertEquals("h", PlacesLogic.placeFor(places, a, b, null))
        val (c, d) = north(home, 160.0)
        assertNull(PlacesLogic.placeFor(places, c, d, null))
    }

    @Test fun hysteresisKeepsSomeoneInsideNearTheEdge() {
        // 180 m out: not enough to enter, but someone already inside stays (exit at 200 m).
        val (a, b) = north(home, 180.0)
        assertNull(PlacesLogic.placeFor(places, a, b, null))
        assertEquals("h", PlacesLogic.placeFor(places, a, b, "h"))
        val (c, d) = north(home, 210.0)
        assertNull(PlacesLogic.placeFor(places, c, d, "h"))
        assertEquals(200.0, PlacesLogic.exitRadius(150), 1e-9)
        assertEquals(1250.0, PlacesLogic.exitRadius(1000), 1e-9)
    }

    @Test fun overlappingPlacesNearestCenterWins() {
        val big = NamedPlace("n", "Neighborhood", home.lat, home.lon - 0.002, 1000)
        val (a, b) = north(home, 20.0)
        assertEquals("h", PlacesLogic.placeFor(listOf(big, home), a, b, null))
        // Already in the big one: stays there while inside it.
        assertEquals("n", PlacesLogic.placeFor(listOf(big, home), a, b, "n"))
    }

    @Test fun firstLookNeverClaimsASince() {
        val s = PlacesLogic.step(null, places, home.lat, home.lon, 10f, t0)
        assertEquals(Presence("h", 0L, t0), s.presence)
        assertNull(s.change)
    }

    @Test fun arrivingAfterAShortGapSetsSince() {
        val out = Presence(null, 0L, t0)
        val s = PlacesLogic.step(out, places, school.lat, school.lon, 10f, t0 + 20 * min)
        assertEquals(Presence("s", t0 + 20 * min, t0 + 20 * min), s.presence)
        assertEquals(PlaceChange.Arrived("s"), s.change)
    }

    @Test fun arrivingAfterALongGapLeavesSinceUnknown() {
        val out = Presence(null, 0L, t0)
        val s = PlacesLogic.step(out, places, school.lat, school.lon, 10f, t0 + PlacesLogic.SINCE_GAP_MILLIS + 1)
        assertEquals("s", s.presence?.placeId)
        assertEquals(0L, s.presence?.since)
        assertEquals(PlaceChange.Arrived("s"), s.change)
    }

    @Test fun stayingKeepsTheFirstSince() {
        val inside = Presence("s", t0, t0)
        val s = PlacesLogic.step(inside, places, school.lat + 0.0003, school.lon, 10f, t0 + 30 * min)
        assertEquals(Presence("s", t0, t0 + 30 * min), s.presence)
        assertNull(s.change)
    }

    @Test fun leavingAndMovingBetweenPlaces() {
        val inside = Presence("s", t0, t0)
        val gone = PlacesLogic.step(inside, places, 37.41, -122.07, 10f, t0 + 10 * min)
        assertEquals(Presence(null, 0L, t0 + 10 * min), gone.presence)
        assertEquals(PlaceChange.Left("s"), gone.change)

        val moved = PlacesLogic.step(inside, places, home.lat, home.lon, 10f, t0 + 10 * min)
        assertEquals(Presence("h", t0 + 10 * min, t0 + 10 * min), moved.presence)
        assertEquals(PlaceChange.Arrived("h"), moved.change)
    }

    @Test fun sameOlderOrVaguePlacesChangeNothing() {
        val inside = Presence("s", t0, t0 + 5 * min)
        assertEquals(PlacesLogic.Step(inside, null), PlacesLogic.step(inside, places, 37.41, -122.07, 10f, t0 + 5 * min))
        assertEquals(PlacesLogic.Step(inside, null), PlacesLogic.step(inside, places, 37.41, -122.07, 10f, t0))
        assertEquals(
            PlacesLogic.Step(inside, null),
            PlacesLogic.step(inside, places, 37.41, -122.07, 2000f, t0 + 9 * min),
        )
        // No accuracy given: judged as it is.
        assertEquals("h", PlacesLogic.step(inside, places, home.lat, home.lon, null, t0 + 9 * min).presence?.placeId)
    }

    @Test fun aDeletedPlaceIsLeftQuietly() {
        val inGone = Presence("gone", t0, t0)
        val s = PlacesLogic.step(inGone, places, 37.41, -122.07, 10f, t0 + min)
        assertEquals(Presence(null, t0, t0 + min), s.presence)
        assertNull(s.change)
    }

    @Test fun rejudgeAfterAnEditNeverClaimsArrival() {
        val outside = Presence(null, 0L, t0)
        // A place drawn around where they already are: inside, since unknown.
        assertEquals(Presence("s", 0L, t0), PlacesLogic.rejudge(outside, places, school.lat, school.lon))
        // Unchanged judgment keeps its since.
        val inside = Presence("s", t0 - 10 * min, t0)
        assertEquals(inside, PlacesLogic.rejudge(inside, places, school.lat, school.lon))
        // Their place deleted: outside.
        assertEquals(Presence(null, 0L, t0), PlacesLogic.rejudge(inside, listOf(home), school.lat, school.lon))
    }

    @Test fun daysOnThePhonesCalendar() {
        val zone = TimeZone.getTimeZone("America/Los_Angeles")
        val cal = Calendar.getInstance(zone).apply {
            clear()
            set(2026, Calendar.DECEMBER, 5, 9, 30)
        }
        val now = cal.timeInMillis
        assertEquals(Day.TODAY, PlacesLogic.day(now, now - 9 * 60 * min, zone))
        assertEquals(Day.YESTERDAY, PlacesLogic.day(now, now - 10 * 60 * min, zone))
        assertEquals(Day.YESTERDAY, PlacesLogic.day(now, now - 33 * 60 * min, zone))
        assertEquals(Day.EARLIER, PlacesLogic.day(now, now - 34 * 60 * min, zone))
    }

    @Test fun sizesReadInLocalUnits() {
        assertEquals(Size.Feet(330), PlacesLogic.size(100, miles = true))
        assertEquals(Size.Feet(490), PlacesLogic.size(150, miles = true))
        assertEquals(Size.Feet(980), PlacesLogic.size(300, miles = true))
        assertEquals(Size.Miles(3), PlacesLogic.size(500, miles = true))
        assertEquals(Size.Miles(6), PlacesLogic.size(1000, miles = true))
        assertEquals(Size.Meters(150), PlacesLogic.size(150, miles = false))
        assertEquals(Size.Km(10), PlacesLogic.size(1000, miles = false))
        assertTrue(PlacesLogic.DEFAULT_RADIUS in PlacesLogic.RADII)
    }

    @Test fun theSizeStepsThroughTheFiveAndStopsAtEachEnd() {
        assertEquals(150, PlacesLogic.stepSize(100, +1))
        assertEquals(100, PlacesLogic.stepSize(100, -1))
        assertEquals(1000, PlacesLogic.stepSize(1000, +1))
        assertEquals(500, PlacesLogic.stepSize(1000, -1))
        // A size from elsewhere steps from the nearest of the five.
        assertEquals(500, PlacesLogic.stepSize(320, +1))
        assertEquals(150, PlacesLogic.stepSize(320, -1))
    }

    @Test fun aNewPlaceIs100MetersAcross330Feet() {
        assertEquals(100, PlacesLogic.DEFAULT_RADIUS)
        assertEquals(Size.Feet(330), PlacesLogic.size(PlacesLogic.DEFAULT_RADIUS, miles = true))
    }

    @Test fun coordinatesParsePlainly() {
        assertEquals(37.3875 to -122.084, PlacesLogic.parseCoordinates("37.3875, -122.0840"))
        assertEquals(37.3875 to -122.084, PlacesLogic.parseCoordinates(" 37.3875 -122.0840 "))
        assertEquals(37.3875 to -122.084, PlacesLogic.parseCoordinates("geo:37.3875,-122.0840?q=x"))
        assertNull(PlacesLogic.parseCoordinates("37.3875"))
        assertNull(PlacesLogic.parseCoordinates("91, 10"))
        assertNull(PlacesLogic.parseCoordinates("37, 181"))
        assertNull(PlacesLogic.parseCoordinates("north, west"))
        assertNull(PlacesLogic.parseCoordinates("NaN, 1"))
    }

    @Test fun namesAreCleanedAndUnique() {
        assertEquals("Grandma's house", PlacesLogic.cleanName("  Grandma's   house "))
        assertEquals(PlacesLogic.MAX_NAME_LENGTH, PlacesLogic.cleanName("x".repeat(60)).length)
        assertTrue(PlacesLogic.nameTaken(places, "home", null))
        assertFalse(PlacesLogic.nameTaken(places, "home", "h"))
        assertFalse(PlacesLogic.nameTaken(places, "Library", null))
        assertEquals(listOf("Home", "School"), PlacesLogic.ordered(listOf(school, home)).map { it.name })
    }
}
