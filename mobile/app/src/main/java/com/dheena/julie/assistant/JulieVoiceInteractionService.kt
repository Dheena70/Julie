package com.dheena.julie.assistant

import android.os.Bundle
import android.service.voice.VoiceInteractionService

class JulieVoiceInteractionService : VoiceInteractionService() {
    override fun onReady() {
        super.onReady()
    }

    override fun onLaunchVoiceAssistFromKeyguard() {
        showSession(Bundle(), 0)
    }
}
