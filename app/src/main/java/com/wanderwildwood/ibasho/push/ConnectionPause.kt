package com.wanderwildwood.ibasho.push

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.wanderwildwood.ibasho.FmdApplication
import com.wanderwildwood.ibasho.family.FamilyRepository

/**
 * The connection turned off, by hand, until it is turned on again.
 *
 * Asked for on the forum: there was no way to close the connection short of removing the
 * server account. Off means the push connection is closed and the server jobs -- the location
 * upload, the connectivity check, the low-battery report -- stop; nothing about the account or
 * the push registration is thrown away, so turning it on again picks up where it was. SMS
 * commands keep working, since they need no connection.
 */
object ConnectionPause {

    private const val PREFS = "connection_pause"
    private const val KEY = "paused"

    /** The family pause this switch still has to tell the server: 1 paused, 0 not, absent none. */
    private const val KEY_OWED = "family_owed"

    /** [migrate] has run on this install. */
    private const val KEY_MIGRATED = "family_owed_migrated"

    fun isPaused(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY, false)

    /**
     * Off also pauses family sharing on the server, as the sharing switch does: nothing is sent
     * or answered while the connection is off, and the people this phone shares with are told
     * so ("paused") instead of asking a phone that will not answer (hunt 12-05). On lifts that
     * pause again and sends the last place. Told best effort; what could not be told yet is kept
     * and told on the next look or upload (FamilyRepository).
     */
    fun setPaused(context: Context, paused: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY, paused)
            .putInt(KEY_OWED, if (paused) 1 else 0)
            .apply()
        (context.applicationContext as FmdApplication).restartServices()
        FamilyRepository.getInstance(context).tellConnection()
    }

    /** The pause still to be told to the server, or null when it has been (or need not be). */
    fun owed(context: Context): Boolean? {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return if (p.contains(KEY_OWED)) p.getInt(KEY_OWED, 0) == 1 else null
    }

    /** The server has been told [told] (or null: whatever was owed no longer needs telling). */
    fun settled(context: Context, told: Boolean?) {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        // A switch flipped again while the first was being told is still owed.
        if (told != null && owed(context) != told) return
        p.edit().remove(KEY_OWED).apply()
    }

    /**
     * Once, on the first start after an update: a connection already off owes the server its
     * family pause. 0.1.57 had sharing and this switch but never told the server, and only
     * [setPaused] writes what is owed, so a phone updated while off stayed askable on the server
     * with nobody answering (hunt 7). The next look or share tells it; with sharing off or no
     * account it is simply dropped (FamilyRepository).
     */
    fun migrate(context: Context) {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (p.getBoolean(KEY_MIGRATED, false)) return
        val owed = owedAfterUpdate(p.getBoolean(KEY, false), owed(context))
        p.edit().apply {
            if (owed != null) putInt(KEY_OWED, if (owed) 1 else 0)
            putBoolean(KEY_MIGRATED, true)
        }.apply()
    }

    /** What is owed after an update: a pause nobody told the server about, or what was owed. */
    internal fun owedAfterUpdate(paused: Boolean, owed: Boolean?): Boolean? =
        owed ?: (if (paused) true else null)

    /** "Turn off" on the connection's own notification. */
    class TurnOffReceiver : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = setPaused(context, true)
    }
}
