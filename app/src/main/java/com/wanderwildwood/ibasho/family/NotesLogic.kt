package com.wanderwildwood.ibasho.family

import com.wanderwildwood.ibasho.family.FamilyLogic.Seen

/**
 * The decisions behind arrive and leave notes, the low-battery heads-up and steady sharing, kept
 * free of Android so they can be tested.
 *
 * Notes are this phone's own: it looks at the family now and then in the background and compares
 * with the last look (decided 2026-12-05, Family as the main screen with arrive and leave notes).
 * Notes the moment someone arrives would need the server to tell this phone (SERVER-TODO-1205.md).
 */
object NotesLogic {

    /** How often the background look runs: WorkManager's floor, and gentle on the battery. */
    const val LOOK_EVERY_MINUTES = 15L

    /** One note to post. */
    sealed interface Note {
        val person: String

        data class Arrived(override val person: String, val place: String, val fixMillis: Long) : Note
        data class Left(override val person: String, val place: String, val fixMillis: Long) : Note
        data class BatteryLow(
            override val person: String,
            val battery: Int,
            /** The place they were last judged to be in, or null when outside every place. */
            val place: String?,
            val fixMillis: Long,
        ) : Note
    }

    /**
     * Arrive and leave notes for what one look found changed. People in [muted] get none, and a
     * change at a place in [mutedPlaces] also gets none. A change at a place deleted since is
     * dropped. [fixOf] gives the time of each person's place.
     */
    fun placeNotes(
        changes: List<Pair<String, PlaceChange>>,
        places: List<NamedPlace>,
        muted: Set<String>,
        mutedPlaces: Set<String>,
        fixOf: (String) -> Long,
    ): List<Note> = changes.mapNotNull { (person, change) ->
        if (person in muted) return@mapNotNull null
        val place = places.firstOrNull { it.id == change.placeId } ?: return@mapNotNull null
        if (place.id in mutedPlaces) return@mapNotNull null
        when (change) {
            is PlaceChange.Arrived -> Note.Arrived(person, place.name, fixOf(person))
            is PlaceChange.Left -> Note.Left(person, place.name, fixOf(person))
        }
    }

    // ----- low battery -----

    /** Below this a heads-up goes out, once. */
    const val BATTERY_LOW = 15

    /**
     * The heads-up is armed again only once the battery is back at this or above, so a level
     * wavering around 15 % does not send one at every look.
     */
    const val BATTERY_REARM = 20

    /**
     * A battery level older than this says little about now (the phone may be charging, or off):
     * no heads-up is sent from it, and nothing is changed.
     */
    const val BATTERY_MAX_AGE_MILLIS = 3 * 60 * 60_000L

    data class BatteryStep(val warned: Boolean, val notify: Boolean)

    /**
     * One look at someone's battery. [warned] is whether a heads-up already went out for this
     * drop. Unknown levels (null, or outside 1..100) change nothing.
     */
    fun batteryStep(warned: Boolean, battery: Int?, fixMillis: Long, nowMillis: Long): BatteryStep {
        if (battery == null || battery !in 1..100) return BatteryStep(warned, false)
        if (nowMillis - fixMillis > BATTERY_MAX_AGE_MILLIS) return BatteryStep(warned, false)
        return when {
            battery < BATTERY_LOW && !warned -> BatteryStep(true, true)
            battery >= BATTERY_REARM -> BatteryStep(false, false)
            else -> BatteryStep(warned, false)
        }
    }

    /**
     * Battery heads-ups for one look. [warned] are the people already told about; the result
     * carries the new set and the notes to post. [placeOf] names where someone was last judged
     * to be. People not seen in this look keep their state.
     */
    fun batteryNotes(
        look: FamilyRepository.Look,
        warned: Set<String>,
        muted: Set<String>,
        nowMillis: Long,
        placeOf: (String) -> String?,
    ): Pair<Set<String>, List<Note>> {
        val next = warned.toMutableSet()
        val notes = mutableListOf<Note>()
        for (row in look.rows) {
            val seen = row.seen as? Seen.Place ?: continue
            val name = row.person.name
            val step = batteryStep(name in warned, seen.battery, seen.unixMillis, nowMillis)
            if (step.warned) next += name else next -= name
            if (step.notify && name !in muted) {
                notes += Note.BatteryLow(name, seen.battery!!, placeOf(name), seen.unixMillis)
            }
        }
        return next to notes
    }
}

/**
 * Steady sharing: how often this phone sends its own place, and the upload after it moves.
 */
