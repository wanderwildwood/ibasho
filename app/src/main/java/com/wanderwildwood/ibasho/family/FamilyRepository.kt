package com.wanderwildwood.ibasho.family

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.wanderwildwood.ibasho.crypto.FamilyCrypto
import com.wanderwildwood.ibasho.data.FmdLocation
import com.wanderwildwood.ibasho.data.Settings
import com.wanderwildwood.ibasho.data.SettingsRepository
import com.wanderwildwood.ibasho.family.FamilyLogic.Seen
import com.wanderwildwood.ibasho.net.FMD_SERVER_PROTO_V2
import com.wanderwildwood.ibasho.net.FmdServerApiV2RepoSpec
import com.wanderwildwood.ibasho.net.FmdServerApiV2Repository
import com.wanderwildwood.ibasho.net.FmdServerApiV2Service
import com.wanderwildwood.ibasho.net.ServerError
import com.wanderwildwood.ibasho.net.model.AckBody
import com.wanderwildwood.ibasho.net.model.AskBody
import com.wanderwildwood.ibasho.net.model.AskingBody
import com.wanderwildwood.ibasho.net.model.IdentityBody
import com.wanderwildwood.ibasho.net.model.PauseBody
import com.wanderwildwood.ibasho.net.model.SealedPut
import com.wanderwildwood.ibasho.net.model.SealedPutRequest
import com.wanderwildwood.ibasho.push.ConnectionPause
import com.wanderwildwood.ibasho.utils.SingletonHolder
import com.wanderwildwood.ibasho.utils.decodeBase64
import com.wanderwildwood.ibasho.utils.encodeBase64
import com.wanderwildwood.ibasho.utils.log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import retrofit2.Call
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Family sharing on this phone: the identity key, whom this phone shares with, the sealed copy
 * sent after each regular upload, and what others share with this phone. See docs/PLAN-family.md.
 *
 * No work of its own is scheduled here: sharing rides on the regular upload, and looking happens
 * when a screen asks or, with notes on, when [FamilyNotes]' background look runs.
 */
class FamilyRepository private constructor(private val context: Context) {

    companion object : SingletonHolder<FamilyRepository, Context>({ FamilyRepository(it.applicationContext) }) {
        private const val TAG = "Family"
    }

    class FamilyError(val error: ServerError) : Exception(error.message)

    /** One row on the Family screen. */
    data class Row(
        val person: FamilyPerson,
        val seen: Seen,
        /** This phone shares with them. */
        val chosen: Boolean,
        /** This phone stopped sealing to them because their key changed. */
        val keyChanged: Boolean,
        /** What the screens call them: the name their place carried, else the account name. */
        val shown: String = person.name,
    )

    data class Look(
        val me: String,
        val rows: List<Row>,
        /** This account's "let family ask where I am" switch on the server; null from an older server. */
        val askingAllowed: Boolean? = null,
        /** Whether the server can wake this phone (it holds a push address); null from an older server. */
        val hasPush: Boolean? = null,
    )

    /** What the server says about this account and the people on it. */
    private data class Family(
        val paused: Boolean,
        val people: List<FamilyPerson>,
        val askingAllowed: Boolean?,
        val hasPush: Boolean?,
    )

    private val settings = SettingsRepository.getInstance(context)
    private val gson = Gson()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()

    /** This account's identity, with the account it was opened for (name and master key). */
    @Volatile
    private var identity: Pair<String, FamilyCrypto.Identity>? = null

    @Volatile
    private var identityFor: Pair<String, String>? = null

    /**
     * Bumped by [forget] (log-out). A look that began before it does not write its result back
     * over the next account's empty state.
     */
    @Volatile
    private var generation = 0

    /**
     * The last look, kept in memory only, so a person's own screen and the main screen show the
     * same thing at once and look again only when asked or when it has grown old.
     */
    @Volatile
    var lastLook: Look? = null
        private set

