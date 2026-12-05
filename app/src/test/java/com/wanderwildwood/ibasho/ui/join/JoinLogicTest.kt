package com.wanderwildwood.ibasho.ui.join

import com.wanderwildwood.ibasho.ui.join.JoinLogic.PasswordProblem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class JoinLogicTest {

    // Hunt 6: a status is not always a sure answer. The server can make the account and then
    // fail (500 "failed to create initial session"), and a proxy can time out after it made it.
    // Since 12-05 such a join starts over; this decides which words the person gets.
    @Test fun aServerErrorIsNoSureAnswer() {
        for (status in listOf(500, 502, 503, 504, 429, 408, 423)) {
            assertFalse("$status", JoinLogic.sureAnswer(status))
        }
        assertFalse(JoinLogic.sureAnswer(null))
        for (status in listOf(400, 401, 403, 404)) {
            assertTrue("$status", JoinLogic.sureAnswer(status))
        }
    }

    @Test fun thePersonTypesAPasswordOfAtLeastEightThatIsNotTheirName() {
        assertEquals(PasswordProblem.EMPTY, JoinLogic.passwordProblem("", "Ada Whitlock"))
        assertEquals(PasswordProblem.TOO_SHORT, JoinLogic.passwordProblem("1234567", "Ada"))
        assertNull(JoinLogic.passwordProblem("12345678", "Ada"))
        assertEquals(PasswordProblem.SAME_AS_NAME, JoinLogic.passwordProblem("ada whitlock", "Ada Whitlock"))
        assertNull(JoinLogic.passwordProblem("lantern-meadow", "Ada Whitlock"))
    }

    @Test fun aTypedNameIsShownAsTypedAndKeptOnTheServerAsOneWord() {
        assertEquals(JoinLogic.Names("Ada Whitlock", "Ada-Whitlock"), JoinLogic.names("  Ada   Whitlock "))
        assertEquals(JoinLogic.Names("Tomás Reyes", "Tomas-Reyes"), JoinLogic.names("Tomás Reyes"))
        assertEquals(JoinLogic.Names("Nina", "Nina"), JoinLogic.names("Nina"))
        // Nothing the server could take: no names at all.
        assertNull(JoinLogic.names("  "))
        assertNull(JoinLogic.names("…"))
        // A long shown name is cut; the account name follows the server's own limit.
        val long = JoinLogic.names("A".repeat(50))!!
        assertEquals(JoinLogic.SHOWN_NAME_MAX, long.shown.length)
        assertEquals(50, long.account.length)
    }
}
