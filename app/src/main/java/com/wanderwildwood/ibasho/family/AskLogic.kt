package com.wanderwildwood.ibasho.family

import androidx.annotation.Keep
import com.google.gson.Gson
import com.wanderwildwood.ibasho.family.FamilyLogic.Seen
import com.wanderwildwood.ibasho.net.model.AskResult

/**
 * The decisions behind "Where are you now?", kept free of Android and the network so they can be
 * tested. The server wakes the asked phone with the same empty push a command sends; that phone
 * looks at the asks waiting for it, takes one fresh place for all of them, shares it as it always
 * does, and marks them answered. See the server's family-ask notes (SERVER-ASK.md).
 */
object AskLogic {

    /** The server forgets an ask after this long; so does this phone. */
    const val ASK_LIFE_MILLIS = 10 * 60_000L

    /** One locate answers every ask that arrives while it runs, up to this long. */
    const val LOCATE_JOIN_MILLIS = 2 * 60_000L

    /** A place the server took this recently is sent again rather than looked for anew. */
    const val RECENT_UPLOAD_MILLIS = 60_000L

    /** "Sent a fresh place" stays this long after asking; after that the place's age says it. */
    const val ANSWERED_SHOWN_MILLIS = 3 * 60_000L

    /** After asking, the screen looks again this long after the ask (about two minutes in all). */
    val FOLLOW_UP_MILLIS = listOf(15_000L, 30_000L, 50_000L, 80_000L, 120_000L)

    /**
     * The follow-up looks still to come, as times after the ask, when the screen (re)starts at
     * [nowMillis]: the ones ahead, led by one look at once if any were missed while it was away.
     * Empty once the last is past, so coming back much later starts nothing.
     */
    fun followUpsLeft(askedAtMillis: Long, nowMillis: Long): List<Long> {
        val since = nowMillis - askedAtMillis
        if (since >= FOLLOW_UP_MILLIS.last()) return emptyList()
        val ahead = FOLLOW_UP_MILLIS.filter { it > since }
        val missed = FOLLOW_UP_MILLIS.size > ahead.size
        return if (missed) listOf(since.coerceAtLeast(0L)) + ahead else ahead
    }

    // ----- the phone that asks -----

    /** What came of asking one person. */
    enum class Outcome {
        /** Their phone was woken; a fresh place may follow. */
        ASKED,

        /** No push for their phone (an iPhone through the bridge, say): it updates on its own. */
        ON_ITS_OWN,

        /** They turned asking off. */
        ASKING_OFF,

        /** They do not share with this phone. */
        NOT_SHARING,

        /** They turned sharing off. */
        PAUSED,

        /** Asked them under two minutes ago, or they were asked often lately: wait. */
        TOO_SOON,

        /** No such person on the server any more. */
        GONE,

        /** The server could not be reached, or answered something else. */
        FAILED,
    }

    /** The server's answer to one ask, and what this phone knew of the person before asking. */
    data class Asked(
        val outcome: Outcome,
        val atMillis: Long,
        /** For [Outcome.TOO_SOON]: when asking may go ahead again. */
        val retryAtMillis: Long = 0L,
        /** The time of the place this phone had for them when it asked (0 when none). */
        val placeBeforeMillis: Long = 0L,
    )

    /** Whether to offer asking this person: only when the server says it would wake their phone. */
    fun askable(person: FamilyPerson): Boolean = person.canAsk && person.askState == "can"

    /**
     * Whether to ask this person as this phone sees them: not while their key has changed. Their
     * fresh place could not be shown until the new key is trusted, so asking would only wake their
     * phone, and the button sat beside the one that matters, Trust (hunt 12-05).
     */
    fun askable(person: FamilyPerson, keyChanged: Boolean): Boolean = !keyChanged && askable(person)

    /**
     * What pressing "Where are you now?" says for someone who cannot be asked, without asking;
     * null if askable or unknown. A press notes it, so it replaces what an earlier ask said.
     */
    fun standing(person: FamilyPerson): Outcome? = when (person.askState) {
        "no_push" -> Outcome.ON_ITS_OWN
        "asking_off" -> Outcome.ASKING_OFF
        "paused" -> Outcome.PAUSED
        "not_shared" -> Outcome.NOT_SHARING
        else -> null
    }

    private val gson = Gson()

    /**
     * Reads the server's answer. Apps switch on `result`; the HTTP status is only a fallback
     * for a body that cannot be read. [retryAfterSeconds] is 0 unless the server named a wait.
     */
    fun outcomeOf(status: Int?, body: String?): Pair<Outcome, Int> {
        val r = body?.let { runCatching { gson.fromJson(it, AskResult::class.java) }.getOrNull() }
        val wait = r?.retryAfterSeconds?.coerceAtLeast(0) ?: 0
        val outcome = when (r?.result) {
            "asked" -> Outcome.ASKED
            "no_push" -> Outcome.ON_ITS_OWN
            "asking_off" -> Outcome.ASKING_OFF
            "not_shared" -> Outcome.NOT_SHARING
            "paused" -> Outcome.PAUSED
            "too_soon", "busy" -> Outcome.TOO_SOON
            "unknown" -> Outcome.GONE
            else -> when (status) {
                200 -> Outcome.ASKED
                409 -> Outcome.ON_ITS_OWN
                429 -> Outcome.TOO_SOON
                else -> Outcome.FAILED
            }
        }
        return outcome to wait
    }

