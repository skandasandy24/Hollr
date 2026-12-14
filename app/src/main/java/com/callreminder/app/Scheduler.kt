package com.callreminder.app

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

object Scheduler {
    private const val SLOT_SNOOZE = 9

    private fun alarmIntent(c: Context, id: Long, attempt: Int, slot: Int, primary: Boolean): PendingIntent {
        val i = Intent(c, AlarmReceiver::class.java)
            .putExtra("id", id).putExtra("attempt", attempt).putExtra("primary", primary)
        val code = (id % 1_000_000).toInt() * 10 + slot
        return PendingIntent.getBroadcast(
            c, code, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun canExact(c: Context): Boolean =
        c.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

    fun at(c: Context, id: Long, attempt: Int, slot: Int, whenMs: Long, primary: Boolean) {
        val am = c.getSystemService(AlarmManager::class.java)
        val pi = alarmIntent(c, id, attempt, slot, primary)
        if (canExact(c)) {
            val show = PendingIntent.getActivity(
                c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
            )
            am.setAlarmClock(AlarmManager.AlarmClockInfo(whenMs, show), pi)
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, whenMs, pi)
        }
    }

    /** Schedule the next regular ring of [r], replacing any pending one. */
    fun schedule(c: Context, r: Reminder) {
        cancel(c, r.id)
        if (!r.enabled) return
        val next = r.nextAt() ?: return
        at(c, r.id, 0, 0, next, primary = true)
    }

    fun retry(c: Context, id: Long, attempt: Int, whenMs: Long) =
        at(c, id, attempt, attempt.coerceIn(1, 8), whenMs, primary = false)

    fun snooze(c: Context, id: Long, minutes: Int) =
        at(c, id, 0, SLOT_SNOOZE, System.currentTimeMillis() + minutes * 60_000L, primary = false)

    fun testIn(c: Context, seconds: Int) =
        at(c, ReminderStore.TEST_ID, 0, 0, System.currentTimeMillis() + seconds * 1000L, primary = false)

    fun cancel(c: Context, id: Long) {
        val am = c.getSystemService(AlarmManager::class.java)
        for (slot in 0..9) am.cancel(alarmIntent(c, id, 0, slot, false))
    }

    /**
     * Sets every reminder's next regular ring again (after a restart, update, restore, or app open).
     * Only the main alarm is touched, so a pending retry or snooze is kept.
     */
    fun rescheduleAll(c: Context) = ReminderStore.all(c).forEach { r ->
        val next = r.nextAt().takeIf { r.enabled }
        if (next != null) at(c, r.id, 0, 0, next, primary = true)
        else c.getSystemService(AlarmManager::class.java).cancel(alarmIntent(c, r.id, 0, 0, false))
    }
}

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val id = i.getLongExtra("id", -1)
        val attempt = i.getIntExtra("attempt", 0)
        val primary = i.getBooleanExtra("primary", false)
        val r = ReminderStore.get(c, id) ?: return
        if (primary && id != ReminderStore.TEST_ID) {
            if (r.repeat == Repeat.NONE) ReminderStore.save(c, r.copy(enabled = false))
            else Scheduler.schedule(c, r)
        }
        RingService.ring(c, id, attempt)
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        Scheduler.rescheduleAll(c)
        if (i.action == Intent.ACTION_LOCKED_BOOT_COMPLETED) return
        Updater.schedule(c)
        if (i.action == Intent.ACTION_MY_PACKAGE_REPLACED) Updater.notifyUpdated(c)
    }
}
