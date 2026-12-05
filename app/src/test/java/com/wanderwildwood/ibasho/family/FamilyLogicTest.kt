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
        // Nina makes an account later: she is not shared with, and she is new here.
        val later = names + "nina"
        assertFalse(FamilyLogic.everyoneChosen("me", later, ticked))
        val nina = FamilyPerson("nina", "KEY-N", false)
        val p = FamilyLogic.plan("me", everyone + nina, ticked, emptyMap())
        assertEquals(listOf("ada-whitlock", "tomas-reyes"), p.sealTo.map { it.name })
        assertFalse("nina" in p.audience)
        assertEquals(listOf("nina"), FamilyLogic.newcomers("me", later, ticked, ticked))
        // Unticking everyone here unticks those present and keeps nothing else of the old mode.
        assertEquals(emptySet<String>(), FamilyLogic.withEveryone("me", later, ticked + "nina", on = false))
        assertFalse(FamilyLogic.everyoneChosen("me", listOf("me"), emptySet()))
    }

    @Test
    fun newcomersAreThoseNotYetAskedAbout() {
        val present = listOf("me", "ada-whitlock", "tomas-reyes", "nina")
        // Asking has not begun on this phone: nobody is new.
        assertEquals(emptyList<String>(), FamilyLogic.newcomers("me", present, null, emptySet()))
        // Answered "not now" (known) or already ticked: not asked again.
        assertEquals(
            listOf("nina"),
            FamilyLogic.newcomers("me", present, setOf("ada-whitlock"), setOf("tomas-reyes")),
        )
        assertEquals(
            listOf("ada-whitlock", "nina", "tomas-reyes"),
            FamilyLogic.newcomers("me", present, emptySet(), emptySet()),
        )
    }
}
