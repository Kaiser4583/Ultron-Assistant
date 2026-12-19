package com.ultron.app

import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Settings
import android.telephony.SmsManager
import android.util.Log
import android.view.KeyEvent
import org.json.JSONArray
import org.json.JSONObject

class Actions(private val ctx: Context) {

    /** Runs on a background thread so "wait" actions don't block the UI. */
    fun run(arr: JSONArray) {
        for (i in 0 until arr.length()) {
            try { one(arr.getJSONObject(i)) } catch (e: Exception) { Log.e("ULTRON", "action failed", e) }
        }
    }

    private fun start(i: Intent) { i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); ctx.startActivity(i) }
    private val audio get() = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private fun one(a: JSONObject) {
        when (a.getString("type")) {
            "open_app" -> openApp(a.getString("name"))
            "call" -> start(Intent(Intent.ACTION_CALL, Uri.parse("tel:" + resolveNumber(a.getString("to")))))
            "sms" -> ctx.getSystemService(SmsManager::class.java).sendTextMessage(
                resolveNumber(a.getString("to")), null, a.getString("body"), null, null)
            "flashlight" -> torch(a.optBoolean("on", true))
            "volume" -> volume(a.optString("level"))
            "brightness" -> brightness(a.optInt("level", 50))
            "alarm" -> start(Intent(AlarmClock.ACTION_SET_ALARM)
                .putExtra(AlarmClock.EXTRA_HOUR, a.getInt("hour"))
                .putExtra(AlarmClock.EXTRA_MINUTES, a.optInt("minute", 0))
                .putExtra(AlarmClock.EXTRA_MESSAGE, a.optString("label", "ULTRON"))
                .putExtra(AlarmClock.EXTRA_SKIP_UI, true))
            "timer" -> start(Intent(AlarmClock.ACTION_SET_TIMER)
                .putExtra(AlarmClock.EXTRA_LENGTH, a.getInt("seconds"))
                .putExtra(AlarmClock.EXTRA_SKIP_UI, true))
            "navigate" -> start(Intent(Intent.ACTION_VIEW,
                Uri.parse("google.navigation:q=" + Uri.encode(a.getString("query")))))
            "web_search" -> start(Intent(Intent.ACTION_VIEW,
                Uri.parse("https://www.google.com/search?q=" + Uri.encode(a.getString("query")))))
            "play_music" -> start(Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH)
                .putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*")
                .putExtra(SearchManager.QUERY, a.getString("query")))
            "media" -> media(a.getString("key"))
            "camera" -> start(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))
            "settings" -> start(Intent(when (a.optString("page")) {
                "wifi" -> Settings.ACTION_WIFI_SETTINGS
                "bluetooth" -> Settings.ACTION_BLUETOOTH_SETTINGS
                "display" -> Settings.ACTION_DISPLAY_SETTINGS
                "sound" -> Settings.ACTION_SOUND_SETTINGS
                "battery" -> Intent.ACTION_POWER_USAGE_SUMMARY
                "location" -> Settings.ACTION_LOCATION_SOURCE_SETTINGS
                "apps" -> Settings.ACTION_APPLICATION_SETTINGS
                else -> Settings.ACTION_SETTINGS
            }))
            "global" -> UltronAccessibility.instance?.global(a.getString("action"))
            "tap_text" -> UltronAccessibility.instance?.tapText(a.getString("text"))
            "type_text" -> UltronAccessibility.instance?.typeText(a.getString("text"))
            "scroll" -> UltronAccessibility.instance?.scroll(a.optString("direction") != "up")
            "wait" -> Thread.sleep(a.optLong("ms", 1000).coerceIn(0, 5000))
        }
    }

    private fun openApp(name: String) {
        val pm = ctx.packageManager
        val main = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val hit = pm.queryIntentActivities(main, 0)
            .firstOrNull { it.loadLabel(pm).toString().contains(name, ignoreCase = true) }
            ?: return
        start(pm.getLaunchIntentForPackage(hit.activityInfo.packageName) ?: return)
    }

    private fun resolveNumber(to: String): String {
        if (to.any { it.isDigit() } && to.count { it.isLetter() } == 0) return to
        ctx.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " LIKE ?",
            arrayOf("%$to%"), null
        )?.use { if (it.moveToFirst()) return it.getString(0) }
        throw IllegalArgumentException("No contact: $to")
    }

    private fun torch(on: Boolean) {
        val cm = ctx.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        cm.setTorchMode(cm.cameraIdList.first(), on)
    }

    private fun volume(level: String) {
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        when (level) {
            "up" -> audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
            "down" -> audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
            "mute" -> audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, AudioManager.FLAG_SHOW_UI)
            else -> level.toIntOrNull()?.let {
                audio.setStreamVolume(AudioManager.STREAM_MUSIC, max * it.coerceIn(0, 100) / 100, AudioManager.FLAG_SHOW_UI)
            }
        }
    }

    private fun brightness(pct: Int) {
        if (!Settings.System.canWrite(ctx)) return
        Settings.System.putInt(ctx.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, 0)
        Settings.System.putInt(ctx.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 255 * pct.coerceIn(1, 100) / 100)
    }

    private fun media(key: String) {
        val code = when (key) {
            "next" -> KeyEvent.KEYCODE_MEDIA_NEXT
            "previous" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            else -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
        }
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
    }
}
