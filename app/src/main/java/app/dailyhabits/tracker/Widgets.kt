package app.dailyhabits.tracker

import android.app.Activity
import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.RemoteViews
import android.widget.ScrollView
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Shared helpers for all home-screen widgets. */
object Widgets {
    const val ACTION_TAP = "app.dailyhabits.tracker.WIDGET_TAP"
    const val ACTION_MIDNIGHT = "app.dailyhabits.tracker.MIDNIGHT"
    const val EXTRA_ID = "habit_id"

    fun refreshAll(ctx: Context) {
        HabitWidget.refresh(ctx)
        SingleHabitWidget.refresh(ctx)
        ProgressWidget.refresh(ctx)
        scheduleMidnight(ctx)
    }

    fun ids(ctx: Context, cls: Class<*>): IntArray =
        AppWidgetManager.getInstance(ctx).getAppWidgetIds(ComponentName(ctx, cls))

    fun night(ctx: Context): Boolean =
        (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

    fun openApp(ctx: Context): PendingIntent = PendingIntent.getActivity(
        ctx, 0,
        Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    fun newHabit(ctx: Context): PendingIntent = PendingIntent.getActivity(
        ctx, 2,
        Intent(ctx, MainActivity::class.java)
            .setAction(MainActivity.ACTION_NEW_HABIT)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    /** Broadcast to a widget receiver that taps one habit for today. */
    fun tapPending(ctx: Context, cls: Class<*>, id: String): PendingIntent {
        val intent = Intent(ctx, cls)
            .setAction(ACTION_TAP)
            .setData(Uri.parse("dailyhabits://tap/${cls.simpleName}/$id"))
            .putExtra(EXTRA_ID, id)
        return PendingIntent.getBroadcast(
            ctx, (cls.simpleName + id).hashCode(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    /** Redraw just after midnight so widgets roll over to the new day. */
    private fun scheduleMidnight(ctx: Context) {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(ctx, HabitWidget::class.java).setAction(ACTION_MIDNIGHT)
        val pi = PendingIntent.getBroadcast(
            ctx, 1, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val next = LocalDate.now().plusDays(1).atStartOfDay(ZoneId.systemDefault())
            .toInstant().toEpochMilli() + 60_000
        am.set(AlarmManager.RTC, next, pi)
    }

    /**
     * Round progress picture: a filled disc when complete, otherwise a track with an arc.
     * The centre shows [center] (an icon, a number or "2/4").
     */
    fun ring(ctx: Context, sizePx: Int, fraction: Float, color: Int, center: String, complete: Boolean): Bitmap {
        val night = night(ctx)
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val sw = sizePx * 0.09f
        val rect = RectF(sw / 2, sw / 2, sizePx - sw / 2, sizePx - sw / 2)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        if (complete) {
            p.color = color
            c.drawOval(rect, p)
        } else {
            p.style = Paint.Style.STROKE
            p.strokeWidth = sw
            p.strokeCap = Paint.Cap.ROUND
            p.color = if (night) 0xFF223539.toInt() else 0xFFDCE7E8.toInt()
            c.drawArc(rect, 0f, 360f, false, p)
            if (fraction > 0f) {
                p.color = color
                c.drawArc(rect, -90f, 360f * fraction.coerceAtMost(1f), false, p)
            }
        }
        val t = Paint(Paint.ANTI_ALIAS_FLAG)
        t.textAlign = Paint.Align.CENTER
        t.typeface = Typeface.DEFAULT_BOLD
        t.color = if (complete) Color.WHITE else if (night) 0xFFE5F1EF.toInt() else 0xFF0F2421.toInt()
        t.textSize = sizePx * if (center.length > 3) 0.24f else 0.34f
        c.drawText(center, sizePx / 2f, sizePx / 2f - (t.descent() + t.ascent()) / 2, t)
        return bmp
    }
}

/** List widget: today's habits; tap a row to check in (counting habits add one). */
class HabitWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        val views = build(context)
        for (id in appWidgetIds) manager.updateAppWidget(id, views)
    }

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Widgets.ACTION_TAP -> {
                val id = intent.getStringExtra(Widgets.EXTRA_ID) ?: return
                val tk = LocalDate.now().toString()
                Store.tap(context, id, tk)
                if (Store.load(context).firstOrNull { it.id == id }?.isDone(tk) == true) Reminders.cancelHabit(context, id)
            }
            Widgets.ACTION_MIDNIGHT -> Widgets.refreshAll(context)
            else -> super.onReceive(context, intent)
        }
    }

    companion object {
        private const val MAX_ROWS = 5
        private val DOTS = intArrayOf(R.id.d0, R.id.d1, R.id.d2, R.id.d3, R.id.d4, R.id.d5, R.id.d6)

        fun refresh(context: Context) {
            val ids = Widgets.ids(context, HabitWidget::class.java)
            if (ids.isEmpty()) return
            val views = build(context)
            val manager = AppWidgetManager.getInstance(context)
            for (id in ids) manager.updateAppWidget(id, views)
        }

        private fun build(context: Context): RemoteViews {
            val today = LocalDate.now()
            val tk = today.toString()
            val active = Store.active(Store.load(context))
            val due = active.filter { Logic.dueToday(it, today) }
            val shown = due + active.filter { it !in due }
            val done = due.count { it.isDone(tk) }

            val rv = RemoteViews(context.packageName, R.layout.widget)
            rv.setTextViewText(R.id.w_date, today.format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault())))
            rv.setTextViewText(R.id.w_progress, if (due.isEmpty()) "" else "$done of ${due.size} done")
            rv.setProgressBar(R.id.w_bar, 100, if (due.isEmpty()) 0 else done * 100 / due.size, false)
            rv.setViewVisibility(R.id.w_empty, if (active.isEmpty()) View.VISIBLE else View.GONE)
            rv.removeAllViews(R.id.w_rows)

            for (h in shown.take(MAX_ROWS)) {
                val on = h.isDone(tk)
                val row = RemoteViews(context.packageName, R.layout.widget_row)
                row.setTextViewText(R.id.r_name, h.title())
                val s = Logic.streak(h, today)
                val sub = when {
                    !Logic.dueToday(h, today) -> "Rest day"
                    h.isCount -> "${h.count(tk)}/${h.target} ${h.unit}".trim() + if (s > 0) " · ${Logic.streakLabel(h, s)}" else ""
                    s > 0 -> Logic.streakLabel(h, s)
                    else -> "Tap to check in"
                }
                row.setTextViewText(R.id.r_sub, sub)
                row.setImageViewResource(R.id.r_circle, if (on) R.drawable.w_circle_on else R.drawable.w_circle_off)
                row.setInt(R.id.r_circle, "setColorFilter", h.color)
                row.setViewVisibility(R.id.r_check, if (on) View.VISIBLE else View.INVISIBLE)
                for (i in 0 until 7) {
                    val day = today.minusDays((6 - i).toLong()).toString()
                    row.setInt(DOTS[i], "setColorFilter", h.color)
                    row.setInt(DOTS[i], "setImageAlpha", if (h.isDone(day)) 255 else if (h.count(day) > 0) 140 else 55)
                }
                row.setContentDescription(R.id.r_root, (if (on) "Undo " else "Check in ") + h.name)
                row.setOnClickPendingIntent(R.id.r_root, Widgets.tapPending(context, HabitWidget::class.java, h.id))
                rv.addView(R.id.w_rows, row)
            }

            val extra = shown.size - MAX_ROWS
            rv.setTextViewText(R.id.w_more, if (extra > 0) "+$extra more in the app" else "")
            rv.setOnClickPendingIntent(R.id.w_header, Widgets.openApp(context))
            rv.setOnClickPendingIntent(R.id.w_empty, Widgets.openApp(context))
            rv.setOnClickPendingIntent(R.id.w_more, Widgets.openApp(context))
            rv.setOnClickPendingIntent(R.id.w_add, Widgets.newHabit(context))
            return rv
        }
    }
}

/** 1×1 widget for one habit: shows its ring and streak; tap to check in. */
class SingleHabitWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        for (id in appWidgetIds) manager.updateAppWidget(id, build(context, id))
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        val e = prefs(context).edit()
        for (id in appWidgetIds) e.remove("w_$id")
        e.apply()
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Widgets.ACTION_TAP) {
            val id = intent.getStringExtra(Widgets.EXTRA_ID) ?: return
            val tk = LocalDate.now().toString()
            Store.tap(context, id, tk)
            if (Store.load(context).firstOrNull { it.id == id }?.isDone(tk) == true) Reminders.cancelHabit(context, id)
        } else super.onReceive(context, intent)
    }

    companion object {
        fun prefs(ctx: Context) = ctx.getSharedPreferences("single_widgets", Context.MODE_PRIVATE)

        fun refresh(context: Context) {
            val ids = Widgets.ids(context, SingleHabitWidget::class.java)
            val manager = AppWidgetManager.getInstance(context)
            for (id in ids) manager.updateAppWidget(id, build(context, id))
        }

        fun build(context: Context, widgetId: Int): RemoteViews {
            val rv = RemoteViews(context.packageName, R.layout.single_widget)
            val habitId = prefs(context).getString("w_$widgetId", null)
            val h = Store.load(context).firstOrNull { it.id == habitId && !it.archived }
            if (h == null) {
                rv.setImageViewBitmap(R.id.s_ring, Widgets.ring(context, 240, 0f, 0xFF0F8B80.toInt(), "?", false))
                rv.setTextViewText(R.id.s_label, "Pick a habit")
                rv.setOnClickPendingIntent(R.id.s_root, Widgets.openApp(context))
                return rv
            }
            val today = LocalDate.now()
            val tk = today.toString()
            val done = h.isDone(tk)
            val fraction = h.count(tk).toFloat() / h.target
            val center = when {
                h.icon.isNotEmpty() -> h.icon
                h.isCount -> "${h.count(tk)}"
                done -> "✓"
                else -> h.name.take(1).uppercase()
            }
            rv.setImageViewBitmap(R.id.s_ring, Widgets.ring(context, 240, fraction, h.color, center, done))
            val s = Logic.streak(h, today)
            rv.setTextViewText(
                R.id.s_label,
                when {
                    h.isCount && !done -> "${h.count(tk)}/${h.target}"
                    s > 0 -> if (h.freq == Freq.WEEKLY) "${s}w" else "${s}d"
                    else -> h.name
                }
            )
            rv.setContentDescription(R.id.s_root, h.name + if (done) ", done today" else ", tap to check in")
            rv.setOnClickPendingIntent(R.id.s_root, Widgets.tapPending(context, SingleHabitWidget::class.java, h.id))
            return rv
        }
    }
}

