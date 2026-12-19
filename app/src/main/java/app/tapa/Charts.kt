package app.tapa

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import kotlin.math.max
import kotlin.math.min

/*
 * Gráficos de la pestaña Uso. Marcas finas con el extremo redondeado, 2 dp de hueco entre
 * rellenos, ejes discretos y el valor al tocar (el equivalente táctil del tooltip).
 * Los textos van en los colores de texto; el color de una marca sólo dice qué es.
 */

private val BAR = android.graphics.Color.parseColor("#3A3A40")

/** Pastilla con el valor de lo que se ha tocado, centrada en x y por encima de top. */
private fun Canvas.tip(text: String, x: Float, top: Float, w: Float, d: Float, paint: Paint, bg: Paint) {
    val tw = paint.measureText(text) + 16 * d
    val left = (x - tw / 2).coerceIn(0f, w - tw)
    val r = RectF(left, top - 26 * d, left + tw, top - 4 * d)
    drawRoundRect(r, 8 * d, 8 * d, bg)
    drawText(text, r.centerX(), r.bottom - 7 * d, paint)
}

/** Barras verticales: días de la semana, horas del día… */
class BarChart(ctx: Context) : View(ctx) {
    private val d = ctx.resources.displayMetrics.density
    var values = LongArray(0)
    var labels: List<String> = emptyList()
    /** Barra en el color de acento (hoy, la hora actual). */
    var highlight = -1
    var average: Long? = null
    var goal: Long? = null
    /** Texto de la pastilla al tocar una barra. */
    var tipText: (Int) -> String = { Lock.dur(values[it]) }
    var onPick: ((Int) -> Unit)? = null
    var picked = -1
        set(v) { field = v; invalidate() }

    private val bar = Paint(Paint.ANTI_ALIAS_FLAG)
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; textSize = 11 * d; color = C.DIM; typeface = F.medium }
    private val tipPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; textSize = 12 * d; color = C.TEXT; typeface = F.medium }
    private val tipBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = C.SURFACE2 }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1 * d; pathEffect = DashPathEffect(floatArrayOf(4 * d, 4 * d), 0f) }
    private val small = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 10 * d; color = C.DIM; textAlign = Paint.Align.RIGHT }
    private val r = RectF()

    private val top get() = 30 * d
    private val bottom get() = height - (if (labels.any { it.isNotEmpty() }) 20 * d else 4 * d)
    private fun slot() = width.toFloat() / max(values.size, 1)

    override fun onDraw(c: Canvas) {
        if (values.isEmpty()) return
        val maxV = max(listOfNotNull(values.maxOrNull(), average, goal).maxOrNull() ?: 1L, 1L).toFloat()
        val slot = slot()
        val bw = min(slot * if (values.size > 12) 0.62f else 0.5f, 28 * d)
        val h = bottom - top
        values.forEachIndexed { i, v ->
            val cx = slot * i + slot / 2
            val bh = if (v > 0) max(v / maxV * h, 3 * d) else 0f
            bar.color = when { i == picked -> C.TEXT; i == highlight -> C.ACCENT; else -> BAR }
            if (bh > 0) {
                // extremo redondeado arriba, recto en la base
                r.set(cx - bw / 2, bottom - bh, cx + bw / 2, bottom)
                c.drawRoundRect(r, min(4 * d, bw / 2), min(4 * d, bw / 2), bar)
                c.drawRect(cx - bw / 2, bottom - min(bh, 4 * d), cx + bw / 2, bottom, bar)
            }
            labels.getOrNull(i)?.takeIf { it.isNotEmpty() }?.let {
                label.color = if (i == highlight || i == picked) C.TEXT else C.DIM
                c.drawText(it, cx, height - 4 * d, label)
            }
        }
        // la media se rotula a la derecha y el objetivo a la izquierda, para que no se pisen
        fun ref(v: Long?, color: Int, text: String, right: Boolean) {
            if (v == null || v <= 0) return
            val y = bottom - v / maxV * h
            line.color = color
            c.drawLine(0f, y, width.toFloat(), y, line)
            small.color = color
            small.textAlign = if (right) Paint.Align.RIGHT else Paint.Align.LEFT
            c.drawText(text, if (right) width.toFloat() else 0f, y - 4 * d, small)
        }
        ref(average, C.DIM, context.getString(R.string.chart_avg), right = true)
        ref(goal, C.OK, context.getString(R.string.chart_goal), right = false)
        if (picked in values.indices) c.tip(tipText(picked), slot * picked + slot / 2, top, width.toFloat(), d, tipPaint, tipBg)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (values.isEmpty()) return false
        if (e.action == MotionEvent.ACTION_DOWN) parent?.requestDisallowInterceptTouchEvent(false)
        if (e.action == MotionEvent.ACTION_UP) {
            val i = (e.x / slot()).toInt().coerceIn(0, values.size - 1)
            picked = if (picked == i) -1 else i
            performClick()
            if (picked >= 0) onPick?.invoke(i)
        }
        return true
    }

    override fun performClick(): Boolean = super.performClick()
}

