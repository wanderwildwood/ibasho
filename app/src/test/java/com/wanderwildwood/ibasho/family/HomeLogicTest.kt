package com.wanderwildwood.ibasho.family

import com.wanderwildwood.ibasho.family.FamilyLogic.Seen
import com.wanderwildwood.ibasho.family.HomeLogic.Distance
import com.wanderwildwood.ibasho.family.HomeLogic.MyPlace
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeLogicTest {

    // Made-up spots around Mountain View.
    private val a = 37.4022 to -122.1010
    private val b = 37.3874 to -122.0846

    @Test fun distanceIsAboutRight() {
        val m = HomeLogic.distanceMeters(a.first, a.second, b.first, b.second)
        // About 2.2 km apart: checked against a second formula (equirectangular) to a few meters.
        val x = Math.toRadians(b.second - a.second) * Math.cos(Math.toRadians((a.first + b.first) / 2))
        val y = Math.toRadians(b.first - a.first)
        val flat = Math.sqrt(x * x + y * y) * 6_371_008.8
        assertEquals(flat, m, 5.0)
        assertEquals(0.0, HomeLogic.distanceMeters(a.first, a.second, a.first, a.second), 1e-6)
    }

    @Test fun nearThenMilesOrKm() {
        assertEquals(Distance.Near, HomeLogic.distance(149.0, miles = true))
        assertEquals(Distance.Miles(1), HomeLogic.distance(150.0, miles = true))
        assertEquals(Distance.Km(2), HomeLogic.distance(150.0, miles = false))
        assertEquals(Distance.Miles(14), HomeLogic.distance(2200.0, miles = true))
        assertEquals(Distance.Km(22), HomeLogic.distance(2200.0, miles = false))
    }

    @Test fun numbersReadPlainly() {
        assertEquals("0.4", HomeLogic.number(4))
        assertEquals("9.9", HomeLogic.number(99))
        assertEquals("10", HomeLogic.number(100))
        assertEquals("13", HomeLogic.number(125))
    }

    @Test fun milesWhereRoadSignsUseThem() {
        assertTrue(HomeLogic.usesMiles("US"))
        assertTrue(HomeLogic.usesMiles("gb"))
        assertFalse(HomeLogic.usesMiles("DE"))
        assertFalse(HomeLogic.usesMiles(""))
    }

    @Test fun roundedCoordinatesUseADot() {
        assertEquals("37.387, -122.085", HomeLogic.rounded(37.38740, -122.08460))
    }

    @Test fun selfPlaceOnlyWhileFresh() {
        val now = 1_800_000_000_000L
        assertTrue(HomeLogic.selfUsable(now, now - 60_000))
        assertTrue(HomeLogic.selfUsable(now, now - HomeLogic.SELF_FRESH_MILLIS))
        assertFalse(HomeLogic.selfUsable(now, now - HomeLogic.SELF_FRESH_MILLIS - 1))
        assertFalse(HomeLogic.selfUsable(now, 0))
        // A fix stored a moment after the clock was read, or a little ahead of it, still counts.
        assertTrue(HomeLogic.selfUsable(now, now + 1))
        assertTrue(HomeLogic.selfUsable(now, now + HomeLogic.SELF_AHEAD_MILLIS))
        // A clock set back further must not make a future fix look fresh.
        assertFalse(HomeLogic.selfUsable(now, now + HomeLogic.SELF_AHEAD_MILLIS + 1))
        assertFalse(HomeLogic.selfUsable(now, now + 3_600_000))
    }

    private fun row(name: String, seen: Seen) =
        FamilyRepository.Row(FamilyPerson(name, "k", false), seen, chosen = false, keyChanged = false)

    @Test fun placesFirstThenByNameAndNeverMe() {
        val place = Seen.Place(37.39, -122.08, null, 50, 0)
        val rows = listOf(
            row("nina", Seen.NotSharing),
            row("Tomas", place),
            row("Ada", place),
            row("Bea", Seen.Paused),
            row("me", place),
        )
        assertEquals(
            listOf("Ada", "Tomas", "Bea", "nina"),
            HomeLogic.order(rows, me = "me").map { it.person.name },
        )
    }

    @Test fun namesJoinedAsSaid() {
        assertEquals("", HomeLogic.joinNames(emptyList(), "and"))
        assertEquals("Tomas", HomeLogic.joinNames(listOf("Tomas"), "and"))
        assertEquals("Tomas and Nina", HomeLogic.joinNames(listOf("Tomas", "Nina"), "and"))
        assertEquals("Ada, Tomas and Nina", HomeLogic.joinNames(listOf("Ada", "Tomas", "Nina"), "and"))
    }

    @Test fun myPlaceLine() {
        val present = listOf("Nina", "Tomas")
        assertEquals(MyPlace.NotShared, HomeLogic.myPlace(false, setOf("Tomas"), present))
        assertEquals(MyPlace.NoOneChosen, HomeLogic.myPlace(true, emptySet(), present))
        assertEquals(MyPlace.Everyone, HomeLogic.myPlace(true, emptySet(), present, everyone = true))
        assertEquals(MyPlace.NotShared, HomeLogic.myPlace(false, emptySet(), present, everyone = true))
        // Someone chosen once and gone from the server since is not named.
        assertEquals(MyPlace.NoOneChosen, HomeLogic.myPlace(true, setOf("Ada"), present))
        assertEquals(MyPlace.SharedWith(listOf("Tomas")), HomeLogic.myPlace(true, setOf("Tomas", "Ada"), present))
        // Sharing with no location allowed sends nothing: said so, whoever is ticked.
        assertEquals(MyPlace.CannotSend, HomeLogic.myPlace(true, setOf("Tomas"), present, everyone = true, canLocate = false))
        assertEquals(MyPlace.NotShared, HomeLogic.myPlace(false, setOf("Tomas"), present, canLocate = false))
    }

    // A just-joined phone that has sent nothing yet is not "shared with everyone" (hunt 12-05).
    @Test fun myPlaceBeforeTheFirstUpload() {
        val present = listOf("Nina", "Tomas")
        assertEquals(MyPlace.NotSentYet, HomeLogic.myPlace(true, emptySet(), present, everyone = true, sentOnce = false))
        assertEquals(MyPlace.NotSentYet, HomeLogic.myPlace(true, setOf("Tomas"), present, sentOnce = false))
        assertEquals(MyPlace.NoOneChosen, HomeLogic.myPlace(true, emptySet(), present, sentOnce = false))
        assertEquals(MyPlace.CannotSend, HomeLogic.myPlace(true, emptySet(), present, everyone = true, canLocate = false, sentOnce = false))
        assertEquals(MyPlace.NotShared, HomeLogic.myPlace(false, emptySet(), present, everyone = true, sentOnce = false))
        assertEquals(MyPlace.Everyone, HomeLogic.myPlace(true, emptySet(), present, everyone = true, sentOnce = true))
    }

    // Hunt 7: sharing turned on after declining it at join, the regular upload off, nothing sent.
    // "It goes as soon as this phone finds where it is" was untrue: nothing was set to find it.
    @Test fun myPlaceWithNothingSetToSend() {
        val present = listOf("Nina", "Tomas")
        val mine = HomeLogic.myPlace(true, emptySet(), present, everyone = true, sentOnce = false, uploadsOn = false)
        assertEquals(MyPlace.NothingSet, mine)
        assertTrue(HomeLogic.myPlaceFirst(mine))
        // With the regular upload on it is only a matter of time.
        assertEquals(MyPlace.NotSentYet, HomeLogic.myPlace(true, emptySet(), present, everyone = true, sentOnce = false, uploadsOn = true))
        // Once a place has gone, the upload being off is a choice ("only when asked").
        assertEquals(MyPlace.Everyone, HomeLogic.myPlace(true, emptySet(), present, everyone = true, sentOnce = true, uploadsOn = false))
        // Location and the connection still come first.
        assertEquals(MyPlace.CannotSend, HomeLogic.myPlace(true, emptySet(), present, everyone = true, canLocate = false, sentOnce = false, uploadsOn = false))
        assertEquals(MyPlace.NoOneChosen, HomeLogic.myPlace(true, emptySet(), present, sentOnce = false, uploadsOn = false))
    }

    @Test fun attentionRowNotTwiceForLocation() {
        // Location refused while sharing, "Your place" line on screen: that line is enough.
        assertEquals(false, HomeLogic.showAttention(otherWarnings = false, sharingNeedsLocation = true, placeLineShown = true))
        // Nothing loaded, so no "Your place" line: the attention row says it.
        assertEquals(true, HomeLogic.showAttention(otherWarnings = false, sharingNeedsLocation = true, placeLineShown = false))
        // Anything else wrong as well: the row stays.
        assertEquals(true, HomeLogic.showAttention(otherWarnings = true, sharingNeedsLocation = true, placeLineShown = true))
        assertEquals(false, HomeLogic.showAttention(otherWarnings = false, sharingNeedsLocation = false, placeLineShown = false))
    }

    @Test fun nothingSentOpensTheMainScreen() {
        // Location refused while sharing: the one sign that nothing goes out comes first.
        assertTrue(HomeLogic.myPlaceFirst(HomeLogic.MyPlace.CannotSend))
        // Every other line stays after the people: a choice, or nothing wrong.
        for (m in listOf(
            HomeLogic.MyPlace.NotShared, HomeLogic.MyPlace.NoOneChosen, HomeLogic.MyPlace.Everyone,
            HomeLogic.MyPlace.NotSentYet, HomeLogic.MyPlace.SharedWith(listOf("Tomas")),
        )) assertFalse(m.toString(), HomeLogic.myPlaceFirst(m))
        // And it is not said twice: no attention row for the same thing once the line shows.
        assertFalse(HomeLogic.showAttention(otherWarnings = false, sharingNeedsLocation = true, placeLineShown = true))
    }

    @Test fun connectionOffSaysNothingIsSentAndComesFirst() {
        // Hunt 12-05: the connection switched off under Finding this phone, sharing still on.
        val off = HomeLogic.myPlace(
            sharing = true, chosen = setOf("Tomas"), present = listOf("Tomas", "Nina"),
            everyone = true, canLocate = true, sentOnce = true, connectionOff = true,
        )
        assertEquals(MyPlace.ConnectionOff, off)
        assertTrue(HomeLogic.myPlaceFirst(off))
        // It outranks location: turning the connection on is what lets anything go at all.
        assertEquals(MyPlace.ConnectionOff, HomeLogic.myPlace(true, emptySet(), emptyList(), canLocate = false, connectionOff = true))
        // Sharing off says so, whatever the connection.
        assertEquals(MyPlace.NotShared, HomeLogic.myPlace(false, setOf("Tomas"), listOf("Tomas"), connectionOff = true))
        // Connection on: as before.
        assertEquals(MyPlace.Everyone, HomeLogic.myPlace(true, setOf("Tomas"), listOf("Tomas"), everyone = true))
    }

    @Test fun theClockTicksAtEachWholeMinute() {
        val minute = 60_000L
        assertEquals(minute, HomeLogic.untilNextMinute(10 * minute))
        assertEquals(1L, HomeLogic.untilNextMinute(10 * minute - 1))
        assertEquals(minute - 15_000L, HomeLogic.untilNextMinute(10 * minute + 15_000L))
        // Never zero or negative, so the clock cannot spin.
        for (t in listOf(0L, 1L, 59_999L, 1_733_400_000_123L)) {
            val d = HomeLogic.untilNextMinute(t)
            assertTrue("$t -> $d", d in 1..minute)
        }
    }
}
