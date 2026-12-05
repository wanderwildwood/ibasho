package com.wanderwildwood.ibasho.family

import com.wanderwildwood.ibasho.family.FamilyLogic.Age
import com.wanderwildwood.ibasho.family.FamilyLogic.Seen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FamilyLogicTest {

    private val ada = FamilyPerson("ada-whitlock", "KEY-A", false)
    private val tomas = FamilyPerson("tomas-reyes", "KEY-T", false)
    private val newcomer = FamilyPerson("newcomer", "", false)
    private val me = FamilyPerson("me", "KEY-ME", false)
    private val everyone = listOf(tomas, me, ada, newcomer)

    @Test
    fun nobodyIsSharedWithUntilTicked() {
        val p = FamilyLogic.plan("me", everyone, emptySet(), emptyMap())
        assertTrue(p.sealTo.isEmpty())
        assertTrue(p.audience.isEmpty())
    }

    @Test
    fun onlyTickedPeopleWithAKeyGetACopyAndFirstKeysArePinned() {
        val p = FamilyLogic.plan("me", everyone, setOf("ada-whitlock", "newcomer", "me", "gone"), emptyMap())
        assertEquals(listOf("ada-whitlock"), p.sealTo.map { it.name })
        // The newcomer stays in the audience: they will get copies once they set up.
        assertEquals(listOf("ada-whitlock", "newcomer"), p.audience)
        assertEquals(mapOf("ada-whitlock" to "KEY-A"), p.pins)
    }

    @Test
    fun aChangedKeyIsNotSealedToButKeptInTheAudience() {
        val pins = mapOf("ada-whitlock" to "OLD-KEY", "tomas-reyes" to "KEY-T")
        val p = FamilyLogic.plan("me", everyone, setOf("ada-whitlock", "tomas-reyes"), pins)
        assertEquals(listOf("tomas-reyes"), p.sealTo.map { it.name })
        assertEquals(listOf("ada-whitlock"), p.keyChanged)
        assertEquals(listOf("ada-whitlock", "tomas-reyes"), p.audience)
        assertEquals("OLD-KEY", p.pins["ada-whitlock"])
    }

    @Test
    fun untickingDropsThePersonFromTheAudience() {
        val p = FamilyLogic.plan("me", everyone, setOf("tomas-reyes"), mapOf("ada-whitlock" to "KEY-A"))
        assertEquals(listOf("tomas-reyes"), p.audience)
    }

    @Test
    fun whatTheViewerIsTold() {
        val pins = mapOf("ada-whitlock" to "KEY-A")
        assertEquals(Seen.Paused, FamilyLogic.before(ada.copy(paused = true), true, pins))
        assertEquals(Seen.NotSetUp, FamilyLogic.before(newcomer, false, pins))
        assertEquals(Seen.KeyChanged, FamilyLogic.before(ada.copy(publicKey64 = "OTHER"), true, pins))
        assertEquals(Seen.NotSharing, FamilyLogic.before(tomas, false, pins))
        assertNull(FamilyLogic.before(ada, true, pins))
    }

    @Test
    fun keysArePinnedOnSight() {
        val pins = FamilyLogic.pinOnSight(everyone, mapOf("ada-whitlock" to "OLD"))
        assertEquals("OLD", pins["ada-whitlock"])
        assertEquals("KEY-T", pins["tomas-reyes"])
        assertTrue("newcomer" !in pins)
    }

    @Test
    fun ages() {
        val now = 10_000_000_000L
        assertEquals(Age.JustNow, FamilyLogic.age(now, now - 59_000))
        assertEquals(Age.Minutes(12), FamilyLogic.age(now, now - 12 * 60_000 - 5))
        assertEquals(Age.Hours(3), FamilyLogic.age(now, now - 3 * 3_600_000 - 5))
        assertEquals(Age.Date(now - 86_400_000), FamilyLogic.age(now, now - 86_400_000))
        assertEquals(Age.JustNow, FamilyLogic.age(now, now + 5_000)) // a clock ahead
    }

    @Test
    fun everyoneHereTicksThosePresentAndNoOneWhoJoinsLater() {
        val names = everyone.map { it.name }
        val ticked = FamilyLogic.withEveryone("me", names, emptySet(), on = true)
        assertEquals(setOf("tomas-reyes", "ada-whitlock", "newcomer"), ticked)
        assertTrue(FamilyLogic.everyoneChosen("me", names, ticked))
        // Nina makes an account later: "Everyone here now" did not tick her ([welcome] does).
        val later = names + "nina"
        assertFalse(FamilyLogic.everyoneChosen("me", later, ticked))
        val nina = FamilyPerson("nina", "KEY-N", false)
        val p = FamilyLogic.plan("me", everyone + nina, ticked, emptyMap())
        assertEquals(listOf("ada-whitlock", "tomas-reyes"), p.sealTo.map { it.name })
        assertFalse("nina" in p.audience)
        assertEquals(listOf("nina"), FamilyLogic.welcome("me", later, ticked, ticked).added)
        // Unticking everyone here unticks those present and keeps nothing else of the old mode.
        assertEquals(emptySet<String>(), FamilyLogic.withEveryone("me", later, ticked + "nina", on = false))
        assertFalse(FamilyLogic.everyoneChosen("me", listOf("me"), emptySet()))
    }

    @Test
    fun someoneNewIsTickedOnTheNextLookWithoutAQuestion() {
        val present = listOf("me", "ada-whitlock", "tomas-reyes", "nina")
        // Nina is new (never seen here); Tomas was seen and unticked by hand: he stays unticked.
        val w = FamilyLogic.welcome("me", present, setOf("ada-whitlock", "tomas-reyes"), setOf("ada-whitlock"))
        assertEquals(listOf("nina"), w.added)
        assertEquals(setOf("ada-whitlock", "nina"), w.chosen)
        assertEquals(setOf("ada-whitlock", "tomas-reyes", "nina"), w.known)
        // The next look adds nobody: Nina is known now, and unticking her later sticks.
        val again = FamilyLogic.welcome("me", present, w.known, w.chosen - "nina")
        assertEquals(emptyList<String>(), again.added)
        assertFalse("nina" in again.chosen)
        // Several at once, in name order; this phone's own account is never ticked.
        assertEquals(
            listOf("ada-whitlock", "nina", "tomas-reyes"),
            FamilyLogic.welcome("me", present, emptySet(), emptySet()).added,
        )
    }

    @Test
    fun aPhoneUpdatedFromBeforeTheListTicksNobodyOnItsFirstLook() {
        val present = listOf("me", "ada-whitlock", "tomas-reyes")
        // Tomas was unticked by hand before the update: the first look must not tick him.
        val w = FamilyLogic.welcome("me", present, null, setOf("ada-whitlock"))
        assertEquals(emptyList<String>(), w.added)
        assertEquals(setOf("ada-whitlock"), w.chosen)
        assertEquals(setOf("ada-whitlock", "tomas-reyes"), w.known)
        // Someone who comes after that is ticked.
        val later = FamilyLogic.welcome("me", present + "nina", w.known, w.chosen)
        assertEquals(listOf("nina"), later.added)
    }

    @Test
    fun aChangedKeyShowsTheNewKeyAndTheFirstOne() {
        // Pin key A; the server then sends key B for the same name.
        val kek = com.wanderwildwood.ibasho.crypto.FamilyCrypto.deriveIdentityKek("ada-lane", ByteArray(32) { 1 })
        val a = com.wanderwildwood.ibasho.crypto.FamilyCrypto.generateIdentity("ada-lane", kek).publicRaw
        val b = com.wanderwildwood.ibasho.crypto.FamilyCrypto.generateIdentity("ada-lane", kek).publicRaw
        val a64 = java.util.Base64.getEncoder().encodeToString(a)
        val b64 = java.util.Base64.getEncoder().encodeToString(b)
        val pins = FamilyLogic.pinOnSight(listOf(FamilyPerson("ada-lane", a64, false)), emptyMap())
        val now = FamilyPerson("ada-lane", b64, false)
        // pinOnSight keeps the old pin, so the screen must not take the pin for the key to check.
        assertEquals(a64, FamilyLogic.pinOnSight(listOf(now), pins)["ada-lane"])
        val keys = FamilyLogic.keys(now, pins)
        assertEquals(b64, keys.now64)
        assertEquals(a64, keys.firstSeen64)
        val shown = java.util.Base64.getDecoder().decode(keys.now64)
        assertEquals(
            com.wanderwildwood.ibasho.crypto.FamilyCrypto.fingerprint(b),
            com.wanderwildwood.ibasho.crypto.FamilyCrypto.fingerprint(shown),
        )
    }

    @Test
    fun anUnchangedKeyShowsOnce() {
        val pins = mapOf("ada-whitlock" to "KEY-A")
        assertEquals(FamilyLogic.Keys("KEY-A", null), FamilyLogic.keys(ada, pins))
        // Not pinned yet: the server's key.
        assertEquals(FamilyLogic.Keys("KEY-T", null), FamilyLogic.keys(tomas, pins))
        // No key on the server: nothing to show unless one was pinned.
        assertEquals(FamilyLogic.Keys(null, null), FamilyLogic.keys(newcomer, pins))
        assertEquals(FamilyLogic.Keys("OLD", null), FamilyLogic.keys(newcomer, mapOf("newcomer" to "OLD")))
    }

    @Test fun trustPinsTheKeyThatWasShownNotTheServersNext() {
        // Hunt 12-05: Tomas's key changed to SHOWN, compared on screen; by the time Trust is
        // pressed the server hands out OTHER.
        val pins = mapOf("tomas-reyes" to "KEY-T", "ada-whitlock" to "KEY-A")
        val (pinned, changed) = FamilyLogic.trust("tomas-reyes", "SHOWN", pins, setOf("tomas-reyes"))
        assertEquals("SHOWN", pinned["tomas-reyes"])
        assertEquals("KEY-A", pinned["ada-whitlock"])
        assertFalse("tomas-reyes" in changed)
        // The next upload: the server's swapped key is not sealed to, and he is changed again.
        val swapped = tomas.copy(publicKey64 = "OTHER")
        val plan = FamilyLogic.plan("me", listOf(swapped, ada), setOf("tomas-reyes", "ada-whitlock"), pinned)
        assertEquals(listOf("ada-whitlock"), plan.sealTo.map { it.name })
        assertEquals(listOf("tomas-reyes"), plan.keyChanged)
        assertEquals("SHOWN", plan.pins["tomas-reyes"])
        assertEquals(Seen.KeyChanged, FamilyLogic.before(swapped, true, pinned))
        // And the key that was shown is sealed to when the server serves it.
        val kept = tomas.copy(publicKey64 = "SHOWN")
        assertEquals(listOf("tomas-reyes"), FamilyLogic.plan("me", listOf(kept), setOf("tomas-reyes"), pinned).sealTo.map { it.name })
    }

    @Test fun theConnectionSwitchPausesSharingOnTheServer() {
        assertFalse(FamilyLogic.serverPaused(sharing = true, connectionOff = false))
        assertTrue(FamilyLogic.serverPaused(sharing = true, connectionOff = true))
        assertTrue(FamilyLogic.serverPaused(sharing = false, connectionOff = false))
        assertTrue(FamilyLogic.serverPaused(sharing = false, connectionOff = true))
    }

    @Test fun aPauseFromTheConnectionIsNotTakenForSharingTurnedOffElsewhere() {
        // Paused from the web page: the switch here follows.
        assertTrue(FamilyLogic.followServerPause(serverPaused = true, sharing = true, connectionOff = false, owed = null))
        // Paused because this phone's connection is off: sharing stays on, to come back with it.
        assertFalse(FamilyLogic.followServerPause(true, true, connectionOff = true, owed = null))
        // Connection just turned on, its unpause not told yet: not a switch-off either.
        assertFalse(FamilyLogic.followServerPause(true, true, connectionOff = false, owed = false))
        assertFalse(FamilyLogic.followServerPause(true, true, connectionOff = false, owed = true))
        // Not paused, or sharing already off: nothing to follow.
        assertFalse(FamilyLogic.followServerPause(false, true, false, null))
        assertFalse(FamilyLogic.followServerPause(true, false, false, null))
    }
}
