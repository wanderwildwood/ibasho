package com.wanderwildwood.ibasho.ui.family

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.wanderwildwood.ibasho.R
import com.wanderwildwood.ibasho.family.AskLogic
import com.wanderwildwood.ibasho.family.AskLogic.Line
import com.wanderwildwood.ibasho.family.FamilyRepository
import kotlinx.coroutines.delay

/** The line under someone after "Where are you now?", or null when there is nothing to say. */
@Composable
internal fun askLineText(repo: FamilyRepository, row: FamilyRepository.Row, nowMillis: Long): String? =
    when (val line = AskLogic.line(repo.asked[row.person.name], row.seen, nowMillis)) {
        null -> null
        Line.Waiting -> stringResource(R.string.ask_line_waiting)
        Line.Answered -> stringResource(R.string.ask_line_answered)
        Line.NoAnswer -> stringResource(R.string.ask_line_no_answer)
        Line.OnItsOwn -> stringResource(R.string.ask_line_on_its_own)
        Line.AskingOff -> stringResource(R.string.ask_line_asking_off)
        Line.NotSharing -> stringResource(R.string.ask_line_not_sharing)
        Line.Paused -> stringResource(R.string.ask_line_paused)
        is Line.TryIn -> stringResource(R.string.ask_line_try_in, line.seconds)
        Line.Failed -> stringResource(R.string.ask_line_failed)
    }

/**
 * After asking: a few short looks over about two minutes, stopping as soon as everyone asked has
 * sent a newer place. Runs only while the screen that asked is showing; nothing keeps polling.
 * [onLook] gets each look (and is called once more at the end, so "no fresh place yet" shows).
 */
internal suspend fun followUpAsks(
    repo: FamilyRepository,
    askedAtMillis: Long,
    onLook: (FamilyRepository.Look?) -> Unit,
) {
    for (after in AskLogic.FOLLOW_UP_MILLIS) {
        val wait = askedAtMillis + after - System.currentTimeMillis()
        if (wait > 0) delay(wait)
        val look = try {
            repo.look()
        } catch (e: Exception) {
            null
        }
        onLook(look)
        val l = look ?: repo.lastLook ?: continue
        val waiting = AskLogic.waitingFor(
            repo.asked,
            l.rows.associate { it.person.name to it.seen },
            System.currentTimeMillis(),
        )
        if (waiting.isEmpty()) return
    }
}
