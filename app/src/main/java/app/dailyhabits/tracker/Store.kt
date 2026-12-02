package app.dailyhabits.tracker

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

class Habit(val id: String, var name: String, var color: Int, val done: MutableSet<String>)

/** Habits are kept on the phone in SharedPreferences as JSON. Days are ISO dates (yyyy-MM-dd). */
object Store {
    private const val PREFS = "habits"
    private const val KEY = "data"

    val COLORS = intArrayOf(
        0xFF0F8B80.toInt(), 0xFF2F6FE4.toInt(), 0xFF7B5CD6.toInt(), 0xFFD9457F.toInt(),
        0xFFEF7A2C.toInt(), 0xFFD59A0F.toInt(), 0xFF3A9D52.toInt(), 0xFF5A6B7D.toInt()
    )

    @Synchronized
    fun load(ctx: Context): MutableList<Habit> {
        val raw = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
            ?: return mutableListOf()
        return try {
            val arr = JSONArray(raw)
            val out = mutableListOf<Habit>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val d = o.getJSONArray("done")
                val set = mutableSetOf<String>()
                for (j in 0 until d.length()) set.add(d.getString(j))
                out.add(Habit(o.getString("id"), o.getString("name"), o.getInt("color"), set))
            }
            out
        } catch (e: Exception) {
            mutableListOf()
        }
    }

    @Synchronized
    fun save(ctx: Context, habits: List<Habit>) {
        val arr = JSONArray()
        for (h in habits) {
            val o = JSONObject()
            o.put("id", h.id)
            o.put("name", h.name)
            o.put("color", h.color)
            val d = JSONArray()
            for (k in h.done.sorted()) d.put(k)
            o.put("done", d)
            arr.put(o)
        }
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY, arr.toString()).commit()
        HabitWidget.refresh(ctx)
    }

    /** Flips one day for one habit and saves. Used by the widget. */
    @Synchronized
    fun toggle(ctx: Context, id: String, day: String) {
        val habits = load(ctx)
        val h = habits.firstOrNull { it.id == id } ?: return
        if (!h.done.remove(day)) h.done.add(day)
        save(ctx, habits)
    }

    /** Days in a row ending today, or ending yesterday if today isn't ticked yet. */
    fun streak(h: Habit, today: LocalDate): Int {
        var d = if (today.toString() in h.done) today else today.minusDays(1)
        var n = 0
        while (d.toString() in h.done) {
            n++
            d = d.minusDays(1)
        }
        return n
    }

    fun best(h: Habit): Int {
        val days = h.done.mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }.sorted()
        var best = 0
        var run = 0
        var prev: LocalDate? = null
        for (d in days) {
            run = if (prev != null && prev.plusDays(1) == d) run + 1 else 1
            if (run > best) best = run
            prev = d
        }
        return best
    }

    fun monthCount(h: Habit, today: LocalDate): Int {
        val prefix = today.toString().substring(0, 7)
        return h.done.count { it.startsWith(prefix) }
    }
}
