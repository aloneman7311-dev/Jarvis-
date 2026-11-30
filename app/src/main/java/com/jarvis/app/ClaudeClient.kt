package com.jarvis.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object ClaudeClient {
    private const val SYSTEM = "Tu Jarvis hai, user ka personal voice assistant. Hinglish (Roman Hindi) me " +
        "dosti bhare andaaz me jawab de. Jawab bahut chhota rakh (1-2 line), kyunki use bolkar sunaya jayega. " +
        "Koi markdown, emoji ya list mat use kar."

    suspend fun ask(apiKey: String, history: List<Pair<String, String>>): String = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) return@withContext "Pehle app me API key daalo."
        try {
            val contents = JSONArray()
            history.forEach {
                val role = if (it.first == "assistant") "model" else "user"
                contents.put(JSONObject().put("role", role).put("parts", JSONArray().put(JSONObject().put("text", it.second))))
            }
            val body = JSONObject()
                .put("system_instruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", SYSTEM))))
                .put("contents", contents)
            val c = URL("https://generativelanguage.googleapis.com/v1beta/models/gemini-flash-latest:generateContent")
                .openConnection() as HttpURLConnection
            c.requestMethod = "POST"; c.doOutput = true; c.connectTimeout = 15000; c.readTimeout = 30000
            c.setRequestProperty("content-type", "application/json")
            c.setRequestProperty("x-goog-api-key", apiKey)
            c.outputStream.use { it.write(body.toString().toByteArray()) }
            if (c.responseCode != 200) return@withContext "API error ${c.responseCode}. Key check karo."
            val txt = c.inputStream.bufferedReader().readText()
            JSONObject(txt).getJSONArray("candidates").getJSONObject(0)
                .getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text")
        } catch (e: Exception) { "Internet ya API me dikkat hai." }
    }
}
