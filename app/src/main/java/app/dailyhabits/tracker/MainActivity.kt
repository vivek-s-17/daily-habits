package app.dailyhabits.tracker

import android.app.Activity
import android.app.AlertDialog
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.DialogInterface
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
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
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

class MainActivity : Activity() {
    companion object {
        const val ACTION_NEW_HABIT = "app.dailyhabits.tracker.NEW_HABIT"
    }

    private var habits = mutableListOf<Habit>()
    private lateinit var list: LinearLayout
    private lateinit var ring: RingView
    private lateinit var dateView: TextView

    private var bg = 0
    private var cardBg = 0
    private var ink = 0
    private var mute = 0
    private var line = 0
    private val accent = 0xFF0F8B80.toInt()

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
    private fun dpf(v: Float): Float = v * resources.displayMetrics.density

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val dark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        if (dark) {
            bg = 0xFF0B1416.toInt(); cardBg = 0xFF132124.toInt(); ink = 0xFFE5F1EF.toInt()
            mute = 0xFF8FA5A2.toInt(); line = 0xFF223539.toInt()
        } else {
            bg = 0xFFEEF5F6.toInt(); cardBg = Color.WHITE; ink = 0xFF0F2421.toInt()
            mute = 0xFF5B706E.toInt(); line = 0xFFDCE7E8.toInt()
        }

        val root = FrameLayout(this)
        root.setBackgroundColor(bg)

        val scroll = ScrollView(this)
        scroll.isFillViewport = true
        val content = LinearLayout(this)
        content.orientation = LinearLayout.VERTICAL
        content.setPadding(dp(16), dp(20), dp(16), dp(110))

        // Header: date + "Today" on the left, progress ring on the right
        val header = LinearLayout(this)
        header.orientation = LinearLayout.HORIZONTAL
        header.gravity = Gravity.CENTER_VERTICAL
        val titles = LinearLayout(this)
        titles.orientation = LinearLayout.VERTICAL
        dateView = tv(15f, mute)
        titles.addView(dateView)
        val title = tv(34f, ink, bold = true)
        title.text = getString(R.string.today)
        titles.addView(title)
        header.addView(titles, LinearLayout.LayoutParams(0, WRAP, 1f))
        ring = RingView(this)
        ring.trackColor = line
        ring.accentColor = accent
        ring.inkColor = ink
        header.addView(ring, LinearLayout.LayoutParams(dp(76), dp(76)))
        content.addView(header, LinearLayout.LayoutParams(MATCH, WRAP).also { it.bottomMargin = dp(18) })

        list = LinearLayout(this)
        list.orientation = LinearLayout.VERTICAL
        content.addView(list, LinearLayout.LayoutParams(MATCH, WRAP))

        // Offer to pin the widget straight from the app where the launcher supports it
        val mgr = AppWidgetManager.getInstance(this)
        val pin = tv(14f, accent, bold = true)
        pin.gravity = Gravity.CENTER
        pin.setPadding(dp(8), dp(14), dp(8), dp(14))
        pin.text = getString(R.string.pin_widget)
        pin.setOnClickListener { widgetHelp(mgr) }
        content.addView(pin, LinearLayout.LayoutParams(MATCH, WRAP))

        scroll.addView(content)
        root.addView(scroll, FrameLayout.LayoutParams(MATCH, MATCH))

