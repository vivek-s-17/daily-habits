package app.dailyhabits.tracker

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.TimePickerDialog
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.DialogInterface
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.view.animation.OvershootInterpolator
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

class MainActivity : Activity() {
    companion object {
        const val ACTION_NEW_HABIT = "app.dailyhabits.tracker.NEW_HABIT"
    }

    private var habits = mutableListOf<Habit>()
    private lateinit var list: LinearLayout
    private lateinit var ring: RingView
    private lateinit var dateView: TextView
    private var showArchived = false
    private lateinit var ui: Ui

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ui = Ui(this)
        val root = FrameLayout(this)
        root.setBackgroundColor(ui.bg)

        val scroll = ScrollView(this)
        scroll.isFillViewport = true
        val content = LinearLayout(this)
        content.orientation = LinearLayout.VERTICAL
        content.setPadding(ui.dp(16), ui.dp(20), ui.dp(16), ui.dp(110))

        val header = LinearLayout(this)
        header.orientation = LinearLayout.HORIZONTAL
        header.gravity = Gravity.CENTER_VERTICAL
        val titles = LinearLayout(this)
        titles.orientation = LinearLayout.VERTICAL
        dateView = ui.tv(15f, ui.mute)
        titles.addView(dateView)
        val title = ui.tv(34f, ui.ink, bold = true)
        title.text = getString(R.string.today)
        titles.addView(title)
        header.addView(titles, LinearLayout.LayoutParams(0, WRAP, 1f))
        ring = RingView(this)
        ring.trackColor = ui.line
        ring.accentColor = ui.accent
        ring.inkColor = ui.ink
        header.addView(ring, LinearLayout.LayoutParams(ui.dp(76), ui.dp(76)))
        content.addView(header, LinearLayout.LayoutParams(MATCH, WRAP))

        val chips = LinearLayout(this)
        chips.orientation = LinearLayout.HORIZONTAL
        val stats = ui.chip(getString(R.string.stats))
        stats.setOnClickListener { startActivity(Intent(this, StatsActivity::class.java)) }
        val settings = ui.chip(getString(R.string.settings))
        settings.setOnClickListener { settingsDialog() }
        chips.addView(stats, LinearLayout.LayoutParams(WRAP, ui.dp(40)))
        chips.addView(settings, LinearLayout.LayoutParams(WRAP, ui.dp(40)).also { it.marginStart = ui.dp(8) })
        content.addView(chips, LinearLayout.LayoutParams(WRAP, WRAP).also {
            it.topMargin = ui.dp(10)
            it.bottomMargin = ui.dp(18)
        })

        list = LinearLayout(this)
        list.orientation = LinearLayout.VERTICAL
        content.addView(list, LinearLayout.LayoutParams(MATCH, WRAP))

        val pin = ui.tv(14f, ui.accent, bold = true)
        pin.gravity = Gravity.CENTER
        pin.setPadding(ui.dp(8), ui.dp(14), ui.dp(8), ui.dp(14))
        pin.text = getString(R.string.pin_widget)
        pin.setOnClickListener { widgetHelp() }
        content.addView(pin, LinearLayout.LayoutParams(MATCH, WRAP))

        scroll.addView(content)
        root.addView(scroll, FrameLayout.LayoutParams(MATCH, MATCH))

        val add = ui.tv(16f, ui.bg, bold = true)
        add.text = getString(R.string.new_habit_button)
        add.gravity = Gravity.CENTER
        add.setPadding(ui.dp(28), 0, ui.dp(28), 0)
        add.background = ui.rounded(ui.ink, ui.dpf(28f), 0, 0)
        add.elevation = ui.dpf(6f)
        add.setOnClickListener { editDialog(null) }
        root.addView(
            add,
            FrameLayout.LayoutParams(WRAP, ui.dp(56), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
                .also { it.bottomMargin = ui.dp(20) }
        )
        setContentView(root)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        habits = Store.load(this)
        render()
        if (intent?.action == ACTION_NEW_HABIT) {
            intent = Intent(this, MainActivity::class.java)
            editDialog(null)
        }
    }

    private fun persist() {
        Store.save(this, habits)
        render()
    }

    // ---------------- main list ----------------

