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
        GridWidget.refresh(ctx)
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

    private val GH_LIGHT = intArrayOf(0xFFE3EBEC.toInt(), 0xFF9BE9A8.toInt(), 0xFF40C463.toInt(), 0xFF30A14E.toInt(), 0xFF216E39.toInt())
    private val GH_DARK = intArrayOf(0xFF223539.toInt(), 0xFF0E4429.toInt(), 0xFF006D32.toInt(), 0xFF26A641.toInt(), 0xFF39D353.toInt())

    /** 1 = done, 0..1 = partly counted, -1 = skipped (rest / sick day), 0 = nothing. */
    fun habitLevel(h: Habit, d: LocalDate): Float {
        val k = d.toString()
        return when {
            h.isDone(k) -> 1f
            h.count(k) > 0 -> h.count(k).toFloat() / h.target
            h.isSkipped(k) -> -1f
            else -> 0f
        }
    }

    /** Share of the habits due that day which were done (weekly-goal habits count only when done). */
    fun combinedLevel(habits: List<Habit>, d: LocalDate): Float {
        val k = d.toString()
        var due = 0
        var done = 0
        for (h in habits) {
            if (h.created > k) continue
            val counts = if (h.freq == Freq.WEEKLY) h.isDone(k) else Logic.isScheduled(h, d) && !h.isSkipped(k)
            if (!counts) continue
            due++
            if (h.isDone(k)) done++
        }
        return if (due == 0) 0f else done.toFloat() / due
    }

    /**
     * GitHub-style contribution grid: one column per week (Monday on top), newest week on the right.
     * With [color] null it uses GitHub's green shades; otherwise shades of [color].
     */
    fun heatmap(
        ctx: Context, weeks: Int, cellDp: Float, gapDp: Float, labels: Boolean, color: Int?,
        level: (LocalDate) -> Float
    ): Bitmap {
        val dens = ctx.resources.displayMetrics.density
        val night = night(ctx)
        val pal = if (night) GH_DARK else GH_LIGHT
        val empty = pal[0]
        val cell = cellDp * dens
        val gap = gapDp * dens
        val leftW = if (labels) 24 * dens else 0f
        val topH = if (labels) 14 * dens else 0f
        val w = (leftW + weeks * (cell + gap) - gap).toInt().coerceAtLeast(1)
        val h = (topH + 7 * (cell + gap) - gap).toInt().coerceAtLeast(1)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val today = LocalDate.now()
        val start = Logic.weekStart(today).minusWeeks((weeks - 1).toLong())
        val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        val ring = Paint(Paint.ANTI_ALIAS_FLAG)
        ring.style = Paint.Style.STROKE
        ring.strokeWidth = maxOf(1f, cell * 0.12f)
        val r = cell * 0.22f
        val inset = ring.strokeWidth / 2
        for (col in 0 until weeks) {
            for (row in 0 until 7) {
                val d = start.plusDays((col * 7 + row).toLong())
                if (d.isAfter(today)) continue
                val lvl = level(d)
                fill.color = when {
                    lvl <= 0f -> empty
                    color == null -> when {
                        lvl < 0.34f -> pal[1]
                        lvl < 0.67f -> pal[2]
                        lvl < 1f -> pal[3]
                        else -> pal[4]
                    }
                    lvl >= 1f -> color
                    else -> mix(color, empty, 0.35f + 0.4f * lvl)
                }
                val x = leftW + col * (cell + gap)
                val y = topH + row * (cell + gap)
                c.drawRoundRect(x, y, x + cell, y + cell, r, r, fill)
                if (lvl < 0f) {
                    ring.color = color ?: pal[2]
                    c.drawRoundRect(x + inset, y + inset, x + cell - inset, y + cell - inset, r, r, ring)
                }
                if (d == today) {
                    ring.color = if (night) 0xFFE5F1EF.toInt() else 0xFF0F2421.toInt()
                    c.drawRoundRect(x + inset, y + inset, x + cell - inset, y + cell - inset, r, r, ring)
                }
            }
        }
        if (labels) {
            val t = Paint(Paint.ANTI_ALIAS_FLAG)
            t.color = if (night) 0xFF8FA5A2.toInt() else 0xFF5B706E.toInt()
            t.textSize = minOf(10 * dens, cell * 1.1f).coerceAtLeast(7 * dens)
            var lastX = -1000f
            var lastMonth = -1
            for (col in 0 until weeks) {
                val d = start.plusDays((col * 7).toLong())
                val m = d.monthValue
                val x = leftW + col * (cell + gap)
                if (m != lastMonth && x - lastX > 26 * dens) {
                    c.drawText(d.month.getDisplayName(java.time.format.TextStyle.SHORT, Locale.getDefault()), x, topH - 4 * dens, t)
                    lastX = x
                }
                lastMonth = m
            }
            for (row in intArrayOf(0, 2, 4)) {
                val name = java.time.DayOfWeek.of(row + 1).getDisplayName(java.time.format.TextStyle.SHORT, Locale.getDefault())
                val y = topH + row * (cell + gap) + cell / 2 - (t.descent() + t.ascent()) / 2
                c.drawText(name, 0f, y, t)
            }
        }
        return bmp
    }

    fun mix(x: Int, y: Int, t: Float): Int {
        fun ch(p: Int, q: Int) = (p * t + q * (1 - t)).toInt()
        return Color.rgb(ch(Color.red(x), Color.red(y)), ch(Color.green(x), Color.green(y)), ch(Color.blue(x), Color.blue(y)))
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
                row.setImageViewBitmap(
                    R.id.r_heat,
                    Widgets.heatmap(context, 13, 4.6f, 1f, false, h.color) { d -> Widgets.habitLevel(h, d) }
                )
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

/**
 * GitHub-style grid widget for one habit, or all habits combined (green shades by share of the day done).
 * Fits as many weeks as the widget is wide. Tap to check in today (single habit) or open the app.
 */
class GridWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        for (id in appWidgetIds) manager.updateAppWidget(id, build(context, id))
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, appWidgetId: Int, newOptions: Bundle) {
        manager.updateAppWidget(appWidgetId, build(context, appWidgetId))
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        val e = SingleHabitWidget.prefs(context).edit()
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
        const val ALL = "__all__"

        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            for (id in Widgets.ids(context, GridWidget::class.java)) manager.updateAppWidget(id, build(context, id))
        }

        fun build(context: Context, widgetId: Int): RemoteViews {
            val rv = RemoteViews(context.packageName, R.layout.grid_widget)
            val manager = AppWidgetManager.getInstance(context)
            val opts = manager.getAppWidgetOptions(widgetId)
            val portrait = context.resources.configuration.orientation != Configuration.ORIENTATION_LANDSCAPE
            var wDp = if (portrait) opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH) else opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH)
            var hDp = if (portrait) opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT) else opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)
            if (wDp <= 0) wDp = 250
            if (hDp <= 0) hDp = 110
            // Space left for the grid after padding, header and labels
            val gridW = (wDp - 28 - 24).coerceAtLeast(60).toFloat()
            val gridH = (hDp - 24 - 44 - 14).coerceAtLeast(35).toFloat()
            val gap = 2f
            val cell = ((gridH - 6 * gap) / 7f).coerceIn(4f, 16f)
            val weeks = ((gridW + gap) / (cell + gap)).toInt().coerceIn(4, 53)

            val today = LocalDate.now()
            val tk = today.toString()
            val habitId = SingleHabitWidget.prefs(context).getString("w_$widgetId", null)
            val active = Store.active(Store.load(context))

            if (habitId == ALL) {
                val due = active.filter { Logic.dueToday(it, today) }
                val done = due.count { it.isDone(tk) }
                rv.setTextViewText(R.id.g_title, context.getString(R.string.all_habits).substringBefore(" ("))
                rv.setTextViewText(R.id.g_sub, "$done of ${due.size} done today")
                rv.setImageViewBitmap(R.id.g_grid, Widgets.heatmap(context, weeks, cell, gap, true, null) { d -> Widgets.combinedLevel(active, d) })
                rv.setImageViewBitmap(
                    R.id.g_check,
                    Widgets.ring(context, 144, if (due.isEmpty()) 0f else done.toFloat() / due.size, 0xFF30A14E.toInt(), "$done", due.isNotEmpty() && done == due.size)
                )
                rv.setOnClickPendingIntent(R.id.g_root, Widgets.openApp(context))
                return rv
            }

            val h = active.firstOrNull { it.id == habitId }
            if (h == null) {
                rv.setTextViewText(R.id.g_title, context.getString(R.string.grid_widget_name))
                rv.setTextViewText(R.id.g_sub, "Habit not found. Remove and add the widget again.")
                rv.setOnClickPendingIntent(R.id.g_root, Widgets.openApp(context))
                return rv
            }
            val s = Logic.streak(h, today)
            val from = Logic.weekStart(today).minusWeeks((weeks - 1).toLong()).toString()
            val total = h.counts.count { it.value >= h.target && it.key >= from }
            rv.setTextViewText(R.id.g_title, h.title())
            rv.setTextViewText(
                R.id.g_sub,
                (if (s > 0) Logic.streakLabel(h, s) + " · " else "") + "$total in $weeks weeks"
            )
            rv.setImageViewBitmap(R.id.g_grid, Widgets.heatmap(context, weeks, cell, gap, true, h.color) { d -> Widgets.habitLevel(h, d) })
            val done = h.isDone(tk)
            rv.setImageViewBitmap(
                R.id.g_check,
                Widgets.ring(context, 144, h.count(tk).toFloat() / h.target, h.color, if (h.isCount) "${h.count(tk)}" else "✓", done)
            )
            rv.setContentDescription(R.id.g_root, h.name + if (done) ", done today" else ", tap to check in")
            rv.setOnClickPendingIntent(R.id.g_root, Widgets.tapPending(context, GridWidget::class.java, h.id))
            rv.setOnClickPendingIntent(R.id.g_header, Widgets.openApp(context))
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

        val provider = AppWidgetManager.getInstance(this).getAppWidgetInfo(widgetId)?.provider?.className ?: ""
        val isGrid = provider.endsWith("GridWidget")
        fun pick(value: String) {
            SingleHabitWidget.prefs(this).edit().putString("w_$widgetId", value).commit()
            val views = if (isGrid) GridWidget.build(this, widgetId) else SingleHabitWidget.build(this, widgetId)
            AppWidgetManager.getInstance(this).updateAppWidget(widgetId, views)
            setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
            finish()
        }

        val habits = Store.active(Store.load(this))
        if (isGrid && habits.isNotEmpty()) {
            val all = ui.tv(18f, ui.ink, bold = true)
            all.text = getString(R.string.all_habits)
            all.gravity = Gravity.CENTER_VERTICAL
            all.setPadding(ui.dp(18), 0, ui.dp(18), 0)
            all.background = ui.rounded(ui.card, ui.dpf(16f), 0xFF30A14E.toInt(), ui.dp(2))
            all.setOnClickListener { pick(GridWidget.ALL) }
            box.addView(all, LinearLayout.LayoutParams(MATCH, ui.dp(58)).also { it.topMargin = ui.dp(12) })
        }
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
            row.setOnClickListener { pick(h.id) }
            box.addView(row, LinearLayout.LayoutParams(MATCH, ui.dp(58)).also { it.topMargin = ui.dp(12) })
        }
        setContentView(scroll)
    }
}
