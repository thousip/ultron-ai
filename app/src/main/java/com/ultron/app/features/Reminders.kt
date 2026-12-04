package com.ultron.app.features

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.ultron.app.MainActivity
import com.ultron.app.diag.DiagLog

/**
 * Schedules reminder notifications with Android's AlarmManager (Feature 05).
 * Honest limitation: without the special "exact alarms" permission Android may deliver them a few minutes late
 * in battery-saving mode. For exact times use an alarm ("set an alarm for 6 am").
 */
object Reminders {
    private const val CH = "reminders"
    const val EXTRA_ID = "reminder_id"
    const val EXTRA_TEXT = "reminder_text"

    private fun pi(ctx: Context, id: Long, text: String, flags: Int): PendingIntent? = PendingIntent.getBroadcast(
        ctx, (id % Int.MAX_VALUE).toInt(),
        Intent(ctx, ReminderReceiver::class.java).putExtra(EXTRA_ID, id).putExtra(EXTRA_TEXT, text), flags or PendingIntent.FLAG_IMMUTABLE,
    )

    /** Returns true only if Android now holds the scheduled alarm (checked). */
    fun schedule(ctx: Context, r: SecretaryRules.Reminder): Boolean {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return false
        val p = pi(ctx, r.id, r.text, PendingIntent.FLAG_UPDATE_CURRENT) ?: return false
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, r.at, p)
        return pi(ctx, r.id, r.text, PendingIntent.FLAG_NO_CREATE) != null
    }

    /** After a reboot Android forgets alarms: schedule every future reminder again. */
    fun rescheduleAll(ctx: Context) {
        val now = System.currentTimeMillis()
        val list = SecretaryStore(ctx).reminders().filter { !it.done && it.at > now }
        val ok = list.count { schedule(ctx, it) }
        DiagLog.add(DiagLog.Cat.SYSTEM, "Reminders rescheduled: $ok of ${list.size}")
    }

    /** Feature 20: an agent's report when it CHANGED (quiet channel, no sound). */
    fun notifyAgent(ctx: Context, agentId: Int, title: String, text: String) {
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel("agents", "Agents", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(ctx, 8, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE)
        nm.notify(5000 + agentId % 1000, Notification.Builder(ctx, "agents").setSmallIcon(android.R.drawable.ic_menu_info_details)
            .setContentTitle("ULTRON · $title").setContentText(text).setStyle(Notification.BigTextStyle().bigText(text))
            .setAutoCancel(true).setContentIntent(open).build())
    }

    fun notify(ctx: Context, id: Long, text: String) {
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel(CH, "Reminders", NotificationManager.IMPORTANCE_HIGH))
        val open = PendingIntent.getActivity(ctx, 7, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE)
        nm.notify((id % 100000).toInt() + 1000, Notification.Builder(ctx, CH).setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle("ULTRON reminder").setContentText(text).setStyle(Notification.BigTextStyle().bigText(text))
            .setAutoCancel(true).setContentIntent(open).build())
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) {
        val id = i.getLongExtra(Reminders.EXTRA_ID, 0)
        val text = i.getStringExtra(Reminders.EXTRA_TEXT) ?: return
        Reminders.notify(ctx, id, text)
        SecretaryStore(ctx).markDone(id)
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) {
        if (i.action == Intent.ACTION_BOOT_COMPLETED || i.action == Intent.ACTION_MY_PACKAGE_REPLACED) Reminders.rescheduleAll(ctx)
    }
}
