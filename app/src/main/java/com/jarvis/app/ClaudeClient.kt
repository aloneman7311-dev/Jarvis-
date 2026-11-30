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
        if (apiKey.isBlank()) return@withContext "Pehle app me Claude API key daalo."
        try {
            val msgs = JSONArray()
            history.forEach { msgs.put(JSONObject().put("role", it.first).put("content", it.second)) }
            val body = JSONObject().put("model", "claude-haiku-5-5").put("max_tokens", 300)
                .put("system", SYSTEM).put("messages", msgs)
            val c = URL("https://api.anthropic.com/v1/messages").openConnection() as HttpURLConnection
            c.requestMethod = "POST"; c.doOutput = true; c.connectTimeout = 15000; c.readTimeout = 30000
            c.setRequestProperty("content-type", "application/json")
            c.setRequestProperty("x-api-key", apiKey)
            c.setRequestProperty("anthropic-version", "2023-06-01")
            c.outputStream.use { it.write(body.toString().toByteArray()) }
            if (c.responseCode != 200) return@withContext "API error ${c.responseCode}. Key check karo."
            val txt = c.inputStream.bufferedReader().readText()
            JSONObject(txt).getJSONArray("content").getJSONObject(0).getString("text")
        } catch (e: Exception) { "Internet ya API me dikkat hai." }
    }
}
