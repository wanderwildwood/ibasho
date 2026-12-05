package com.wanderwildwood.ibasho.family

import com.wanderwildwood.ibasho.family.FamilyLogic.Seen
import com.wanderwildwood.ibasho.family.NotesLogic.Note
import com.wanderwildwood.ibasho.family.SteadyLogic.Motion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NotesLogicTest {

    // Made-up places around Mountain View, and the made-up family.
    private val home = NamedPlace("h", "Home", 37.3952, -122.0905, 150)
    private val school = NamedPlace("s", "School", 37.3874, -122.0846, 150)
    private val places = listOf(home, school)

    private val t0 = 1_800_000_000_000L
    private val min = 60_000L

    private fun north(p: NamedPlace, meters: Double) = (p.lat + meters / 111_195.0) to p.lon

    private fun look(vararg rows: Pair<String, Seen>) = FamilyRepository.Look(
        "Ada",
        rows.map { (name, seen) -> FamilyRepository.Row(FamilyPerson(name, "k", false), seen, false, false) },
    )

    /** Walks one person through fixes the way a look does, collecting the notes. */
    private fun walk(vararg fixes: Triple<Double, Double, Long>, muted: Set<String> = emptySet(), mutedPlaces: Set<String> = emptySet()): List<Note> {
        var prev: Presence? = null
        val notes = mutableListOf<Note>()
        for ((lat, lon, at) in fixes) {
            val step = PlacesLogic.step(prev, places, lat, lon, 10f, at)
            prev = step.presence
            val changes = listOfNotNull(step.change?.let { "Tomas" to it })
            notes += NotesLogic.placeNotes(changes, places, muted, mutedPlaces) { at }
        }
        return notes
    }

    @Test fun crossingAnEdgeGivesOneArriveAndOneLeave() {
        val (inLat, inLon) = north(school, 50.0)
        val (edgeLat, edgeLon) = north(school, 180.0) // past the radius, inside the exit circle
        val (outLat, outLon) = north(school, 400.0)
        val notes = walk(
            Triple(outLat, outLon, t0),
            Triple(inLat, inLon, t0 + 15 * min),
            Triple(edgeLat, edgeLon, t0 + 30 * min),
            Triple(inLat, inLon, t0 + 45 * min),
            Triple(outLat, outLon, t0 + 60 * min),
        )
        assertEquals(
            listOf(
                Note.Arrived("Tomas", "School", t0 + 15 * min),
                Note.Left("Tomas", "School", t0 + 60 * min),
            ),
            notes,
        )
    }

    @Test fun firstLookTellsNothing() {
        val (lat, lon) = north(home, 10.0)
        assertTrue(walk(Triple(lat, lon, t0)).isEmpty())
    }

    @Test fun mutedPeopleAndDeletedPlacesGetNoNotes() {
        val changes = listOf("Tomas" to PlaceChange.Arrived("h"), "Nina" to PlaceChange.Left("gone"))
        assertTrue(NotesLogic.placeNotes(changes, places, setOf("Tomas"), emptySet()) { t0 }.isEmpty())
        assertEquals(
            listOf(Note.Arrived("Tomas", "Home", t0)),
            NotesLogic.placeNotes(changes, places, emptySet(), emptySet()) { t0 },
        )
    }

    @Test fun batteryWarnsOncePerDrop() {
        val now = t0
        var s = NotesLogic.batteryStep(false, 40, now, now)
        assertFalse(s.notify); assertFalse(s.warned)
        s = NotesLogic.batteryStep(s.warned, 14, now, now)
        assertTrue(s.notify); assertTrue(s.warned)
        s = NotesLogic.batteryStep(s.warned, 9, now, now)
        assertFalse(s.notify); assertTrue(s.warned)
        // Wavering around the line does not warn again; only back at 20 % re-arms.
        s = NotesLogic.batteryStep(s.warned, 16, now, now)
        assertFalse(s.notify); assertTrue(s.warned)
        s = NotesLogic.batteryStep(s.warned, 14, now, now)
        assertFalse(s.notify)
        s = NotesLogic.batteryStep(s.warned, 20, now, now)
        assertFalse(s.warned)
        s = NotesLogic.batteryStep(s.warned, 12, now, now)
        assertTrue(s.notify)
    }

    @Test fun batteryIgnoresOldAndUnknownLevels() {
        val old = NotesLogic.batteryStep(false, 5, t0, t0 + NotesLogic.BATTERY_MAX_AGE_MILLIS + 1)
        assertFalse(old.notify); assertFalse(old.warned)
        assertFalse(NotesLogic.batteryStep(false, null, t0, t0).notify)
        assertFalse(NotesLogic.batteryStep(false, 0, t0, t0).notify)
        assertTrue(NotesLogic.batteryStep(true, -1, t0, t0).warned)
    }

    @Test fun batteryNotesForALook() {
        val l = look(
            "Tomas" to Seen.Place(37.39, -122.08, 10f, 9, t0 - 10 * min),
            "Nina" to Seen.Place(37.40, -122.07, 10f, 63, t0),
            "Ada Whitlock" to Seen.NotSharing,
        )
        val (warned, notes) = NotesLogic.batteryNotes(l, setOf("Nina"), emptySet(), t0) {
            if (it == "Tomas") "School" else null
        }
        assertEquals(setOf("Tomas"), warned)
        assertEquals(listOf(Note.BatteryLow("Tomas", 9, "School", t0 - 10 * min)), notes)
        // The same look again: already told.
        assertTrue(NotesLogic.batteryNotes(l, warned, emptySet(), t0) { null }.second.isEmpty())
        // Muted: the state still moves, so unmuting later does not bring an old heads-up.
        val (w2, n2) = NotesLogic.batteryNotes(l, emptySet(), setOf("Tomas"), t0) { null }
        assertEquals(setOf("Tomas"), w2)
        assertTrue(n2.isEmpty())
    }

    @Test fun steadyChoices() {
        assertEquals(30L, SteadyLogic.chosen(true, 30))
        assertNull(SteadyLogic.chosen(false, 30))
        assertNull(SteadyLogic.chosen(true, 45))
    }

    // Hunt 7: the share switch (or a person's tick) turned sharing on with the regular upload off,
    // and nothing was ever sent.
    @Test fun sharingOnStartsTheRegularUpload() {
        assertTrue(SteadyLogic.startUploads(turningOn = true, uploadsOn = false))
        // A pace already in force is kept.
        assertFalse(SteadyLogic.startUploads(turningOn = true, uploadsOn = true))
        // Turning sharing off leaves the upload under Finding this phone alone.
        assertFalse(SteadyLogic.startUploads(turningOn = false, uploadsOn = false))
        assertFalse(SteadyLogic.startUploads(turningOn = false, uploadsOn = true))
        assertEquals(30L, SteadyLogic.FAMILY_PACE_MINUTES)
        assertTrue(SteadyLogic.FAMILY_PACE_MINUTES in SteadyLogic.EVERY_MINUTES)
    }

    // "Only when asked" only once the server holds a copy: before that every asker reads "not shared".
    @Test fun onlyWhenAskedNeedsAPlaceSent() {
        assertEquals(SteadyLogic.OffLine.NOT_SENT, SteadyLogic.offLine(askable = true, sentOnce = false))
        assertEquals(SteadyLogic.OffLine.ONLY_WHEN_ASKED, SteadyLogic.offLine(askable = true, sentOnce = true))
        assertEquals(SteadyLogic.OffLine.NOT_SENT, SteadyLogic.offLine(askable = false, sentOnce = true))
        assertEquals(SteadyLogic.OffLine.NOT_SENT, SteadyLogic.offLine(askable = false, sentOnce = false))
    }

    @Test fun motionIsRateLimited() {
        val gap = SteadyLogic.MOTION_GAP_MILLIS
        // Never uploaded: go.
        assertEquals(Motion.UploadNow(t0 + gap), SteadyLogic.onMotion(t0, -1, 0))
        // A regular upload two minutes ago: wait until five minutes after it.
        assertEquals(Motion.Wait(t0 + 3 * min), SteadyLogic.onMotion(t0, t0 - 2 * min, 0))
        // A move upload ten minutes ago: wait for the rest of the gap.
        assertEquals(Motion.Wait(t0 + 5 * min), SteadyLogic.onMotion(t0, t0 - 10 * min, t0 - 10 * min))
        // Both long enough ago: go.
        assertEquals(Motion.UploadNow(t0 + gap), SteadyLogic.onMotion(t0, t0 - 6 * min, t0 - 16 * min))
        // A clock set back an hour does not hold the move upload off for an hour.
        assertEquals(Motion.UploadNow(t0 + gap), SteadyLogic.onMotion(t0, t0 + 60 * min, 0))
    }

    @Test fun noMoveUploadWithoutANetwork() {
        val gap = SteadyLogic.MOTION_GAP_MILLIS
        // Moving out of coverage: no locate (it could not be sent); listen again after a gap.
        assertEquals(Motion.Wait(t0 + gap), SteadyLogic.onMotion(t0, -1, 0, online = false))
        assertEquals(Motion.Wait(t0 + gap), SteadyLogic.onMotion(t0, t0 - 6 * min, t0 - 16 * min, online = false))
        // Back in coverage: the move upload goes as before.
        assertEquals(Motion.UploadNow(t0 + gap), SteadyLogic.onMotion(t0, t0 - 6 * min, t0 - 16 * min, online = true))
    }

    // Location allowed after joining: the first place goes now, not after the 30-minute wait.
    @Test fun catchUpSendsTheFirstPlaceAndLongOverdueOnes() {
        val t0 = 1_800_000_000_000L
        val min = 60_000L
        assertTrue(SteadyLogic.catchUp(t0, -1L, 30, 0L))
        assertTrue(SteadyLogic.catchUp(t0, 0L, 30, 0L))
        // On pace: nothing extra.
        assertFalse(SteadyLogic.catchUp(t0, t0 - 20 * min, 30, 0L))
        assertFalse(SteadyLogic.catchUp(t0, t0 - 59 * min, 30, 0L))
        // Two intervals and more behind: the job is held back.
        assertTrue(SteadyLogic.catchUp(t0, t0 - 61 * min, 30, 0L))
        // At most once in ten minutes, however often the app comes back.
        assertFalse(SteadyLogic.catchUp(t0, -1L, 30, t0 - 9 * min))
        assertTrue(SteadyLogic.catchUp(t0, -1L, 30, t0 - 11 * min))
        // A clock set back does not block it for good.
        assertTrue(SteadyLogic.catchUp(t0, -1L, 30, t0 + 60 * min))
    }

    @Test fun noCatchUpIsSpentWithoutLocationAllTheTime() {
        // Hunt 12-05: "While using the app" only. The locate would fail, so nothing is tried,
        // and no gap starts that would hold off the catch-up once "all the time" is allowed.
        val t0 = 1_733_400_000_000L
        val min = 60_000L
        assertFalse(SteadyLogic.catchUp(t0, -1L, 30, 0L, canLocate = false))
        // Allowed a minute later, nothing tried before: it goes at once.
        assertTrue(SteadyLogic.catchUp(t0 + min, -1L, 30, 0L, canLocate = true))
        // Whereas a try that was spent holds the next off for the gap.
        assertFalse(SteadyLogic.catchUp(t0 + min, -1L, 30, t0, canLocate = true))
    }
}
