package com.wanderwildwood.ibasho.workers

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.wanderwildwood.ibasho.family.FamilyNotes
import com.wanderwildwood.ibasho.family.FamilyRepository
import com.wanderwildwood.ibasho.utils.log

/**
 * The background look behind arrive and leave notes: one request for the family's sealed copies
 * about every 15 minutes, only with a network (scheduled by [FamilyNotes.sync]). A look that
 * fails waits for the next one rather than retrying: the next is never far off.
 */
class FamilyNotesWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val ctx = applicationContext
        if (!FamilyNotes.isOn(ctx) || !FamilyRepository.getInstance(ctx).isAvailable()) {
            return Result.success()
        }
        try {
            FamilyNotes.lookAndTell(ctx)
        } catch (e: Exception) {
            ctx.log().w(TAG, "Background look failed: ${e.message}")
        }
        return Result.success()
    }

    companion object {
        private const val TAG = "FamilyNotesWorker"
    }
}
