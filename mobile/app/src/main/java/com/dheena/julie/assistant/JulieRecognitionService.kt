package com.dheena.julie.assistant

import android.content.Intent
import android.speech.RecognitionService

class JulieRecognitionService : RecognitionService() {
    override fun onStartListening(recognizerIntent: Intent?, listener: Callback?) {}
    override fun onCancel(listener: Callback?) {}
    override fun onStopListening(listener: Callback?) {}
}
