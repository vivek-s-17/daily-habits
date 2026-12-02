package app.dailyhabits.tracker

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View
import java.time.LocalDate

/**
 * Calendar grid: columns are weeks (Monday on top). Filled = done, partly filled = some count,
 * outline = skipped (rest / sick day), faint = not done. Tapping a past day calls onDay.
 */
class HabitGrid(ctx: Context) : View(ctx) {
    var habit: Habit? = null
    var weeks = 20
    var onColor = 0
    var offColor = 0
    var todayOutline = 0
    var onDay: ((LocalDate) -> Unit)? = null

    private val density = resources.displayMetrics.density
    private val gap get() = if (weeks > 30) 2f * density else 3f * density
    private var cell = 0f
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    private fun start(): LocalDate = Logic.weekStart(LocalDate.now()).minusWeeks((weeks - 1).toLong())

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        cell = (w - gap * (weeks - 1)) / weeks
        setMeasuredDimension(w, (cell * 7 + gap * 6).toInt() + 2)
    }

    override fun onDraw(canvas: Canvas) {
        val h = habit ?: return
        val today = LocalDate.now()
        val s = start()
        val r = cell * 0.22f
        ring.strokeWidth = 1.5f * density
        val inset = ring.strokeWidth / 2
        for (col in 0 until weeks) {
            for (row in 0 until 7) {
                val d = s.plusDays((col * 7 + row).toLong())
                if (d.isAfter(today)) continue
                val k = d.toString()
                val x = col * (cell + gap)
                val y = row * (cell + gap)
                when {
                    h.isDone(k) -> {
                        fill.color = onColor
                        fill.alpha = 255
                    }
                    h.count(k) > 0 -> {
                        fill.color = onColor
                        fill.alpha = 90 + 120 * h.count(k) / h.target
                    }
                    else -> {
                        fill.color = offColor
                        fill.alpha = if (Logic.isScheduled(h, d)) 255 else 110
                    }
                }
                canvas.drawRoundRect(x, y, x + cell, y + cell, r, r, fill)
                if (h.isSkipped(k) && !h.isDone(k)) {
                    ring.color = onColor
                    canvas.drawRoundRect(x + inset, y + inset, x + cell - inset, y + cell - inset, r, r, ring)
                }
                if (d == today) {
                    ring.color = todayOutline
                    canvas.drawRoundRect(x + inset, y + inset, x + cell - inset, y + cell - inset, r, r, ring)
                }
            }
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (onDay == null) return super.onTouchEvent(event)
        when (event.action) {
            MotionEvent.ACTION_DOWN -> return true
            MotionEvent.ACTION_UP -> {
                val col = (event.x / (cell + gap)).toInt()
                val row = (event.y / (cell + gap)).toInt()
                if (col in 0 until weeks && row in 0..6) {
                    val d = start().plusDays((col * 7 + row).toLong())
                    if (!d.isAfter(LocalDate.now())) {
                        performClick()
                        onDay?.invoke(d)
                    }
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }
}

/** Progress ring for "done today". */
class RingView(ctx: Context) : View(ctx) {
    var done = 0
    var total = 0
    var trackColor = 0
    var accentColor = 0
    var inkColor = 0

    private val density = resources.displayMetrics.density
    private val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }

    override fun onDraw(canvas: Canvas) {
        val sw = 8f * density
        arc.strokeWidth = sw
        val rect = RectF(sw / 2, sw / 2, width - sw / 2, height - sw / 2)
        arc.color = trackColor
        canvas.drawArc(rect, 0f, 360f, false, arc)
        if (total > 0 && done > 0) {
            arc.color = accentColor
            canvas.drawArc(rect, -90f, 360f * done / total, false, arc)
        }
        label.color = inkColor
        label.textSize = 17f * density
        canvas.drawText("$done/$total", width / 2f, height / 2f - (label.descent() + label.ascent()) / 2, label)
    }
}

/** Simple vertical bar chart with a label under each bar and the value above it. */
class BarsView(ctx: Context) : View(ctx) {
    var values = IntArray(0)
    var labels = arrayOf<String>()
    var suffix = ""
    var barColor = 0
    var trackColor = 0
    var textColor = 0
    var maxValue = 0

    private val density = resources.displayMetrics.density
    private val bar = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), (130 * density).toInt())
    }

    override fun onDraw(canvas: Canvas) {
        val n = values.size
        if (n == 0) return
        val max = maxOf(1, if (maxValue > 0) maxValue else values.maxOrNull() ?: 1)
        val labelH = 18 * density
        val valueH = 18 * density
        val chartH = height - labelH - valueH
        val slot = width.toFloat() / n
        val bw = minOf(slot * 0.55f, 34 * density)
        val r = 5 * density
        text.textSize = 12 * density
        for (i in 0 until n) {
            val cx = slot * i + slot / 2
            val left = cx - bw / 2
            val top = valueH
            val bottom = valueH + chartH
            bar.color = trackColor
            canvas.drawRoundRect(left, top, left + bw, bottom, r, r, bar)
            val bh = chartH * values[i] / max
            if (bh > 0) {
                bar.color = barColor
                canvas.drawRoundRect(left, bottom - bh, left + bw, bottom, r, r, bar)
            }
            text.color = textColor
            canvas.drawText("${values[i]}$suffix", cx, bottom - bh - 5 * density, text)
            canvas.drawText(labels.getOrElse(i) { "" }, cx, height - 4 * density, text)
        }
    }
}
