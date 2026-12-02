package app.dailyhabits.tracker

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

enum class Freq { DAILY, DAYS, WEEKLY }

/**
 * One habit. A yes/no habit has target 1; a counting habit ("8 glasses") has target > 1.
 * Days are ISO dates (yyyy-MM-dd). counts holds how much was done on a day,
 * skips holds rest / sick days that keep the streak alive, notes holds a note per day.
 */
class Habit(
    val id: String,
    var name: String,
    var color: Int,
    var icon: String = "",
    var target: Int = 1,
    var unit: String = "",
    var freq: Freq = Freq.DAILY,
    val days: MutableSet<Int> = (1..7).toMutableSet(),
    var perWeek: Int = 3,
    var reminder: String = "",
    var archived: Boolean = false,
    var created: String = LocalDate.now().toString(),
    val counts: MutableMap<String, Int> = mutableMapOf(),
    val skips: MutableSet<String> = mutableSetOf(),
    val notes: MutableMap<String, String> = mutableMapOf()
) {
    val isCount: Boolean get() = target > 1
    fun count(day: String): Int = counts[day] ?: 0
    fun isDone(day: String): Boolean = count(day) >= target
    fun isSkipped(day: String): Boolean = day in skips
    fun title(): String = if (icon.isEmpty()) name else "$icon  $name"

    fun setCount(day: String, value: Int) {
        if (value <= 0) counts.remove(day) else counts[day] = value
        if (value >= target) skips.remove(day)
    }
}

object Store {
    private const val PREFS = "habits"
    private const val KEY = "data"

    val COLORS = intArrayOf(
        0xFF0F8B80.toInt(), 0xFF2F6FE4.toInt(), 0xFF7B5CD6.toInt(), 0xFFD9457F.toInt(),
        0xFFEF7A2C.toInt(), 0xFFD59A0F.toInt(), 0xFF3A9D52.toInt(), 0xFF5A6B7D.toInt()
    )

    val ICONS = arrayOf(
        "", "🏃", "🚶", "🏋️", "🧘", "🚴", "🏊", "💧", "🥗", "🍎", "😴", "📖",
        "✍️", "🧠", "💊", "🦷", "🧹", "💰", "📵", "🚭", "🎸", "🌱", "☀️", "🙏"
    )

    @Synchronized
    fun load(ctx: Context): MutableList<Habit> {
        val raw = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
            ?: return mutableListOf()
        return try {
            val arr = JSONArray(raw)
            val out = mutableListOf<Habit>()
            for (i in 0 until arr.length()) out.add(fromJson(arr.getJSONObject(i)))
            out
        } catch (e: Exception) {
            mutableListOf()
        }
    }

    private fun fromJson(o: JSONObject): Habit {
        val h = Habit(
            id = o.getString("id"),
            name = o.getString("name"),
            color = o.getInt("color"),
            icon = o.optString("icon", ""),
            target = o.optInt("target", 1).coerceAtLeast(1),
            unit = o.optString("unit", ""),
            freq = runCatching { Freq.valueOf(o.optString("freq", "DAILY")) }.getOrDefault(Freq.DAILY),
            perWeek = o.optInt("perWeek", 3).coerceIn(1, 7),
            reminder = o.optString("reminder", ""),
            archived = o.optBoolean("archived", false),
            created = o.optString("created", "")
        )
        o.optJSONArray("days")?.let { a ->
            h.days.clear()
            for (j in 0 until a.length()) h.days.add(a.getInt(j))
            if (h.days.isEmpty()) h.days.addAll(1..7)
        }
        o.optJSONObject("counts")?.let { c ->
            val ks = c.keys()
            while (ks.hasNext()) {
                val k = ks.next()
                h.counts[k] = c.getInt(k)
            }
        }
        // Data from the first version: a plain list of done days
        o.optJSONArray("done")?.let { a ->
            for (j in 0 until a.length()) h.counts[a.getString(j)] = h.target
        }
        o.optJSONArray("skips")?.let { a -> for (j in 0 until a.length()) h.skips.add(a.getString(j)) }
        o.optJSONObject("notes")?.let { n ->
            val ks = n.keys()
            while (ks.hasNext()) {
                val k = ks.next()
                h.notes[k] = n.getString(k)
            }
        }
        if (h.created.isEmpty()) {
            h.created = (h.counts.keys + h.skips).minOrNull() ?: LocalDate.now().toString()
        }
        return h
    }

