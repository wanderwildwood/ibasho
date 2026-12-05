package com.wanderwildwood.ibasho.family

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.wanderwildwood.ibasho.data.Settings
import com.wanderwildwood.ibasho.data.SettingsRepository
import com.wanderwildwood.ibasho.family.FamilyLogic.Seen
import com.wanderwildwood.ibasho.utils.SingletonHolder
import java.util.UUID

/**
 * Named places on this phone, and where each person was last judged to be. See [PlacesLogic].
 *
 * Nothing here runs on its own: people are judged when a look at the family comes back
 * ([observe], called from [FamilyRepository.look]), and again when the places change.
 */
class PlacesRepository private constructor(context: Context) {

    companion object : SingletonHolder<PlacesRepository, Context>({ PlacesRepository(it.applicationContext) })

    private val settings = SettingsRepository.getInstance(context)
    private val gson = Gson()
    private val lock = Any()

    val places: List<NamedPlace>
        get() = synchronized(lock) { readPlaces() }

    fun place(id: String): NamedPlace? = places.firstOrNull { it.id == id }

    /** Where [name] was last judged to be, if this phone has judged them. */
    fun presenceOf(name: String): Presence? = synchronized(lock) { readPresence()[name] }

    /** Adds [place], or replaces the one with its id. People are judged again against the new set. */
    fun save(place: NamedPlace, lastLook: FamilyRepository.Look?) = synchronized(lock) {
        val list = readPlaces().filter { it.id != place.id } + place
        writePlaces(list)
        rejudge(list, lastLook)
    }

    fun delete(id: String, lastLook: FamilyRepository.Look?) = synchronized(lock) {
        val list = readPlaces().filter { it.id != id }
        writePlaces(list)
        rejudge(list, lastLook)
    }

    fun newId(): String = UUID.randomUUID().toString()

    /**
     * Judges each person in [look] whose place this phone can see. Returns what changed, by
     * person, for arrive and leave notes.
     */
    fun observe(look: FamilyRepository.Look): List<Pair<String, PlaceChange>> = synchronized(lock) {
        val list = readPlaces()
        val before = readPresence()
        val after = before.toMutableMap()
        val changes = mutableListOf<Pair<String, PlaceChange>>()
        for (row in look.rows) {
            val seen = row.seen as? Seen.Place ?: continue
            val name = row.person.name
            val step = PlacesLogic.step(before[name], list, seen.lat, seen.lon, seen.accuracy, seen.unixMillis)
            step.presence?.let { after[name] = it }
            step.change?.let { changes += name to it }
        }
        if (after != before) writePresence(after)
        changes
    }

    /**
     * After the places change. With a last look, the same places are judged again; without one,
     * everything is forgotten and the next look starts afresh (with "since" unknown).
     */
    private fun rejudge(list: List<NamedPlace>, look: FamilyRepository.Look?) {
        if (look == null) {
            writePresence(emptyMap())
            return
        }
        val before = readPresence()
        val after = before.toMutableMap()
        val byName = look.rows.associateBy { it.person.name }
        for ((name, prev) in before) {
            val seen = byName[name]?.seen as? Seen.Place
            if (seen == null) {
                after.remove(name)
                continue
            }
            after[name] = PlacesLogic.rejudge(prev, list, seen.lat, seen.lon)
        }
        writePresence(after)
    }

    // ----- storage -----

    private fun readPlaces(): List<NamedPlace> {
        val s = settings.get(Settings.SET_PLACES) as String
        if (s.isEmpty()) return emptyList()
        return runCatching {
            gson.fromJson<List<NamedPlace>>(s, object : TypeToken<List<NamedPlace>>() {}.type)
        }.getOrNull().orEmpty().filter { it.id.isNotEmpty() && it.name.isNotEmpty() && it.radius > 0 }
    }

    private fun writePlaces(list: List<NamedPlace>) = settings.set(Settings.SET_PLACES, gson.toJson(list))

    private fun readPresence(): Map<String, Presence> {
        val s = settings.get(Settings.SET_PLACE_PRESENCE) as String
        if (s.isEmpty()) return emptyMap()
        return runCatching {
            gson.fromJson<Map<String, Presence>>(s, object : TypeToken<Map<String, Presence>>() {}.type)
        }.getOrNull().orEmpty()
    }

    private fun writePresence(map: Map<String, Presence>) =
        settings.set(Settings.SET_PLACE_PRESENCE, if (map.isEmpty()) "" else gson.toJson(map))
}