/** 2×2 widget: today's overall progress ring. Tap to open the app. */
class ProgressWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        val v = build(context)
        for (id in appWidgetIds) manager.updateAppWidget(id, v)
    }

    companion object {
        fun refresh(context: Context) {
            val ids = Widgets.ids(context, ProgressWidget::class.java)
            if (ids.isEmpty()) return
            val v = build(context)
            val manager = AppWidgetManager.getInstance(context)
            for (id in ids) manager.updateAppWidget(id, v)
        }

        private fun build(context: Context): RemoteViews {
            val today = LocalDate.now()
            val tk = today.toString()
            val due = Store.active(Store.load(context)).filter { Logic.dueToday(it, today) }
            val done = due.count { it.isDone(tk) }
            val all = due.isNotEmpty() && done == due.size
            val rv = RemoteViews(context.packageName, R.layout.progress_widget)
            rv.setImageViewBitmap(
                R.id.p_ring,
                Widgets.ring(context, 320, if (due.isEmpty()) 0f else done.toFloat() / due.size, 0xFF0F8B80.toInt(), "$done/${due.size}", all)
            )
            rv.setTextViewText(R.id.p_label, if (all) "All done today" else "${due.size - done} left today")
            rv.setOnClickPendingIntent(R.id.p_root, Widgets.openApp(context))
            return rv
        }
    }
}