    private fun render() {
        val today = LocalDate.now()
        val tk = today.toString()
        dateView.text = today.format(DateTimeFormatter.ofPattern("EEEE, MMMM d", Locale.getDefault()))
        val active = Store.active(habits)
        val due = active.filter { Logic.dueToday(it, today) }
        ring.done = due.count { it.isDone(tk) }
        ring.total = due.size
        ring.contentDescription = "${ring.done} of ${ring.total} habits done today"
        ring.invalidate()

        list.removeAllViews()
        if (active.isEmpty()) list.addView(emptyView(), LinearLayout.LayoutParams(MATCH, WRAP))
        for (h in active) {
            list.addView(card(h, today), LinearLayout.LayoutParams(MATCH, WRAP).also { it.bottomMargin = ui.dp(14) })
        }

        val archived = habits.filter { it.archived }
        if (archived.isNotEmpty()) {
            val head = ui.tv(15f, ui.mute, bold = true)
            head.text = (if (showArchived) "▾ " else "▸ ") + "Archived (${archived.size})"
            head.setPadding(ui.dp(4), ui.dp(12), ui.dp(4), ui.dp(12))
            head.setOnClickListener {
                showArchived = !showArchived
                render()
            }
            list.addView(head)
            if (showArchived) for (h in archived) list.addView(archivedRow(h))
        }
    }

    private fun archivedRow(h: Habit): View {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.background = ui.rounded(ui.card, ui.dpf(16f), ui.line, ui.dp(1))
        row.setPadding(ui.dp(16), ui.dp(8), ui.dp(8), ui.dp(8))
        val name = ui.tv(16f, ui.ink)
        name.text = h.title()
        row.addView(name, LinearLayout.LayoutParams(0, WRAP, 1f))
        val restore = ui.tv(14f, ui.accent, bold = true)
        restore.text = getString(R.string.restore)
        restore.setPadding(ui.dp(10), ui.dp(10), ui.dp(10), ui.dp(10))
        restore.setOnClickListener {
            h.archived = false
            persist()
        }
        row.addView(restore)
        val del = ui.tv(14f, 0xFFC43C3C.toInt(), bold = true)
        del.text = getString(R.string.delete)
        del.setPadding(ui.dp(10), ui.dp(10), ui.dp(10), ui.dp(10))
        del.setOnClickListener { confirmDelete(h) }
        row.addView(del)
        val lp = LinearLayout.LayoutParams(MATCH, WRAP)
        lp.bottomMargin = ui.dp(8)
        row.layoutParams = lp
        return row
    }