    @Volatile
    var lastLookAt: Long = 0L
        private set

    /** What the last look found changed at named places, by person (for arrive and leave notes). */
    @Volatile
    var lastChanges: List<Pair<String, PlaceChange>> = emptyList()
        private set

    private val api get() = FmdServerApiV2Repository.getInstance(FmdServerApiV2RepoSpec(context))

    /** Family sharing needs a server account on the current protocol. */
    fun isAvailable(): Boolean =
        settings.serverAccountExists() &&
            (settings.get(Settings.SET_FMD_CRYPT_PROTO) as Number).toInt() == FMD_SERVER_PROTO_V2

    var isSharing: Boolean
        get() = settings.get(Settings.SET_FAMILY_SHARING) as Boolean
        private set(v) {
            settings.set(Settings.SET_FAMILY_SHARING, v)
            // The move upload listens only while sharing (SteadySharing).
            SteadySharing.sync(context)
        }

    val chosen: Set<String>
        get() = readJson(Settings.SET_FAMILY_AUDIENCE, object : TypeToken<Set<String>>() {}) ?: emptySet()

    /**
     * The people this phone has seen on the server; null until the first look notes them.
     * Anyone else on the server is new here, and is ticked on the next look (everyone shares
     * at once, 12-05; [FamilyLogic.welcome]).
     */
    private var known: Set<String>?
        get() = readJson(Settings.SET_FAMILY_KNOWN, object : TypeToken<Set<String>>() {})
        // Not a sign of joining: a phone updated from a version that did not keep this list
        // notes everyone on its first look too, months after it joined. When an account was
        // made is stamped where it is made (FmdServerApiV2Repository.register; hunt 12-05).
        set(v) = settings.set(Settings.SET_FAMILY_KNOWN, gson.toJson(v.orEmpty()))

    /** True when everyone else in the last look is ticked. */
    val everyoneChosen: Boolean
        get() {
            val l = lastLook ?: return false
            return FamilyLogic.everyoneChosen(l.me, l.rows.map { it.person.name }, chosen)
        }

    /** The name this account shows the family ("Ada Whitlock"); empty: the account name. */
    val myShownName: String
        get() = settings.get(Settings.SET_FAMILY_SHOWN_NAME) as String

    fun setMyShownName(shown: String) {
        settings.set(Settings.SET_FAMILY_SHOWN_NAME, FamilyLogic.cleanShownName(shown).orEmpty())
    }

    /** The names the others' places carried, by account name. */
    private var names: Map<String, String>
        get() = readJson(Settings.SET_FAMILY_NAMES, object : TypeToken<Map<String, String>>() {}) ?: emptyMap()
        set(v) = settings.set(Settings.SET_FAMILY_NAMES, if (v.isEmpty()) "" else gson.toJson(v))

    /** What to call [account] on screen and in notes: their own name if a place carried one. */
    fun shownName(account: String): String = FamilyLogic.shown(account, names)

    private var pins: Map<String, String>
        get() = readJson(Settings.SET_FAMILY_PINS, object : TypeToken<Map<String, String>>() {}) ?: emptyMap()
        set(v) = settings.set(Settings.SET_FAMILY_PINS, gson.toJson(v))

    private var keyChanged: Set<String>
        get() = readJson(Settings.SET_FAMILY_KEY_CHANGED, object : TypeToken<Set<String>>() {}) ?: emptySet()
        set(v) = settings.set(Settings.SET_FAMILY_KEY_CHANGED, gson.toJson(v))

    private fun <T> readJson(key: Int, type: TypeToken<T>): T? {
        val s = settings.get(key) as String
        if (s.isEmpty()) return null
        return runCatching { gson.fromJson<T>(s, type.type) }.getOrNull()
    }

    // ----- network -----

    private suspend fun <T> call(request: (FmdServerApiV2Service) -> Call<T>): T =
        suspendCancellableCoroutine { cont ->
            api.familyRequest(
                request,
                { cont.resume(it) },
                { cont.resumeWithException(FamilyError(it)) },
            )
        }