/** La línea de un día de 00:00 a 24:00, con cada rato de uso pintado del color de su categoría. */
class DayTimeline(ctx: Context) : View(ctx) {
    private val d = ctx.resources.displayMetrics.density
    /** (inicio, fin, color) en ms desde el comienzo del día */
    var spans: List<Triple<Long, Long, Int>> = emptyList()
    /** Hora actual en ms desde el comienzo del día, o -1 si el día ya terminó. */
    var now = -1L
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = C.SURFACE2 }
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; textSize = 11 * d; color = C.DIM }
    private val r = RectF()
    private val day = 86_400_000f

    override fun onDraw(c: Canvas) {
        val barTop = 4 * d; val barBottom = height - 22 * d
        r.set(0f, barTop, width.toFloat(), barBottom)
        c.drawRoundRect(r, 6 * d, 6 * d, track)
        spans.forEach { (s, e, color) ->
            val x0 = s / day * width; val x1 = max(e / day * width, x0 + 1.5f * d)
            p.color = color
            c.drawRect(x0, barTop, x1, barBottom, p)
        }
        if (now >= 0) {
            p.color = C.TEXT
            val x = now / day * width
            c.drawRect(x - 1 * d, barTop - 3 * d, x + 1 * d, barBottom + 3 * d, p)
        }
        listOf(0, 6, 12, 18, 24).forEach { h ->
            val x = (h / 24f * width).coerceIn(10 * d, width - 10 * d)
            c.drawText("%02d".format(h % 24).let { if (h == 24) "24" else it }, x, height - 4 * d, label)
        }
    }
}

/**
 * Mapa de calor día × hora con puntos (el estilo de los widgets). Intensidad en un solo tono:
 * del gris del fondo al acento. Al tocar un punto, su día, su hora y el tiempo.
 */
class HourHeatmap(ctx: Context) : View(ctx) {
    private val d = ctx.resources.displayMetrics.density
    /** rows[i][h] = ms de uso */
    var rows: List<LongArray> = emptyList()
    var rowLabels: List<String> = emptyList()
    var tipText: (row: Int, hour: Int) -> String = { _, _ -> "" }
    private var picked: Pair<Int, Int>? = null
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 11 * d; color = C.DIM; typeface = F.medium }
    private val hourLabel = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 10 * d; color = C.DIM; textAlign = Paint.Align.CENTER }
    private val tipPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; textSize = 12 * d; color = C.TEXT; typeface = F.medium }
    private val tipBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = C.SURFACE2 }

    private val left get() = 22 * d
    private val top get() = 30 * d
    private fun cell() = (width - left) / 24f

    override fun onMeasure(w: Int, h: Int) {
        val width = MeasureSpec.getSize(w)
        val cell = (width - 22 * d) / 24f
        setMeasuredDimension(width, (30 * d + cell * max(rows.size, 1) + 18 * d).toInt())
    }

    override fun onDraw(c: Canvas) {
        val cell = cell()
        val maxV = max(rows.maxOfOrNull { it.maxOrNull() ?: 0L } ?: 0L, 1L).toFloat()
        rows.forEachIndexed { ri, row ->
            val cy = top + ri * cell + cell / 2
            rowLabels.getOrNull(ri)?.let { c.drawText(it, 0f, cy + 4 * d, label) }
            row.forEachIndexed { h, v ->
                val t = (v / maxV).coerceIn(0f, 1f)
                p.color = if (v <= 0) C.SURFACE2 else blend(C.SURFACE2, C.ACCENT, 0.25f + 0.75f * t)
                val rad = cell * (if (v <= 0) 0.22f else 0.26f + 0.12f * t)
                c.drawCircle(left + h * cell + cell / 2, cy, rad, p)
            }
        }
        listOf(0, 6, 12, 18).forEach { h -> c.drawText("%02d".format(h), left + h * cell + cell / 2, height - 4 * d, hourLabel) }
        picked?.let { (ri, h) ->
            p.color = C.TEXT
            val cx = left + h * cell + cell / 2; val cy = top + ri * cell + cell / 2
            p.style = Paint.Style.STROKE; p.strokeWidth = 1.5f * d
            c.drawCircle(cx, cy, cell * 0.45f, p); p.style = Paint.Style.FILL
            c.tip(tipText(ri, h), cx, top + ri * cell, width.toFloat(), d, tipPaint, tipBg)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.action == MotionEvent.ACTION_UP && rows.isNotEmpty()) {
            val h = ((e.x - left) / cell()).toInt().coerceIn(0, 23)
            val ri = ((e.y - top) / cell()).toInt().coerceIn(0, rows.size - 1)
            picked = if (picked == ri to h) null else ri to h
            invalidate(); performClick()
        }
        return true
    }

    override fun performClick(): Boolean = super.performClick()
}

