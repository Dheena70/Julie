package com.dheena.julie.tools

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Environment
import android.os.StatFs
import android.provider.AlarmClock
import android.provider.Settings
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale

class PhoneTools(private val context: Context) {

    private var torchEnabled = false

    fun openApp(rawTarget: String): String {
        val hint = cleanAppHint(rawTarget)
        if (hint.isBlank()) return "Please tell me which app to open, Boss."

        val pm = context.packageManager

        val knownPackages = mapOf(
            "gmail" to "com.google.android.gm",
            "mail" to "com.google.android.gm",
            "email" to "com.google.android.gm",
            "youtube" to "com.google.android.youtube",
            "chrome" to "com.android.chrome",
            "browser" to "com.android.chrome",
            "whatsapp" to "com.whatsapp",
            "spotify" to "com.spotify.music",
            "instagram" to "com.instagram.android",
            "insta" to "com.instagram.android",
            "telegram" to "org.telegram.messenger",
            "maps" to "com.google.android.apps.maps",
            "google maps" to "com.google.android.apps.maps",
            "clock" to "com.google.android.deskclock",
            "alarm" to "com.google.android.deskclock",
            "calculator" to "com.google.android.calculator",
            "calc" to "com.google.android.calculator"
        )

        if (hint == "camera") {
            return launchIntent(Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA), "Camera")
        }
        if (hint == "settings") {
            return launchIntent(Intent(Settings.ACTION_SETTINGS), "Settings")
        }

        val knownPkg = knownPackages[hint]
        if (knownPkg != null) {
            val intent = pm.getLaunchIntentForPackage(knownPkg)
            if (intent != null) {
                return launchIntent(intent, capitalize(hint))
            }
            if (hint in setOf("gmail", "mail", "email")) {
                return openUrl("https://mail.google.com/mail/u/0/#inbox")
            }
        }

        // Fallback fuzzy match against all installed launcher activities
        val mainIntent = Intent(Intent.ACTION_MAIN, null).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(mainIntent, 0)
        for (resolveInfo in apps) {
            val label = resolveInfo.loadLabel(pm).toString()
            val labelLow = label.lowercase(Locale.ROOT)
            if (labelLow == hint || labelLow.contains(hint) || hint.contains(labelLow)) {
                val launch = pm.getLaunchIntentForPackage(resolveInfo.activityInfo.packageName)
                if (launch != null) {
                    return launchIntent(launch, label)
                }
            }
        }