    /** This account's identity: opened from the server, or made now if it has none yet. */
    private suspend fun myIdentity(): Pair<String, FamilyCrypto.Identity> {
        val keys = api.longTermKeysOrNull() ?: throw IllegalStateException("not logged in")
        val me = keys.username
        // The master key too: an account deleted and made again under the same name has a new
        // identity, and the old private key must not be used for it.
        val account = me to FamilyCrypto.fingerprint(keys.masterKey)
        if (identityFor == account) identity?.let { return it }
        val kek = FamilyCrypto.deriveIdentityKek(me, keys.masterKey)

        fun adopt(body: IdentityBody): FamilyCrypto.Identity =
            FamilyCrypto.openIdentity(me, kek, body.encPrivateKey64.decodeBase64())
                ?: throw IllegalStateException("the identity on the server does not open with this account")

        val id = try {
            adopt(call { it.getIdentity() })
        } catch (e: FamilyError) {
            if (e.error.statusCode != 404) throw e
            val made = FamilyCrypto.generateIdentity(me, kek)
            val body = IdentityBody(made.publicRaw.encodeBase64(), made.encPrivate.encodeBase64())
            try {
                call { it.postIdentity(body) }
                made
            } catch (e2: FamilyError) {
                // Another device of this account made one first; the first one wins.
                if (e2.error.statusCode != 409 || e2.error.body == null) throw e2
                adopt(gson.fromJson(e2.error.body, IdentityBody::class.java))
            }
        }
        return (me to id).also {
            identity = it
            identityFor = account
        }
    }

    private suspend fun family(): Family {
        val r = call { it.getFamily() }
        val people = r.people.orEmpty().map {
            FamilyPerson(it.username, it.publicKey64.orEmpty(), it.paused, it.canAsk == true, it.askState)
        }
        return Family(r.me.paused, people, r.me.askingAllowed, r.me.hasPush)
    }

    // ----- sharing -----

    /** After a regular upload: seal the same place for each chosen person. Never throws. */
    fun shareInBackground(location: FmdLocation) {
        if (!isSharing || !isAvailable()) return
        scope.launch {
            try {
                mutex.withLock { share(location) }
            } catch (e: Exception) {
                context.log().w(TAG, "Sharing with family failed: ${e.message}")
            }
        }
    }

    private suspend fun share(location: FmdLocation) {
        if (!isSharing) return
        // Connection turned off under Finding this phone: nothing is sent until it is on again.
        if (ConnectionPause.isPaused(context)) return
        val (me, id) = myIdentity()
        settleConnection()
        val (paused, people) = family()
        if (FamilyLogic.followServerPause(paused, isSharing, ConnectionPause.isPaused(context), ConnectionPause.owed(context))) {
            // Switched off elsewhere (the web page): follow it.
            isSharing = false
            return
        }
        settle(me, people)
        val plan = FamilyLogic.plan(me, people, chosen, pins)
        // The name the family sees rides inside the sealed place (12-05), never beside it.
        val plain = FamilyLogic.withShownName(location.encodeToJson(), myShownName).toByteArray()
        val items = plan.sealTo.map { p ->
            SealedPut(
                viewer = p.name,
                unixMillis = location.timeMillis,
                ciphertext64 = FamilyCrypto.seal(
                    me, id.privateKey, p.name, p.publicKey64.decodeBase64(),
                    location.timeMillis, plain,
                ).encodeBase64(),
            )
        }
        pins = plan.pins
        keyChanged = plan.keyChanged.toSet()
        call { it.postFamilyLocations(SealedPutRequest(items, plan.audience)) }
        context.log().i(TAG, "Shared the last place with ${items.size} of ${plan.audience.size} chosen")
        // Whoever asked "where are you now?" has the newer copy now.
        ackPending()
    }

