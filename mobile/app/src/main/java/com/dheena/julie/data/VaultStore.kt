package com.dheena.julie.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import org.json.JSONObject

class VaultStore(context: Context) {

    private val prefs: SharedPreferences = try {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            "julie_encrypted_vault",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    } catch (_: Exception) {
        context.getSharedPreferences("julie_fallback_vault", Context.MODE_PRIVATE)
    }

    var geminiApiKey: String
        get() = prefs.getString(KEY_GEMINI, "")?.trim() ?: ""
        set(value) = prefs.edit().putString(KEY_GEMINI, value.trim()).apply()

    var hydrationEnabled: Boolean
        get() = prefs.getBoolean(KEY_HYDRATION, true)
        set(value) = prefs.edit().putBoolean(KEY_HYDRATION, value).apply()

    var handsFreeEnabled: Boolean
        get() = prefs.getBoolean(KEY_HOTWORD, false)
        set(value) = prefs.edit().putBoolean(KEY_HOTWORD, value).apply()

    var speakReplies: Boolean
        get() = prefs.getBoolean(KEY_TTS, true)
        set(value) = prefs.edit().putBoolean(KEY_TTS, value).apply()

    fun remember(key: String, value: String) {
        val cleanKey = key.trim().lowercase().replace(Regex("[^a-z0-9_]+"), "_").take(40)
        if (cleanKey.isBlank() || value.isBlank()) return
        val map = loadFactsJson()
        map.put(cleanKey, value.trim())
        prefs.edit().putString(KEY_FACTS, map.toString()).apply()
    }

    fun recall(query: String): String? {
        val q = query.trim().lowercase()
        if (q.isBlank()) return null
        val map = loadFactsJson()
        val exact = map.optString(q, "")
        if (exact.isNotBlank()) return exact
        val hits = mutableListOf<String>()
        val keys = map.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val v = map.optString(k, "")
            if (k.contains(q) || v.lowercase().contains(q)) {
                hits.add("$k: $v")
            }
        }
        return if (hits.isEmpty()) null else hits.joinToString("\n")
    }

    fun listFactsSummary(): String {
        val map = loadFactsJson()
        if (map.length() == 0) return ""
        val sb = StringBuilder()
        val keys = map.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            sb.append("- ").append(k).append(": ").append(map.optString(k, "")).append("\n")
        }
        return sb.toString().trim()
    }

    private fun loadFactsJson(): JSONObject {
        val raw = prefs.getString(KEY_FACTS, "{}") ?: "{}"
        return try {
            JSONObject(raw)
        } catch (_: Exception) {
            JSONObject()
        }
    }

    companion object {
        private const val KEY_GEMINI = "gemini_api_key"
        private const val KEY_HYDRATION = "hydration_hourly_enabled"
        private const val KEY_HOTWORD = "hands_free_hotword"
        private const val KEY_TTS = "speak_replies"
        private const val KEY_FACTS = "user_facts_json"
    }
}