    private fun toJson(h: Habit): JSONObject {
        val o = JSONObject()
        o.put("id", h.id)
        o.put("name", h.name)
        o.put("color", h.color)
        o.put("icon", h.icon)
        o.put("target", h.target)
        o.put("unit", h.unit)
        o.put("freq", h.freq.name)
        val days = JSONArray()
        for (d in h.days.sorted()) days.put(d)
        o.put("days", days)
        o.put("perWeek", h.perWeek)
        o.put("reminder", h.reminder)
        o.put("archived", h.archived)
        o.put("created", h.created)
        val counts = JSONObject()
        for ((k, v) in h.counts.toSortedMap()) counts.put(k, v)
        o.put("counts", counts)
        val skips = JSONArray()
        for (k in h.skips.sorted()) skips.put(k)
        o.put("skips", skips)
        val notes = JSONObject()
        for ((k, v) in h.notes.toSortedMap()) notes.put(k, v)
        o.put("notes", notes)
        return o
    }

    @Synchronized
    fun save(ctx: Context, habits: List<Habit>) {
        val arr = JSONArray()
        for (h in habits) arr.put(toJson(h))
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY, arr.toString()).commit()
        Widgets.refreshAll(ctx)
        Reminders.scheduleAll(ctx)
    }

    /** Widget / main-button tap: yes/no toggles; a counting habit adds one, and resets after it is complete. */
    @Synchronized
    fun tap(ctx: Context, id: String, day: String) {
        val habits = load(ctx)
        val h = habits.firstOrNull { it.id == id } ?: return
        tapHabit(h, day)
        save(ctx, habits)
    }

    fun tapHabit(h: Habit, day: String) {
        when {
            !h.isCount -> h.setCount(day, if (h.isDone(day)) 0 else 1)
            h.isDone(day) -> h.setCount(day, 0)
            else -> h.setCount(day, h.count(day) + 1)
        }
    }

    /** Notification "Done" / "+1": never undoes. Returns the updated habit. */
    @Synchronized
    fun checkIn(ctx: Context, id: String, day: String): Habit? {
        val habits = load(ctx)
        val h = habits.firstOrNull { it.id == id } ?: return null
        h.setCount(day, if (h.isCount) h.count(day) + 1 else 1)
        save(ctx, habits)
        return h
    }

    fun active(habits: List<Habit>): List<Habit> = habits.filter { !it.archived }
}

object Settings {
    private const val PREFS = "settings"
    fun summaryOn(ctx: Context): Boolean =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("summary_on", false)
    fun summaryTime(ctx: Context): String =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("summary_time", "21:00") ?: "21:00"
    fun setSummary(ctx: Context, on: Boolean, time: String) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean("summary_on", on).putString("summary_time", time).apply()
        Reminders.scheduleAll(ctx)
    }
}

/** Schedules, streaks and statistics. */
object Logic {
    fun weekStart(d: LocalDate): LocalDate = d.minusDays((d.dayOfWeek.value - 1).toLong())

    fun isScheduled(h: Habit, d: LocalDate): Boolean =
        h.freq != Freq.DAYS || d.dayOfWeek.value in h.days

    private fun ok(h: Habit, k: String) = h.isDone(k) || h.isSkipped(k)

    /** Done or skipped days in the week starting ws, up to and including upTo. */
    fun weekDone(h: Habit, ws: LocalDate, upTo: LocalDate): Int {
        var n = 0
        for (i in 0..6) {
            val d = ws.plusDays(i.toLong())
            if (d.isAfter(upTo)) break
            if (ok(h, d.toString())) n++
        }
        return n
    }

    /** Should this habit appear as "to do" today (progress ring, reminders, widget)? */
    fun dueToday(h: Habit, today: LocalDate): Boolean = when (h.freq) {
        Freq.WEEKLY -> h.isDone(today.toString()) ||
            weekDone(h, weekStart(today), today.minusDays(1)) < h.perWeek
        else -> isScheduled(h, today)
    }