    /** Sends the chosen list now (with the last known place, if there is one). */
    private suspend fun shareNow() {
        val last = settings.getLastKnownLocation()
        if (last != null) {
            share(last)
        } else if (isSharing && !ConnectionPause.isPaused(context)) {
            myIdentity()
            val me = identity!!.first
            val people = family().people
            val plan = FamilyLogic.plan(me, people, chosen, pins)
            call { it.postFamilyLocations(SealedPutRequest(emptyList(), plan.audience)) }
        }
    }

    /**
     * Turns sharing on or off. Off takes every copy off the server at once. With the connection
     * turned off the server stays paused either way; turning the connection on lifts it.
     *
     * Runs to its end once begun, so leaving the screen during "Saving..." cannot leave the
     * server unpaused with the switch here off (hunt 12-05).
     */
    suspend fun setSharing(on: Boolean) = finishOnceStarted {
        mutex.withLock {
            val connectionOff = ConnectionPause.isPaused(context)
            call { it.postFamilyPause(PauseBody(paused = FamilyLogic.serverPaused(on, connectionOff))) }
            isSharing = on
            // Whatever the connection switch owed the server is said by this pause.
            ConnectionPause.settled(context, null)
            // With the regular upload off nothing would ever locate, so a phone with no last
            // place would send nothing and could not be asked either (hunt 7). It starts at the
            // family pace, as a join does, and sends a place at once.
            if (SteadyLogic.startUploads(on, SteadySharing.uploadsOn(context))) {
                SteadySharing.setEvery(context, SteadyLogic.FAMILY_PACE_MINUTES)
            }
            if (on) shareNow()
        }
    }

    /**
     * The connection was turned off or on (ConnectionPause): tell the server, and with it on
     * again send the last place. Never throws; what could not be told is told later.
     */
    fun tellConnection() {
        scope.launch {
            try {
                mutex.withLock {
                    settleConnection(quiet = false)
                    if (isSharing && isAvailable() && !ConnectionPause.isPaused(context)) shareNow()
                }
            } catch (e: Exception) {
                context.log().w(TAG, "Could not tell the server about the connection: ${e.message}")
            }
        }
    }

    /**
     * Posts the family pause the connection switch still owes the server, if any. Only matters
     * while sharing is on: with sharing off the server is paused already. [quiet]: a failure is
     * logged, not thrown (it is tried again on the next look or upload).
     */
    private suspend fun settleConnection(quiet: Boolean = true) {
        val owed = ConnectionPause.owed(context) ?: return
        if (!isSharing || !isAvailable()) {
            ConnectionPause.settled(context, owed)
            return
        }
        try {
            call { it.postFamilyPause(PauseBody(paused = owed)) }
            ConnectionPause.settled(context, owed)
            context.log().i(TAG, if (owed) "Connection off: sharing paused on the server" else "Connection on: sharing goes on")
        } catch (e: Exception) {
            if (!quiet) throw e
            context.log().w(TAG, "Could not tell the server about the connection yet: ${e.message}")
        }
    }

    /**
     * Ticks (or unticks) everyone on the server right now, read fresh from the server so a
     * screen that has not looked yet cannot tick or untick the wrong people. Throws when the
     * server cannot be asked; then nothing changes. People who join later are ticked by settle.
     */
    suspend fun setEveryone(on: Boolean) = finishOnceStarted {
        mutex.withLock {
            val (me, _) = myIdentity()
            val present = family().people.map { it.name }
            known = known.orEmpty() + present.filter { it != me }
            changeAudience(FamilyLogic.withEveryone(me, present, chosen, on))
        }
    }

    /** Ticks or unticks a person. Unticking takes their copy off the server now. */
    suspend fun setChosen(name: String, on: Boolean) = finishOnceStarted {
        mutex.withLock {
            known = known.orEmpty() + name
            changeAudience(if (on) chosen + name else chosen - name)
        }
    }

