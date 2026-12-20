package com.wanderwildwood.ibasho.family

import android.app.PendingIntent
import android.content.Context
import android.text.format.DateFormat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.wanderwildwood.ibasho.R
import com.wanderwildwood.ibasho.data.Settings
import com.wanderwildwood.ibasho.data.SettingsRepository
import com.wanderwildwood.ibasho.family.NotesLogic.Note
import com.wanderwildwood.ibasho.push.ConnectionPause
import com.wanderwildwood.ibasho.ui.family.PersonActivity
import com.wanderwildwood.ibasho.utils.Notifications
import com.wanderwildwood.ibasho.utils.log
import com.wanderwildwood.ibasho.workers.FamilyNotesWorker
import java.util.Date
import java.util.concurrent.TimeUnit

/**
 * Arrive and leave notes, and the low-battery heads-up, on the phone that watches.
 *
 * Off until turned on. When on, [FamilyNotesWorker] looks at the family about every 15 minutes
 * while there is a network, judges everyone against the named places as any look does, and posts
 * one quiet note per change. Looks made by the screens post nothing: whoever opened the app has
 * just seen the same thing.
 */
object FamilyNotes {
    private const val TAG = "FamilyNotes"
    private const val WORK_NAME = "family-notes"

    private val gson = Gson()

    fun isOn(context: Context): Boolean {
        val settings = SettingsRepository.getInstance(context)
        val on = settings.get(Settings.SET_NOTES_ON) as Boolean
        // On by default once a place is named (12-05).
        if (on) return true
        val places = PlacesRepository.getInstance(context).places
        return places.isNotEmpty()
    }

    fun batteryOn(context: Context): Boolean =
        SettingsRepository.getInstance(context).get(Settings.SET_NOTES_BATTERY) as Boolean

    fun setOn(context: Context, on: Boolean) {
        SettingsRepository.getInstance(context).set(Settings.SET_NOTES_ON, on)
        sync(context)
    }

    fun setBatteryOn(context: Context, on: Boolean) =
        SettingsRepository.getInstance(context).set(Settings.SET_NOTES_BATTERY, on)

    fun muted(context: Context): Set<String> = readSet(context, Settings.SET_NOTES_MUTED)

    fun setMuted(context: Context, name: String, mute: Boolean) {
        val now = muted(context)
        writeSet(context, Settings.SET_NOTES_MUTED, if (mute) now + name else now - name)
    }

    fun mutedPlaces(context: Context): Set<String> = readSet(context, Settings.SET_NOTES_MUTED_PLACES)

    fun setMutedPlace(context: Context, placeId: String, mute: Boolean) {
        val now = mutedPlaces(context)
        writeSet(context, Settings.SET_NOTES_MUTED_PLACES, if (mute) now + placeId else now - placeId)
    }

    /** Schedules the background look when notes are on and this phone can look; cancels it otherwise. */
    fun sync(context: Context) {
        val wm = WorkManager.getInstance(context)
        val repo = FamilyRepository.getInstance(context)
        if (isOn(context) && repo.isAvailable() && !ConnectionPause.isPaused(context)) {
            val request = PeriodicWorkRequestBuilder<FamilyNotesWorker>(
                NotesLogic.LOOK_EVERY_MINUTES, TimeUnit.MINUTES,
            ).setConstraints(
                Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
            ).build()
            wm.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        } else {
            wm.cancelUniqueWork(WORK_NAME)
        }
    }

    /** One background look. Throws when the server cannot be reached, so the worker can say so. */
    suspend fun lookAndTell(context: Context) {
        val repo = FamilyRepository.getInstance(context)
        val (look, changes) = repo.lookWithChanges()
        val placesRepo = PlacesRepository.getInstance(context)
        val places = placesRepo.places
        val muted = muted(context)
        val fixes = look.rows.mapNotNull { r ->
            (r.seen as? FamilyLogic.Seen.Place)?.let { r.person.name to it.unixMillis }
        }.toMap()

        val notes = NotesLogic.placeNotes(changes, places, muted, mutedPlaces(context)) { fixes[it] ?: System.currentTimeMillis() }
            .toMutableList()

        val warned = readSet(context, Settings.SET_NOTES_BATTERY_WARNED)
        val (nextWarned, batteryNotes) = NotesLogic.batteryNotes(
            look, warned, muted, System.currentTimeMillis(),
        ) { name ->
            placesRepo.presenceOf(name)?.placeId?.let { id -> places.firstOrNull { it.id == id }?.name }
        }
        if (nextWarned != warned) writeSet(context, Settings.SET_NOTES_BATTERY_WARNED, nextWarned)
        if (batteryOn(context)) notes += batteryNotes

        context.log().i(TAG, "Looked: ${changes.size} place changes, ${notes.size} notes")
        notes.forEach { post(context, it) }
    }