    private fun first(h: Habit): LocalDate? {
        val keys = h.counts.filterValues { it > 0 }.keys + h.skips
        return keys.mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }.minOrNull()
    }

    fun streak(h: Habit, today: LocalDate): Int {
        val start = first(h) ?: return 0
        if (h.freq == Freq.WEEKLY) {
            var n = 0
            var ws = weekStart(today)
            while (!ws.plusDays(6).isBefore(start)) {
                if (weekDone(h, ws, today) >= h.perWeek) n++
                else if (ws != weekStart(today)) break
                ws = ws.minusWeeks(1)
            }
            return n
        }
        var n = 0
        var d = today
        while (!d.isBefore(start)) {
            val k = d.toString()
            if (isScheduled(h, d)) {
                if (h.isDone(k)) n++
                else if (!h.isSkipped(k) && d != today) break
            }
            d = d.minusDays(1)
        }
        return n
    }

    fun best(h: Habit, today: LocalDate): Int {
        val start = first(h) ?: return 0
        var best = 0
        var run = 0
        if (h.freq == Freq.WEEKLY) {
            var ws = weekStart(start)
            while (!ws.isAfter(today)) {
                if (weekDone(h, ws, today) >= h.perWeek) {
                    run++
                    if (run > best) best = run
                } else if (ws != weekStart(today)) run = 0
                ws = ws.plusWeeks(1)
            }
            return best
        }
        var d = start
        while (!d.isAfter(today)) {
            val k = d.toString()
            if (isScheduled(h, d)) {
                if (h.isDone(k)) {
                    run++
                    if (run > best) best = run
                } else if (!h.isSkipped(k) && d != today) run = 0
            }
            d = d.plusDays(1)
        }
        return best
    }

    fun streakLabel(h: Habit, n: Int): String =
        if (h.freq == Freq.WEEKLY) "$n-week streak" else "$n-day streak"

    fun scheduleLabel(h: Habit): String = when (h.freq) {
        Freq.DAILY -> "Every day"
        Freq.WEEKLY -> "${h.perWeek}× a week"
        Freq.DAYS -> if (h.days.size == 7) "Every day" else h.days.sorted().joinToString(", ") {
            DayOfWeek.of(it).getDisplayName(TextStyle.SHORT, Locale.getDefault())
        }
    }

    /** Completion rate in percent between from and to (inclusive), or null when nothing was due. */
    fun rate(h: Habit, from: LocalDate, to: LocalDate): Int? {
        val created = runCatching { LocalDate.parse(h.created) }.getOrDefault(from)
        val start = if (created.isAfter(from)) created else from
        if (start.isAfter(to)) return null
        if (h.freq == Freq.WEEKLY) {
            var need = 0
            var got = 0
            var ws = weekStart(start)
            while (!ws.isAfter(to)) {
                need += h.perWeek
                var n = 0
                for (i in 0..6) {
                    val d = ws.plusDays(i.toLong())
                    if (d.isBefore(start) || d.isAfter(to)) continue
                    if (ok(h, d.toString())) n++
                }
                got += minOf(n, h.perWeek)
                ws = ws.plusWeeks(1)
            }
            return if (need == 0) null else got * 100 / need
        }
        var due = 0
        var done = 0
        var d = start
        while (!d.isAfter(to)) {
            val k = d.toString()
            if (isScheduled(h, d) && !h.isSkipped(k)) {
                due++
                if (h.isDone(k)) done++
            }
            d = d.plusDays(1)
        }
        return if (due == 0) null else done * 100 / due
    }

    /** Number of completed days per weekday, Monday first. */
    fun byWeekday(h: Habit): IntArray {
        val out = IntArray(7)
        for ((k, v) in h.counts) {
            if (v < h.target) continue
            val d = runCatching { LocalDate.parse(k) }.getOrNull() ?: continue
            out[d.dayOfWeek.value - 1]++
        }
        return out
    }

    fun doneCount(h: Habit): Int = h.counts.count { it.value >= h.target }
}
