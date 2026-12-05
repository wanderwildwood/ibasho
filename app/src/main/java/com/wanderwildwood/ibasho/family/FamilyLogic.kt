package com.wanderwildwood.ibasho.family

/**
 * The decisions behind family sharing, kept free of Android and the network so they can be tested.
 * See docs/PLAN-family.md.
 */

/** Someone else on the server, as the server lists them. */
data class FamilyPerson(
    val name: String,
    /** Base64 of their 65-byte public point; empty if they have not set up sharing yet. */
    val publicKey64: String,
    val paused: Boolean,
    /** The server says asking would wake their phone (false from an older server). */
    val canAsk: Boolean = false,
    /** can, no_push, asking_off, paused or not_shared; null from an older server. */
    val askState: String? = null,
)

/** What one upload should do. */
data class SharePlan(
    /** People to seal this place for. */
    val sealTo: List<FamilyPerson>,
    /** Everyone this phone still shares with, sent so the server drops copies for anyone else. */
    val audience: List<String>,
    /** Chosen people whose key is not the one pinned: nothing new is sealed to them. */
    val keyChanged: List<String>,
    /** Pins after this upload: first-seen keys are added. */
    val pins: Map<String, String>,
)

object FamilyLogic {

    /**
     * "Everyone here now" ticks (or unticks) each person present. Someone who makes an account
     * later is ticked by [welcome] on this phone's next look, not by this.
     */
    fun withEveryone(me: String, present: List<String>, chosen: Set<String>, on: Boolean): Set<String> {
        val others = present.filter { it != me }.toSet()
        return if (on) chosen + others else chosen - others
    }

    /** True when everyone else here is ticked (and there is someone). */
    fun everyoneChosen(me: String, present: List<String>, chosen: Set<String>): Boolean {
        val others = present.filter { it != me }
        return others.isNotEmpty() && others.all { it in chosen }
    }

    /** The ticks and the people seen after [welcome]; [added] were ticked just now. */
    data class Welcomed(val chosen: Set<String>, val known: Set<String>, val added: List<String>)

    /**
     * Everyone shares at once (decided 12-05): someone new on the server is ticked on this
     * phone's next look, with no question, as the newcomer's own phone ticks everyone already
     * here when it joins. "New" means never seen on this phone ([known]); someone seen before
     * and unticked by hand stays unticked. [known] null means this phone has not begun keeping
     * the list (an update from an older version): everyone present is noted as seen, and
     * nobody is ticked for them, so ticks taken off by hand before the update stay off.
     */
    fun welcome(me: String, present: List<String>, known: Set<String>?, chosen: Set<String>): Welcomed {
        val others = present.filter { it != me }
        if (known == null) return Welcomed(chosen, others.toSet(), emptyList())
        val added = others.filter { it !in known && it !in chosen }.distinct().sorted()
        return Welcomed(chosen + added, known + others, added)
    }

    /**
     * Who gets a copy. Only people the owner ticked ([chosen]), who are on the server and have a
     * key. A key seen for the first time is pinned; a key that differs from its pin is not sealed
     * to (a server could hand over its own key in someone's place), and the person stays in the
     * audience so the copy sealed to their old key, which only they can open, is left alone.
     */
    fun plan(
        me: String,
        people: List<FamilyPerson>,
        chosen: Set<String>,
        pins: Map<String, String>,
    ): SharePlan {
        val newPins = pins.toMutableMap()
        val sealTo = mutableListOf<FamilyPerson>()
        val keyChanged = mutableListOf<String>()
        val audience = mutableListOf<String>()
        for (p in people.sortedBy { it.name }) {
            if (p.name == me || p.name !in chosen) continue
            audience += p.name
            if (p.publicKey64.isEmpty()) continue
            val pinned = pins[p.name]
            when {
                pinned == null -> {
                    newPins[p.name] = p.publicKey64
                    sealTo += p
                }
                pinned == p.publicKey64 -> sealTo += p
                else -> keyChanged += p.name
            }
        }
        return SharePlan(sealTo, audience, keyChanged, newPins)
    }

    /** What the Family screen says about one person. */
    sealed interface Seen {
        /** They share with this phone; [unixMillis] is when the place was taken. */
        data class Place(val lat: Double, val lon: Double, val accuracy: Float?, val battery: Int?, val unixMillis: Long) : Seen
        data object NotSharing : Seen
        data object Paused : Seen
        data object NotSetUp : Seen
        data object KeyChanged : Seen
        data object Unreadable : Seen
    }

    /**
     * The state of one person before their copy is opened: [Seen.Place] is decided by the caller
     * after opening. Returns null when the copy should be opened with [publicKey64].
     */
    fun before(person: FamilyPerson, hasCopy: Boolean, pins: Map<String, String>): Seen? = when {
        person.paused -> Seen.Paused
        person.publicKey64.isEmpty() -> Seen.NotSetUp
        pins[person.name] != null && pins[person.name] != person.publicKey64 -> Seen.KeyChanged
        !hasCopy -> Seen.NotSharing
        else -> null
    }

