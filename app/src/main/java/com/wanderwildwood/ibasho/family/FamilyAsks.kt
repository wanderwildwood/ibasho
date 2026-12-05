package com.wanderwildwood.ibasho.family

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.wanderwildwood.ibasho.R
import com.wanderwildwood.ibasho.data.Settings
import com.wanderwildwood.ibasho.data.SettingsRepository
import com.wanderwildwood.ibasho.family.AskLogic.Plan
import com.wanderwildwood.ibasho.push.ConnectionPause
import com.wanderwildwood.ibasho.services.ServerLocationUploadService
import com.wanderwildwood.ibasho.ui.MainActivity
import com.wanderwildwood.ibasho.utils.Notifications
import com.wanderwildwood.ibasho.utils.log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The asked phone's side of "Where are you now?". The server wakes this phone with the same empty
 * push a command sends, so on every push it looks for asks waiting for it. For those from people
 * it still shares with, it takes one fresh place (the regular upload's locate), which the
 * regular sharing step seals for everyone it shares with; that step then marks the asks
 * answered (FamilyRepository.ackPending). A quiet note says who asked.
 *
 * Off is off: nothing happens while the connection is paused or sharing is off. Whether asking
 * is allowed is the server's to say: it holds the switch (the web page can change it too) and
 * hands out no asks while it is off, so this phone's copy of it is not consulted here. A stale
 * copy once made the phone ignore asks turned back on from the web page (hunt 12-05 round 5).
 */
object FamilyAsks {
    private const val TAG = "FamilyAsks"
    private const val ID_ASKED = 0x3200_0000

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val once = Mutex()

    /** On a push (and when the app opens): answer any waiting asks. Never throws. */
    fun check(context: Context) {
        val app = context.applicationContext
        scope.launch {
            try {
                once.withLock { answer(app) }
            } catch (e: Exception) {
                app.log().w(TAG, "Could not look for asks: ${e.message}")
            }
        }
    }

    private suspend fun answer(context: Context) {
        val repo = FamilyRepository.getInstance(context)
        if (!repo.isAvailable() || !repo.isSharing) return
        if (ConnectionPause.isPaused(context)) return

        val now = System.currentTimeMillis()
        val waiting = repo.waitingAsks()
        if (waiting.isEmpty()) return
        val batch = AskLogic.batch(waiting, repo.chosen, now)
        // Asks this phone will not answer are marked done, so they are not fetched again.
        if (batch.drop.isNotEmpty()) repo.ack(batch.drop.map { it.id })
        if (batch.answer.isEmpty()) return

        context.log().i(TAG, "${batch.answer.size} asks for a fresh place")
        tell(context, batch.askers)
        repo.pendingAsks = AskLogic.merge(AskLogic.stillPending(repo.pendingAsks, now), batch.answer)

        val settings = SettingsRepository.getInstance(context)
        val plan = AskLogic.plan(
            now,
            (settings.get(Settings.SET_FAMILY_ASK_LOCATE_MILLIS) as Number).toLong(),
            (settings.get(Settings.SET_FMDSERVER_LAST_LOCATION_UPLOAD_TIME) as Number).toLong(),
        )
        context.log().i(TAG, "Answering: $plan")
        when (plan) {
            Plan.LOCATE -> {
                settings.set(Settings.SET_FAMILY_ASK_LOCATE_MILLIS, now)
                // The regular upload's locate, with its sources; its upload shares and acks.
                ServerLocationUploadService.enqueueUpload(context)
            }
            Plan.SEND_LAST -> repo.shareLastAgain()
            Plan.JOIN -> Unit
        }
    }

    /** "Ada asked where you are": one quiet note, replaced by the next. */
    private fun tell(context: Context, askers: List<String>) {
        if (askers.isEmpty()) return
        val repo = FamilyRepository.getInstance(context)
        val names = HomeLogic.joinNames(askers.map { repo.shownName(it) }, context.getString(R.string.home_and))
        val open = PendingIntent.getActivity(
            context, ID_ASKED,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val note = NotificationCompat.Builder(context, Notifications.CHANNEL_FAMILY_ASKS.toString())
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.ask_note_title, names))
            .setContentText(context.getString(R.string.ask_note_text))
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setSilent(true)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(ID_ASKED, note)
        } catch (e: SecurityException) {
            // Notifications not allowed: the ask is still answered.
        }
    }
}