        return "Could not find '$hint' installed on your phone, Boss."
    }

    fun openUrl(rawUrl: String): String {
        val candidate = normalizeSafeUrl(rawUrl)
            ?: return "Blocked unsafe or invalid URL, Boss."
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(candidate)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(intent)
            "Opened $candidate on your phone, Boss."
        } catch (e: Exception) {
            "Could not open link: ${e.message}"
        }
    }

    fun searchWeb(query: String): String {
        val clean = query.trim()
        if (clean.isBlank()) return "What should I search on Google, Boss?"
        val encoded = URLEncoder.encode(clean, StandardCharsets.UTF_8.name())
        return openUrl("https://www.google.com/search?q=$encoded")
    }

    fun searchYouTube(query: String): String {
        val clean = query.trim()
        if (clean.isBlank()) return openApp("youtube")
        val encoded = URLEncoder.encode(clean, StandardCharsets.UTF_8.name())
        val ytIntent = Intent(Intent.ACTION_SEARCH).apply {
            setPackage("com.google.android.youtube")
            putExtra("query", clean)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(ytIntent)
            "Searching YouTube for '$clean', Boss."
        } catch (_: Exception) {
            openUrl("https://www.youtube.com/results?search_query=$encoded")
        }
    }

    fun setAlarm(hour24: Int, minute: Int, label: String): String {
        if (hour24 !in 0..23 || minute !in 0..59) {
            return "Invalid alarm time, Boss."
        }
        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, hour24)
            putExtra(AlarmClock.EXTRA_MINUTES, minute)
            putExtra(AlarmClock.EXTRA_MESSAGE, label.ifBlank { "Julie Alarm" })
            putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(intent)
            val display = String.format(
                Locale.ENGLISH,
                "%d:%02d %s",
                if (hour24 % 12 == 0) 12 else hour24 % 12,
                minute,
                if (hour24 < 12) "AM" else "PM"
            )
            "Alarm set for $display, Boss."
        } catch (e: Exception) {
            "Could not set alarm directly: ${e.message}"
        }
    }

    fun setTimer(seconds: Int, label: String): String {
        if (seconds <= 0) return "Timer duration must be greater than 0 seconds, Boss."
        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, seconds)
            putExtra(AlarmClock.EXTRA_MESSAGE, label.ifBlank { "Julie Timer" })
            putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(intent)
            "Timer started for $seconds seconds, Boss."
        } catch (e: Exception) {
            "Could not start timer: ${e.message}"
        }
    }

    fun toggleFlashlight(enable: Boolean): String {
        return try {
            val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            for (id in cm.cameraIdList) {
                val hasFlash = cm.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                if (hasFlash) {
                    cm.setTorchMode(id, enable)
                    torchEnabled = enable
                    return if (enable) "Flashlight turned ON, Boss." else "Flashlight turned OFF, Boss."
                }
            }
            "No camera flashlight hardware found on this device, Boss."
        } catch (e: Exception) {
            "Could not toggle flashlight: ${e.message}"
        }
    }

    fun isTorchEnabled(): Boolean = torchEnabled

    fun adjustVolume(action: String): String {
        return try {
            val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val low = action.lowercase(Locale.ROOT)
            when {
                low.contains("mute") && !low.contains("unmute") -> {
                    audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, AudioManager.FLAG_SHOW_UI)
                    "Media volume muted, Boss."
                }
                low.contains("unmute") -> {
                    audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, AudioManager.FLAG_SHOW_UI)
                    "Media volume unmuted, Boss."
                }
                low.contains("down") || low.contains("decrease") || low.contains("lower") || low.contains("kammi") -> {
                    audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
                    "Volume decreased, Boss."
                }
                else -> {
                    audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
                    "Volume increased, Boss."
                }
            }
        } catch (e: Exception) {
            "Could not adjust volume: ${e.message}"
        }
    }

    fun openDialer(number: String): String {
        val clean = number.replace(Regex("[^+0-9*#]"), "")
        if (clean.length < 3) return "Please give a valid phone number to dial, Boss."
        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$clean")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(intent)
            "Opened phone dialer for $clean, Boss."
        } catch (e: Exception) {
            "Could not open dialer: ${e.message}"
        }
    }

    fun openSettingsPanel(kind: String): String {
        val action = when (kind.lowercase(Locale.ROOT)) {
            "wifi", "wi-fi" -> Settings.ACTION_WIFI_SETTINGS
            "bluetooth" -> Settings.ACTION_BLUETOOTH_SETTINGS
            "assistant" -> Settings.ACTION_VOICE_INPUT_SETTINGS
            else -> Settings.ACTION_SETTINGS
        }
        return launchIntent(Intent(action), "$kind settings")
    }

    fun getBatteryStatus(): String {
        val status = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        if (status == null) return "Battery telemetry unavailable right now."
        val level = status.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = status.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        val pct = if (level >= 0 && scale > 0) (level * 100) / scale else -1
        val plugged = status.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
        val state = if (plugged) "Charging" else "On battery"
        return "Phone battery is at $pct% ($state), Boss."
    }

    fun getStorageStatus(): String {
        val stat = StatFs(Environment.getDataDirectory().path)
        val availGb = stat.availableBytes / (1024.0 * 1024.0 * 1024.0)
        val totalGb = stat.totalBytes / (1024.0 * 1024.0 * 1024.0)
        return String.format(
            Locale.ENGLISH,
            "Phone internal storage: %.1f GB free out of %.1f GB, Boss.",
            availGb,
            totalGb
        )
    }

    private fun launchIntent(intent: Intent, label: String): String {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            "Opened $label on your phone, Boss."
        } catch (e: Exception) {
            "Could not open $label: ${e.message}"
        }
    }

    companion object {
        fun cleanAppHint(raw: String): String {
            return raw.trim().lowercase(Locale.ROOT)
                .replace(Regex("^(?:hey\\s+|ok\\s+|julie\\s+|please\\s+)+"), "")
                .replace(Regex("^(?:open|launch|start)\\s+"), "")
                .replace(Regex("\\s*(?:ah|a)?\\s*(?:open\\s+pannu|open|launch\\s+pannu)\\s*$"), "")
                .replace(Regex("\\s+(?:on\\s+(?:my\\s+)?phone|app|application)$"), "")
                .trim()
        }

        fun normalizeSafeUrl(raw: String?): String? {
            if (raw == null || raw.isBlank()) return null
            var candidate = raw.trim()
            if (!candidate.contains("://") && !candidate.contains(":")) {
                candidate = "https://$candidate"
            }
            val low = candidate.lowercase(Locale.ROOT)
            if (low.startsWith("https://") || low.startsWith("http://")) {
                return candidate
            }
            return null
        }

        private fun capitalize(s: String): String {
            return if (s.isEmpty()) s else s.replaceFirstChar { it.uppercase(Locale.ENGLISH) }
        }
    }
}
