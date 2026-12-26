package com.dheena.julie.voice

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.app.NotificationCompat
import com.dheena.julie.AssistActivity
import com.dheena.julie.MainActivity
import com.dheena.julie.R
import java.util.Locale

/**
 * Optional screen-ON hands-free voice listener.
 * Waits for "Hey Julie" / "Julie" and opens AssistActivity overlay automatically.
 */
class JulieHotwordService : Service() {

    private val handler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var active = false

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(NOTIF_ID, buildNotification())
        if (!active) {
            active = true
            scheduleListen(300L)
        }
        return START_STICKY
    }

    override fun onDestroy() {
        active = false
        handler.removeCallbacksAndMessages(null)
        try {
            recognizer?.destroy()
        } catch (_: Exception) {}
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun scheduleListen(delayMs: Long) {
        if (!active) return
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed({ startWakeListen() }, delayMs)
    }

    private fun startWakeListen() {
        if (!active || !SpeechRecognizer.isRecognitionAvailable(this)) return
        try {
            recognizer?.destroy()
            recognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
                setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {}
                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(rmsdB: Float) {}
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() {}
                    override fun onError(error: Int) = scheduleListen(900L)
                    override fun onPartialResults(partialResults: Bundle?) {}
                    override fun onEvent(eventType: Int, params: Bundle?) {}

                    override fun onResults(results: Bundle?) {
                        val heard = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull()?.lowercase(Locale.ROOT).orEmpty()
                        if (heard.contains("julie") || heard.contains("jarvis")) {
                            val commandPart = heard.replace(Regex(".*\\b(?:hey\\s+)?(?:julie|jarvis)\\b"), "").trim()
                            val assist = Intent(this@JulieHotwordService, AssistActivity::class.java).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                                if (commandPart.length >= 2) {
                                    putExtra(AssistActivity.EXTRA_INITIAL_COMMAND, commandPart)
                                }
                            }
                            startActivity(assist)
                            scheduleListen(4000L)
                        } else {
                            scheduleListen(400L)
                        }
                    }
                })
            }
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
            }
            recognizer?.startListening(intent)
        } catch (_: Exception) {
            scheduleListen(1500L)
        }
    }

    private fun buildNotification(): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(CHANNEL_ID, "Julie Hands-Free Listener", NotificationManager.IMPORTANCE_LOW)
            nm.createNotificationChannel(ch)
        }
        val pi = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_julie_launcher)
            .setContentTitle("Julie Voice Standby")
            .setContentText("Listening for 'Hey Julie'")
            .setOngoing(true)
            .setContentIntent(pi)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "julie_hotword_channel"
        private const val NOTIF_ID = 7002
    }
}