    /**
     * A tick or untick ([name]), or "Everyone here now" ([name] null), that the server may
     * refuse: then the old ticks are back and nothing is said (decided 12-05: ticks the server
     * refused are quietly dropped). Returns whether it took.
     */
    suspend fun tryTicks(name: String?, on: Boolean): Boolean = try {
        if (name == null) setEveryone(on) else setChosen(name, on)
        true
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        context.log().w(TAG, "A tick was not taken: ${e.message}")
        false
    }

    /**
     * Saves new ticks and, while sharing, sends them at once: an untick takes that person's copy
     * off the server. Callers run it to its end once begun, so leaving the screen during
     * "Saving..." cannot keep the untick here while the server keeps their copy (hunt 12-05).
     * If the server cannot be told, the old ticks come back and the error is thrown, so the
     * screen says it failed and shows what the server still holds.
     */
    private suspend fun changeAudience(next: Set<String>) {
        val before = chosen
        setAudience(next)
        if (!isSharing) return
        try {
            shareNow()
        } catch (e: Exception) {
            setAudience(before)
            throw e
        }
    }

    /** Saves the ticks and keeps the last look's rows in step, so screens show them at once. */
    private fun setAudience(next: Set<String>) {
        settings.set(Settings.SET_FAMILY_AUDIENCE, gson.toJson(next))
        lastLook = lastLook?.let { l -> l.copy(rows = l.rows.map { it.copy(chosen = it.person.name in next) }) }
    }

    /**
     * Trusts a person's new key (after a reinstall, say): exactly the key the screen showed and
     * they compared ([shownKey64]), never whatever the server hands out next. Runs to its end
     * once begun. The trust stays when the share after it fails; the next upload sends it.
     */
    suspend fun acceptNewKey(name: String, shownKey64: String) = finishOnceStarted {
        mutex.withLock {
            val (p, k) = FamilyLogic.trust(name, shownKey64, pins, keyChanged)
            pins = p
            keyChanged = k
            if (isSharing) shareNow()
        }
    }

    // ----- looking -----

    /** Who is here, and the last place of each person who shares with this phone. */
    suspend fun look(): Look = mutex.withLock { lookLocked() }

    /**
     * A look, with what it found changed at named places, taken together under the lock so a
     * screen looking at the same moment cannot swap the changes for its own (arrive and leave
     * notes, [FamilyNotes]).
     */
    suspend fun lookWithChanges(): Pair<Look, List<Pair<String, PlaceChange>>> =
        mutex.withLock { lookLocked() to lastChanges }

    private suspend fun lookLocked(): Look {
        val gen = generation
        val (me, id) = myIdentity()
        settleConnection()
        val fam = family()
        val (paused, people) = fam
        if (FamilyLogic.followServerPause(paused, isSharing, ConnectionPause.isPaused(context), ConnectionPause.owed(context))) {
            isSharing = false
        }
        // The server holds the switch (the web page can change it too); this phone keeps a copy.
        fam.askingAllowed?.let { settings.set(Settings.SET_FAMILY_ASK_ALLOWED, it) }
        val copies = call { it.getFamilyLocations() }.items.orEmpty().associateBy { it.owner }
        val pinned = FamilyLogic.pinOnSight(people, pins)
        pins = pinned
        val welcomed = settle(me, people)
        // Someone new was ticked just now: they get this phone's last place at once rather than
        // with the next upload. Never fails the look; the next upload sends it anyway.
        if (welcomed.isNotEmpty() && isSharing && !ConnectionPause.isPaused(context) && !paused) {
            try {
                shareNow()
            } catch (e: Exception) {
                context.log().w(TAG, "Could not share with someone new yet: ${e.message}")
            }
        }
        val chosenNow = chosen
        val changed = keyChanged
        val heard = names.toMutableMap()
        val rows = people.sortedBy { it.name }.map { p ->
            val copy = copies[p.name]
            val seen = FamilyLogic.before(p, copy != null, pinned) ?: try {
                val plain = FamilyCrypto.open(
                    me, id.privateKey, p.name, p.publicKey64.decodeBase64(),
                    copy!!.unixMillis, copy.ciphertext64.decodeBase64(),
                )
                val text = String(plain)
                FamilyLogic.shownNameIn(text)?.let { heard[p.name] = it }
                val loc = FmdLocation.decodeFromJson(text)
                if (loc == null || !loc.lat.isFinite() || !loc.lon.isFinite()) Seen.Unreadable
                else Seen.Place(loc.lat, loc.lon, loc.accuracy, loc.batteryLevel, loc.timeMillis)
            } catch (e: FamilyCrypto.BadSeal) {
                Seen.Unreadable
            }
            Row(p, seen, p.name in chosenNow, p.name in changed)
        }.map { it.copy(shown = FamilyLogic.shown(it.person.name, heard)) }
        return Look(me, rows, fam.askingAllowed, fam.hasPush).also {
            // Logged out while looking: this look belongs to the account that is gone.
            if (gen != generation) return it
            if (heard != names) names = heard
            // Named places judge each new place here, so "since" is kept whichever screen looked.
            lastChanges = PlacesRepository.getInstance(context).observe(it)
            lastLook = it
            lastLookAt = System.currentTimeMillis()
        }
    }

