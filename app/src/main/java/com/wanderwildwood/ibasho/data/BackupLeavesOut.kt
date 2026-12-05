package com.wanderwildwood.ibasho.data

/**
 * Settings a backup does not carry: short-lived state about other people (which named place
 * each one was last judged to be at, who asked lately) that rebuilds itself on the next look.
 * A backup is a file that leaves the phone; it should not say where the family was (hunt 12-05).
 */
object BackupLeavesOut {
    val KEYS = setOf(
        Settings.SET_PLACE_PRESENCE,
        Settings.SET_FAMILY_ASKS_PENDING,
        Settings.SET_NOTES_BATTERY_WARNED,
        Settings.SET_FAMILY_ASK_LOCATE_MILLIS,
    )

    /** Takes [KEYS] out of [settings] (a copy made for the export). */
    fun strip(settings: Settings): Settings = settings.also { s -> KEYS.forEach { s.remove(it) } }
}
