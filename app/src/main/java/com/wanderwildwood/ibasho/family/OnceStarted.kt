package com.wanderwildwood.ibasho.family

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Runs [block] to its end once it has begun, even if the caller is cancelled meanwhile; a caller
 * already cancelled does not begin it.
 *
 * For a request that cannot be taken back once sent: asking someone's phone wakes it whether or
 * not the screen that asked is still open. Cancelling the wait used to record the ask as "Could
 * not ask" although it had reached the server, and the main screen's ask-everyone loop went on
 * sending one ask after another after its screen had gone (hunt 12-05). Now what was sent is
 * recorded as it was answered, and nothing new starts after a cancel.
 */
internal suspend fun <T> finishOnceStarted(block: suspend () -> T): T {
    currentCoroutineContext().ensureActive()
    return withContext(NonCancellable) { block() }
}