/** Calendario del mes: un punto por día, más grande y más encendido cuanto más uso. */
class MonthCalendar(ctx: Context) : View(ctx) {
    private val d = ctx.resources.displayMetrics.density
    /** Días en orden, del más antiguo al de hoy: (día de la semana 0 = lunes, ms de uso o null si no hay datos) */
    var days: List<Pair<Int, Long?>> = emptyList()
    var headers: List<String> = emptyList()
    var goal: Long? = null
    var tipText: (Int) -> String = { "" }
    var onPick: ((Int) -> Unit)? = null
    private var picked = -1
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val head = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 11 * d; color = C.DIM; textAlign = Paint.Align.CENTER; typeface = F.medium }
    private val tipPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; textSize = 12 * d; color = C.TEXT; typeface = F.medium }
    private val tipBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = C.SURFACE2 }

    private fun cell() = width / 7f
    private val top get() = 44 * d
    private fun pos(i: Int): Pair<Int, Int> {
        val offset = days.firstOrNull()?.first ?: 0
        val k = i + offset
        return k % 7 to k / 7
    }

    override fun onMeasure(w: Int, h: Int) {
        val width = MeasureSpec.getSize(w)
        val weeks = ((days.size + (days.firstOrNull()?.first ?: 0)) + 6) / 7
        setMeasuredDimension(width, (44 * d + weeks * width / 7f * 0.78f + 6 * d).toInt())
    }

    override fun onDraw(c: Canvas) {
        val cell = cell(); val rowH = cell * 0.78f
        headers.forEachIndexed { i, s -> c.drawText(s, i * cell + cell / 2, top - 12 * d, head) }
        val maxV = max(days.maxOfOrNull { it.second ?: 0L } ?: 0L, 1L).toFloat()
        days.forEachIndexed { i, (_, v) ->
            val (col, row) = pos(i)
            val cx = col * cell + cell / 2; val cy = top + row * rowH + rowH / 2
            val t = ((v ?: 0L) / maxV).coerceIn(0f, 1f)
            p.style = Paint.Style.FILL
            p.color = when { v == null -> C.SURFACE; v <= 0 -> C.SURFACE2; else -> blend(C.SURFACE2, C.ACCENT, 0.25f + 0.75f * t) }
            c.drawCircle(cx, cy, rowH * (0.18f + 0.2f * t), p)
            if (v == null) { p.style = Paint.Style.STROKE; p.strokeWidth = 1 * d; p.color = C.SURFACE2; c.drawCircle(cx, cy, rowH * 0.18f, p) }
            // por debajo del objetivo: un anillo verde fino (con el texto de la pastilla, nunca sólo color)
            val g = goal
            if (g != null && v != null && v in 1..g) { p.style = Paint.Style.STROKE; p.strokeWidth = 1.5f * d; p.color = C.OK; c.drawCircle(cx, cy, rowH * 0.42f, p) }
            if (i == days.size - 1) { p.style = Paint.Style.STROKE; p.strokeWidth = 1.5f * d; p.color = C.TEXT; c.drawCircle(cx, cy, rowH * 0.46f, p) }
        }
        p.style = Paint.Style.FILL
        if (picked in days.indices) {
            val (col, row) = pos(picked)
            c.tip(tipText(picked), col * cell + cell / 2, top + row * rowH, width.toFloat(), d, tipPaint, tipBg)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.action == MotionEvent.ACTION_UP && days.isNotEmpty()) {
            val cell = cell(); val rowH = cell * 0.78f
            val col = (e.x / cell).toInt().coerceIn(0, 6); val row = ((e.y - top) / rowH).toInt().coerceAtLeast(0)
            val i = row * 7 + col - (days.firstOrNull()?.first ?: 0)
            if (i in days.indices) { picked = if (picked == i) -1 else i; invalidate(); performClick(); if (picked >= 0) onPick?.invoke(i) }
        }
        return true
    }

    override fun performClick(): Boolean = super.performClick()
}

/** Barra horizontal apilada (categorías), con 2 dp de hueco entre trozos y extremos redondeados. */
class StackBar(ctx: Context) : View(ctx) {
    private val d = ctx.resources.displayMetrics.density
    var parts: List<Pair<Int, Long>> = emptyList()
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()

    override fun onDraw(c: Canvas) {
        val total = parts.sumOf { it.second }.toFloat().takeIf { it > 0 } ?: return
        val gap = 2 * d
        val usable = width - gap * (parts.size - 1)
        var x = 0f
        parts.forEachIndexed { i, (color, v) ->
            val w = max(v / total * usable, 2 * d)
            p.color = color
            r.set(x, 0f, min(x + w, width.toFloat()), height.toFloat())
            val rad = height / 2f
            when {
                parts.size == 1 -> c.drawRoundRect(r, rad, rad, p)
                i == 0 -> { c.drawRoundRect(r, rad, rad, p); c.drawRect(r.centerX(), r.top, r.right, r.bottom, p) }
                i == parts.size - 1 -> { c.drawRoundRect(r, rad, rad, p); c.drawRect(r.left, r.top, r.centerX(), r.bottom, p) }
                else -> c.drawRect(r, p)
            }
            x += w + gap
        }
    }
}

/** Mezcla dos colores (t = 0 → a, t = 1 → b). */
fun blend(a: Int, b: Int, t: Float): Int {
    fun ch(s: Int) = ((a shr s and 0xFF) + ((b shr s and 0xFF) - (a shr s and 0xFF)) * t).toInt().coerceIn(0, 255)
    return (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
}
