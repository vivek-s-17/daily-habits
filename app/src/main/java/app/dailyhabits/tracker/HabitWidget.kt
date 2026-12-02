package app.dailyhabits.tracker

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.View
import android.widget.RemoteViews
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Home-screen widget: shows today's habits; tapping a row checks it in (or undoes it)
 * without opening the app. Tapping the header opens the app.
 */
class HabitWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        val views = build(context)
        for (id in appWidgetIds) manager.updateAppWidget(id, views)
        scheduleMidnight(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_TOGGLE -> {
                val id = intent.getStringExtra(EXTRA_ID) ?: return
                Store.toggle(context, id, LocalDate.now().toString()) // also refreshes the widget
            }
            ACTION_MIDNIGHT -> refresh(context)
            else -> super.onReceive(context, intent)
        }
    }

    companion object {
        private const val ACTION_TOGGLE = "app.dailyhabits.tracker.TOGGLE"
        private const val ACTION_MIDNIGHT = "app.dailyhabits.tracker.MIDNIGHT"
        private const val EXTRA_ID = "habit_id"
        private const val MAX_ROWS = 5

        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, HabitWidget::class.java))
            if (ids.isEmpty()) return
            val views = build(context)
            for (id in ids) manager.updateAppWidget(id, views)
            scheduleMidnight(context)
        }

        private val DOTS = intArrayOf(R.id.d0, R.id.d1, R.id.d2, R.id.d3, R.id.d4, R.id.d5, R.id.d6)

        private fun build(context: Context): RemoteViews {
            val habits = Store.load(context)
            val today = LocalDate.now()
            val tk = today.toString()
            val done = habits.count { tk in it.done }

            val rv = RemoteViews(context.packageName, R.layout.widget)
            rv.setTextViewText(R.id.w_date, today.format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault())))
            rv.setTextViewText(R.id.w_progress, if (habits.isEmpty()) "" else "$done of ${habits.size} done")
            rv.setProgressBar(R.id.w_bar, 100, if (habits.isEmpty()) 0 else done * 100 / habits.size, false)
            rv.setViewVisibility(R.id.w_empty, if (habits.isEmpty()) View.VISIBLE else View.GONE)
            rv.removeAllViews(R.id.w_rows)

            for (h in habits.take(MAX_ROWS)) {
                val on = tk in h.done
                val row = RemoteViews(context.packageName, R.layout.widget_row)
                row.setTextViewText(R.id.r_name, h.name)
                val s = Store.streak(h, today)
                row.setTextViewText(R.id.r_sub, if (s > 0) "$s-day streak" else "Tap to check in")
                row.setImageViewResource(R.id.r_circle, if (on) R.drawable.w_circle_on else R.drawable.w_circle_off)
                row.setInt(R.id.r_circle, "setColorFilter", h.color)
                row.setViewVisibility(R.id.r_check, if (on) View.VISIBLE else View.INVISIBLE)
                for (i in 0 until 7) {
                    val day = today.minusDays((6 - i).toLong()).toString()
                    row.setInt(DOTS[i], "setColorFilter", h.color)
                    row.setInt(DOTS[i], "setImageAlpha", if (day in h.done) 255 else 55)
                }
                row.setContentDescription(R.id.r_root, (if (on) "Undo " else "Check in ") + h.name)
                row.setOnClickPendingIntent(R.id.r_root, togglePending(context, h.id))
                rv.addView(R.id.w_rows, row)
            }

            val extra = habits.size - MAX_ROWS
            rv.setTextViewText(R.id.w_more, if (extra > 0) "+$extra more in the app" else "")

            val open = PendingIntent.getActivity(
                context, 0,
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val add = PendingIntent.getActivity(
                context, 2,
                Intent(context, MainActivity::class.java)
                    .setAction(MainActivity.ACTION_NEW_HABIT)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            rv.setOnClickPendingIntent(R.id.w_header, open)
            rv.setOnClickPendingIntent(R.id.w_empty, open)
            rv.setOnClickPendingIntent(R.id.w_more, open)
            rv.setOnClickPendingIntent(R.id.w_add, add)
            return rv
        }

        private fun togglePending(context: Context, id: String): PendingIntent {
            val intent = Intent(context, HabitWidget::class.java)
                .setAction(ACTION_TOGGLE)
                .setData(Uri.parse("dailyhabits://toggle/$id"))
                .putExtra(EXTRA_ID, id)
            return PendingIntent.getBroadcast(
                context, id.hashCode(), intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        /** Redraw just after midnight so the widget rolls over to the new day. */
        private fun scheduleMidnight(context: Context) {
            val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val intent = Intent(context, HabitWidget::class.java).setAction(ACTION_MIDNIGHT)
            val pi = PendingIntent.getBroadcast(
                context, 1, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val next = LocalDate.now().plusDays(1).atStartOfDay(ZoneId.systemDefault())
                .toInstant().toEpochMilli() + 60_000
            am.set(AlarmManager.RTC, next, pi)
        }
    }
}