    /**
     * The keys to show for someone: [now64] is the key the server holds for them now (or the
     * pinned one when the server sends none), [firstSeen64] the key this phone pinned first,
     * set only when the two differ. A changed key is checked with the person before it is
     * trusted, so the screen must show the new one, not the pin.
     */
    data class Keys(val now64: String?, val firstSeen64: String?)

    fun keys(person: FamilyPerson, pins: Map<String, String>): Keys {
        val pinned = pins[person.name]
        val now = person.publicKey64.ifEmpty { null }
        return if (pinned != null && now != null && pinned != now) Keys(now, pinned)
        else Keys(now ?: pinned, null)
    }

    /** Pins a key the first time it is seen on the viewing side too. */
    fun pinOnSight(people: List<FamilyPerson>, pins: Map<String, String>): Map<String, String> {
        val out = pins.toMutableMap()
        for (p in people) if (p.publicKey64.isNotEmpty() && p.name !in out) out[p.name] = p.publicKey64
        return out
    }

    /**
     * "Trust their new key": the key the person compared on screen ([shownKey64]) becomes the
     * pin. Not the key the server hands out on the next look: a server that showed one key while
     * it was checked and serves another when Trust is pressed would otherwise get its own key
     * pinned and sealed to (hunt 12-05). If the server's key differs from the shown one by then,
     * [plan] and [before] find it changed again.
     */
    fun trust(
        name: String,
        shownKey64: String,
        pins: Map<String, String>,
        keyChanged: Set<String>,
    ): Pair<Map<String, String>, Set<String>> =
        (pins + (name to shownKey64)) to (keyChanged - name)

    /**
     * What the server's pause should be: paused while sharing is off, and also while the
     * connection is turned off under Finding this phone, since nothing is sent or answered then
     * and the people this phone shares with should be told so, not left asking (hunt 12-05).
     */
    fun serverPaused(sharing: Boolean, connectionOff: Boolean): Boolean = !sharing || connectionOff

    /**
     * Whether a paused account on the server means sharing was switched off elsewhere (the web
     * page), so this phone's switch follows. Not while this phone's own connection switch holds
     * the pause, nor while a pause or unpause from that switch has still to reach the server.
     */
    fun followServerPause(serverPaused: Boolean, sharing: Boolean, connectionOff: Boolean, owed: Boolean?): Boolean =
        serverPaused && sharing && !connectionOff && owed == null

    /** "just now", "12 min", "3 h", or null for older (the caller shows a date). */
    fun age(nowMillis: Long, thenMillis: Long): Age {
        val d = (nowMillis - thenMillis).coerceAtLeast(0)
        return when {
            d < 60_000 -> Age.JustNow
            d < 3_600_000 -> Age.Minutes((d / 60_000).toInt())
            d < 86_400_000 -> Age.Hours((d / 3_600_000).toInt())
            else -> Age.Date(thenMillis)
        }
    }

    sealed interface Age {
        data object JustNow : Age
        data class Minutes(val n: Int) : Age
        data class Hours(val n: Int) : Age
        data class Date(val millis: Long) : Age
    }

    // ----- shown names (12-05) -----

    /** The longest name taken from someone else's place. */
    const val SHOWN_NAME_MAX = 40

    /**
     * The place this phone seals ([placeJson], FmdLocation's JSON) with the name the family
     * sees put inside it as "name": the server never needs it, and only the people a place is
     * sealed for read it. Without a name the place goes as it is.
     */
    fun withShownName(placeJson: String, shown: String): String {
        val name = cleanShownName(shown) ?: return placeJson
        val obj = com.google.gson.JsonParser.parseString(placeJson).asJsonObject
        obj.addProperty("name", name)
        return obj.toString()
    }

    /** The name inside an opened place, or null (none, from an iPhone or an older version). */
    fun shownNameIn(plain: String): String? = runCatching {
        val obj = com.google.gson.JsonParser.parseString(plain).asJsonObject
        val e = obj.get("name")
        if (e == null || !e.isJsonPrimitive || !e.asJsonPrimitive.isString) null else cleanShownName(e.asString)
    }.getOrNull()

    /** A name to put on screen: no control characters or line breaks, spaces tidied, cut short. */
    fun cleanShownName(raw: String): String? {
        val one = raw.filter { !it.isISOControl() }.trim().replace(Regex("\\s+"), " ")
        return one.take(SHOWN_NAME_MAX).trim().ifEmpty { null }
    }

    /** What to call [account] on screen: the name their place carried, else the account name. */
    fun shown(account: String, names: Map<String, String>): String = names[account] ?: account
}
