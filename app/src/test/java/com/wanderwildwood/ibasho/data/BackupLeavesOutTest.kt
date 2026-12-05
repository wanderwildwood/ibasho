package com.wanderwildwood.ibasho.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupLeavesOutTest {
    @Test
    fun whoAskedStaysOnThePhoneWhereTheFamilyWasGoesInTheBackup() {
        val s = Settings()
        s[Settings.SET_PLACE_PRESENCE] = """{"Tomas":{"placeId":"school","since":1}}"""
        s[Settings.SET_FAMILY_ASKS_PENDING] = """[{"id":1,"asker":"Ada","unixMillis":1}]"""
        s[Settings.SET_NOTES_BATTERY_WARNED] = "Nina"
        s[Settings.SET_FAMILY_ASK_LOCATE_MILLIS] = 5L
        s[Settings.SET_PLACES] = """[{"name":"Home"}]"""
        val json = LastKnownLocationCache.gson().toJson(BackupLeavesOut.strip(s), Settings::class.java)
        for (gone in listOf("Ada", "Nina", "\"${Settings.SET_FAMILY_ASK_LOCATE_MILLIS}\"")) {
            assertFalse(json, json.contains(gone))
        }
        // Where each person was is kept since 12-05 (PRIVACY.md), and the named places too.
        assertTrue(json, json.contains("school"))
        assertEquals("""{"Tomas":{"placeId":"school","since":1}}""", s[Settings.SET_PLACE_PRESENCE])
        assertEquals("""[{"name":"Home"}]""", s[Settings.SET_PLACES])
    }
}