    /** The words of a note: a title, and a second line or null. */
    fun words(context: Context, note: Note, nowMillis: Long = System.currentTimeMillis()): Pair<String, String?> {
        val time = DateFormat.getTimeFormat(context).format(Date(note.fixMillisOf()))
        // The name the family sees (12-05); the note itself keeps the account name.
        val who = FamilyRepository.getInstance(context).shownName(note.person)
        return when (note) {
            is Note.Arrived -> context.getString(R.string.notes_note_arrived, who, note.place) to
                context.getString(R.string.notes_note_seen_at, time)
            is Note.Left -> context.getString(R.string.notes_note_left, who, note.place) to
                context.getString(R.string.notes_note_seen_at, time)
            is Note.BatteryLow -> {
                val age = ageWords(context, nowMillis, note.fixMillis)
                context.getString(R.string.notes_note_battery, who, note.battery) to
                    (note.place?.let { context.getString(R.string.notes_note_battery_last_at, it, age) }
                        ?: context.getString(R.string.notes_note_battery_last_seen, age))
            }
        }
    }

    private fun Note.fixMillisOf(): Long = when (this) {
        is Note.Arrived -> fixMillis
        is Note.Left -> fixMillis
        is Note.BatteryLow -> fixMillis
    }

    private fun ageWords(context: Context, now: Long, then: Long): String =
        when (val a = FamilyLogic.age(now, then)) {
            FamilyLogic.Age.JustNow -> context.getString(R.string.family_age_just_now)
            is FamilyLogic.Age.Minutes -> context.getString(R.string.family_age_minutes, a.n)
            is FamilyLogic.Age.Hours -> context.getString(R.string.family_age_hours, a.n)
            is FamilyLogic.Age.Date -> DateFormat.getMediumDateFormat(context).format(Date(a.millis)) +
                " " + DateFormat.getTimeFormat(context).format(Date(a.millis))
        }

    // A counter for unique notification IDs so every note stays in the shade (12-05).
    private var noteIdCounter = 0x1000

    fun post(context: Context, note: Note) {
        val (title, text) = words(context, note)
        val id = synchronized(this) { noteIdCounter++ }
        val open = PendingIntent.getActivity(
            context, id,
            PersonActivity.intent(context, note.person),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val builder = NotificationCompat.Builder(context, Notifications.CHANNEL_FAMILY_NOTES.toString())
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(open)
            .setAutoCancel(true)
        NotificationManagerCompat.from(context).notify(id, builder.build())
    }

    /**
     * Takes this phone's family notes out of the shade: arrive, leave, battery and "asked where
     * you are". Run when the account goes (log out, delete, a lost login), since a note from the
     * old account opens a person this phone can no longer look at. The IDs are slots made from
     * names, so the notes are found by their channels, not by ID.
     */
    fun clearAll(context: Context) {
        val nm = context.getSystemService(android.app.NotificationManager::class.java) ?: return
        val channels = setOf(
            Notifications.CHANNEL_FAMILY_NOTES.toString(),
            Notifications.CHANNEL_FAMILY_ASKS.toString(),
        )
        val ours = try {
            nm.activeNotifications.filter { it.notification.channelId in channels }
        } catch (e: RuntimeException) {
            context.log().w(TAG, "Could not list the notes to clear: ${e.message}")
            return
        }
        ours.forEach { nm.cancel(it.tag, it.id) }
        if (ours.isNotEmpty()) context.log().i(TAG, "Cleared ${ours.size} family notes")
    }

    private fun readSet(context: Context, key: Int): Set<String> {
        // A set is kept as JSON text; anything else (an old default) reads as none.
        val s = SettingsRepository.getInstance(context).get(key) as? String ?: return emptySet()
        if (s.isEmpty()) return emptySet()
        return runCatching {
            gson.fromJson<Set<String>>(s, object : TypeToken<Set<String>>() {}.type)
        }.getOrNull().orEmpty()
    }

    private fun writeSet(context: Context, key: Int, set: Set<String>) =
        SettingsRepository.getInstance(context).set(key, if (set.isEmpty()) "" else gson.toJson(set))
}
