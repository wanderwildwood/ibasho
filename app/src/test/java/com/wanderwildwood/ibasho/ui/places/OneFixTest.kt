package com.wanderwildwood.ibasho.ui.places

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OneFixTest {
    private val now = 1_764_950_000_000L
    private val min = 60_000L

    // Hunt 7: a rough fix was stamped "now", so it beat newer real fixes and read "just now".
    // With its own time, the newer last known place wins.
    @Test fun aRoughFixKeepsItsOwnTime() {
        val rough = Triple(37.3874, -122.0846, OneFix.heardAt(now - 20 * min, now))
        val lastKnown = Triple(37.4030, -122.0790, now - 2 * min)
        assertEquals(lastKnown, OneFix.newest(now, listOf(rough, lastKnown)))
    }

    // A fix time a little ahead of the phone's clock (heard during this wait) counts as now.
    @Test fun aFixAheadOfTheClockCountsAsNow() {
        assertEquals(now, OneFix.heardAt(now + 5_000, now))
        assertEquals(now - 1_000, OneFix.heardAt(now - 1_000, now))
        val ahead = Triple(37.39, -122.08, OneFix.heardAt(now + 5_000, now))
        assertEquals(ahead, OneFix.newest(now, listOf(ahead)))
    }

    @Test fun nothingOlderThanHalfAnHour() {
        assertNull(OneFix.newest(now, listOf(Triple(37.39, -122.08, now - 31 * min))))
        assertNull(OneFix.newest(now, emptyList()))
    }
}