/** Shown when a 1×1 habit widget is added: choose which habit it shows. */
class SingleWidgetConfigActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val widgetId = intent?.extras?.getInt(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            ?: AppWidgetManager.INVALID_APPWIDGET_ID
        setResult(RESULT_CANCELED, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }
        val ui = Ui(this)
        val scroll = ScrollView(this)
        scroll.setBackgroundColor(ui.bg)
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(ui.dp(20), ui.dp(28), ui.dp(20), ui.dp(20))
        scroll.addView(box)
        val title = ui.tv(24f, ui.ink, bold = true)
        title.text = getString(R.string.pick_habit)
        box.addView(title)

        val habits = Store.active(Store.load(this))
        if (habits.isEmpty()) {
            val t = ui.tv(16f, ui.mute)
            t.text = getString(R.string.pick_habit_empty)
            t.setPadding(0, ui.dp(16), 0, 0)
            box.addView(t)
        }
        for (h in habits) {
            val row = ui.tv(18f, ui.ink, bold = true)
            row.text = h.title()
            row.gravity = Gravity.CENTER_VERTICAL
            row.setPadding(ui.dp(18), 0, ui.dp(18), 0)
            row.background = ui.rounded(ui.card, ui.dpf(16f), h.color, ui.dp(2))
            row.setOnClickListener {
                SingleHabitWidget.prefs(this).edit().putString("w_$widgetId", h.id).commit()
                AppWidgetManager.getInstance(this).updateAppWidget(widgetId, SingleHabitWidget.build(this, widgetId))
                setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
                finish()
            }
            box.addView(row, LinearLayout.LayoutParams(MATCH, ui.dp(58)).also { it.topMargin = ui.dp(12) })
        }
        setContentView(scroll)
    }
}
