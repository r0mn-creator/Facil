package facil.app

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import java.time.LocalDateTime
import java.time.ZoneId

object Reminders {
    private const val AGAIN_MINUTES = 10L
    private const val TRIES = 3

    /** Sets every alarm afresh. Safe to call at any time. */
    fun schedule(c: Context) {
        for (m in Store(c).meds) m.next()?.let { set(c, m.id, it, 0) } ?: cancel(c, m.id)
    }

    /** It rang and was put off or ignored: try again shortly, a few times. */
    fun again(c: Context, id: Int, tries: Int) {
        if (tries < TRIES) set(c, id, LocalDateTime.now().plusMinutes(AGAIN_MINUTES), tries + 1)
        else Store(c).meds.find { it.id == id }?.next()?.let { set(c, id, it, 0) }
    }

    fun cancel(c: Context, id: Int) = c.getSystemService(AlarmManager::class.java).cancel(pending(c, id, 0))

    private fun set(c: Context, id: Int, at: LocalDateTime, tries: Int) {
        val ms = at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val show = PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val am = c.getSystemService(AlarmManager::class.java)
        runCatching { am.setAlarmClock(AlarmManager.AlarmClockInfo(ms, show), pending(c, id, tries)) }
            .onFailure { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, ms, pending(c, id, tries)) }
    }

    private fun pending(c: Context, id: Int, tries: Int) = PendingIntent.getBroadcast(c, id,
        Intent(c, ReminderReceiver::class.java).putExtra("id", id).putExtra("tries", tries),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val m = Store(c).meds.find { it.id == i.getIntExtra("id", 0) } ?: return
        if (m.taken()) return Reminders.schedule(c)
        Alerts.med(c, m)
        Reminders.again(c, m.id, i.getIntExtra("tries", 0))
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) = Reminders.schedule(c)
}
