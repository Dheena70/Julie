package com.dheena.julie

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.FrameLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.dheena.julie.brain.JulieBrain
import com.dheena.julie.data.VaultStore
import com.dheena.julie.tools.PhoneTools
import com.dheena.julie.ui.JulieOrbView
import com.dheena.julie.voice.JulieVoiceController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AssistActivity : AppCompatActivity() {

    private lateinit var orb: JulieOrbView
    private lateinit var tvStatus: TextView
    private lateinit var tvHeard: TextView
    private lateinit var tvReply: TextView
    private lateinit var vault: VaultStore
    private lateinit var brain: JulieBrain
    private lateinit var voice: JulieVoiceController
    private val scope = CoroutineScope(Dispatchers.Main + Job())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_assist)

        orb = findViewById(R.id.assistOrb)
        tvStatus = findViewById(R.id.tvAssistStatus)
        tvHeard = findViewById(R.id.tvAssistHeard)
        tvReply = findViewById(R.id.tvAssistReply)

        vault = VaultStore(this)
        brain = JulieBrain(vault, PhoneTools(this))

        findViewById<FrameLayout>(R.id.assistRoot).setOnClickListener { finish() }

        voice = JulieVoiceController(
            context = this,
            onState = { st ->
                val orbMode = when (st) {
                    JulieVoiceController.State.IDLE -> JulieOrbView.Mode.IDLE
                    JulieVoiceController.State.LISTENING -> JulieOrbView.Mode.LISTENING
                    JulieVoiceController.State.THINKING -> JulieOrbView.Mode.THINKING
                    JulieVoiceController.State.SPEAKING -> JulieOrbView.Mode.SPEAKING
                }
                orb.setMode(orbMode)
                tvStatus.text = when (st) {
                    JulieVoiceController.State.LISTENING -> "Listening, Boss..."
                    JulieVoiceController.State.THINKING -> "Thinking..."
                    JulieVoiceController.State.SPEAKING -> "Julie"
                    JulieVoiceController.State.IDLE -> "Tap orb to speak"
                }
            },
            onRms = { rms -> orb.setVoiceRms(rms) },
            onTranscript = { heard -> executeQuery(heard) },
            onError = { err -> tvReply.text = err }
        )

        orb.setOnClickListener { beginVoiceCapture() }

        val initial = intent?.getStringExtra(EXTRA_INITIAL_COMMAND)?.trim()
        if (!initial.isNullOrEmpty()) {
            executeQuery(initial)
        } else {
            beginVoiceCapture()
        }
    }

    private fun beginVoiceCapture() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), REQ_AUDIO)
            return
        }
        tvHeard.text = ""
        tvReply.text = "Speak now..."
        voice.startListening()
    }

    private fun executeQuery(text: String) {
        tvHeard.text = "\"$text\""
        orb.setMode(JulieOrbView.Mode.THINKING)
        tvStatus.text = "Executing..."

        scope.launch {
            val result = withContext(Dispatchers.IO) { brain.process(text) }
            tvReply.text = result.reply
            if (vault.speakReplies) {
                voice.speak(result.reply)
            } else {
                orb.setMode(JulieOrbView.Mode.IDLE)
                tvStatus.text = "Done"
            }
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_AUDIO && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            voice.startListening()
        }
    }

    override fun onDestroy() {
        voice.destroy()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_INITIAL_COMMAND = "julie_initial_cmd"
        private const val REQ_AUDIO = 301
    }
}
