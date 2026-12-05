package com.wanderwildwood.ibasho.push

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ConnectionPauseTest {

    // Hunt 7: updated from 0.1.57 with the connection already off. Nothing was owed, so the
    // server was never told and kept the phone askable.
    @Test fun aPauseFromBeforeTheUpdateIsOwed() {
        assertEquals(true, ConnectionPause.owedAfterUpdate(paused = true, owed = null))
    }

    @Test fun nothingOwedWhileOn() {
        assertNull(ConnectionPause.owedAfterUpdate(paused = false, owed = null))
    }

    // Already owed (the switch was flipped on this version): left as it is.
    @Test fun whatIsOwedStays() {
        assertEquals(false, ConnectionPause.owedAfterUpdate(paused = true, owed = false))
        assertEquals(true, ConnectionPause.owedAfterUpdate(paused = false, owed = true))
        assertEquals(false, ConnectionPause.owedAfterUpdate(paused = false, owed = false))
    }
}
