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
}
