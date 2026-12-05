package com.wanderwildwood.ibasho.family

import com.wanderwildwood.ibasho.family.AskLogic.Ask
import com.wanderwildwood.ibasho.family.AskLogic.Asked
import com.wanderwildwood.ibasho.family.AskLogic.Line
import com.wanderwildwood.ibasho.family.AskLogic.Outcome
import com.wanderwildwood.ibasho.family.AskLogic.Plan
import com.wanderwildwood.ibasho.family.FamilyLogic.Seen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AskLogicTest {

    private val now = 1_764_913_000_000L
    private fun place(at: Long) = Seen.Place(37.3874, -122.0846, 10f, 80, at)

    // ----- who can be asked -----

    @Test fun askableOnlyWhenTheServerSaysCan() {
        assertTrue(AskLogic.askable(FamilyPerson("tomas", "K", false, canAsk = true, askState = "can")))
        assertFalse(AskLogic.askable(FamilyPerson("tomas", "K", false, canAsk = false, askState = "no_push")))
        assertFalse(AskLogic.askable(FamilyPerson("tomas", "K", false, canAsk = true, askState = "asking_off")))
        // An older server sends neither: never offered.
        assertFalse(AskLogic.askable(FamilyPerson("tomas", "K", false)))
    }

    @Test fun notAskedWhileTheirKeyHasChanged() {
        val ana = FamilyPerson("ana", "K", false, canAsk = true, askState = "can")
        assertTrue(AskLogic.askable(ana, keyChanged = false))
        // Her fresh place could not be shown until her new key is trusted.
        assertFalse(AskLogic.askable(ana, keyChanged = true))
    }

    @Test fun standingLinesForThoseWhoCannotBeAsked() {
        assertEquals(Outcome.ON_ITS_OWN, AskLogic.standing(FamilyPerson("nina", "K", false, false, "no_push")))
        assertEquals(Outcome.ASKING_OFF, AskLogic.standing(FamilyPerson("nina", "K", false, false, "asking_off")))
        assertNull(AskLogic.standing(FamilyPerson("nina", "K", false, true, "can")))
        // A press replaces an older ask's line for someone who paused or does not share.
        assertEquals(Outcome.NOT_SHARING, AskLogic.standing(FamilyPerson("nina", "K", false, false, "not_shared")))
        assertEquals(Outcome.PAUSED, AskLogic.standing(FamilyPerson("nina", "K", true, false, "paused")))
        assertNull(AskLogic.standing(FamilyPerson("nina", "K", false)))
    }

    // ----- reading the server's answer -----

    @Test fun everyResultTheServerSends() {
        fun of(status: Int, result: String, wait: Int? = null) = AskLogic.outcomeOf(
            status,
            """{"result":"$result","message":"x"${wait?.let { ",\"retryAfterSeconds\":$it" } ?: ""}}""",
        )
        assertEquals(Outcome.ASKED to 0, of(200, "asked"))
        assertEquals(Outcome.ON_ITS_OWN to 0, of(409, "no_push"))
        assertEquals(Outcome.NOT_SHARING to 0, of(403, "not_shared"))
        assertEquals(Outcome.PAUSED to 0, of(403, "paused"))
        assertEquals(Outcome.ASKING_OFF to 0, of(403, "asking_off"))
        assertEquals(Outcome.TOO_SOON to 95, of(429, "too_soon", 95))
        assertEquals(Outcome.TOO_SOON to 400, of(429, "busy", 400))
        assertEquals(Outcome.GONE to 0, of(404, "unknown"))
        assertEquals(Outcome.FAILED to 0, of(400, "bad_request"))
    }

    @Test fun aBodyThatCannotBeReadFallsBackOnTheStatus() {
        assertEquals(Outcome.FAILED, AskLogic.outcomeOf(500, "internal error").first)
        assertEquals(Outcome.FAILED, AskLogic.outcomeOf(null, null).first)
        assertEquals(Outcome.TOO_SOON, AskLogic.outcomeOf(429, "").first)
        assertEquals(Outcome.ON_ITS_OWN, AskLogic.outcomeOf(409, null).first)
        // An older server has no such path.
        assertEquals(Outcome.FAILED, AskLogic.outcomeOf(404, "404 page not found").first)
    }

    // ----- what the asking phone shows -----

    @Test fun waitingThenAnsweredWhenANewerPlaceComes() {
        val asked = Asked(Outcome.ASKED, now, placeBeforeMillis = now - 600_000)
        assertEquals(Line.Waiting, AskLogic.line(asked, place(now - 600_000), now + 10_000))
        assertEquals(Line.Answered, AskLogic.line(asked, place(now + 20_000), now + 30_000))
        // Later the place's own age says it; a stale "sent a fresh place" would mislead.
        assertNull(AskLogic.line(asked, place(now + 20_000), now + AskLogic.ANSWERED_SHOWN_MILLIS))
    }

    @Test fun aPlaceUnderAMinuteOldIsAnAnswerEvenIfSentBefore() {
        // The asked phone sent this place 40 s before the ask and sends it again (SEND_LAST).
        val asked = Asked(Outcome.ASKED, now, placeBeforeMillis = now - 40_000)
        assertEquals(Line.Answered, AskLogic.line(asked, place(now - 40_000), now + 5_000))
        // Two minutes old is not.
        val older = Asked(Outcome.ASKED, now, placeBeforeMillis = now - 120_000)
        assertEquals(Line.Waiting, AskLogic.line(older, place(now - 120_000), now + 5_000))
    }

    @Test fun noPlaceBeforeAskingCountsAnyPlaceAsTheAnswer() {
        val asked = Asked(Outcome.ASKED, now, placeBeforeMillis = 0)
        assertEquals(Line.Waiting, AskLogic.line(asked, Seen.NotSharing, now + 10_000))
        assertEquals(Line.Answered, AskLogic.line(asked, place(now - 5_000), now + 10_000))
    }

    @Test fun noAnswerAfterTheFollowUpEnds() {
        val asked = Asked(Outcome.ASKED, now, placeBeforeMillis = now - 600_000)
        val last = AskLogic.FOLLOW_UP_MILLIS.last()
        assertEquals(Line.Waiting, AskLogic.line(asked, place(now - 600_000), now + last - 1))
        assertEquals(Line.NoAnswer, AskLogic.line(asked, place(now - 600_000), now + last))
    }

    @Test fun linesGoAfterTenMinutes() {
        val asked = Asked(Outcome.ON_ITS_OWN, now)
        assertEquals(Line.OnItsOwn, AskLogic.line(asked, null, now + AskLogic.ASK_LIFE_MILLIS))
        assertNull(AskLogic.line(asked, null, now + AskLogic.ASK_LIFE_MILLIS + 1))
        assertNull(AskLogic.line(null, null, now))
    }

    @Test fun tooSoonCountsDownThenGoes() {
        val asked = Asked(Outcome.TOO_SOON, now, retryAtMillis = now + 95_000)
        assertEquals(Line.TryIn(95), AskLogic.line(asked, null, now))
        assertEquals(Line.TryIn(1), AskLogic.line(asked, null, now + 94_500))
        assertNull(AskLogic.line(asked, null, now + 95_000))
    }

    @Test fun refusalsReadPlainly() {
        assertEquals(Line.AskingOff, AskLogic.line(Asked(Outcome.ASKING_OFF, now), null, now))
        assertEquals(Line.NotSharing, AskLogic.line(Asked(Outcome.NOT_SHARING, now), null, now))
        assertEquals(Line.NotSharing, AskLogic.line(Asked(Outcome.GONE, now), null, now))
        assertEquals(Line.Paused, AskLogic.line(Asked(Outcome.PAUSED, now), null, now))
        assertEquals(Line.Failed, AskLogic.line(Asked(Outcome.FAILED, now), null, now))
    }

    @Test fun followUpStopsWhenEveryoneAskedHasAnswered() {
        val asked = mapOf(
            "tomas" to Asked(Outcome.ASKED, now, placeBeforeMillis = now - 600_000),
            "nina" to Asked(Outcome.ON_ITS_OWN, now),
            "ada" to Asked(Outcome.ASKED, now, placeBeforeMillis = now - 300_000),
        )
        val before = mapOf("tomas" to place(now - 600_000), "nina" to place(now - 60_000), "ada" to place(now - 300_000))
        assertEquals(setOf("tomas", "ada"), AskLogic.waitingFor(asked, before, now + 15_000))
        val half = before + ("tomas" to place(now + 12_000))
        assertEquals(setOf("ada"), AskLogic.waitingFor(asked, half, now + 30_000))
        val all = half + ("ada" to place(now + 25_000))
        assertTrue(AskLogic.waitingFor(asked, all, now + 50_000).isEmpty())
        // Nobody answers: the wait ends with the follow-up anyway.
        assertTrue(AskLogic.waitingFor(asked, before, now + AskLogic.FOLLOW_UP_MILLIS.last()).isEmpty())
    }

    @Test fun followUpIsShortAndEnds() {
        val f = AskLogic.FOLLOW_UP_MILLIS
        assertEquals(f.sorted(), f)
        assertTrue(f.size <= 6)
        assertTrue(f.last() <= 150_000L)
    }

    // ----- the asked phone -----

    @Test fun onlyAsksFromPeopleStillSharedWithAreAnswered() {
        val asks = listOf(
            Ask(1, "ada", now - 5_000),
            Ask(2, "tomas", now - 4_000),
            Ask(3, "ana", now - 3_000),
            Ask(4, "ada", now - AskLogic.ASK_LIFE_MILLIS - 1),
        )
        val b = AskLogic.batch(asks, chosen = setOf("ada", "tomas"), nowMillis = now)
        assertEquals(listOf(1L, 2L), b.answer.map { it.id })
        assertEquals(listOf(3L, 4L), b.drop.map { it.id })
        assertEquals(listOf("ada", "tomas"), b.askers)
    }

    @Test fun twoAsksFromOnePersonNameThemOnce() {
        val b = AskLogic.batch(listOf(Ask(1, "ada", now - 9_000), Ask(2, "ada", now)), setOf("ada"), now)
        assertEquals(listOf("ada"), b.askers)
        assertEquals(2, b.answer.size)
    }

    @Test fun nothingSharedNothingAnswered() {
        val b = AskLogic.batch(listOf(Ask(1, "ada", now)), emptySet(), now)
        assertTrue(b.answer.isEmpty())
        assertEquals(1, b.drop.size)
    }

    @Test fun oneLocatePerBurst() {
        // No recent locate, last upload long ago: look for a fresh place.
        assertEquals(Plan.LOCATE, AskLogic.plan(now, lastAskLocateMillis = 0, lastUploadMillis = now - 1_800_000))
        // A locate began 30 s ago and has not uploaded yet: this ask rides on it.
        assertEquals(Plan.JOIN, AskLogic.plan(now, now - 30_000, now - 1_800_000))
        // That locate has uploaded since: a place 20 s old is sent again, no new locate.
        assertEquals(Plan.SEND_LAST, AskLogic.plan(now, now - 30_000, now - 20_000))
        // A locate that never uploaded is not waited on forever.
        assertEquals(Plan.LOCATE, AskLogic.plan(now, now - AskLogic.LOCATE_JOIN_MILLIS - 1, now - 1_800_000))
        // The regular upload ran a moment ago: send that place again.
        assertEquals(Plan.SEND_LAST, AskLogic.plan(now, 0, now - 59_000))
        assertEquals(Plan.LOCATE, AskLogic.plan(now, 0, now - 61_000))
    }

    @Test fun aClockSetBackDoesNotJoinForever() {
        // A locate time in the future (clock changed) is not a locate under way.
        assertEquals(Plan.LOCATE, AskLogic.plan(now, now + 3_600_000, now - 1_800_000))
    }

    @Test fun pendingAsksMergeOnceAndAgeOut() {
        val a = Ask(1, "ada", now - 10_000)
        val b = Ask(2, "tomas", now - 5_000)
        assertEquals(listOf(a, b), AskLogic.merge(listOf(b), listOf(a, b)))
        val old = Ask(3, "ada", now - AskLogic.ASK_LIFE_MILLIS - 1)
        assertEquals(listOf(a), AskLogic.stillPending(listOf(old, a), now))
    }

    // ----- right after joining -----

    @Test fun newHereForADayAfterJoining() {
        assertTrue(HomeLogic.newHere(now, now - 60_000))
        assertTrue(HomeLogic.newHere(now, now - HomeLogic.NEW_HERE_MILLIS + 1))
        assertFalse(HomeLogic.newHere(now, now - HomeLogic.NEW_HERE_MILLIS))
        // Unknown (joined before this was kept): the plain words.
        assertFalse(HomeLogic.newHere(now, 0))
    }

    @Test fun anOldAskSaysNothingOnceTheyPause() {
        val now = 1_000_000_000L
        val asked = Asked(Outcome.ASKED, now)
        // Three minutes on, past the follow-ups: no place because they paused, not "no answer".
        assertNull(AskLogic.line(asked, Seen.Paused, now + 3 * 60_000))
        assertNull(AskLogic.line(asked, Seen.Paused, now + 10_000))
        // Their status line already says it: no second line repeating it.
        assertNull(AskLogic.line(Asked(Outcome.PAUSED, now), Seen.Paused, now))
        assertNull(AskLogic.line(Asked(Outcome.NOT_SHARING, now), Seen.NotSharing, now))
        // Without a place the ask is still waited for.
        assertEquals(Line.NoAnswer, AskLogic.line(asked, null, now + 3 * 60_000))
    }

    @Test fun anAskSaysNothingOnceTheirKeyChanged() {
        val now = 1_000_000_000L
        val asked = Asked(Outcome.ASKED, now)
        // The row reads "Their key changed. Tap to check it." and shows no place: no "Asked, but
        // no fresh place came yet" under it, early or late, answered or not.
        assertNull(AskLogic.line(asked, Seen.KeyChanged, now + 3 * 60_000))
        assertNull(AskLogic.line(asked, Seen.KeyChanged, now + 10_000))
        // Once the key is checked and the place shows again, the ask's own line comes back.
        assertEquals(Line.NoAnswer, AskLogic.line(asked, null, now + 3 * 60_000))
    }

    // The follow-up looks stop with the screen and, back within two minutes, go on (hunt 12-05).
    @Test fun followUpsLeftAfterComingBack() {
        val t = 1_800_000_000_000L
        assertEquals(AskLogic.FOLLOW_UP_MILLIS, AskLogic.followUpsLeft(t, t))
        // Back at 40 s: one look now for the missed ones, then 50, 80, 120 s.
        assertEquals(listOf(40_000L, 50_000L, 80_000L, 120_000L), AskLogic.followUpsLeft(t, t + 40_000L))
        // Back after the last: nothing.
        assertEquals(emptyList<Long>(), AskLogic.followUpsLeft(t, t + 120_000L))
        assertEquals(emptyList<Long>(), AskLogic.followUpsLeft(t, t + 600_000L))
    }
}
