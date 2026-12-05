package com.wanderwildwood.ibasho.data

/**
 * Settings a backup does not carry: short-lived state about asking (who asked lately, when a
 * low battery was last told, when an ask last started a locate) that rebuilds itself.
 *
 * Where each person was last judged to be (SET_PLACE_PRESENCE) used to be left out too; since
 * 12-05 a backup keeps it, at David's word, so a restored phone still says "At School since
 * 8:05 AM" instead of starting over. PRIVACY.md says so.
 */
object BackupLeavesOut {
    val KEYS = setOf(
        Settings.SET_FAMILY_ASKS_PENDING,
        Settings.SET_NOTES_BATTERY_WARNED,
        Settings.SET_FAMILY_ASK_LOCATE_MILLIS,
    )

    /** Takes [KEYS] out of [settings] (a copy made for the export). */
    fun strip(settings: Settings): Settings = settings.also { s -> KEYS.forEach { s.remove(it) } }
}