    /**
     * Before sharing or looking: the retired "everyone, later arrivals too" mode becomes ticks
     * for those here now, and anyone new on the server since the last look is ticked (everyone
     * shares at once, 12-05). Returns who was ticked just now.
     */
    private fun settle(me: String, people: List<FamilyPerson>): List<String> {
        val others = people.map { it.name }.filter { it != me }
        if (settings.get(Settings.SET_FAMILY_SHARE_ALL) as Boolean) {
            setAudience(FamilyLogic.withEveryone(me, others, chosen, true))
            settings.set(Settings.SET_FAMILY_SHARE_ALL, false)
        }
        val w = FamilyLogic.welcome(me, others, known, chosen)
        if (w.added.isNotEmpty()) {
            setAudience(w.chosen)
            context.log().i(TAG, "Someone new here: ticked ${w.added.size}")
        }
        if (w.known != known) known = w.known
        return w.added
    }

    /**
     * When this phone made its account on the server (the join wizard or Register); 0 for an
     * account logged into, or made before this was kept: nobody new is waiting to be shared with.
     */
    val joinedMillis: Long
        get() = (settings.get(Settings.SET_FAMILY_JOINED_MILLIS) as Number).toLong()

    /** Fingerprints to compare in person: [now] the key the server holds for them now. */
    data class Prints(val now: String, val firstSeen: String?)

    /**
     * The fingerprint of the key a person has now, and, when it is not the one this phone pinned
     * first, that one too: after a key change the new key is the one to check with them.
     */
    fun fingerprintsOf(person: FamilyPerson): Prints? {
        val k = FamilyLogic.keys(person, pins)
        val now = k.now64 ?: return null
        return Prints(
            FamilyCrypto.fingerprint(now.decodeBase64()),
            k.firstSeen64?.let { FamilyCrypto.fingerprint(it.decodeBase64()) },
        )
    }

    /** The fingerprint of this phone's own key, once a look has opened it (null before). */
    val myFingerprint: String?
        get() = identity?.second?.publicRaw?.let { FamilyCrypto.fingerprint(it) }

    // ----- "Where are you now?": asking -----

    /** What asking each person found, by name, for the screens (kept in memory only). */
    @Volatile
    var asked: Map<String, AskLogic.Asked> = emptyMap()
        private set

