package app.dailyhabits.tracker

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.net.Uri
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/**
 * Daily reminders per habit and an optional evening summary.
 * Uses inexact window alarms, which need no special permission.
 */
object Reminders {
    const val CHANNEL = "reminders"
    const val ACTION_FIRE = "app.dailyhabits.tracker.REMIND"
    const val ACTION_SUMMARY = "app.dailyhabits.tracker.SUMMARY"
    const val ACTION_DONE = "app.dailyhabits.tracker.NOTIF_DONE"
    const val EXTRA_ID = "habit_id"
    private const val SUMMARY_ID = 424242
    private const val WINDOW_MS = 5 * 60 * 1000L

    fun parse(hhmm: String): LocalTime? = runCatching { LocalTime.parse(hhmm) }.getOrNull()

    fun label(hhmm: String): String = parse(hhmm)?.toString() ?: "Off"

    private fun next(time: LocalTime): Long {
        var at = LocalDate.now().atTime(time)
        if (!at.isAfter(LocalDateTime.now())) at = at.plusDays(1)
        return at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    }

    private fun firePending(ctx: Context, id: String): PendingIntent {
        val i = Intent(ctx, ReminderReceiver::class.java)
            .setAction(ACTION_FIRE)
            .setData(Uri.parse("dailyhabits://remind/$id"))
            .putExtra(EXTRA_ID, id)
        return PendingIntent.getBroadcast(
            ctx, id.hashCode(), i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun summaryPending(ctx: Context): PendingIntent {
        val i = Intent(ctx, ReminderReceiver::class.java)
            .setAction(ACTION_SUMMARY)
            .setData(Uri.parse("dailyhabits://summary"))
        return PendingIntent.getBroadcast(
            ctx, SUMMARY_ID, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun scheduleAll(ctx: Context) {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        for (h in Store.load(ctx)) {
            val pi = firePending(ctx, h.id)
            am.cancel(pi)
            val t = parse(h.reminder)
            if (!h.archived && t != null) am.setWindow(AlarmManager.RTC_WAKEUP, next(t), WINDOW_MS, pi)
        }
        val spi = summaryPending(ctx)
        am.cancel(spi)
        val st = parse(Settings.summaryTime(ctx))
        if (Settings.summaryOn(ctx) && st != null) am.setWindow(AlarmManager.RTC_WAKEUP, next(st), WINDOW_MS, spi)
    }

    fun ensureChannel(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null) {
            val ch = NotificationChannel(CHANNEL, "Habit reminders", NotificationManager.IMPORTANCE_DEFAULT)
            ch.description = "Reminders to check in on your habits"
            nm.createNotificationChannel(ch)
        }
    }

    private fun openApp(ctx: Context): PendingIntent = PendingIntent.getActivity(
        ctx, 0,
        Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    fun notifyHabit(ctx: Context, h: Habit) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (!nm.areNotificationsEnabled()) return
        ensureChannel(ctx)
        val today = LocalDate.now().toString()
        val doneIntent = Intent(ctx, ReminderReceiver::class.java)
            .setAction(ACTION_DONE)
            .setData(Uri.parse("dailyhabits://done/${h.id}"))
            .putExtra(EXTRA_ID, h.id)
        val donePi = PendingIntent.getBroadcast(
            ctx, h.id.hashCode() + 1, doneIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val text = if (h.isCount) {
            "${h.count(today)} of ${h.target} ${h.unit}".trim() + " so far today"
        } else "Time to check in"
        val action = Notification.Action.Builder(
            Icon.createWithResource(ctx, R.drawable.ic_notify),
            if (h.isCount) "+1" else "Done",
            donePi
        ).build()
        val n = Notification.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_notify)
            .setColor(h.color)
            .setContentTitle(h.title())
            .setContentText(text)
            .setContentIntent(openApp(ctx))
            .setAutoCancel(true)
            .addAction(action)
            .build()
        nm.notify(h.id.hashCode(), n)
    }

    fun cancelHabit(ctx: Context, id: String) {
        ctx.getSystemService(NotificationManager::class.java).cancel(id.hashCode())
    }

    fun notifySummary(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (!nm.areNotificationsEnabled()) return
        val today = LocalDate.now()
        val tk = today.toString()
        val left = Store.active(Store.load(ctx)).filter { Logic.dueToday(it, today) && !it.isDone(tk) && !it.isSkipped(tk) }
        if (left.isEmpty()) return
        ensureChannel(ctx)
        val title = if (left.size == 1) "1 habit left today" else "${left.size} habits left today"
        val text = left.joinToString(", ") { it.title() }
        val n = Notification.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_notify)
            .setColor(0xFF0F8B80.toInt())
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setContentIntent(openApp(ctx))
            .setAutoCancel(true)
            .build()
        nm.notify(SUMMARY_ID, n)
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val today = LocalDate.now()
        val tk = today.toString()
        when (intent.action) {
            Reminders.ACTION_FIRE -> {
                val id = intent.getStringExtra(Reminders.EXTRA_ID)
                val h = Store.load(context).firstOrNull { it.id == id }
                if (h != null && !h.archived && Logic.dueToday(h, today) && !h.isDone(tk) && !h.isSkipped(tk)) {
                    Reminders.notifyHabit(context, h)
                }
                Reminders.scheduleAll(context)
            }
            Reminders.ACTION_SUMMARY -> {
                Reminders.notifySummary(context)
                Reminders.scheduleAll(context)
            }
            Reminders.ACTION_DONE -> {
                val id = intent.getStringExtra(Reminders.EXTRA_ID) ?: return
                val h = Store.checkIn(context, id, tk) ?: return
                if (h.isDone(tk)) Reminders.cancelHabit(context, id) else Reminders.notifyHabit(context, h)
            }
            else -> {
                // Boot, app update, time or time-zone change: alarms are cleared, set them again
                Reminders.scheduleAll(context)
                Widgets.refreshAll(context)
            }
        }
    }
}
