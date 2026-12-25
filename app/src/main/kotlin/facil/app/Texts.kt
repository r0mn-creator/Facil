package facil.app

import android.Manifest.permission.READ_SMS
import android.Manifest.permission.SEND_SMS
import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.provider.Telephony
import android.telephony.SmsManager
import androidx.core.content.ContextCompat

data class Text(val key: String, val address: String, val body: String, val date: Long, val mine: Boolean, val fresh: Boolean)

class Texts(private val context: Context, private val store: Store) {

    /** Oldest first. */
    fun load(): List<Text> {
        if (!context.may(READ_SMS)) return emptyList()
        val out = ArrayList<Text>()
        context.contentResolver.query(Telephony.Sms.CONTENT_URI,
            arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE, Telephony.Sms.TYPE, Telephony.Sms.READ),
            "${Telephony.Sms.TYPE} != ${Telephony.Sms.MESSAGE_TYPE_DRAFT}", null, "${Telephony.Sms.DATE} DESC")?.use { c ->
            while (c.moveToNext() && out.size < NEWEST) {
                val address = c.getString(0) ?: continue
                val mine = c.getInt(3) != Telephony.Sms.MESSAGE_TYPE_INBOX
                val key = tail(address)
                out += Text(key, address, c.getString(1) ?: "", c.getLong(2), mine,
                    !mine && c.getInt(4) == 0 && c.getLong(2) > store.readUpTo(key))
            }
        }
        return out.asReversed()
    }

    /** [done] hears whether it really went out. */
    fun send(number: String, text: String, done: (Boolean) -> Unit) {
        if (!context.may(SEND_SMS)) return done(false)
        runCatching {
            @Suppress("DEPRECATION")
            val sms = if (android.os.Build.VERSION.SDK_INT >= 31) context.getSystemService(SmsManager::class.java) else SmsManager.getDefault()
            val parts = sms.divideMessage(text)
            val action = "facil.sent.${System.nanoTime()}"
            var left = parts.size
            var ok = true
            ContextCompat.registerReceiver(context, object : BroadcastReceiver() {
                override fun onReceive(c: Context, i: Intent) {
                    ok = ok && resultCode == Activity.RESULT_OK
                    if (--left == 0) { context.unregisterReceiver(this); done(ok) }
                }
            }, IntentFilter(action), ContextCompat.RECEIVER_NOT_EXPORTED)
            val sent = parts.indices.map {
                PendingIntent.getBroadcast(context, it, Intent(action).setPackage(context.packageName), PendingIntent.FLAG_IMMUTABLE)
            }
            sms.sendMultipartTextMessage(number, null, parts, ArrayList(sent), null)
        }.onFailure { done(false) }
    }

    private companion object { const val NEWEST = 600 }
}

/** A text arrived. If Fácil is on screen it says so; otherwise it wakes the phone for people she knows. */
class TextReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val parts = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return
        val from = parts.firstOrNull()?.originatingAddress ?: return
        val store = Store(context)
        if (!store.ready) return
        val who = Book(context, store).load().find { tail(it.number) == tail(from) }
        Alerts.text(context, tail(from), who?.name ?: from, known = who != null)
    }
}