    /**
     * Asks [name]'s phone for a fresh place. A failure is an outcome too; the only throw is the
     * cancellation of a caller cancelled before the ask went out (nothing is sent then). The
     * place this phone had for them is kept, so the screens can tell when a newer one arrives.
     */
    suspend fun ask(name: String): AskLogic.Asked = finishOnceStarted {
        // Once sent, an ask cannot be taken back, so its answer is waited for and recorded even
        // when the screen that asked is closed; a caller already cancelled sends nothing.
        val before = (lastLook?.rows?.firstOrNull { it.person.name == name }?.seen as? Seen.Place)?.unixMillis ?: 0L
        val now = System.currentTimeMillis()
        val (outcome, wait) = try {
            val r = call { it.postFamilyAsk(AskBody(name)) }
            AskLogic.outcomeOf(200, gson.toJson(r))
        } catch (e: FamilyError) {
            AskLogic.outcomeOf(e.error.statusCode, e.error.body)
        } catch (e: Exception) {
            AskLogic.Outcome.FAILED to 0
        }
        context.log().i(TAG, "Asked $name: $outcome")
        val result = AskLogic.Asked(outcome, now, now + wait * 1000L, before)
        asked = asked + (name to result)
        result
    }

    /** Notes what pressing "Where are you now?" says for someone who cannot be asked, without asking. */
    fun noteStanding(name: String, outcome: AskLogic.Outcome) {
        asked = asked + (name to AskLogic.Asked(outcome, System.currentTimeMillis()))
    }

    /** The asks waiting for this phone, oldest first. */
    suspend fun waitingAsks(): List<AskLogic.Ask> =
        call { it.getFamilyAsks() }.asks.orEmpty().map { AskLogic.Ask(it.id, it.asker, it.unixMillis) }

    /** Marks asks answered (or given up on), so the server stops serving them. */
    suspend fun ack(ids: List<Long>) {
        if (ids.isEmpty()) return
        val r = call { it.postFamilyAsksAck(AckBody(ids)) }
        context.log().i(TAG, "Marked ${r.acked} of ${ids.size} asks answered")
    }

    /** Asks answered by the next sharing upload. */
    var pendingAsks: List<AskLogic.Ask>
        get() = readJson(Settings.SET_FAMILY_ASKS_PENDING, object : TypeToken<List<AskLogic.Ask>>() {}) ?: emptyList()
        set(v) = settings.set(Settings.SET_FAMILY_ASKS_PENDING, if (v.isEmpty()) "" else gson.toJson(v))

    /** After a sharing upload: the asks it answers are marked so. Never throws. */
    private suspend fun ackPending() {
        val waiting = AskLogic.stillPending(pendingAsks, System.currentTimeMillis())
        pendingAsks = emptyList()
        try {
            ack(waiting.map { it.id })
        } catch (e: Exception) {
            // Unmarked asks run out on the server after ten minutes.
            context.log().w(TAG, "Could not mark asks answered: ${e.message}")
        }
    }

    /** Shares the last place again now, for asks a place sent a moment ago already answers. */
    suspend fun shareLastAgain() = mutex.withLock {
        val last = settings.getLastKnownLocation()
        if (last != null && isSharing) share(last) else ackPending()
    }

    /** This phone's copy of the switch that lets the people it shares with ask for a fresh place. */
    val askingAllowed: Boolean
        get() = settings.get(Settings.SET_FAMILY_ASK_ALLOWED) as Boolean

    /** Turns asking on or off on the server; the copy here changes only once the server has. */
    suspend fun setAskingAllowed(on: Boolean) = mutex.withLock {
        val r = call { it.postFamilyAsking(AskingBody(on)) }
        settings.set(Settings.SET_FAMILY_ASK_ALLOWED, r.allowed)
        lastLook = lastLook?.copy(askingAllowed = r.allowed)
    }

    /**
     * Called when the account goes (log-out, a deleted or expired account; see
     * SettingsRepository.removeServerAccount): forget the identity and everything looked at.
     */
    fun forget() {
        generation++
        asked = emptyMap()
        identity = null
        identityFor = null
        lastLook = null
        lastLookAt = 0L
        lastChanges = emptyList()
    }
}