        val add = tv(16f, bg, bold = true)
        add.text = getString(R.string.new_habit_button)
        add.gravity = Gravity.CENTER
        add.setPadding(dp(28), 0, dp(28), 0)
        add.background = rounded(ink, dpf(28f), 0, 0)
        add.elevation = dpf(6f)
        add.setOnClickListener { editDialog(null) }
        root.addView(
            add,
            FrameLayout.LayoutParams(WRAP, dp(56), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
                .also { it.bottomMargin = dp(20) }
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
        // Opened from the widget's "+ New habit" button
        if (intent?.action == ACTION_NEW_HABIT) {
            intent = Intent(this, MainActivity::class.java)
            editDialog(null)
        }
    }

    /** Some launchers (e.g. Xiaomi HyperOS) ignore the automatic request, so always show the manual steps too. */
    private fun widgetHelp(mgr: AppWidgetManager) {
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

    private fun render() {
        val today = LocalDate.now()
        val tk = today.toString()
        dateView.text = today.format(DateTimeFormatter.ofPattern("EEEE, MMMM d", Locale.getDefault()))
        ring.done = habits.count { tk in it.done }
        ring.total = habits.size
        ring.contentDescription = "${ring.done} of ${ring.total} habits done today"
        ring.invalidate()
        list.removeAllViews()
        if (habits.isEmpty()) {
            list.addView(emptyView(), LinearLayout.LayoutParams(MATCH, WRAP))
            return
        }
        for (h in habits) {
            list.addView(card(h, today), LinearLayout.LayoutParams(MATCH, WRAP).also { it.bottomMargin = dp(14) })
        }
    }

    private fun card(h: Habit, today: LocalDate): View {
        val tk = today.toString()
        val on = tk in h.done
        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.background = rounded(cardBg, dpf(22f), line, dp(1))
        card.setPadding(dp(16), dp(16), dp(16), dp(14))

        // Top row: check button, name + streak, edit
        val top = LinearLayout(this)
        top.orientation = LinearLayout.HORIZONTAL
        top.gravity = Gravity.CENTER_VERTICAL
        val chk = tv(24f, if (on) Color.WHITE else blend(h.color, cardBg, 0.45f), bold = true)
        chk.text = "✓"
        chk.gravity = Gravity.CENTER
        chk.tag = "chk_" + h.id
        chk.background = if (on) oval(h.color, 0, 0) else oval(Color.TRANSPARENT, h.color, dp(3))
        chk.contentDescription = (if (on) "Undo today for " else "Check in today for ") + h.name
        chk.setOnClickListener { toggle(h, tk) }
        top.addView(chk, LinearLayout.LayoutParams(dp(56), dp(56)))

        val meta = LinearLayout(this)
        meta.orientation = LinearLayout.VERTICAL
        meta.setPadding(dp(14), 0, dp(4), 0)
        val name = tv(19f, ink, bold = true)
        name.text = h.name
        meta.addView(name)
        val s = Store.streak(h, today)
        val sub = tv(14f, mute)
        sub.text = (if (s > 0) "$s-day streak" else "No current streak") + " · best ${Store.best(h)}"
        meta.addView(sub)
        top.addView(meta, LinearLayout.LayoutParams(0, WRAP, 1f))

        val more = tv(22f, mute, bold = true)
        more.text = "⋯"
        more.gravity = Gravity.CENTER
        more.contentDescription = "Edit ${h.name}"
        more.setOnClickListener { editDialog(h) }
        top.addView(more, LinearLayout.LayoutParams(dp(44), dp(44)))
        card.addView(top)

        // Last 7 days, tappable to fix a missed day
        val week = LinearLayout(this)
        week.orientation = LinearLayout.HORIZONTAL
        for (i in 6 downTo 0) {
            val d = today.minusDays(i.toLong())
            val k = d.toString()
            val done = k in h.done
            val letter = d.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.getDefault())
            val num = d.dayOfMonth.toString()
            val span = SpannableString("$letter\n$num")
            val from = letter.length + 1
            span.setSpan(StyleSpan(Typeface.BOLD), from, span.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            span.setSpan(RelativeSizeSpan(1.3f), from, span.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            span.setSpan(ForegroundColorSpan(if (done) Color.WHITE else ink), from, span.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            val cell = tv(12f, if (done) 0xDDFFFFFF.toInt() else mute)
            cell.text = span
            cell.gravity = Gravity.CENTER
            val stroke = when {
                done -> 0
                i == 0 -> h.color
                else -> line
            }
            cell.background = rounded(if (done) h.color else Color.TRANSPARENT, dpf(12f), stroke, if (i == 0) dp(2) else dp(1))
            cell.contentDescription = d.format(DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.getDefault())) +
                if (done) ", done" else ", not done"
            cell.setOnClickListener { toggle(h, k) }
            week.addView(cell, LinearLayout.LayoutParams(0, dp(50), 1f).also { if (i != 6) it.marginStart = dp(6) })
        }
        card.addView(week, LinearLayout.LayoutParams(MATCH, WRAP).also {
            it.topMargin = dp(14)
            it.bottomMargin = dp(12)
        })

        // 20-week grid
        val grid = HabitGrid(this)
        grid.habit = h
        grid.onColor = h.color
        grid.offColor = blend(h.color, line, 0.12f)
        grid.todayOutline = ink
        grid.onToggle = { k -> toggle(h, k) }
        card.addView(grid, LinearLayout.LayoutParams(MATCH, WRAP))

        val from = today.minusDays((HabitGrid.WEEKS * 7 - 1).toLong()).toString()
        val total = h.done.count { it >= from && it <= tk }
        val foot = LinearLayout(this)
        foot.orientation = LinearLayout.HORIZONTAL
        foot.setPadding(0, dp(10), 0, 0)
        val left = tv(13f, mute)
        left.text = "$total check-ins in ${HabitGrid.WEEKS} weeks"
        foot.addView(left, LinearLayout.LayoutParams(0, WRAP, 1f))
        val right = tv(13f, mute)
        right.text = "This month: ${Store.monthCount(h, today)}"
        foot.addView(right)
        card.addView(foot)
        return card
    }

    private fun emptyView(): View {
        val v = tv(16f, mute)
        val head = getString(R.string.empty_title)
        val span = SpannableString(head + "\n" + getString(R.string.empty_body))
        span.setSpan(StyleSpan(Typeface.BOLD), 0, head.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        span.setSpan(RelativeSizeSpan(1.25f), 0, head.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        span.setSpan(ForegroundColorSpan(ink), 0, head.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        v.text = span
        v.gravity = Gravity.CENTER
        v.setPadding(dp(20), dp(48), dp(20), dp(48))
        val d = GradientDrawable()
        d.cornerRadius = dpf(22f)
        d.setStroke(dp(2), line, dpf(8f), dpf(6f))
        v.background = d
        return v
    }

    private fun toggle(h: Habit, k: String) {
        val wasOn = k in h.done
        if (wasOn) h.done.remove(k) else h.done.add(k)
        Store.save(this, habits)
        render()
        if (!wasOn && k == LocalDate.now().toString()) {
            list.findViewWithTag<View>("chk_" + h.id)?.let { bounce(it) }
        }
    }

    private fun bounce(v: View) {
        v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        v.scaleX = 0.75f
        v.scaleY = 0.75f
        v.animate().scaleX(1f).scaleY(1f).setDuration(380).setInterpolator(OvershootInterpolator(3f)).start()
    }

    private fun persist() {
        Store.save(this, habits)
        render()
    }

    private fun editDialog(h: Habit?) {
        var color = h?.color ?: Store.COLORS[habits.size % Store.COLORS.size]
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(24), dp(8), dp(24), 0)

        val input = EditText(this)
        input.setSingleLine()
        input.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        input.hint = getString(R.string.name_hint)
        input.setText(h?.name ?: "")
        input.setSelection(input.text.length)
        box.addView(input, LinearLayout.LayoutParams(MATCH, WRAP))

        val swatches = mutableListOf<Pair<View, Int>>()
        fun paintSwatches() {
            for ((v, c) in swatches) v.background = oval(c, if (c == color) ink else 0, if (c == color) dp(3) else 0)
        }
        for (rowStart in 0 until Store.COLORS.size step 4) {
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            for (c in Store.COLORS.copyOfRange(rowStart, minOf(rowStart + 4, Store.COLORS.size))) {
                val sw = View(this)
                sw.contentDescription = "Colour"
                sw.setOnClickListener {
                    color = c
                    paintSwatches()
                }
                swatches.add(sw to c)
                row.addView(sw, LinearLayout.LayoutParams(dp(40), dp(40)).also { it.marginEnd = dp(14) })
            }
            box.addView(row, LinearLayout.LayoutParams(WRAP, WRAP).also { it.topMargin = dp(14) })
        }
        paintSwatches()

        val builder = AlertDialog.Builder(this)
            .setTitle(if (h == null) R.string.new_habit else R.string.edit_habit)
            .setView(box)
            .setPositiveButton(if (h == null) R.string.add else R.string.save, null)
            .setNegativeButton(R.string.cancel, null)

        if (h != null) {
            val moves = LinearLayout(this)
            moves.orientation = LinearLayout.HORIZONTAL
            val up = tv(15f, accent, bold = true)
            up.text = getString(R.string.move_up)
            up.setPadding(0, dp(12), dp(24), dp(12))
            val down = tv(15f, accent, bold = true)
            down.text = getString(R.string.move_down)
            down.setPadding(0, dp(12), dp(24), dp(12))
            moves.addView(up)
            moves.addView(down)
            box.addView(moves, LinearLayout.LayoutParams(WRAP, WRAP).also { it.topMargin = dp(10) })
            up.setOnClickListener { move(h, -1) }
            down.setOnClickListener { move(h, 1) }
            builder.setNeutralButton(R.string.delete) { _, _ -> confirmDelete(h) }
        }

        val dialog = builder.create()
        dialog.setOnShowListener {
            dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener {
                val n = input.text.toString().trim()
                if (n.isEmpty()) {
                    input.error = getString(R.string.name_needed)
                    return@setOnClickListener
                }
                if (h == null) {
                    habits.add(Habit("h" + System.currentTimeMillis().toString(36), n, color, mutableSetOf()))
                } else {
                    h.name = n
                    h.color = color
                }
                persist()
                dialog.dismiss()
            }
        }
        dialog.show()
    }

    private fun move(h: Habit, dir: Int) {
        val i = habits.indexOf(h)
        val j = i + dir
        if (i < 0 || j < 0 || j >= habits.size) return
        habits[i] = habits[j]
        habits[j] = h
        persist()
    }

    private fun confirmDelete(h: Habit) {
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.delete_title, h.name))
            .setMessage(R.string.delete_body)
            .setPositiveButton(R.string.delete) { _, _ ->
                habits.remove(h)
                persist()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    // ---- small view helpers ----

    private fun tv(size: Float, color: Int, bold: Boolean = false): TextView {
        val t = TextView(this)
        t.textSize = size
        t.setTextColor(color)
        if (bold) t.typeface = Typeface.DEFAULT_BOLD
        return t
    }

    private fun rounded(fill: Int, radius: Float, stroke: Int, strokeWidth: Int): GradientDrawable {
        val d = GradientDrawable()
        d.setColor(fill)
        d.cornerRadius = radius
        if (strokeWidth > 0) d.setStroke(strokeWidth, stroke)
        return d
    }

    private fun oval(fill: Int, stroke: Int, strokeWidth: Int): GradientDrawable {
        val d = GradientDrawable()
        d.shape = GradientDrawable.OVAL
        d.setColor(fill)
        if (strokeWidth > 0) d.setStroke(strokeWidth, stroke)
        return d
    }

    /** Mix colour a into b; t is the share of a. */
    private fun blend(a: Int, b: Int, t: Float): Int {
        fun ch(x: Int, y: Int) = (x * t + y * (1 - t)).toInt()
        return Color.rgb(
            ch(Color.red(a), Color.red(b)),
            ch(Color.green(a), Color.green(b)),
            ch(Color.blue(a), Color.blue(b))
        )
    }
}