    private fun card(h: Habit, today: LocalDate): View {
        val tk = today.toString()
        val on = h.isDone(tk)
        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.background = ui.rounded(ui.card, ui.dpf(22f), ui.line, ui.dp(1))
        card.setPadding(ui.dp(16), ui.dp(16), ui.dp(16), ui.dp(14))

        val top = LinearLayout(this)
        top.orientation = LinearLayout.HORIZONTAL
        top.gravity = Gravity.CENTER_VERTICAL
        val chk = ui.tv(if (h.isCount) 15f else 24f, if (on) Color.WHITE else ui.blend(h.color, ui.card, 0.6f), bold = true)
        chk.text = if (h.isCount) "${h.count(tk)}/${h.target}" else "✓"
        chk.gravity = Gravity.CENTER
        chk.tag = "chk_" + h.id
        chk.background = when {
            on -> ui.oval(h.color, 0, 0)
            h.count(tk) > 0 -> ui.oval(ui.blend(h.color, ui.card, 0.18f), h.color, ui.dp(3))
            else -> ui.oval(Color.TRANSPARENT, h.color, ui.dp(3))
        }
        if (!on && h.isCount) chk.setTextColor(ui.ink)
        chk.contentDescription = when {
            h.isCount -> "${h.name}: ${h.count(tk)} of ${h.target}. Tap to add one"
            on -> "Undo today for ${h.name}"
            else -> "Check in today for ${h.name}"
        }
        chk.setOnClickListener { mainTap(h) }
        chk.setOnLongClickListener {
            dayDialog(h, today)
            true
        }
        top.addView(chk, LinearLayout.LayoutParams(ui.dp(56), ui.dp(56)))

        val meta = LinearLayout(this)
        meta.orientation = LinearLayout.VERTICAL
        meta.setPadding(ui.dp(14), 0, ui.dp(4), 0)
        val name = ui.tv(19f, ui.ink, bold = true)
        name.text = h.title()
        meta.addView(name)
        val s = Logic.streak(h, today)
        val sub = ui.tv(14f, ui.mute)
        sub.text = (if (s > 0) Logic.streakLabel(h, s) else "No current streak") + " · best ${Logic.best(h, today)}"
        meta.addView(sub)
        val info = mutableListOf(Logic.scheduleLabel(h))
        if (h.freq == Freq.WEEKLY) info.add("${Logic.weekDone(h, Logic.weekStart(today), today)}/${h.perWeek} this week")
        if (h.isCount && h.unit.isNotEmpty()) info.add("${h.target} ${h.unit} a day")
        if (!Logic.dueToday(h, today)) info.add("Rest day")
        if (h.isSkipped(tk) && !on) info.add("Skipped today")
        if (Reminders.parse(h.reminder) != null) info.add("Reminder ${Reminders.label(h.reminder)}")
        val sched = ui.tv(12f, ui.mute)
        sched.text = info.joinToString(" · ")
        meta.addView(sched)
        top.addView(meta, LinearLayout.LayoutParams(0, WRAP, 1f))

        val more = ui.tv(22f, ui.mute, bold = true)
        more.text = "⋯"
        more.gravity = Gravity.CENTER
        more.contentDescription = "Edit ${h.name}"
        more.setOnClickListener { editDialog(h) }
        top.addView(more, LinearLayout.LayoutParams(ui.dp(44), ui.dp(44)))
        card.addView(top)

        h.notes[tk]?.let { note ->
            val n = ui.tv(13f, ui.mute)
            n.text = "“$note”"
            n.setTypeface(null, Typeface.ITALIC)
            n.setPadding(ui.dp(70), ui.dp(4), 0, 0)
            card.addView(n)
        }

        // Last 7 days
        val week = LinearLayout(this)
        week.orientation = LinearLayout.HORIZONTAL
        for (i in 6 downTo 0) {
            val d = today.minusDays(i.toLong())
            val k = d.toString()
            val done = h.isDone(k)
            val partial = !done && h.count(k) > 0
            val skipped = !done && h.isSkipped(k)
            val letter = d.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.getDefault())
            val num = d.dayOfMonth.toString()
            val span = SpannableString("$letter\n$num")
            val from = letter.length + 1
            span.setSpan(StyleSpan(Typeface.BOLD), from, span.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            span.setSpan(RelativeSizeSpan(1.3f), from, span.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            span.setSpan(ForegroundColorSpan(if (done) Color.WHITE else ui.ink), from, span.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            val cell = ui.tv(12f, if (done) 0xDDFFFFFF.toInt() else ui.mute)
            cell.text = span
            cell.gravity = Gravity.CENTER
            val fill = when {
                done -> h.color
                partial -> ui.blend(h.color, ui.card, 0.25f)
                else -> Color.TRANSPARENT
            }
            val bg = GradientDrawable()
            bg.setColor(fill)
            bg.cornerRadius = ui.dpf(12f)
            when {
                done -> {}
                skipped -> bg.setStroke(ui.dp(2), h.color, ui.dpf(5f), ui.dpf(4f))
                i == 0 -> bg.setStroke(ui.dp(2), h.color)
                else -> bg.setStroke(ui.dp(1), ui.line)
            }
            cell.background = bg
            if (!Logic.isScheduled(h, d) && !done) cell.alpha = 0.45f
            cell.contentDescription = d.format(DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.getDefault())) +
                when {
                    done -> ", done"
                    skipped -> ", skipped"
                    else -> ", not done"
                }
            cell.setOnClickListener {
                if (h.isCount) dayDialog(h, d) else {
                    h.setCount(k, if (h.isDone(k)) 0 else 1)
                    persist()
                }
            }
            cell.setOnLongClickListener {
                dayDialog(h, d)
                true
            }
            week.addView(cell, LinearLayout.LayoutParams(0, ui.dp(50), 1f).also { if (i != 6) it.marginStart = ui.dp(6) })
        }
        card.addView(week, LinearLayout.LayoutParams(MATCH, WRAP).also {
            it.topMargin = ui.dp(14)
            it.bottomMargin = ui.dp(12)
        })

        val grid = HabitGrid(this)
        grid.habit = h
        grid.onColor = h.color
        grid.offColor = ui.blend(h.color, ui.line, 0.12f)
        grid.todayOutline = ui.ink
        grid.onDay = { d -> dayDialog(h, d) }
        card.addView(grid, LinearLayout.LayoutParams(MATCH, WRAP))

        val from = today.minusDays((grid.weeks * 7 - 1).toLong()).toString()
        val total = h.counts.count { it.value >= h.target && it.key >= from && it.key <= tk }
        val foot = LinearLayout(this)
        foot.orientation = LinearLayout.HORIZONTAL
        foot.setPadding(0, ui.dp(10), 0, 0)
        val left = ui.tv(13f, ui.mute)
        left.text = "$total check-ins in ${grid.weeks} weeks"
        foot.addView(left, LinearLayout.LayoutParams(0, WRAP, 1f))
        val right = ui.tv(13f, ui.mute)
        val month = today.toString().substring(0, 7)
        right.text = "This month: ${h.counts.count { it.value >= h.target && it.key.startsWith(month) }}"
        foot.addView(right)
        card.addView(foot)
        val hint = ui.tv(11f, ui.mute)
        hint.text = getString(R.string.card_hint)
        hint.alpha = 0.8f
        hint.setPadding(0, ui.dp(4), 0, 0)
        card.addView(hint)
        return card
    }

    private fun emptyView(): View {
        val v = ui.tv(16f, ui.mute)
        val head = getString(R.string.empty_title)
        val span = SpannableString(head + "\n" + getString(R.string.empty_body))
        span.setSpan(StyleSpan(Typeface.BOLD), 0, head.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        span.setSpan(RelativeSizeSpan(1.25f), 0, head.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        span.setSpan(ForegroundColorSpan(ui.ink), 0, head.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        v.text = span
        v.gravity = Gravity.CENTER
        v.setPadding(ui.dp(20), ui.dp(48), ui.dp(20), ui.dp(48))
        val d = GradientDrawable()
        d.cornerRadius = ui.dpf(22f)
        d.setStroke(ui.dp(2), ui.line, ui.dpf(8f), ui.dpf(6f))
        v.background = d
        return v
    }

    private fun mainTap(h: Habit) {
        val tk = LocalDate.now().toString()
        val wasDone = h.isDone(tk)
        Store.tapHabit(h, tk)
        persist()
        if (wasDone && h.isCount) Toast.makeText(this, "${h.name} reset to 0 for today", Toast.LENGTH_SHORT).show()
        if (!wasDone && h.count(tk) > 0) list.findViewWithTag<View>("chk_" + h.id)?.let { bounce(it) }
        if (h.isDone(tk)) Reminders.cancelHabit(this, h.id)
    }

    private fun bounce(v: View) {
        v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        v.scaleX = 0.75f
        v.scaleY = 0.75f
        v.animate().scaleX(1f).scaleY(1f).setDuration(380).setInterpolator(OvershootInterpolator(3f)).start()
    }

    // ---------------- day dialog: count, done, skip, note ----------------

    private fun dayDialog(h: Habit, d: LocalDate) {
        val k = d.toString()
        var value = h.count(k)
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(ui.dp(24), ui.dp(8), ui.dp(24), 0)

        var doneBox: CheckBox? = null
        if (h.isCount) {
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            val minus = ui.stepButton("−")
            val shown = ui.tv(22f, ui.ink, bold = true)
            shown.gravity = Gravity.CENTER
            val plus = ui.stepButton("+")
            fun show() {
                shown.text = "$value / ${h.target} ${h.unit}".trim()
            }
            show()
            minus.setOnClickListener {
                if (value > 0) value--
                show()
            }
            plus.setOnClickListener {
                value++
                show()
            }
            row.addView(minus, LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)))
            row.addView(shown, LinearLayout.LayoutParams(0, WRAP, 1f))
            row.addView(plus, LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)))
            box.addView(row, LinearLayout.LayoutParams(MATCH, WRAP))
        } else {
            val cb = CheckBox(this)
            cb.text = getString(R.string.done_label)
            cb.textSize = 16f
            cb.isChecked = h.isDone(k)
            box.addView(cb)
            doneBox = cb
        }
        val skip = CheckBox(this)
        skip.text = getString(R.string.skip_label)
        skip.textSize = 15f
        skip.isChecked = h.isSkipped(k)
        box.addView(skip)
        val note = EditText(this)
        note.hint = getString(R.string.note_hint)
        note.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        note.setText(h.notes[k] ?: "")
        box.addView(note, LinearLayout.LayoutParams(MATCH, WRAP).also { it.topMargin = ui.dp(8) })

        AlertDialog.Builder(this)
            .setTitle(h.title() + " · " + d.format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault())))
            .setView(box)
            .setPositiveButton(R.string.save) { _, _ ->
                val v = if (h.isCount) value else if (doneBox?.isChecked == true) 1 else 0
                h.setCount(k, v)
                if (skip.isChecked && !h.isDone(k)) h.skips.add(k) else h.skips.remove(k)
                val t = note.text.toString().trim()
                if (t.isEmpty()) h.notes.remove(k) else h.notes[k] = t
                persist()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    // ---------------- add / edit habit ----------------

    private class EditState(
        var icon: String,
        var color: Int,
        var isCount: Boolean,
        var freq: Freq,
        val days: MutableSet<Int>,
        var perWeek: Int,
        var reminder: String
    )

    private fun editDialog(h: Habit?) {
        val st = EditState(
            icon = h?.icon ?: "",
            color = h?.color ?: Store.COLORS[habits.size % Store.COLORS.size],
            isCount = h?.isCount ?: false,
            freq = h?.freq ?: Freq.DAILY,
            days = (h?.days ?: (1..7).toMutableSet()).toMutableSet(),
            perWeek = h?.perWeek ?: 3,
            reminder = h?.reminder ?: ""
        )

        val scroll = ScrollView(this)
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(ui.dp(24), ui.dp(8), ui.dp(24), ui.dp(8))
        scroll.addView(box)

        val input = EditText(this)
        input.setSingleLine()
        input.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        input.hint = getString(R.string.name_hint)
        input.setText(h?.name ?: "")
        input.setSelection(input.text.length)
        box.addView(input, LinearLayout.LayoutParams(MATCH, WRAP))

        // Icon
        box.addView(ui.section(getString(R.string.icon)))
        val iconViews = mutableListOf<Pair<TextView, String>>()
        fun paintIcons() {
            for ((v, ic) in iconViews) {
                v.background = if (ic == st.icon) ui.rounded(ui.blend(ui.accent, ui.card, 0.15f), ui.dpf(10f), ui.accent, ui.dp(2)) else null
            }
        }
        for (rowStart in Store.ICONS.indices step 6) {
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            for (ic in Store.ICONS.copyOfRange(rowStart, minOf(rowStart + 6, Store.ICONS.size))) {
                val t = ui.tv(20f, ui.mute)
                t.text = if (ic.isEmpty()) "–" else ic
                t.gravity = Gravity.CENTER
                t.contentDescription = if (ic.isEmpty()) "No icon" else "Icon $ic"
                t.setOnClickListener {
                    st.icon = ic
                    paintIcons()
                }
                iconViews.add(t to ic)
                row.addView(t, LinearLayout.LayoutParams(0, ui.dp(42), 1f))
            }
            box.addView(row, LinearLayout.LayoutParams(MATCH, WRAP))
        }
        paintIcons()

        // Colour
        box.addView(ui.section(getString(R.string.colour)))
        val swatches = mutableListOf<Pair<View, Int>>()
        val dayViews = mutableListOf<Pair<TextView, Int>>()
        fun paintDays() {
            for ((v, n) in dayViews) {
                val sel = n in st.days
                v.background = ui.oval(if (sel) st.color else Color.TRANSPARENT, if (sel) 0 else ui.line, if (sel) 0 else ui.dp(1))
                v.setTextColor(if (sel) Color.WHITE else ui.mute)
            }
        }
        fun paintSwatches() {
            for ((v, c) in swatches) v.background = ui.oval(c, if (c == st.color) ui.ink else 0, if (c == st.color) ui.dp(3) else 0)
        }
        val swRow = LinearLayout(this)
        swRow.orientation = LinearLayout.HORIZONTAL
        for (c in Store.COLORS) {
            val sw = View(this)
            sw.contentDescription = "Colour"
            sw.setOnClickListener {
                st.color = c
                paintSwatches()
                paintDays()
            }
            swatches.add(sw to c)
            val frame = FrameLayout(this)
            frame.addView(sw, FrameLayout.LayoutParams(ui.dp(30), ui.dp(30), Gravity.CENTER))
            swRow.addView(frame, LinearLayout.LayoutParams(0, ui.dp(40), 1f))
        }
        box.addView(swRow, LinearLayout.LayoutParams(MATCH, WRAP))
        paintSwatches()

        // Type
        box.addView(ui.section(getString(R.string.type)))
        val typeGroup = RadioGroup(this)
        val rbCheck = RadioButton(this)
        rbCheck.id = View.generateViewId()
        rbCheck.text = getString(R.string.type_check)
        val rbCount = RadioButton(this)
        rbCount.id = View.generateViewId()
        rbCount.text = getString(R.string.type_count)
        typeGroup.addView(rbCheck)
        typeGroup.addView(rbCount)
        box.addView(typeGroup)
        val countRow = LinearLayout(this)
        countRow.orientation = LinearLayout.HORIZONTAL
        countRow.gravity = Gravity.CENTER_VERTICAL
        val targetIn = EditText(this)
        targetIn.inputType = InputType.TYPE_CLASS_NUMBER
        targetIn.hint = "8"
        targetIn.setText(if (h != null && h.isCount) h.target.toString() else "")
        val unitIn = EditText(this)
        unitIn.setSingleLine()
        unitIn.hint = getString(R.string.unit_hint)
        unitIn.setText(h?.unit ?: "")
        val per = ui.tv(15f, ui.mute)
        per.text = getString(R.string.per_day)
        countRow.addView(targetIn, LinearLayout.LayoutParams(ui.dp(64), WRAP))
        countRow.addView(unitIn, LinearLayout.LayoutParams(0, WRAP, 1f))
        countRow.addView(per)
        box.addView(countRow, LinearLayout.LayoutParams(MATCH, WRAP))
        typeGroup.check(if (st.isCount) rbCount.id else rbCheck.id)
        countRow.visibility = if (st.isCount) View.VISIBLE else View.GONE
        typeGroup.setOnCheckedChangeListener { _, id ->
            st.isCount = id == rbCount.id
            countRow.visibility = if (st.isCount) View.VISIBLE else View.GONE
        }

        // Schedule
        box.addView(ui.section(getString(R.string.schedule)))
        val schedGroup = RadioGroup(this)
        val rbDaily = RadioButton(this)
        rbDaily.id = View.generateViewId()
        rbDaily.text = getString(R.string.every_day)
        val rbDays = RadioButton(this)
        rbDays.id = View.generateViewId()
        rbDays.text = getString(R.string.specific_days)
        val rbWeekly = RadioButton(this)
        rbWeekly.id = View.generateViewId()
        rbWeekly.text = getString(R.string.times_per_week)
        schedGroup.addView(rbDaily)
        schedGroup.addView(rbDays)
        schedGroup.addView(rbWeekly)
        box.addView(schedGroup)

        val dayRow = LinearLayout(this)
        dayRow.orientation = LinearLayout.HORIZONTAL
        for (n in 1..7) {
            val t = ui.tv(13f, ui.mute, bold = true)
            t.text = DayOfWeek.of(n).getDisplayName(TextStyle.NARROW, Locale.getDefault())
            t.gravity = Gravity.CENTER
            t.setOnClickListener {
                if (n in st.days) st.days.remove(n) else st.days.add(n)
                paintDays()
            }
            dayViews.add(t to n)
            val frame = FrameLayout(this)
            frame.addView(t, FrameLayout.LayoutParams(ui.dp(34), ui.dp(34), Gravity.CENTER))
            dayRow.addView(frame, LinearLayout.LayoutParams(0, ui.dp(40), 1f))
        }
        box.addView(dayRow, LinearLayout.LayoutParams(MATCH, WRAP))
        paintDays()

        val weekRow = LinearLayout(this)
        weekRow.orientation = LinearLayout.HORIZONTAL
        weekRow.gravity = Gravity.CENTER_VERTICAL
        val wMinus = ui.stepButton("−")
        val wShown = ui.tv(17f, ui.ink, bold = true)
        wShown.gravity = Gravity.CENTER
        val wPlus = ui.stepButton("+")
        fun showWeek() {
            wShown.text = "${st.perWeek}× a week"
        }
        showWeek()
        wMinus.setOnClickListener {
            if (st.perWeek > 1) st.perWeek--
            showWeek()
        }
        wPlus.setOnClickListener {
            if (st.perWeek < 7) st.perWeek++
            showWeek()
        }
        weekRow.addView(wMinus, LinearLayout.LayoutParams(ui.dp(44), ui.dp(44)))
        weekRow.addView(wShown, LinearLayout.LayoutParams(0, WRAP, 1f))
        weekRow.addView(wPlus, LinearLayout.LayoutParams(ui.dp(44), ui.dp(44)))
        box.addView(weekRow, LinearLayout.LayoutParams(MATCH, WRAP))

        fun showSched() {
            dayRow.visibility = if (st.freq == Freq.DAYS) View.VISIBLE else View.GONE
            weekRow.visibility = if (st.freq == Freq.WEEKLY) View.VISIBLE else View.GONE
        }
        schedGroup.check(
            when (st.freq) {
                Freq.DAILY -> rbDaily.id
                Freq.DAYS -> rbDays.id
                Freq.WEEKLY -> rbWeekly.id
            }
        )
        showSched()
        schedGroup.setOnCheckedChangeListener { _, id ->
            st.freq = when (id) {
                rbDays.id -> Freq.DAYS
                rbWeekly.id -> Freq.WEEKLY
                else -> Freq.DAILY
            }
            showSched()
        }

        // Reminder
        box.addView(ui.section(getString(R.string.reminder)))
        val remRow = LinearLayout(this)
        remRow.orientation = LinearLayout.HORIZONTAL
        remRow.gravity = Gravity.CENTER_VERTICAL
        val remBtn = ui.chip("")
        val remOff = ui.tv(14f, ui.mute, bold = true)
        remOff.text = getString(R.string.turn_off)
        remOff.setPadding(ui.dp(14), ui.dp(10), ui.dp(14), ui.dp(10))
        fun showRem() {
            val on = Reminders.parse(st.reminder) != null
            remBtn.text = if (on) "Every day at ${Reminders.label(st.reminder)}" else getString(R.string.set_reminder)
            remOff.visibility = if (on) View.VISIBLE else View.GONE
        }
        showRem()
        remBtn.setOnClickListener {
            val t = Reminders.parse(st.reminder)
            TimePickerDialog(this, { _, hh, mm ->
                st.reminder = String.format(Locale.US, "%02d:%02d", hh, mm)
                showRem()
                askNotificationPermission()
            }, t?.hour ?: 8, t?.minute ?: 0, true).show()
        }
        remOff.setOnClickListener {
            st.reminder = ""
            showRem()
        }
        remRow.addView(remBtn, LinearLayout.LayoutParams(WRAP, ui.dp(40)))
        remRow.addView(remOff)
        box.addView(remRow, LinearLayout.LayoutParams(MATCH, WRAP))

        val builder = AlertDialog.Builder(this)
            .setTitle(if (h == null) R.string.new_habit else R.string.edit_habit)
            .setView(scroll)
            .setPositiveButton(if (h == null) R.string.add else R.string.save, null)
            .setNegativeButton(R.string.cancel, null)

        val extras = mutableListOf<Pair<TextView, () -> Unit>>()
        if (h != null) {
            box.addView(ui.section(getString(R.string.more_options)))
            val moves = LinearLayout(this)
            moves.orientation = LinearLayout.HORIZONTAL
            val options = listOf<Pair<String, () -> Unit>>(
                getString(R.string.move_up) to { move(h, -1) },
                getString(R.string.move_down) to { move(h, 1) },
                getString(R.string.archive) to {
                    h.archived = true
                    Reminders.cancelHabit(this, h.id)
                    persist()
                    Toast.makeText(this, "${h.name} archived", Toast.LENGTH_SHORT).show()
                }
            )
            for ((label, action) in options) {
                val t = ui.tv(15f, ui.accent, bold = true)
                t.text = label
                t.setPadding(0, ui.dp(12), ui.dp(20), ui.dp(12))
                moves.addView(t)
                extras.add(t to action)
            }
            box.addView(moves, LinearLayout.LayoutParams(WRAP, WRAP))
            builder.setNeutralButton(R.string.delete) { _, _ -> confirmDelete(h) }
        }

        val dialog = builder.create()
        for ((v, action) in extras) {
            v.setOnClickListener {
                action()
                dialog.dismiss()
            }
        }
        dialog.setOnShowListener {
            dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener {
                val n = input.text.toString().trim()
                if (n.isEmpty()) {
                    input.error = getString(R.string.name_needed)
                    return@setOnClickListener
                }
                var target = 1
                if (st.isCount) {
                    target = targetIn.text.toString().toIntOrNull() ?: 0
                    if (target < 2) {
                        targetIn.error = getString(R.string.target_needed)
                        return@setOnClickListener
                    }
                }
                if (st.freq == Freq.DAYS && st.days.isEmpty()) {
                    Toast.makeText(this, R.string.days_needed, Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                val habit = h ?: Habit("h" + System.currentTimeMillis().toString(36), n, st.color).also { habits.add(it) }
                habit.name = n
                habit.icon = st.icon
                habit.color = st.color
                habit.target = target
                habit.unit = if (st.isCount) unitIn.text.toString().trim() else ""
                habit.freq = st.freq
                habit.days.clear()
                habit.days.addAll(if (st.days.isEmpty()) (1..7).toSet() else st.days)
                habit.perWeek = st.perWeek
                habit.reminder = st.reminder
                persist()
                dialog.dismiss()
            }
        }
        dialog.show()
    }

    private fun move(h: Habit, dir: Int) {
        val active = habits.filter { !it.archived }
        val i = active.indexOf(h)
        val j = i + dir
        if (i < 0 || j < 0 || j >= active.size) return
        val other = active[j]
        val a = habits.indexOf(h)
        val b = habits.indexOf(other)
        habits[a] = other
        habits[b] = h
        persist()
    }

    private fun confirmDelete(h: Habit) {
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.delete_title, h.name))
            .setMessage(R.string.delete_body)
            .setPositiveButton(R.string.delete) { _, _ ->
                habits.remove(h)
                Reminders.cancelHabit(this, h.id)
                persist()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    // ---------------- settings, widget help, permission ----------------

    private fun settingsDialog() {
        var on = Settings.summaryOn(this)
        var time = Settings.summaryTime(this)
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(ui.dp(24), ui.dp(8), ui.dp(24), 0)
        val cb = CheckBox(this)
        cb.text = getString(R.string.summary_label)
        cb.textSize = 16f
        cb.isChecked = on
        box.addView(cb)
        val timeBtn = ui.chip("")
        fun showTime() {
            timeBtn.text = "At ${Reminders.label(time)}"
            timeBtn.alpha = if (on) 1f else 0.5f
        }
        showTime()
        cb.setOnCheckedChangeListener { _, c ->
            on = c
            showTime()
            if (c) askNotificationPermission()
        }
        timeBtn.setOnClickListener {
            val t = Reminders.parse(time)
            TimePickerDialog(this, { _, hh, mm ->
                time = String.format(Locale.US, "%02d:%02d", hh, mm)
                showTime()
            }, t?.hour ?: 21, t?.minute ?: 0, true).show()
        }
        box.addView(timeBtn, LinearLayout.LayoutParams(WRAP, ui.dp(40)).also { it.topMargin = ui.dp(6) })
        val tip = ui.tv(13f, ui.mute)
        tip.text = getString(R.string.reminder_tip)
        tip.setPadding(0, ui.dp(16), 0, ui.dp(8))
        box.addView(tip)
        AlertDialog.Builder(this)
            .setTitle(R.string.settings)
            .setView(box)
            .setPositiveButton(R.string.save) { _, _ -> Settings.setSummary(this, on, time) }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun widgetHelp() {
        val mgr = AppWidgetManager.getInstance(this)
        val b = AlertDialog.Builder(this)
            .setTitle(R.string.widget_help_title)
            .setMessage(R.string.widget_help_body)
            .setNegativeButton(R.string.ok, null)
        if (mgr.isRequestPinAppWidgetSupported) {
            b.setPositiveButton(R.string.try_auto) { _, _ ->
                mgr.requestPinAppWidget(ComponentName(this, HabitWidget::class.java), null, null)
            }
        }
        b.show()
    }

    private fun askNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 7)
        }
    }
}

