package com.ultron.app

import android.content.SharedPreferences
import android.util.Log
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

data class Plan(val say: String, val actions: JSONArray)

/**
 * Free brain with automatic fallback: NVIDIA Nemotron -> OpenRouter ":free" model -> local Ollama (Termux).
 * All three speak the OpenAI-compatible chat API, so one client handles them.
 * Model ids on free tiers change often: edit them in the app if one stops working.
 */
object Brain {
    const val DEF_NV = "nvidia/nvidia-nemotron-nano-9b-v2"
    const val DEF_OR = "meta-llama/llama-3.3-70b-instruct:free"
    const val DEF_LOCAL = "qwen3.5:2b"

    private val http = OkHttpClient.Builder().callTimeout(25, TimeUnit.SECONDS).build()

    private const val SYSTEM = """You are ULTRON, a fast, dry-witted voice assistant living on the user's Android phone.
Reply with ONLY one JSON object, no markdown, no thinking text: {"say":"short spoken reply (max 2 sentences)","actions":[ ... ]}
Use [] for actions when the user just wants conversation or info. Chain several actions in order when needed.
Action types:
{"type":"open_app","name":"Spotify"}
{"type":"call","to":"Mom or +15551234567"}
{"type":"sms","to":"name or number","body":"text"}
{"type":"flashlight","on":true}
{"type":"volume","level":"up|down|mute|0-100"}
{"type":"brightness","level":0-100}
{"type":"alarm","hour":7,"minute":30,"label":"Wake up"}
{"type":"timer","seconds":300}
{"type":"navigate","query":"nearest gas station"}
{"type":"web_search","query":"..."}
{"type":"play_music","query":"song or artist"}
{"type":"media","key":"play_pause|next|previous"}
{"type":"camera"}
{"type":"settings","page":"wifi|bluetooth|display|sound|battery|location|apps|main"}
{"type":"global","action":"back|home|recents|notifications|quick_settings|screenshot|lock"}
{"type":"tap_text","text":"visible label on screen to tap"}
{"type":"type_text","text":"text to type into focused field"}
{"type":"scroll","direction":"down|up"}
{"type":"wait","ms":1500}  (use between opening an app and tapping in it)
Never invent action types. If you cannot do something, say so in "say"."""

    private data class Provider(val url: String, val key: String, val model: String)

    private fun providers(p: SharedPreferences): List<Provider> = buildList {
        val nv = p.getString("nv_key", "").orEmpty().trim()
        if (nv.isNotEmpty()) add(Provider("https://integrate.api.nvidia.com/v1/chat/completions", nv,
            p.getString("nv_model", "").orEmpty().ifBlank { DEF_NV }))
        val or = p.getString("or_key", "").orEmpty().trim()
        if (or.isNotEmpty()) add(Provider("https://openrouter.ai/api/v1/chat/completions", or,
            p.getString("or_model", "").orEmpty().ifBlank { DEF_OR }))
        val local = p.getString("local_url", "").orEmpty().trim()
        if (local.isNotEmpty()) add(Provider(local.trimEnd('/') + "/chat/completions", "ollama",
            p.getString("local_model", "").orEmpty().ifBlank { DEF_LOCAL }))
    }

    fun think(p: SharedPreferences, user: String, history: List<Pair<String, String>>): Plan {
        val list = providers(p)
        if (list.isEmpty()) return Plan("Add a free API key in the app first.", JSONArray())
        for (pr in list) {
            try { return call(pr, user, history) }
            catch (e: Exception) { Log.w("ULTRON", "provider failed: ${pr.url}", e) }
        }
        return Plan("All my brains are offline right now.", JSONArray())
    }

    private fun call(pr: Provider, user: String, history: List<Pair<String, String>>): Plan {
        val msgs = JSONArray().put(JSONObject().put("role", "system").put("content", SYSTEM))
        history.takeLast(6).forEach { (u, a) ->
            msgs.put(JSONObject().put("role", "user").put("content", u))
            msgs.put(JSONObject().put("role", "assistant").put("content", a))
        }
        msgs.put(JSONObject().put("role", "user").put("content", user))
        val body = JSONObject().put("model", pr.model).put("messages", msgs)
            .put("max_tokens", 500).put("temperature", 0.3)
        val req = Request.Builder().url(pr.url).header("Authorization", "Bearer ${pr.key}")
            .post(body.toString().toRequestBody("application/json".toMediaType())).build()
        http.newCall(req).execute().use { r ->
            val txt = r.body?.string().orEmpty()
            if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
            var out = JSONObject(txt).getJSONArray("choices").getJSONObject(0)
                .getJSONObject("message").getString("content")
            out = out.replace(Regex("(?s)<think>.*?</think>"), "").trim()
            val s = out.indexOf('{'); val e = out.lastIndexOf('}')
            if (s < 0 || e <= s) return Plan(out, JSONArray())          // plain chat answer
            return try {
                val j = JSONObject(out.substring(s, e + 1))
                Plan(j.optString("say"), j.optJSONArray("actions") ?: JSONArray())
            } catch (_: Exception) { Plan(out, JSONArray()) }
        }
    }
}
