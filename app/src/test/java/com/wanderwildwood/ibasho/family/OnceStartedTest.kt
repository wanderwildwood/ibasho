package com.wanderwildwood.ibasho.family

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OnceStartedTest {
    /** Back pressed while the ask is on its way: the answer is still waited for and recorded. */
    @Test fun aStartedAskFinishesAndIsRecordedWhenTheScreenGoes() = runBlocking {
        val sent = CompletableDeferred<Unit>()
        val answer = CompletableDeferred<String>()
        val recorded = mutableListOf<String>()
        val screen = launch(Dispatchers.Default) {
            finishOnceStarted {
                sent.complete(Unit)
                recorded += answer.await() // the server's answer, after the screen has gone
            }
        }
        sent.await()
        screen.cancel()
        answer.complete("asked")
        screen.join()
        assertEquals(listOf("asked"), recorded)
    }

    /** Ask-everyone after its screen has gone: the people not yet asked are not asked. */
    @Test fun nothingNewStartsAfterTheCallerIsCancelled() = runBlocking {
        val asked = mutableListOf<String>()
        var stoppedBy: Throwable? = null
        val first = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val screen = launch(Dispatchers.Default) {
            try {
                for (name in listOf("Ada", "Tomas", "Nina")) {
                    finishOnceStarted {
                        asked += name
                        first.complete(Unit)
                        release.await()
                    }
                }
            } catch (e: CancellationException) {
                stoppedBy = e
                throw e
            }
        }
        first.await()
        screen.cancel()
        release.complete(Unit)
        screen.join()
        assertEquals(listOf("Ada"), asked)
        assertTrue(stoppedBy is CancellationException)
    }

    @Test fun aCallerCancelledBeforeHandDoesNotBegin() = runBlocking {
        var ran = false
        val job = launch {
            coroutineContext.job.cancel() // cancelled, but not yet suspended anywhere
            finishOnceStarted { ran = true }
        }
        job.join()
        assertFalse(ran)
    }
}
