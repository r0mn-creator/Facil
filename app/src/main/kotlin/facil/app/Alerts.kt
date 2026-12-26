package facil.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import facil.voice.Lang

/** Ways of getting her attention when Fácil is not on screen. Each opens the matching screen by itself. */
object Alerts {
    const val CALL = 1
    const val MED = 2
    const val TEXT = 3

    /** Fácil is on screen and tells her itself, so Android's banner would only cover its words. */
    var onScreen = false

    fun open(context: Context, what: String, id: String) = Intent(context, MainActivity::class.java)
        .setAction(what).putExtra("id", id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)

    fun text(c: Context, key: String, name: String, known: Boolean) {
        val title = pick(c, "Mensaje nuevo de $name", "New message from $name")
        show(c, TEXT, "texts", pick(c, "Mensajes", "Messages"), title, open(c, "text", key), wake = known)
    }

    fun med(c: Context, m: Med) =
        show(c, MED, "meds", pick(c, "Medicinas", "Medicine"), m.name, open(c, "med", "${m.id}"), wake = true)

    fun call(c: Context, name: String) =
        show(c, CALL, "calls", pick(c, "Llamadas", "Calls"), name, open(c, "call", ""), wake = true, quiet = true)

    fun clear(c: Context, id: Int) = c.getSystemService(NotificationManager::class.java).cancel(id)

    private fun pick(c: Context, es: String, en: String) = if (Store(c).lang == Lang.EN) en else es

    private fun show(c: Context, id: Int, kind: String, channelName: String, title: String, intent: Intent, wake: Boolean, quiet: Boolean = false) {
        val nm = c.getSystemService(NotificationManager::class.java)
        val channel = if (onScreen) "$kind.here" else kind
        val level = if (onScreen) NotificationManager.IMPORTANCE_DEFAULT else NotificationManager.IMPORTANCE_HIGH
        nm.createNotificationChannel(NotificationChannel(channel, channelName, level).apply {
            // Android already rings for calls.
            if (quiet) setSound(null, null)
        })
        val go = PendingIntent.getActivity(c, id, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(c, channel).setSmallIcon(R.drawable.icon_alert).setContentTitle(title)
            .setContentIntent(go).setAutoCancel(true).setVisibility(Notification.VISIBILITY_PUBLIC)
        if (id == CALL) n.setCategory(Notification.CATEGORY_CALL).setOngoing(true) else n.setCategory(Notification.CATEGORY_REMINDER)
        if (wake) n.setFullScreenIntent(go, true)
        nm.notify(id, n.build())
    }
}
