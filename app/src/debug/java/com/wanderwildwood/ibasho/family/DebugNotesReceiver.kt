package com.wanderwildwood.ibasho.family

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.wanderwildwood.ibasho.workers.FamilyNotesWorker

/**
 * Debug builds only. Runs the background look behind arrive and leave notes once, now, as the
 * periodic one would (WorkManager will not run periodic work early from adb):
 *
 *   adb shell am broadcast -n com.wanderwildwood.ibasho/.family.DebugNotesReceiver
 */
class DebugNotesReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        WorkManager.getInstance(context).enqueue(OneTimeWorkRequestBuilder<FamilyNotesWorker>().build())
    }
}
