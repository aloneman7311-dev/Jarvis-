package com.jarvis.app

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.telephony.SmsManager
import java.text.SimpleDateFormat
import java.util.*

class CommandHandler(private val ctx: Context) {
    private val main = Handler(Looper.getMainLooper())
    private val acc get() = JarvisAccessibility.instance
    private val NEED_ACC = "Accessibility service ON karo, tab ye kar paunga."

    private val deva = listOf(
        "खोलो" to "kholo", "खोल" to "khol", "कॉल" to "call", "कोल" to "call", "को" to "ko", "मैसेज" to "message",
        "भेजो" to "bhejo", "व्हाट्सएप" to "whatsapp", "व्हाट्सऐप" to "whatsapp", "अलार्म" to "alarm",
        "बजे" to "baje", "लगाओ" to "lagao", "टॉर्च" to "torch", "चालू" to "on", "बंद" to "band", "करो" to "karo"
    )

    private fun norm(s: String): String {
        var t = s.lowercase(Locale.ROOT)
        deva.forEach { t = t.replace(it.first, it.second) }
        return t.replace(Regex("\\s+"), " ").trim()
    }

    private fun strip(s: String, lead: Set<String>, trail: Set<String>): String {
        val w = s.split(" ").filter { it.isNotBlank() }.toMutableList()
        while (w.isNotEmpty() && w.first() in lead) w.removeAt(0)
        while (w.isNotEmpty() && w.last() in trail) w.removeAt(w.size - 1)
        return w.joinToString(" ")
    }