/** Colours and small view helpers shared by the app screens. */
class Ui(private val a: Activity) {
    val dark = (a.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    val bg = if (dark) 0xFF0B1416.toInt() else 0xFFEEF5F6.toInt()
    val card = if (dark) 0xFF132124.toInt() else Color.WHITE
    val ink = if (dark) 0xFFE5F1EF.toInt() else 0xFF0F2421.toInt()
    val mute = if (dark) 0xFF8FA5A2.toInt() else 0xFF5B706E.toInt()
    val line = if (dark) 0xFF223539.toInt() else 0xFFDCE7E8.toInt()
    val accent = 0xFF0F8B80.toInt()

    fun dp(v: Int): Int = (v * a.resources.displayMetrics.density).toInt()
    fun dpf(v: Float): Float = v * a.resources.displayMetrics.density

    fun tv(size: Float, color: Int, bold: Boolean = false): TextView {
        val t = TextView(a)
        t.textSize = size
        t.setTextColor(color)
        if (bold) t.typeface = Typeface.DEFAULT_BOLD
        return t
    }

    fun chip(text: String): TextView {
        val t = tv(14f, ink, bold = true)
        t.text = text
        t.gravity = Gravity.CENTER
        t.setPadding(dp(16), 0, dp(16), 0)
        t.background = rounded(card, dpf(20f), line, dp(1))
        return t
    }

    fun section(text: String): TextView {
        val t = tv(13f, mute, bold = true)
        t.text = text
        t.setPadding(0, dp(16), 0, dp(4))
        return t
    }

    fun stepButton(text: String): TextView {
        val t = tv(22f, ink, bold = true)
        t.text = text
        t.gravity = Gravity.CENTER
        t.background = oval(Color.TRANSPARENT, line, dp(1))
        return t
    }

    fun rounded(fill: Int, radius: Float, stroke: Int, strokeWidth: Int): GradientDrawable {
        val d = GradientDrawable()
        d.setColor(fill)
        d.cornerRadius = radius
        if (strokeWidth > 0) d.setStroke(strokeWidth, stroke)
        return d
    }

    fun oval(fill: Int, stroke: Int, strokeWidth: Int): GradientDrawable {
        val d = GradientDrawable()
        d.shape = GradientDrawable.OVAL
        d.setColor(fill)
        if (strokeWidth > 0) d.setStroke(strokeWidth, stroke)
        return d
    }

    /** Mix colour x into y; t is the share of x. */
    fun blend(x: Int, y: Int, t: Float): Int {
        fun ch(p: Int, q: Int) = (p * t + q * (1 - t)).toInt()
        return Color.rgb(ch(Color.red(x), Color.red(y)), ch(Color.green(x), Color.green(y)), ch(Color.blue(x), Color.blue(y)))
    }
}
