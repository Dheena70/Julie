package com.dheena.julie.care

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.dheena.julie.MainActivity
import com.dheena.julie.R
import com.dheena.julie.data.VaultStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class HydrationAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val vault = VaultStore(context)
        if (!vault.hydrationEnabled) return

        showNotification(context)
        HydrationScheduler.scheduleNextHour(context)
    }

    private fun showNotification(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                CHANNEL_ID,
                "Julie Hourly Hydration",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Exact top-of-the-hour water reminders even when laptop is off"
            }
            nm.createNotificationChannel(ch)
        }

        val tapIntent = Intent(context, MainActivity::class.java)
        val pi = PendingIntent.getActivity(
            context,
            0,
            tapIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val hourLabel = SimpleDateFormat("h:00 a", Locale.ENGLISH).format(Date())
        val notif = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_julie_launcher)
            .setContentTitle("Julie - $hourLabel Hydration Reminder")
            .setContentText("Konjam thanni kudicheengala Boss? Oru glass water kudichittu continue pannunga.")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()

        nm.notify(NOTIF_ID, notif)
    }

    companion object {
        private const val CHANNEL_ID = "julie_hydration_hourly"
        private const val NOTIF_ID = 7001
    }
}