    private fun launch(i: Intent) { i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); ctx.startActivity(i) }

    private fun findNumber(name: String): String? {
        if (name.replace(" ", "").all { it.isDigit() || it == '+' } && name.length >= 5) return name.replace(" ", "")
        try {
            ctx.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?", arrayOf("%$name%"), null
            )?.use { if (it.moveToFirst()) return it.getString(0) }
        } catch (e: SecurityException) {}
        return null
    }

    fun tryHandle(raw: String): String? {
        val c = norm(raw)
        val a = acc

        // time
        if (Regex("(time|samay|kitne baje)").containsMatchIn(c) && c.contains("kya") || c == "time") {
            return "Abhi " + SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date()) + " hue hain."
        }
        // screen control
        if (Regex("^(back|peeche jao|wapas jao)").containsMatchIn(c)) return a?.also { it.global(AccessibilityService.GLOBAL_ACTION_BACK) }?.let { "Ho gaya." } ?: NEED_ACC
        if (Regex("^(home|ghar jao)").containsMatchIn(c)) return a?.also { it.global(AccessibilityService.GLOBAL_ACTION_HOME) }?.let { "Ho gaya." } ?: NEED_ACC
        if (c.contains("recent")) return a?.also { it.global(AccessibilityService.GLOBAL_ACTION_RECENTS) }?.let { "Ho gaya." } ?: NEED_ACC
        if (c.contains("notification")) return a?.also { it.global(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS) }?.let { "Ho gaya." } ?: NEED_ACC
        if (c.contains("screenshot")) return a?.also { it.global(AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT) }?.let { "Screenshot le liya." } ?: NEED_ACC
        if (c.contains("scroll") || c.contains("neeche") || c.contains("upar")) {
            if (a == null) return NEED_ACC
            a.scroll(!(c.contains("upar") || c.contains("up")))
            return "Ho gaya."
        }
        // torch
        if (c.contains("torch") || c.contains("flashlight")) {
            val on = !(c.contains("off") || c.contains("band"))
            return try {
                val cm = ctx.getSystemService(Context.CAMERA_SERVICE) as CameraManager
                cm.setTorchMode(cm.cameraIdList[0], on); if (on) "Torch on." else "Torch off."
            } catch (e: Exception) { "Torch nahi chal paayi." }
        }
        // volume
        if (c.contains("volume")) {
            val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val up = c.contains("badha") || c.contains("up") || c.contains("zyada")
            repeat(3) { am.adjustStreamVolume(AudioManager.STREAM_MUSIC, if (up) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER, 0) }
            return if (up) "Volume badha diya." else "Volume kam kar diya."
        }
        // alarm
        if (c.contains("alarm")) {
            val m = Regex("(\\d{1,2})(?:[:.](\\d{2}))?").find(c) ?: return "Kitne baje ka alarm lagau?"
            var h = m.groupValues[1].toInt(); val min = m.groupValues[2].ifEmpty { "0" }.toInt()
            if ((c.contains("shaam") || c.contains("raat") || c.contains("pm") || c.contains("dopahar")) && h < 12) h += 12
            launch(Intent(AlarmClock.ACTION_SET_ALARM).putExtra(AlarmClock.EXTRA_HOUR, h)
                .putExtra(AlarmClock.EXTRA_MINUTES, min).putExtra(AlarmClock.EXTRA_SKIP_UI, true))
            return "$h baje ${if (min > 0) "$min minute" else ""} ka alarm laga diya."
        }
        // message / whatsapp / sms to contact
        if (c.contains(" ko ") && Regex("(whatsapp|message|sms|msg)").containsMatchIn(c)) {
            val i = c.indexOf(" ko ")
            val name = strip(c.substring(0, i), setOf("whatsapp", "message", "sms", "msg"), setOf())
            val msg = strip(c.substring(i + 4),
                setOf("whatsapp", "sms", "msg", "message", "pe", "par", "me", "mein", "ki", "ke", "ye", "ek"),
                setOf("bhejo", "bhej", "do", "send", "kar", "karo", "likho", "bolo", "type", "message", "dena", "de"))
            val num = findNumber(name) ?: return "$name naam ka contact nahi mila."
            if (msg.isBlank()) return "Kya message bhejna hai?"
            if (c.contains("sms") || !c.contains("whatsapp")) {
                return try {
                    val sm = if (android.os.Build.VERSION.SDK_INT >= 31) ctx.getSystemService(SmsManager::class.java) else @Suppress("DEPRECATION") SmsManager.getDefault()
                    sm.sendMultipartTextMessage(num, null, sm.divideMessage(msg), null, null)
                    "$name ko SMS bhej diya."
                } catch (e: Exception) { "SMS nahi gaya, permission check karo." }
            }
            var n = num.filter { it.isDigit() }
            if (n.length == 10) n = "91$n"
            launch(Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$n?text=${Uri.encode(msg)}")).setPackage("com.whatsapp"))
            if (a == null) return "WhatsApp khol diya, par send dabane ke liye accessibility ON karo."
            main.postDelayed({ acc?.clickSend() }, 4000)
            return "$name ko WhatsApp message bhej raha hu."
        }
        // call
        if (Regex("\\bcall\\b|\\bdial\\b|phone (karo|lagao)").containsMatchIn(c)) {
            val name = strip(c, setOf("call", "dial", "phone"), setOf()).split(" ")
                .filter { it !in setOf("call", "karo", "kar", "do", "ko", "dial", "phone", "lagao", "milao", "please") }.joinToString(" ")
            val num = findNumber(name) ?: return "$name naam ka contact nahi mila."
            launch(Intent(Intent.ACTION_CALL, Uri.parse("tel:$num")))
            return "$name ko call laga raha hu."
        }
        // type text in current app
        Regex("^(?:type|likho|type karo)\\s+(.+)$").find(c)?.let { m ->
            val t = strip(m.groupValues[1], setOf(), setOf("kar", "do", "karo"))
            return if (a?.typeText(t) == true) "Likh diya." else if (a == null) NEED_ACC else "Koi text box select nahi hai."
        }
        Regex("^(.+?)\\s+(?:type kar do|type karo|likh do)$").find(c)?.let { m ->
            return if (a?.typeText(m.groupValues[1]) == true) "Likh diya." else if (a == null) NEED_ACC else "Koi text box select nahi hai."
        }
        // click on screen text
        val click = Regex("^(?:tap|click|dabao|press)\\s+(.+)$").find(c)?.groupValues?.get(1)
            ?: Regex("^(.+?)\\s+(?:par|pe|ko)\\s+(?:click|tap|dabao)").find(c)?.groupValues?.get(1)
        if (click != null) {
            val t = strip(click, setOf(), setOf("karo", "kar", "do"))
            if (a == null) return NEED_ACC
            return if (a.clickByText(t)) "$t dabaya." else "Screen par $t nahi dikha."
        }
        // music / youtube
        Regex("^(?:play|chalao|bajao)\\s+(.+)$|^(.+?)\\s+(?:chalao|bajao|play karo)$").find(c)?.let { m ->
            val q = (m.groupValues[1].ifEmpty { m.groupValues[2] })
            launch(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=${Uri.encode(q)}")))
            return "$q YouTube par dhoondh raha hu."
        }
        // web search
        Regex("^(?:search|google)\\s+(.+)$|^(.+?)\\s+(?:search karo|google karo)$").find(c)?.let { m ->
            val q = (m.groupValues[1].ifEmpty { m.groupValues[2] })
            launch(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=${Uri.encode(q)}")))
            return "$q search kar raha hu."
        }
        // open app
        if (Regex("\\b(kholo|khol|open|launch|chalu|start)\\b").containsMatchIn(c)) {
            val name = c.split(" ").filter { it !in setOf("kholo", "khol", "do", "open", "launch", "chalu", "start", "karo", "kar", "app", "ko", "please") }.joinToString(" ")
            val pm = ctx.packageManager
            val apps = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            val hit = apps.firstOrNull { it.loadLabel(pm).toString().lowercase() == name }
                ?: apps.firstOrNull { it.loadLabel(pm).toString().lowercase().contains(name) && name.isNotBlank() }
            if (hit != null) {
                pm.getLaunchIntentForPackage(hit.activityInfo.packageName)?.let { launch(it) }
                return "${hit.loadLabel(pm)} khol diya."
            }
            return "$name naam ka app nahi mila."
        }
        return null
    }
}
