package com.dheena.julie.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import java.util.Locale

class JulieVoiceController(
    private val context: Context,
    private val onState: (State) -> Unit,
    private val onRms: (Float) -> Unit,
    private val onTranscript: (String) -> Unit,
    private val onError: (String) -> Unit
) {

    enum class State { IDLE, LISTENING, THINKING, SPEAKING }

    private var recognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.language = Locale("en", "IN")
                tts?.setSpeechRate(1.03f)
                ttsReady = true
            }
        }
    }

    fun startListening() {
        stopSpeaking()
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            onError("Speech recognition service unavailable on this device.")
            return
        }
        try {
            recognizer?.destroy()
            recognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
                setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) = onState(State.LISTENING)
                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(rmsdB: Float) = onRms(rmsdB)
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() = onState(State.THINKING)
                    override fun onError(error: Int) {
                        onState(State.IDLE)
                        val msg = when (error) {
                            SpeechRecognizer.ERROR_NO_MATCH,
                            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Didn't catch anything, Boss. Tap the orb to try again."
                            SpeechRecognizer.ERROR_AUDIO -> "Microphone busy or blocked."
                            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission needed."
                            else -> "Speech recognizer error ($error)."
                        }
                        onError(msg)
                    }

                    override fun onResults(results: Bundle?) {
                        val list = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        val heard = list?.firstOrNull()?.trim().orEmpty()
                        if (heard.isNotEmpty()) {
                            onTranscript(heard)
                        } else {
                            onState(State.IDLE)
                            onError("No speech detected, Boss.")
                        }
                    }

                    override fun onPartialResults(partialResults: Bundle?) {}
                    override fun onEvent(eventType: Int, params: Bundle?) {}
                })
            }

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            }
            recognizer?.startListening(intent)
        } catch (e: Exception) {
            onState(State.IDLE)
            onError("Could not start mic: ${e.message}")
        }
    }

    fun speak(text: String) {
        if (!ttsReady || text.isBlank()) {
            onState(State.IDLE)
            return
        }
        onState(State.SPEAKING)
        val clean = text.replace(Regex("[*_`#]"), "").trim()
        tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "julie_utt")
    }

    fun stopSpeaking() {
        try {
            tts?.stop()
        } catch (_: Exception) {}
    }

    fun destroy() {
        try {
            recognizer?.destroy()
        } catch (_: Exception) {}
        try {
            tts?.shutdown()
        } catch (_: Exception) {}
    }
}
