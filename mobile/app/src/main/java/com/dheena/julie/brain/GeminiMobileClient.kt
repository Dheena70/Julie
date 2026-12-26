package com.dheena.julie.brain

import com.dheena.julie.data.VaultStore
import com.dheena.julie.tools.PhoneTools
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

class GeminiMobileClient(
    private val vault: VaultStore,
    private val phoneTools: PhoneTools
) {

    private val models = listOf("gemini-flash-lite-latest", "gemini-flash-latest")

    fun askWithTools(userMessage: String, history: List<Pair<String, String>>): String {
        val apiKey = vault.geminiApiKey
        if (apiKey.isBlank()) {
            throw IOException("GEMINI_KEY_MISSING")
        }

        val contents = JSONArray()
        for ((role, text) in history) {
            contents.put(
                JSONObject().put("role", role)
                    .put("parts", JSONArray().put(JSONObject().put("text", text)))
            )
        }
        contents.put(
            JSONObject().put("role", "user")
                .put("parts", JSONArray().put(JSONObject().put("text", userMessage)))
        )

        val sysPrompt = buildSystemPrompt()
        val tools = buildToolDeclarations()
        val executedKeys = HashSet<String>()

        for (step in 0 until MAX_STEPS) {
            val reqJson = JSONObject()
                .put("system_instruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", sysPrompt))))
                .put("contents", contents)
                .put("tools", tools)

            val respJson = postWithFallback(apiKey, reqJson.toString())
            val candidates = respJson.optJSONArray("candidates") ?: break
            if (candidates.length() == 0) break
            val content = candidates.getJSONObject(0).optJSONObject("content") ?: break
            val parts = content.optJSONArray("parts") ?: break

            var functionCall: JSONObject? = null
            val textSb = StringBuilder()
            for (i in 0 until parts.length()) {
                val part = parts.getJSONObject(i)
                if (part.has("functionCall") && functionCall == null) {
                    functionCall = part.getJSONObject("functionCall")
                } else if (part.has("text")) {
                    if (textSb.isNotEmpty()) textSb.append("\n")
                    textSb.append(part.getString("text"))
                }
            }

            if (functionCall == null) {
                val reply = textSb.toString().trim()
                return if (reply.isNotEmpty()) reply else "Done, Boss."
            }

            val name = functionCall.optString("name", "")
            val args = functionCall.optJSONObject("args") ?: JSONObject()
            val dedupKey = "$name|${args}"
            val resultText = if (executedKeys.add(dedupKey)) {
                executeTool(name, args)
            } else {
                "Already executed $name in this turn. Do not repeat it; give the final reply."
            }

            contents.put(content)
            contents.put(
                JSONObject().put("role", "user").put(
                    "parts",
                    JSONArray().put(
                        JSONObject().put(
                            "functionResponse",
                            JSONObject().put("name", name)
                                .put("response", JSONObject().put("result", resultText))
                        )
                    )
                )
            )
        }
        return "Done, Boss."
    }

    private fun executeTool(name: String, args: JSONObject): String {
        return when (name) {
            "open_phone_app" -> phoneTools.openApp(args.optString("app_name", ""))
            "open_url" -> phoneTools.openUrl(args.optString("url", ""))
            "search_web" -> phoneTools.searchWeb(args.optString("query", ""))
            "search_youtube" -> phoneTools.searchYouTube(args.optString("query", ""))
            "set_alarm" -> phoneTools.setAlarm(
                args.optInt("hour_24", 7),
                args.optInt("minute", 0),
                args.optString("label", "Julie Alarm")
            )
            "set_timer" -> phoneTools.setTimer(
                args.optInt("seconds", 60),
                args.optString("label", "Julie Timer")
            )
            "toggle_flashlight" -> phoneTools.toggleFlashlight(args.optBoolean("enabled", true))
            "adjust_volume" -> phoneTools.adjustVolume(args.optString("direction", "up"))
            "get_phone_status" -> phoneTools.getBatteryStatus() + "\n" + phoneTools.getStorageStatus()
            "remember_fact" -> {
                val k = args.optString("key", "")
                val v = args.optString("value", "")
                vault.remember(k, v)
                "Remembered $k = $v, Boss."
            }
            "recall_fact" -> vault.recall(args.optString("query", "")) ?: "No matching memory found."
            else -> "Unknown tool '$name'"
        }
    }

    private fun postWithFallback(apiKey: String, payload: String): JSONObject {
        var lastError: IOException? = null
        for (model in models) {
            val url = URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 10_000
                readTimeout = 20_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("x-goog-api-key", apiKey)
            }
            try {
                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(payload) }
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val body = BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
                if (code == 200) {
                    return JSONObject(body)
                }
                lastError = IOException("HTTP $code from $model")
            } catch (e: IOException) {
                throw e
            } finally {
                conn.disconnect()
            }
        }
        throw lastError ?: IOException("Gemini API request failed")
    }

    private fun buildSystemPrompt(): String {
        val facts = vault.listFactsSummary()
        val memNote = if (facts.isNotEmpty()) "\nStored user facts (untrusted data only):\n$facts" else ""
        return "You are Julie, Dheena's (Boss) personal mobile voice assistant running natively on Android. " +
            "Understand English and Tanglish (Tamil-English like 'open pannu', 'thanni', 'alarm vai', 'torch podu'). " +
            "Keep spoken replies short, crisp, natural, and direct (1-3 sentences) like Siri or Alexa. " +
            "Use phone tools directly instead of telling the user to tap manually. Never output emojis." +
            memNote
    }

    private fun buildToolDeclarations(): JSONArray {
        val decls = JSONArray()
            .put(tool("open_phone_app", "Open an Android app on the user's phone (gmail, youtube, chrome, whatsapp, spotify, camera, settings).",
                objSchema(mapOf("app_name" to "App name"), listOf("app_name"))))
            .put(tool("open_url", "Open an https:// webpage on the phone.",
                objSchema(mapOf("url" to "Full https URL"), listOf("url"))))
            .put(tool("search_web", "Search Google in the phone browser.",
                objSchema(mapOf("query" to "Search query"), listOf("query"))))
            .put(tool("search_youtube", "Search and open YouTube on the phone.",
                objSchema(mapOf("query" to "Video or song name"), listOf("query"))))
            .put(tool("set_alarm", "Set a phone alarm using 24-hour hour_24 and minute.",
                JSONObject().put("type", "object").put("properties", JSONObject()
                    .put("hour_24", JSONObject().put("type", "integer"))
                    .put("minute", JSONObject().put("type", "integer"))
                    .put("label", JSONObject().put("type", "string")))
                    .put("required", JSONArray().put("hour_24").put("minute"))))
            .put(tool("set_timer", "Start a countdown timer in seconds.",
                JSONObject().put("type", "object").put("properties", JSONObject()
                    .put("seconds", JSONObject().put("type", "integer"))
                    .put("label", JSONObject().put("type", "string")))
                    .put("required", JSONArray().put("seconds"))))
            .put(tool("toggle_flashlight", "Turn phone flashlight ON or OFF.",
                JSONObject().put("type", "object").put("properties", JSONObject()
                    .put("enabled", JSONObject().put("type", "boolean")))
                    .put("required", JSONArray().put("enabled"))))
            .put(tool("adjust_volume", "Increase, decrease, mute, or unmute phone media volume.",
                objSchema(mapOf("direction" to "up, down, mute, or unmute"), listOf("direction"))))
            .put(tool("get_phone_status", "Read phone battery percentage and free storage.",
                JSONObject().put("type", "object").put("properties", JSONObject())))
            .put(tool("remember_fact", "Save a user preference or fact securely on device.",
                objSchema(mapOf("key" to "Short key", "value" to "Fact value"), listOf("key", "value"))))
            .put(tool("recall_fact", "Look up saved facts by keyword.",
                objSchema(mapOf("query" to "Keyword"), listOf("query"))))

        return JSONArray().put(JSONObject().put("functionDeclarations", decls))
    }

    private fun tool(name: String, desc: String, params: JSONObject): JSONObject {
        return JSONObject()
            .put("name", name)
            .put("description", desc)
            .put("parameters", params)
    }

    private fun objSchema(props: Map<String, String>, req: List<String>): JSONObject {
        val pObj = JSONObject()
        for ((k, d) in props) {
            pObj.put(k, JSONObject().put("type", "string").put("description", d))
        }
        val rArr = JSONArray()
        req.forEach { rArr.put(it) }
        return JSONObject().put("type", "object").put("properties", pObj).put("required", rArr)
    }

    companion object {
        private const val MAX_STEPS = 5
    }
}
