package com.wanderwildwood.ibasho.family

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The name the family sees (12-05): sealed inside the place, never beside it. */
class ShownNamesTest {

    private val place = """{"lat":37.3874,"lon":-122.0846,"provider":"gps","bat":89,"date":1764946200000}"""

    @Test fun theNameRidesInsideThePlaceAndComesBackOut() {
        val sealed = FamilyLogic.withShownName(place, "Ada Whitlock")
        assertEquals("Ada Whitlock", FamilyLogic.shownNameIn(sealed))
        // The place itself is unchanged for whoever reads only the place.
        val loc = com.google.gson.Gson().fromJson(sealed, Map::class.java)
        assertEquals(37.3874, loc["lat"])
        assertEquals(89.0, loc["bat"])
    }

    @Test fun noNameMeansThePlaceGoesAsItIs() {
        assertEquals(place, FamilyLogic.withShownName(place, ""))
        assertEquals(place, FamilyLogic.withShownName(place, "   "))
        // An iPhone's place (the bridge) or an older version's: no name in it.
        assertNull(FamilyLogic.shownNameIn(place))
        assertNull(FamilyLogic.shownNameIn("not json"))
        assertNull(FamilyLogic.shownNameIn("""{"name":12}"""))
    }

    @Test fun aNameFromSomeoneElsesPlaceIsTidiedBeforeItIsShown() {
        assertEquals("Tomas Reyes", FamilyLogic.shownNameIn("""{"name":"  Tomas \n\t Reyes "}"""))
        val long = FamilyLogic.shownNameIn("""{"name":"${"N".repeat(200)}"}""")!!
        assertEquals(FamilyLogic.SHOWN_NAME_MAX, long.length)
        assertFalse(FamilyLogic.cleanShownName("Nina\u0007")!!.contains('\u0007'))
        assertNull(FamilyLogic.cleanShownName("\n\n"))
    }

    @Test fun theAccountNameStandsInWhenNoPlaceCarriedOne() {
        val names = mapOf("Ada-Whitlock" to "Ada Whitlock")
        assertEquals("Ada Whitlock", FamilyLogic.shown("Ada-Whitlock", names))
        // Tomas posts from an iPhone through the bridge: his account name.
        assertEquals("Tomas", FamilyLogic.shown("Tomas", names))
    }

    @Test fun theMainScreenSortsByTheNameItShows() {
        fun row(account: String, shown: String) = FamilyRepository.Row(
            FamilyPerson(account, "K", false),
            FamilyLogic.Seen.NotSharing, chosen = true, keyChanged = false, shown = shown,
        )
        val rows = listOf(row("zz-1", "Ada Whitlock"), row("aa-2", "Tomas Reyes"))
        assertEquals(listOf("Ada Whitlock", "Tomas Reyes"), HomeLogic.order(rows, "me").map { it.shown })
        assertTrue(HomeLogic.order(rows, "zz-1").none { it.person.name == "zz-1" })
    }
}
