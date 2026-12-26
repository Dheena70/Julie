package com.dheena.julie.care

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.dheena.julie.data.VaultStore

class BootCompletedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action == Intent.ACTION_BOOT_COMPLETED) {
            if (VaultStore(context).hydrationEnabled) {
                HydrationScheduler.scheduleNextHour(context)
            }
        }
    }
}
