package com.wanderwildwood.ibasho.family

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.SecureRandom

class InviteLinkTest {

    private val ada = InviteLink.Invite("https://family.example.org", "tok en&=#1", "Ada Whitlock")

    @Test fun buildThenParseGivesTheSameInvite() {
        val link = InviteLink.build(ada)
        assertTrue(link.startsWith("https://family.example.org/whereabouts/join#v=1&"))
        assertEquals(ada, InviteLink.parse(link))
        assertEquals(ada, InviteLink.parse(InviteLink.buildCustom(ada)))
    }

    @Test fun theTokenStaysAfterTheHash() {
        // A browser never sends the part after #, so the server's log never sees the token.
        val link = InviteLink.build(ada)
        assertFalse(link.substringBefore('#').contains("tok"))
    }

    @Test fun aServerUnderAPathKeepsItsPath() {
        val invite = InviteLink.Invite("https://example.org/fmd", "t", "Tomas")
        val link = InviteLink.build(invite)
        assertEquals("https://example.org/fmd/whereabouts/join", link.substringBefore('#'))
        assertEquals(invite, InviteLink.parse(link))
    }

    @Test fun findsTheLinkInsideAWholeMessage() {
        val message = "Ada invites you.\n\nOn an Android phone: open this link.\n" +
            InviteLink.build(ada) + "\n\nOn an iPhone: ask Ada."
        assertEquals(ada, InviteLink.parse(message))
        assertEquals(ada, InviteLink.parse("(" + InviteLink.build(ada) + ")"))
    }

    @Test fun aPortAndAnIpAddressAreKept() {
        val invite = InviteLink.Invite("https://10.0.2.2:8643", "abc", "Ada")
        assertEquals(invite, InviteLink.parse(InviteLink.build(invite)))
        assertEquals("10.0.2.2:8643", InviteLink.hostOf(invite.server))
    }

    @Test fun refusesWhatIsNotAnInvite() {
        assertNull(InviteLink.parse("hello"))
        assertNull(InviteLink.parse("https://example.org/whereabouts/join"))
        // Plain http, or no token: not usable.
        assertNull(InviteLink.parse("ibasho://join#s=http%3A%2F%2Fexample.org&t=x&f=A"))
        assertNull(InviteLink.parse("ibasho://join#s=https%3A%2F%2Fexample.org&t=&f=A"))
        // Someone's credentials hidden in the address.
        assertNull(InviteLink.parse("ibasho://join#s=https%3A%2F%2Fme%40example.org&t=x"))
    }

    @Test fun theInvitersNameMayBeMissing() {
        val p = InviteLink.parse("ibasho://join#s=https%3A%2F%2Fexample.org&t=x")
        assertEquals(InviteLink.Invite("https://example.org", "x", ""), p)
    }

    @Test fun namesBecomeWhatTheServerTakes() {
        assertEquals("Nina-Reyes", InviteLink.cleanName("  Nina   Reyes "))
        assertEquals("Tomas", InviteLink.cleanName("Tomás\n"))
        assertEquals("Ada", InviteLink.cleanName("Ada!"))
        assertEquals("ada_w", InviteLink.cleanName("ada_w"))
        assertNull(InviteLink.cleanName("   "))
        assertNull(InviteLink.cleanName("!!"))
        assertNull(InviteLink.cleanName("x".repeat(InviteLink.NAME_MAX + 1)))
        // What comes out always passes the server's own check.
        for (raw in listOf("Ada Whitlock", "Tomás Reyes", " Nina ", "a/b")) {
            assertTrue(InviteLink.cleanName(raw)!!.matches(Regex("[-_a-zA-Z0-9]{1,64}")))
        }
    }

    @Test fun passwordsAreLongReadableAndDifferent() {
        val random = SecureRandom()
        val a = InviteLink.makePassword(random)
        val b = InviteLink.makePassword(random)
        assertTrue(a.matches(Regex("[a-z3-9]{4}(-[a-z3-9]{4}){4}")))
        assertEquals(24, a.length)
        assertNotEquals(a, b)
        // None of the letters easily misread on the panel.
        assertFalse(a.any { it in "0o1liIs5z2" })
    }
}
