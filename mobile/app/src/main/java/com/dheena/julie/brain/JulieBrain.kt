package com.dheena.julie.brain

import com.dheena.julie.data.VaultStore
import com.dheena.julie.tools.PhoneTools
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class JulieBrain(
    private val vault: VaultStore,
    private val phoneTools: PhoneTools,
    private val gemini: GeminiMobileClient = GeminiMobileClient(vault, phoneTools)
) {

    data class BrainResult(val reply: String, val usedAi: Boolean)

    private val history = ArrayDeque<Pair<String, String>>()

    fun process(rawInput: String): BrainResult {
        val text = rawInput.trim()
        if (text.isBlank()) return BrainResult("Say something, Boss.", false)

        val local = tryDeterministicLocal(text)
        if (local != null) {
            recordHistory(text, local)
            return BrainResult(local, false)
        }

        if (vault.geminiApiKey.isBlank()) {
            val noKey = "Local commands worked offline, Boss. For full AI voice answers, paste your Gemini API key once in Julie Settings."
            recordHistory(text, noKey)
            return BrainResult(noKey, false)
        }

        return try {
            val aiReply = gemini.askWithTools(text, history.toList())
            recordHistory(text, aiReply)
            BrainResult(aiReply, true)
        } catch (e: IOException) {
            val offlineReply = "Offline mode active, Boss (network unreachable). " +
                "Phone apps, Gmail, alarms, timers, torch, battery, storage, math, and memory recall still work right now."
            recordHistory(text, offlineReply)
            BrainResult(offlineReply, false)
        } catch (e: Exception) {
            val err = "I hit a snag on that request, Boss: ${e.message ?: "unknown error"}"
            BrainResult(err, false)
        }
    }

    internal fun tryDeterministicLocal(text: String): String? {
        val low = text.lowercase(Locale.ROOT).trim()

        // 1. Wake / Greeting
        if (low in setOf("julie", "hey julie", "hi julie", "hello julie", "hey", "hi", "hello", "jarvis")) {
            return "At your service, Boss. How can I help?"
        }
        if (low.contains("who are you") || low.contains("nee yaaru")) {
            return "I am Julie, your personal Android voice assistant, Boss."
        }

        // 2. Time / Date offline
        if (low == "time" || low.contains("what time") || low.contains("time enna") || low.contains("current time")) {
            val fmt = SimpleDateFormat("hh:mm a", Locale.ENGLISH)
            return "The time is ${fmt.format(Date())}, Boss."
        }
        if (low == "date" || low.contains("today's date") || low.contains("what day") || low.contains("enna date")) {
            val fmt = SimpleDateFormat("EEEE, d MMMM yyyy", Locale.ENGLISH)
            return "Today is ${fmt.format(Date())}, Boss."
        }

        // 3. Battery & Storage offline
        if (low.contains("battery") || low.contains("charge percentage") || low.contains("charge evlo")) {
            return phoneTools.getBatteryStatus()
        }
        if (low.contains("storage") || low.contains("free space")) {
            return phoneTools.getStorageStatus()
        }

        // 4. Flashlight / Torch offline
        if (low.contains("flashlight") || low.contains("torch") || low.contains("light ")) {
            return when {
                low.contains("off") || low.contains("close") || low.contains("stop") || low.contains("niruthu") ->
                    phoneTools.toggleFlashlight(false)
                low.contains("on") || low.contains("podu") || low.contains("open") || low.contains("start") ->
                    phoneTools.toggleFlashlight(true)
                else -> phoneTools.toggleFlashlight(!phoneTools.isTorchEnabled())
            }
        }

        // 5. Volume offline
        if (low.contains("volume") || low.contains("sound") || low.contains("mute") || low.contains("unmute")) {
            return phoneTools.adjustVolume(low)
        }

        // 6. Alarms & Timers offline
        if (low.contains("alarm")) {
            val parsed = parseHourMinute24(low)
            if (parsed != null) {
                return phoneTools.setAlarm(parsed.first, parsed.second, "Julie Alarm")
            }
        }
        if (low.contains("timer")) {
            val sec = parseDurationSeconds(low)
            if (sec != null) {
                return phoneTools.setTimer(sec, "Julie Timer")
            }
        }

        // 7. Dial number offline
        val callMatch = Regex("^(?:call|dial|ring)\\s+([+0-9\\s-]{4,20})$").find(low)
        if (callMatch != null) {
            return phoneTools.openDialer(callMatch.groupValues[1])
        }

        // 8. Remember / Recall personal facts offline
        val remMatch = Regex("^remember(?:\\s+that)?\\s+(.+?)\\s+is\\s+(.+)$").find(low)
        if (remMatch != null) {
            val key = remMatch.groupValues[1].trim()
            val value = text.substring(text.lowercase(Locale.ROOT).indexOf(" is ") + 4).trim()
            vault.remember(key, value)
            return "Saved '$key' securely on your phone, Boss."
        }
        if (low.startsWith("recall ") || low.contains("what do you remember") || low.startsWith("what is my ")) {
            val q = low.removePrefix("recall ").removePrefix("what is my ").replace("?", "").trim()
            val found = if (q.isBlank() || low.contains("what do you remember")) vault.listFactsSummary() else vault.recall(q)
            return if (found.isNullOrBlank()) "Nothing stored for '$q' yet, Boss." else found
        }

        // 9. Settings panels (Wi-Fi / Bluetooth)
        if (low.contains("wifi") || low.contains("wi-fi")) {
            return phoneTools.openSettingsPanel("wifi")
        }
        if (low.contains("bluetooth")) {
            return phoneTools.openSettingsPanel("bluetooth")
        }

        // 10. Direct App / Gmail / YouTube / Search Launch
        if ((low.contains("gmail") || low.contains("my mail") || low.contains("open mail") || low.contains("mail open"))
            && (low.contains("open") || low.contains("launch") || low.contains("start") || low.contains("kaatu") || low.contains("kattu"))
            && !low.contains("read") && !low.contains("check") && !low.contains("unread") && !low.contains("summar")
        ) {
            return phoneTools.openApp("gmail")
        }

        if ((low.startsWith("play ") || low.contains("youtube la") || low.contains("song"))
            && !low.contains("what song")
        ) {
            val q = low.removePrefix("play ").replace(Regex("(?i)\\s+(?:on|in)\\s+youtube$"), "")
                .replace(Regex("(?i)\\s*(?:podu|play\\s+pannu)$"), "").trim()
            return phoneTools.searchYouTube(q)
        }

        if (low.startsWith("search ") || low.startsWith("google ")) {
            val q = text.replaceFirst(Regex("(?i)^(?:search(?:\\s+for)?|google)\\s+"), "").trim()
            return phoneTools.searchWeb(q)
        }

        if (low.startsWith("open ") || low.startsWith("launch ") || low.startsWith("start ")
            || low.endsWith(" open pannu") || low.endsWith(" open")
        ) {
            return phoneTools.openApp(text)
        }

        // 11. Arithmetic offline
        val mathVal = ArithmeticEvaluator.tryEvaluate(text)
        if (mathVal != null) {
            return "The answer is ${ArithmeticEvaluator.formatResult(mathVal)}, Boss."
        }

        return null
    }

    private fun recordHistory(userText: String, reply: String) {
        history.addLast("user" to userText)
        history.addLast("model" to reply)
        while (history.size > 8) history.removeFirst()
    }

    companion object {
        internal fun parseHourMinute24(low: String): Pair<Int, Int>? {
            val m = Regex("(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)?").find(low) ?: return null
            var hr = m.groupValues[1].toIntOrNull() ?: return null
            val min = m.groupValues[2].toIntOrNull() ?: 0
            val ampm = m.groupValues[3]
            if (min !in 0..59) return null
            if (ampm == "pm" && hr in 1..11) hr += 12
            if (ampm == "am" && hr == 12) hr = 0
            if (hr !in 0..23) return null
            return hr to min
        }

        internal fun parseDurationSeconds(low: String): Int? {
            val m = Regex("(\\d+)\\s*(hour|hours|hr|hrs|minute|minutes|min|mins|second|seconds|sec|secs)").find(low)
                ?: return null
            val n = m.groupValues[1].toIntOrNull() ?: return null
            val unit = m.groupValues[2]
            return when {
                unit.startsWith("h") -> n * 3600
                unit.startsWith("m") -> n * 60
                else -> n
            }
        }
    }
}