    /** What the screen says about one person after asking. */
    sealed interface Line {
        data object Waiting : Line
        data object Answered : Line
        data object NoAnswer : Line
        data object OnItsOwn : Line
        data object AskingOff : Line
        data object NotSharing : Line
        data object Paused : Line
        data class TryIn(val seconds: Int) : Line
        data object Failed : Line
    }

    /**
     * The line for one person, from what asking found and the place this phone sees for them
     * now. Null when there is nothing to say (never asked, or asked over ten minutes ago).
     */
    fun line(asked: Asked?, seen: Seen?, nowMillis: Long): Line? {
        if (asked == null || nowMillis - asked.atMillis > ASK_LIFE_MILLIS) return null
        // Someone who has turned sharing off, or does not share with this phone, already reads
        // so in their status line: a line saying it again adds nothing. An ask from before they
        // paused says nothing more either ("no fresh place came yet" would contradict it). An
        // ask to someone with no copy here yet is still waited for: their first place may come.
        val noPlace = seen == Seen.Paused || seen == Seen.NotSharing
        return when (asked.outcome) {
            Outcome.ASKED -> when {
                // No place is shown for them now, and their status line says why (paused, or a
                // changed key to check): "no fresh place came yet" would contradict it, even when
                // they did answer (hunt 12-05 round 5).
                seen == Seen.Paused || seen == Seen.KeyChanged -> null
                isAnswered(asked, seen) ->
                    if (nowMillis - asked.atMillis < ANSWERED_SHOWN_MILLIS) Line.Answered else null
                nowMillis - asked.atMillis >= FOLLOW_UP_MILLIS.last() -> Line.NoAnswer
                else -> Line.Waiting
            }
            Outcome.ON_ITS_OWN -> Line.OnItsOwn
            Outcome.ASKING_OFF -> Line.AskingOff
            Outcome.NOT_SHARING, Outcome.GONE -> if (noPlace) null else Line.NotSharing
            Outcome.PAUSED -> if (noPlace) null else Line.Paused
            Outcome.TOO_SOON -> {
                val left = ((asked.retryAtMillis - nowMillis + 999) / 1000).toInt()
                // Once the wait is over, the line goes: pressing again will ask.
                if (left > 0) Line.TryIn(left) else null
            }
            Outcome.FAILED -> Line.Failed
        }
    }

    /**
     * A place newer than the one this phone had when it asked has come in, or the place shown is
     * already under a minute older than the ask: the asked phone sends that one again rather
     * than look anew ([Plan.SEND_LAST]), and it is as fresh as an answer gets.
     */
    fun isAnswered(asked: Asked, seen: Seen?): Boolean =
        seen is Seen.Place && (
            seen.unixMillis > asked.placeBeforeMillis ||
                seen.unixMillis >= asked.atMillis - RECENT_UPLOAD_MILLIS
            )

    /** The people still waited for: asked, not answered, inside the follow-up window. */
    fun waitingFor(asked: Map<String, Asked>, seen: Map<String, Seen>, nowMillis: Long): Set<String> =
        asked.filter { (name, a) -> line(a, seen[name], nowMillis) == Line.Waiting }.keys

    // ----- the phone that is asked -----

    /** One ask waiting for this phone, as the server lists it (kept as JSON until answered). */
    @Keep
    data class Ask(val id: Long, val asker: String, val unixMillis: Long)

    /** Which asks to answer, and which to mark done without answering. */
    data class Batch(val answer: List<Ask>, val drop: List<Ask>) {
        val askers: List<String> get() = answer.map { it.asker }.distinct()
    }

    /**
     * Sorts the waiting asks. Only someone this phone still shares with is answered (the server
     * checks this too; a tick taken off since must win). An ask over ten minutes old is dropped.
     */
    fun batch(asks: List<Ask>, chosen: Set<String>, nowMillis: Long): Batch {
        val (answer, drop) = asks.partition {
            it.asker in chosen && nowMillis - it.unixMillis in -ASK_LIFE_MILLIS..ASK_LIFE_MILLIS
        }
        return Batch(answer, drop)
    }

    /** How to answer a batch of asks. */
    enum class Plan {
        /** Take a fresh place, share it, then mark the asks answered. */
        LOCATE,

        /** The place the server took a moment ago is fresh: share it again at once. */
        SEND_LAST,

        /** A locate started for an earlier ask is still under way: it answers these too. */
        JOIN,
    }

    /**
     * One locate per burst of asks: a second ask within two minutes rides on the first one's
     * locate, and a place sent within the last minute is sent again rather than looked for.
     */
    fun plan(nowMillis: Long, lastAskLocateMillis: Long, lastUploadMillis: Long): Plan = when {
        lastAskLocateMillis in (nowMillis - LOCATE_JOIN_MILLIS)..nowMillis &&
            lastUploadMillis < lastAskLocateMillis -> Plan.JOIN
        lastUploadMillis in (nowMillis - RECENT_UPLOAD_MILLIS)..nowMillis -> Plan.SEND_LAST
        else -> Plan.LOCATE
    }

    /** Asks still worth answering after the next sharing upload: those under ten minutes old. */
    fun stillPending(pending: List<Ask>, nowMillis: Long): List<Ask> =
        pending.filter { nowMillis - it.unixMillis in -ASK_LIFE_MILLIS..ASK_LIFE_MILLIS }

    /** Adds newly answered asks to the ones already waiting for an upload, once each. */
    fun merge(pending: List<Ask>, more: List<Ask>): List<Ask> =
        (pending + more).distinctBy { it.id }.sortedBy { it.unixMillis }
}
