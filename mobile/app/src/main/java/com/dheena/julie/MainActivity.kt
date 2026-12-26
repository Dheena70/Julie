package com.dheena.julie

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.dheena.julie.brain.JulieBrain
import com.dheena.julie.care.HydrationScheduler
import com.dheena.julie.data.VaultStore
import com.dheena.julie.tools.PhoneTools
import com.dheena.julie.ui.JulieOrbView
import com.dheena.julie.voice.JulieHotwordService
import com.dheena.julie.voice.JulieVoiceController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : AppCompatActivity() {

    private lateinit var orb: JulieOrbView
    private lateinit var tvState: TextView
    private lateinit var tvTranscript: TextView
    private lateinit var tvReply: TextView
    private lateinit var etCommand: EditText
    private lateinit var vault: VaultStore
    private lateinit var phoneTools: PhoneTools
    private lateinit var brain: JulieBrain
    private lateinit var voice: JulieVoiceController
    private val scope = CoroutineScope(Dispatchers.Main + Job())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        vault = VaultStore(this)
        phoneTools = PhoneTools(this)
        brain = JulieBrain(vault, phoneTools)

        orb = findViewById(R.id.mainOrb)
        tvState = findViewById(R.id.tvMainState)
        tvTranscript = findViewById(R.id.tvMainTranscript)
        tvReply = findViewById(R.id.tvMainReply)
        etCommand = findViewById(R.id.etCommand)

        voice = JulieVoiceController(
            context = this,
            onState = { st ->
                orb.setMode(
                    when (st) {
                        JulieVoiceController.State.IDLE -> JulieOrbView.Mode.IDLE
                        JulieVoiceController.State.LISTENING -> JulieOrbView.Mode.LISTENING
                        JulieVoiceController.State.THINKING -> JulieOrbView.Mode.THINKING
                        JulieVoiceController.State.SPEAKING -> JulieOrbView.Mode.SPEAKING
                    }
                )
                tvState.text = when (st) {
                    JulieVoiceController.State.LISTENING -> "Listening, Boss..."
                    JulieVoiceController.State.THINKING -> "Processing..."
                    JulieVoiceController.State.SPEAKING -> "Speaking..."
                    JulieVoiceController.State.IDLE -> "Tap the orb to speak, Boss"
                }
            },
            onRms = { rms -> orb.setVoiceRms(rms) },
            onTranscript = { heard -> runCommand(heard) },
            onError = { msg -> tvReply.text = msg }
        )

        orb.setOnClickListener {
            if (hasAudioPermission()) voice.startListening() else requestAudioAndNotificationPermissions()
        }

        findViewById<Button>(R.id.btnSend).setOnClickListener {
            val txt = etCommand.text.toString().trim()
            if (txt.isNotEmpty()) {
                etCommand.setText("")
                runCommand(txt)
            }
        }
        etCommand.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                findViewById<Button>(R.id.btnSend).performClick()
                true
            } else false
        }

        findViewById<Button>(R.id.btnDefaultAssistant).setOnClickListener {
            phoneTools.openSettingsPanel("assistant")
        }

        findViewById<Button>(R.id.btnApiKey).setOnClickListener { showGeminiKeyDialog() }

        val swHydration = findViewById<Switch>(R.id.swHydration)
        swHydration.isChecked = vault.hydrationEnabled
        if (vault.hydrationEnabled) HydrationScheduler.scheduleNextHour(this)
        swHydration.setOnCheckedChangeListener { _, checked ->
            vault.hydrationEnabled = checked
            if (checked) HydrationScheduler.scheduleNextHour(this) else HydrationScheduler.cancel(this)
        }

        val swHotword = findViewById<Switch>(R.id.swHotword)
        swHotword.isChecked = vault.handsFreeEnabled
        if (vault.handsFreeEnabled && hasAudioPermission()) startHotwordService()
        swHotword.setOnCheckedChangeListener { _, checked ->
            if (checked && !hasAudioPermission()) {
                swHotword.isChecked = false
                requestAudioAndNotificationPermissions()
                return@setOnCheckedChangeListener
            }
            vault.handsFreeEnabled = checked
            if (checked) startHotwordService() else stopService(Intent(this, JulieHotwordService::class.java))
        }

        val swTts = findViewById<Switch>(R.id.swTts)
        swTts.isChecked = vault.speakReplies
        swTts.setOnCheckedChangeListener { _, checked -> vault.speakReplies = checked }

        requestAudioAndNotificationPermissions()
    }

    private fun runCommand(text: String) {
        tvTranscript.text = "You: $text"
        orb.setMode(JulieOrbView.Mode.THINKING)
        tvState.text = "Working..."

        scope.launch {
            val res = withContext(Dispatchers.IO) { brain.process(text) }
            tvReply.text = res.reply
            if (vault.speakReplies) {
                voice.speak(res.reply)
            } else {
                orb.setMode(JulieOrbView.Mode.IDLE)
                tvState.text = "Tap the orb to speak, Boss"
            }
        }
    }

    private fun showGeminiKeyDialog() {
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            hint = "Paste AIza... Gemini API key"
            setText(vault.geminiApiKey)
        }
        AlertDialog.Builder(this)
            .setTitle("Encrypted Gemini API Key")
            .setMessage("Stored encrypted on your phone only (never hardcoded). Leave blank to use purely offline commands.")
            .setView(input)
            .setPositiveButton("Save") { _, _ ->
                vault.geminiApiKey = input.text.toString().trim()
                Toast.makeText(this, "Saved securely on device.", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun startHotwordService() {
        val svc = Intent(this, JulieHotwordService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(svc)
        } else {
            startService(svc)
        }
    }

    private fun hasAudioPermission(): Boolean {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
    }

    private fun requestAudioAndNotificationPermissions() {
        val needed = mutableListOf<String>()
        if (!hasAudioPermission()) needed.add(Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            needed.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (needed.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, needed.toTypedArray(), 101)
        }
    }

    override fun onDestroy() {
        voice.destroy()
        super.onDestroy()
    }
}
