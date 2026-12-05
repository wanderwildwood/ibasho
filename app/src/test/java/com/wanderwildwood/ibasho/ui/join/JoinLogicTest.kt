package com.wanderwildwood.ibasho.ui.join

import com.wanderwildwood.ibasho.ui.join.JoinLogic.Lost
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class JoinLogicTest {

    @Test fun aLoginAfterALostAnswerTellsWhetherTheAccountWasMade() {
        // Hunt 12-05: the join went out, no answer came back.
        assertEquals(Lost.JOINED, JoinLogic.afterLostAnswer(loggedIn = true, status = null))
        // The server answers: no such account, or not with this password.
        assertEquals(Lost.NOT_MADE, JoinLogic.afterLostAnswer(false, 404))
        assertEquals(Lost.NOT_MADE, JoinLogic.afterLostAnswer(false, 401))
        assertEquals(Lost.NOT_MADE, JoinLogic.afterLostAnswer(false, 403))
        // No answer again: still unknown, so the password is kept rather than thrown away.
        assertEquals(Lost.UNKNOWN, JoinLogic.afterLostAnswer(false, null))
    }

    @Test fun aKeptAttemptIsUsedOnlyForTheSameNameOnTheSameServer() {
        val kept = Triple("https://10.0.2.2:8643", "Nina-Birch", "made-password")
        assertTrue(JoinLogic.sameAttempt(kept, "https://10.0.2.2:8643", "Nina-Birch"))
        assertFalse(JoinLogic.sameAttempt(kept, "https://10.0.2.2:8643", "Nina-Wren"))
        assertFalse(JoinLogic.sameAttempt(kept, "https://other.example", "Nina-Birch"))
        assertFalse(JoinLogic.sameAttempt(null, "https://10.0.2.2:8643", "Nina-Birch"))
    }

    // Kept before every call, so an app stopped mid-join leaves it; let go once the server has
    // answered for sure (hunt 12-05 round 5).
    @Test fun aJoinAttemptStaysKeptOnlyWhileItIsUnknownWhetherItMadeTheAccount() {
        // Joined.
        assertFalse(JoinLogic.keepAttempt(failed = false, status = null, lost = null))
        assertFalse(JoinLogic.keepAttempt(failed = false, status = null, lost = JoinLogic.Lost.JOINED))
        // The server answered: the name is taken, the token is bad.
        assertFalse(JoinLogic.keepAttempt(failed = true, status = 400, lost = null))
        assertFalse(JoinLogic.keepAttempt(failed = true, status = 401, lost = null))
        // No answer, and a login found no such account.
        assertFalse(JoinLogic.keepAttempt(failed = true, status = null, lost = JoinLogic.Lost.NOT_MADE))
        // No answer and no word from the login either: kept, so the next try logs in first.
        assertTrue(JoinLogic.keepAttempt(failed = true, status = null, lost = JoinLogic.Lost.UNKNOWN))
    }
    // Hunt 6: a status is not always a sure answer. The server can make the account and then
    // fail (500 "failed to create initial session"), and a proxy can time out after it made it.
    @Test fun aServerErrorIsNoSureAnswer() {
        for (status in listOf(500, 502, 503, 504, 429, 408, 423)) {
            assertFalse("$status", JoinLogic.sureAnswer(status))
            assertEquals("$status", Lost.UNKNOWN, JoinLogic.afterLostAnswer(false, status))
            assertTrue("$status", JoinLogic.keepAttempt(failed = true, status = status, lost = null))
            assertTrue("$status", JoinLogic.keepAttempt(failed = true, status = status, lost = Lost.UNKNOWN))
            // A login that then finds no such account still lets it go.
            assertFalse("$status", JoinLogic.keepAttempt(failed = true, status = status, lost = Lost.NOT_MADE))
        }
        assertFalse(JoinLogic.sureAnswer(null))
        for (status in listOf(400, 401, 403, 404)) {
            assertTrue("$status", JoinLogic.sureAnswer(status))
            assertEquals("$status", Lost.NOT_MADE, JoinLogic.afterLostAnswer(false, status))
            assertFalse("$status", JoinLogic.keepAttempt(failed = true, status = status, lost = null))
        }
    }
}
