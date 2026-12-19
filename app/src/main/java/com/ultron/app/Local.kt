package com.ultron.app

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/** Instant offline path (~0 ms, no model call), like OpenUltron's local fast path. */
object Local {
    private fun a(type: String, vararg kv: Pair<String, Any>) =
        JSONObject().put("type", type).also { o -> kv.forEach { o.put(it.first, it.second) } }
    private fun plan(say: String, vararg acts: JSONObject) = Plan(say, JSONArray().also { arr -> acts.forEach { arr.put(it) } })

    fun match(raw: String): Plan? {
        val t = raw.lowercase().trim(' ', '.', '!', '?', ',')
        Regex("(flash ?light|torch)").find(t)?.let {
            val off = t.contains("off") || t.contains("disable")
            return plan(if (off) "Light off." else "Light on.", a("flashlight", "on" to !off))
        }
        if (Regex("what('s| is) the time|what time is it|current time").containsMatchIn(t))
            return plan("It's " + LocalTime.now().format(DateTimeFormatter.ofPattern("h:mm a")) + ".")
        if (Regex("volume up|louder|turn it up").containsMatchIn(t)) return plan("Louder.", a("volume", "level" to "up"))
        if (Regex("volume down|quieter|turn it down").containsMatchIn(t)) return plan("Quieter.", a("volume", "level" to "down"))
        if (t == "mute" || t.contains("mute the volume") || t.contains("mute the phone")) return plan("Muted.", a("volume", "level" to "mute"))
        if (Regex("^(go )?back$").matches(t)) return plan("", a("global", "action" to "back"))
        if (Regex("go home|home screen").containsMatchIn(t)) return plan("", a("global", "action" to "home"))
        if (t.contains("recent apps")) return plan("", a("global", "action" to "recents"))
        if (t.contains("notification")) return plan("", a("global", "action" to "notifications"))
        if (t.contains("screenshot") || t.contains("screen shot")) return plan("Captured.", a("global", "action" to "screenshot"))
        if (Regex("lock (the |my )?(phone|screen)").containsMatchIn(t)) return plan("Locking.", a("global", "action" to "lock"))
        if (Regex("next (song|track)|skip").containsMatchIn(t)) return plan("", a("media", "key" to "next"))
        if (Regex("previous (song|track)|last (song|track)").containsMatchIn(t)) return plan("", a("media", "key" to "previous"))
        if (Regex("^(pause|play|resume|stop)( the)?( music| song)?$").matches(t)) return plan("", a("media", "key" to "play_pause"))
        if (Regex("camera|take a (photo|picture)").containsMatchIn(t)) return plan("Camera.", a("camera"))
        Regex("(wi-?fi|bluetooth) settings").find(t)?.let {
            return plan("", a("settings", "page" to if (it.value.startsWith("blue")) "bluetooth" else "wifi"))
        }
        Regex("timer for (\\d+) (second|minute|hour)s?").find(t)?.let {
            val n = it.groupValues[1].toInt()
            val s = when (it.groupValues[2]) { "hour" -> n * 3600; "minute" -> n * 60; else -> n }
            return plan("Timer set.", a("timer", "seconds" to s))
        }
        Regex("^open (?:the )?(.+?)(?: app)?$").find(t)?.let {
            return plan("Opening ${it.groupValues[1]}.", a("open_app", "name" to it.groupValues[1]))
        }
        Regex("^call (.+)$").find(t)?.let {
            return plan("Calling ${it.groupValues[1]}.", a("call", "to" to it.groupValues[1]))
        }
        return null
    }
}

/** Strip secrets before any text leaves the phone for a cloud model. */
object Redact {
    private val rx = listOf(
        Regex("sk-[A-Za-z0-9_-]{16,}"), Regex("nvapi-[A-Za-z0-9_-]+"),
        Regex("\\b(?:\\d[ -]?){13,19}\\b"),
        Regex("(?i)(otp|code|pin|password|passcode)\\D{0,12}\\d{4,8}")
    )
    fun clean(s: String) = rx.fold(s) { acc, r -> r.replace(acc, "[redacted]") }
}
