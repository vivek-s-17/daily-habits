package app.dailyhabits.tracker

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View
import java.time.LocalDate

/** Calendar grid of the last WEEKS weeks: columns are weeks (Monday on top), filled squares are check-ins. */
class HabitGrid(ctx: Context) : View(ctx) {
    var habit: Habit? = null
    var onColor = 0
    var offColor = 0
    var todayOutline = 0
    var onToggle: ((String) -> Unit)? = null

    private val density = resources.displayMetrics.density
    private val gap = 3f * density
    private var cell = 0f
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    private fun start(): LocalDate {
        val t = LocalDate.now()
        return t.minusDays((t.dayOfWeek.value - 1).toLong()).minusWeeks((WEEKS - 1).toLong())
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        cell = (w - gap * (WEEKS - 1)) / WEEKS
        setMeasuredDimension(w, (cell * 7 + gap * 6).toInt() + 2)
    }

    override fun onDraw(canvas: Canvas) {
        val h = habit ?: return
        val today = LocalDate.now()
        val s = start()
        val r = cell * 0.22f
        ring.color = todayOutline
        ring.strokeWidth = 1.5f * density
        for (col in 0 until WEEKS) {
            for (row in 0 until 7) {
                val d = s.plusDays((col * 7 + row).toLong())
                if (d.isAfter(today)) continue
                val x = col * (cell + gap)
                val y = row * (cell + gap)
                fill.color = if (d.toString() in h.done) onColor else offColor
                canvas.drawRoundRect(x, y, x + cell, y + cell, r, r, fill)
                if (d == today) {
                    val i = ring.strokeWidth / 2
                    canvas.drawRoundRect(x + i, y + i, x + cell - i, y + cell - i, r, r, ring)
                }
            }
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.action) {
            MotionEvent.ACTION_DOWN -> return true
            MotionEvent.ACTION_UP -> {
                val col = (event.x / (cell + gap)).toInt()
                val row = (event.y / (cell + gap)).toInt()
                if (col in 0 until WEEKS && row in 0..6) {
                    val d = start().plusDays((col * 7 + row).toLong())
                    if (!d.isAfter(LocalDate.now())) {
                        performClick()
                        onToggle?.invoke(d.toString())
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

    companion object {
        const val WEEKS = 20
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