object SteadyLogic {

    /** One catch-up upload at most this often, however often the screen comes back. */
    const val CATCH_UP_GAP_MILLIS = 10 * 60_000L

    /**
     * Whether to send a place now rather than wait for the regular upload: the server has never
     * taken one from this phone ([lastUpload] 0 or -1), or the last is over two intervals old,
     * so the job is plainly held back (it waits a whole interval after a locate that failed, say
     * for want of location; hunt 12-05). [lastTry] is the last catch-up, 0 for none.
     * [canLocate]: location is allowed all the time. Without it the locate is sure to fail, so
     * no catch-up is spent on it (nor its gap started).
     */
    fun catchUp(nowMillis: Long, lastUpload: Long, intervalMinutes: Long, lastTry: Long, canLocate: Boolean = true): Boolean {
        if (!canLocate) return false
        if (lastTry > 0L && nowMillis - lastTry in 0 until CATCH_UP_GAP_MILLIS) return false
        if (lastUpload <= 0L) return true
        return nowMillis - lastUpload > 2 * intervalMinutes.coerceAtLeast(1L) * 60_000L
    }

    /** The choices offered for the regular upload, in minutes. */
    val EVERY_MINUTES = listOf(15L, 30L, 60L)

    /**
     * The pace sharing starts at when it turns on with the regular upload off, a join included:
     * Life360-like, kind to the battery.
     */
    const val FAMILY_PACE_MINUTES = 30L

    /**
     * Whether turning sharing on also turns the regular upload on (at [FAMILY_PACE_MINUTES]).
     * With it off, nothing would locate: a phone with no last place sent nothing, the server
     * held no copy, so nobody could ask either (hunt 7). A pace already in force is kept.
     */
    fun startUploads(turningOn: Boolean, uploadsOn: Boolean): Boolean = turningOn && !uploadsOn

    /** What the line under the paces says while the regular upload is off. */
    enum class OffLine { ONLY_WHEN_ASKED, NOT_SENT }

    /**
     * "Only when asked" is true only while someone can ask ([askable]) and the server holds a
     * copy from this phone ([sentOnce]): until one is sent the server answers "not shared" to
     * every asker (hunt 7).
     */
    fun offLine(askable: Boolean, sentOnce: Boolean): OffLine =
        if (askable && sentOnce) OffLine.ONLY_WHEN_ASKED else OffLine.NOT_SENT

    /**
     * Which choice is in force, or null when uploads are off or the interval was set to something
     * else under Finding this phone (it is then shown as it is, and left alone).
     */
    fun chosen(uploadsOn: Boolean, intervalMinutes: Long): Long? =
        intervalMinutes.takeIf { uploadsOn && it in EVERY_MINUTES }

    /** At most one upload after moving in this long. */
    const val MOTION_GAP_MILLIS = 15 * 60_000L

    /** And none this soon after any upload: the place on the server is fresh enough. */
    const val AFTER_UPLOAD_MILLIS = 5 * 60_000L

    sealed interface Motion {
        /** Upload once now. Listen for the next move again after [rearmAt]. */
        data class UploadNow(val rearmAt: Long) : Motion

        /** Too soon: no upload; listen again from [rearmAt]. */
        data class Wait(val rearmAt: Long) : Motion
    }

    /**
     * The phone has just moved. [lastUpload] is when the server last took a place from this
     * phone (any upload), [lastMotionUpload] when a move last caused one; either may be 0 or -1
     * for never. The listener is one-shot, so the answer always says when to listen again.
     */
    fun onMotion(nowMillis: Long, lastUpload: Long, lastMotionUpload: Long, online: Boolean = true): Motion {
        // No network: a locate now would run the GPS and then fail to send. Nothing counts as
        // sent, and the listener waits one gap before trying again.
        if (!online) return Motion.Wait(nowMillis + MOTION_GAP_MILLIS)
        val earliest = maxOf(
            if (lastUpload > 0) lastUpload + AFTER_UPLOAD_MILLIS else 0L,
            if (lastMotionUpload > 0) lastMotionUpload + MOTION_GAP_MILLIS else 0L,
        )
        // A clock set back leaves "earliest" far ahead; never wait longer than one gap for it.
        return if (nowMillis >= earliest || earliest - nowMillis > MOTION_GAP_MILLIS) {
            Motion.UploadNow(nowMillis + MOTION_GAP_MILLIS)
        } else {
            Motion.Wait(earliest)
        }
    }
}
