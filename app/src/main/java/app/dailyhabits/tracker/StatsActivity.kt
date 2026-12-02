package app.dailyhabits.tracker

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/** Completion rates, best weekdays, monthly trend and a full-year grid for each habit. */
class StatsActivity : Activity() {
    private lateinit var ui: Ui

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ui = Ui(this)
        val scroll = ScrollView(this)
        scroll.setBackgroundColor(ui.bg)
        val content = LinearLayout(this)
        content.orientation = LinearLayout.VERTICAL
        content.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(32))
        scroll.addView(content)
        setContentView(scroll)

        val top = LinearLayout(this)
        top.orientation = LinearLayout.HORIZONTAL
        top.gravity = Gravity.CENTER_VERTICAL
        val back = ui.tv(28f, ui.ink, bold = true)
        back.text = "‹"
        back.gravity = Gravity.CENTER
        back.contentDescription = "Back"
        back.setOnClickListener { finish() }
        top.addView(back, LinearLayout.LayoutParams(ui.dp(44), ui.dp(44)))
        val title = ui.tv(30f, ui.ink, bold = true)
        title.text = getString(R.string.stats)
        top.addView(title)
        content.addView(top)

        val today = LocalDate.now()
        val habits = Store.active(Store.load(this))
        if (habits.isEmpty()) {
            val t = ui.tv(16f, ui.mute)
            t.text = getString(R.string.stats_empty)
            t.setPadding(0, ui.dp(24), 0, 0)
            content.addView(t)
            return
        }

        // Overview
        val rates30 = habits.mapNotNull { Logic.rate(it, today.minusDays(29), today) }
        val avg30 = if (rates30.isEmpty()) 0 else rates30.sum() / rates30.size
        val total = habits.sumOf { Logic.doneCount(it) }
        val bestNow = habits.maxByOrNull { Logic.streak(it, today) }
        val overview = cardView()
        overview.addView(figures(
            listOf(
                "$avg30%" to "Last 30 days",
                "$total" to "Check-ins",
                (bestNow?.let { Logic.streak(it, today) } ?: 0).toString() to "Top streak"
            )
        ))
        if (bestNow != null && Logic.streak(bestNow, today) > 0) {
            val t = ui.tv(13f, ui.mute)
            t.text = "Top streak: ${bestNow.title()} · ${Logic.streakLabel(bestNow, Logic.streak(bestNow, today))}"
            t.setPadding(0, ui.dp(10), 0, 0)
            overview.addView(t)
        }
        content.addView(overview, cardParams())

        for (h in habits) content.addView(habitStats(h, today), cardParams())
    }

    private fun cardView(): LinearLayout {
        val c = LinearLayout(this)
        c.orientation = LinearLayout.VERTICAL
        c.background = ui.rounded(ui.card, ui.dpf(22f), ui.line, ui.dp(1))
        c.setPadding(ui.dp(16), ui.dp(16), ui.dp(16), ui.dp(16))
        return c
    }

    private fun cardParams() = LinearLayout.LayoutParams(MATCH, WRAP).also { it.topMargin = ui.dp(14) }

    private fun figures(items: List<Pair<String, String>>): View {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        for ((value, label) in items) {
            val col = LinearLayout(this)
            col.orientation = LinearLayout.VERTICAL
            val v = ui.tv(26f, ui.ink, bold = true)
            v.text = value
            col.addView(v)
            val l = ui.tv(12f, ui.mute)
            l.text = label
            col.addView(l)
            row.addView(col, LinearLayout.LayoutParams(0, WRAP, 1f))
        }
        return row
    }

    private fun heading(text: String): View {
        val t = ui.tv(13f, ui.mute, bold = true)
        t.text = text
        t.setPadding(0, ui.dp(18), 0, ui.dp(6))
        return t
    }

    private fun habitStats(h: Habit, today: LocalDate): View {
        val c = cardView()
        val name = ui.tv(19f, ui.ink, bold = true)
        name.text = h.title()
        c.addView(name)
        val sched = ui.tv(13f, ui.mute)
        sched.text = Logic.scheduleLabel(h) + if (h.isCount) " · ${h.target} ${h.unit} a day".trimEnd() else ""
        c.addView(sched)

        val monthStart = today.withDayOfMonth(1)
        val month = Logic.rate(h, monthStart, today)
        val last30 = Logic.rate(h, today.minusDays(29), today)
        c.addView(View(this), LinearLayout.LayoutParams(1, ui.dp(12)))
        c.addView(figures(
            listOf(
                (month?.let { "$it%" } ?: "–") to "This month",
                (last30?.let { "$it%" } ?: "–") to "Last 30 days",
                Logic.best(h, today).toString() to (if (h.freq == Freq.WEEKLY) "Best (weeks)" else "Best streak")
            )
        ))

        // Best days of the week
        c.addView(heading(getString(R.string.by_weekday)))
        val wd = BarsView(this)
        wd.values = Logic.byWeekday(h)
        wd.labels = Array(7) { DayOfWeek.of(it + 1).getDisplayName(TextStyle.SHORT, Locale.getDefault()) }
        wd.barColor = h.color
        wd.trackColor = ui.blend(h.color, ui.card, 0.1f)
        wd.textColor = ui.mute
        c.addView(wd, LinearLayout.LayoutParams(MATCH, WRAP))

        // Last 6 months
        c.addView(heading(getString(R.string.last_6_months)))
        val months = BarsView(this)
        val vals = IntArray(6)
        val labels = Array(6) { "" }
        for (i in 0 until 6) {
            val m = today.withDayOfMonth(1).minusMonths((5 - i).toLong())
            val end = if (i == 5) today else m.plusMonths(1).minusDays(1)
            vals[i] = Logic.rate(h, m, end) ?: 0
            labels[i] = m.month.getDisplayName(TextStyle.SHORT, Locale.getDefault())
        }
        months.values = vals
        months.labels = labels
        months.suffix = "%"
        months.maxValue = 100
        months.barColor = h.color
        months.trackColor = ui.blend(h.color, ui.card, 0.1f)
        months.textColor = ui.mute
        c.addView(months, LinearLayout.LayoutParams(MATCH, WRAP))

        // Full year
        c.addView(heading(getString(R.string.last_year)))
        val grid = HabitGrid(this)
        grid.weeks = 53
        grid.habit = h
        grid.onColor = h.color
        grid.offColor = ui.blend(h.color, ui.line, 0.12f)
        grid.todayOutline = ui.ink
        c.addView(grid, LinearLayout.LayoutParams(MATCH, WRAP))

        val notes = h.notes.toSortedMap().entries.reversed().take(3)
        if (notes.isNotEmpty()) {
            c.addView(heading(getString(R.string.recent_notes)))
            for ((day, text) in notes) {
                val t = ui.tv(14f, ui.ink)
                t.text = "${LocalDate.parse(day).let { "${it.dayOfMonth} ${it.month.getDisplayName(TextStyle.SHORT, Locale.getDefault())}" }} — $text"
                t.setPadding(0, ui.dp(2), 0, ui.dp(2))
                c.addView(t)
            }
        }
        return c
    }
}
