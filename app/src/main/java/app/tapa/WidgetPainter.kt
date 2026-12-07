package app.tapa

import android.content.Context
import android.graphics.Paint
import android.graphics.RectF
import java.util.Calendar
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.roundToInt

/** Pinta cada tipo de widget en la matriz de puntos m, con los colores de su tema. */
class Painter(private val c: Context, private val m: DotMatrix, private val d: WData) {

    private fun s(id: Int, vararg a: Any) = c.s(id, *a)

    private fun hm(ms: Long): String {
        val m = (ms.coerceAtLeast(0) / 60_000).toInt()
        return "%d:%02d".format(m / 60, m % 60)
    }

    private fun signed(pct: Int) = "${if (pct > 0) "+" else "-"}${abs(pct)}"

    /** Fin del bloqueo y desde cuándo, si tiene fin. */
    private fun span(): Pair<Long, Long>? = when {
        d.st.timerUntil > 0 -> d.st.timerUntil to d.timerFrom
        d.st.scheduleEnd != null && !d.st.manual -> d.st.scheduleEnd!! to (d.lockedSince.takeIf { it > 0 } ?: d.now)
        else -> null
    }

    /** Anillo de puntos con etiqueta, número grande y pie. Base de los widgets cuadrados. */
    private fun dial(top: String, topColor: Int, big: String, bottom: String, n: Int, color: (Int) -> Int) {
        val cx = m.w / 2f; val cy = m.h / 2f
        val radius = min(m.w, m.h) / 2f - m.dp(16f)
        m.ring(cx, cy, radius, n, min(m.w, m.h) * 0.019f, color)
        m.label(top, cx, cy - radius * 0.40f, topColor, 9f, Paint.Align.CENTER, radius * 1.6f)
        val pitch = m.fit(big, radius * 1.25f, radius * 0.40f)
        m.dotsCentered(big, cx, cy - 3.5f * pitch, pitch)
        m.label(bottom, cx, cy + radius * 0.52f, m.GREY, 8.5f, Paint.Align.CENTER, radius * 1.6f)
    }

    fun status() {
        val st = d.st
        if (!st.locked) {
            dial(s(R.string.app_name), m.GREY, s(R.string.w_free_big), c.resources.getQuantityString(R.plurals.w_apps_listed, d.blocked, d.blocked), 40) {
                if (it == 0) m.ACC else m.OFF
            }
            return
        }
        val sp = span()
        if (sp == null) {
            dial(s(R.string.w_focusing), m.ACC, hm(d.now - d.lockedSince), s(R.string.w_until_key), 40) { m.ACC }
            return
        }
        val (end, from) = sp
        val lit = ceil((end - d.now).toDouble() / (end - from).coerceAtLeast(1) * 40).toInt()
        dial(s(R.string.w_focusing), m.ACC, hm(end - d.now + 59_999), s(if (st.timerUntil > 0) R.string.w_left else R.string.w_schedule), 40) {
            if (it < lit) m.ACC else m.OFF
        }
    }

    fun quick() {
        val st = d.st
        val pad = m.dp(18f)
        val leftW = m.w * 0.4f
        m.label(if (st.locked) s(R.string.w_focusing) else s(R.string.app_name), pad, m.h * 0.34f, if (st.locked) m.ACC else m.GREY, 9f, maxW = leftW - pad)
        val big = if (!st.locked) s(R.string.w_free_big) else span()?.let { hm(it.first - d.now + 59_999) } ?: hm(d.now - d.lockedSince)
        val pitch = m.fit(big, leftW - pad - m.dp(8f), m.h * 0.34f)
        m.dots(big, pad, m.h * 0.44f, pitch)

        if (st.locked) {
            val (l1, l2) = when {
                st.timerUntil > 0 -> s(R.string.w_until_time, Widgets.hhmm(st.timerUntil)) to s(R.string.w_or_tap_key)
                st.scheduleEnd != null && !st.manual -> s(R.string.w_schedule_until, Widgets.hhmm(st.scheduleEnd)) to s(R.string.w_or_tap_key)
                else -> s(R.string.w_tap_key) to s(R.string.w_to_exit)
            }
            m.label(l1, m.w - pad, m.h * 0.46f, m.ON, 10f, Paint.Align.RIGHT, m.w - leftW - pad)
            m.label(l2, m.w - pad, m.h * 0.46f + m.dp(14f), m.GREY, 9f, Paint.Align.RIGHT, m.w - leftW - pad)
            return
        }
        listOf("30M", "1H", s(R.string.w_key_btn)).forEachIndexed { i, t ->
            val cx = m.w * (0.5f + 0.2f * i)
            val cy = m.h / 2f
            val rad = min(m.w * 0.2f, m.h.toFloat()) * 0.36f
            if (i < 2) {
                m.ring(cx, cy, rad, 20, m.dp(1.5f)) { m.ON }
                m.label(t, cx, cy + m.dp(4f), m.ON, 11f, Paint.Align.CENTER, rad * 1.7f)
            } else {
                m.dot(cx, cy, rad + m.dp(1.5f), m.ACC)
                m.label(t, cx, cy + m.dp(3.5f), m.theme.onAccent(), 9f, Paint.Align.CENTER, rad * 1.8f)
            }
        }
    }

    fun free() {
        if (!d.usageOk) {
            dial(s(R.string.w_screen_free), m.GREY, "--:--", s(R.string.w_need_usage), 48) { m.OFF }
            return
        }
        val elapsed = (d.now - d.dayStart).coerceAtLeast(1)
        val free = (elapsed - d.today).coerceAtLeast(0)
        val red = (d.today.toDouble() / elapsed * 48).roundToInt()
        dial(s(R.string.w_screen_free), m.GREY, hm(free), s(R.string.w_today_pct, free * 100 / elapsed), 48) {
            if (it < 48 - red) m.ON else m.ACC
        }
    }

    private fun dayLetter(daysAgo: Int): String {
        val cal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -daysAgo) }
        return c.resources.getStringArray(R.array.day_letters)[(cal.get(Calendar.DAY_OF_WEEK) + 5) % 7]
    }

    private fun average(week: LongArray): Long {
        val past = week.take(6).filter { it > 0 }
        return if (past.isEmpty()) 0L else past.sum() / past.size
    }

    fun week() {
        val pad = m.dp(16f)
        val leftW = m.w * 0.38f
        val leftRoom = leftW - pad
        m.label(s(R.string.w_screen_today), pad, pad + m.dp(8f), m.GREY, 9f, maxW = leftRoom)
        val big = if (d.usageOk) hm(d.today) else "--:--"
        val pitch = m.fit(big, leftW - pad - m.dp(10f), m.h * 0.24f)
        m.dots(big, pad, pad + m.dp(18f), pitch)
        val avg = average(d.week)
        if (avg > 0) {
            m.label(s(R.string.w_avg, hm(avg)), pad, m.h - pad - m.dp(14f), m.GREY, 9f, maxW = leftRoom)
            val diff = ((d.today - avg) * 100 / avg).toInt()
            m.label(s(R.string.w_vs_avg, signed(diff)), pad, m.h - pad, if (diff > 0) m.ACC else m.ON, 9f, maxW = leftRoom)
        } else if (!d.usageOk) m.label(s(R.string.w_need_usage), pad, m.h - pad, m.GREY, 9f, maxW = leftRoom)

        // 7 columnas de 2 puntos con 1 de hueco
        val chartX = leftW + m.dp(6f)
        val chartW = m.w - pad - chartX
        val top = pad
        val bottom = m.h - pad - m.dp(16f)
        val p = chartW / 20f
        val rows = ((bottom - top) / p).toInt().coerceAtLeast(3)
        val max = d.week.max().coerceAtLeast(1)
        for (i in 0 until 7) {
            val v = d.week[i]
            val lit = if (v > 0) ceil(v.toDouble() / max * rows).toInt().coerceAtLeast(1) else 0
            val color = if (i == 6) m.ACC else m.ON
            val x = chartX + i * 3 * p
            m.column(x + p / 2, bottom - p / 2, p, rows, lit, color)
            m.column(x + p * 1.5f, bottom - p / 2, p, rows, lit, color)
            m.label(dayLetter(6 - i), x + p, m.h - pad, if (i == 6) m.ON else m.GREY, 9f, Paint.Align.CENTER)
        }
    }

    fun hours() {
        val pad = m.dp(16f)
        val half = (m.w - 2 * pad) / 2 - m.dp(6f)
        m.label(s(R.string.w_today_hours), pad, pad + m.dp(8f), m.GREY, 9f, maxW = half)
        m.label(if (d.usageOk) c.resources.getQuantityString(R.plurals.w_unlocks, d.unlocks, d.unlocks) else s(R.string.w_need_usage),
            m.w - pad, pad + m.dp(8f), m.ON, 9f, Paint.Align.RIGHT, half)
        val peak = d.hourly.indices.maxByOrNull { d.hourly[it] }?.takeIf { d.hourly[it] > 0 }
        val top = pad + m.dp(20f)
        val bottom = m.h - pad - m.dp(16f)
        val p = (m.w - 2 * pad) / 47f
        val rows = ((bottom - top) / p).toInt().coerceAtLeast(3)
        val nowHour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        for (hr in 0 until 24) {
            val lit = if (d.hourly[hr] > 0) ceil(d.hourly[hr] / 3_600_000.0 * rows).toInt().coerceIn(1, rows) else 0
            val x = pad + hr * 2 * p + p / 2
            val off = if (hr > nowHour) m.FAINT else m.OFF
            m.column(x, bottom - p / 2, p, rows, lit, if (hr == nowHour) m.ACC else m.ON, off)
        }
        listOf(0, 6, 12, 18).forEach { hr ->
            m.label("%02d".format(hr), pad + hr * 2 * p, m.h - pad, m.GREY, 8.5f)
        }
        peak?.let { m.label(s(R.string.w_peak, it), m.w - pad, m.h - pad, m.GREY, 8.5f, Paint.Align.RIGHT) }
    }

    fun limits() {
        val pad = m.dp(16f)
        m.label(s(R.string.w_limits_today), pad, pad + m.dp(8f), m.GREY, 9f)
        val list = d.limits
        if (list.isEmpty()) {
            m.label(s(R.string.w_no_limits), m.w / 2f, m.h / 2f, m.ON, 11f, Paint.Align.CENTER)
            m.label(s(R.string.w_tap_to_add), m.w / 2f, m.h / 2f + m.dp(16f), m.GREY, 9f, Paint.Align.CENTER)
            return
        }
        val top = pad + m.dp(18f)
        val rowH = m.dp(30f)
        val fits = ((m.h - pad - top) / rowH).toInt().coerceIn(1, 6)
        list.take(fits).forEachIndexed { i, (name, min, ms) ->
            val y = top + i * rowH
            val over = ms >= min * 60_000L
            val maxName = ((m.w - 2 * pad) * 0.6f / (m.labelWidth("M", 10f))).toInt().coerceAtLeast(4)
            m.label(name.take(maxName), pad, y + m.dp(10f), m.ON, 10f, maxW = (m.w - 2 * pad) * 0.58f)
            m.label("${ms / 60_000} / $min min", m.w - pad, y + m.dp(10f), if (over) m.ACC else m.GREY, 9f, Paint.Align.RIGHT, (m.w - 2 * pad) * 0.4f)
            val p = m.dp(6f)
            val n = ((m.w - 2 * pad) / p).toInt()
            val lit = if (over) n else (n * ms / (min * 60_000L)).toInt()
            m.bar(pad, y + m.dp(19f), m.w - 2 * pad, p, lit, if (over) m.ACC else m.ON)
        }
    }

    /** 2×2: etiqueta, número grande, una línea de detalle y la semana en 7 columnas (hoy en acento). */
    private fun square(label: String, labelColor: Int, big: String, sub: String, subColor: Int, week: LongArray) {
        val pad = m.dp(16f)
        m.label(label, pad, pad + m.dp(8f), labelColor, 9f)
        val pitch = m.fit(big, m.w - 2 * pad, m.h * 0.22f)
        m.dots(big, pad, pad + m.dp(18f), pitch)
        val statsY = pad + m.dp(18f) + 7 * pitch + m.dp(16f)
        m.label(sub, pad, statsY, subColor, 8.5f)
        val top = statsY + m.dp(10f)
        val bottom = m.h - pad
        val p = min((m.w - 2 * pad) / 13f, (bottom - top) / 5f)
        val max = week.max().coerceAtLeast(1)
        for (i in 0 until 7) {
            val v = week[i]
            val lit = if (v > 0) ceil(v.toDouble() / max * 5).toInt().coerceAtLeast(1) else 0
            m.column(pad + i * 2 * p + p / 2, bottom - p / 2, p, 5, lit, if (i == 6) m.ACC else m.ON)
        }
    }

    fun focus() =
        square(s(R.string.w_focus_today), m.ACC, hm(d.focusWeek[6]), s(R.string.w_avoided_stopped, d.avoided, d.attempts), m.GREY, d.focusWeek)

    fun todaySquare() {
        if (!d.usageOk) {
            square(s(R.string.w_screen_today), m.GREY, "--:--", s(R.string.w_need_usage), m.GREY, d.week)
            return
        }
        val avg = average(d.week)
        val (sub, color) = if (avg > 0) {
            val diff = ((d.today - avg) * 100 / avg).toInt()
            s(R.string.w_vs_avg, signed(diff)) to if (diff > 0) m.ACC else m.ON
        } else c.resources.getQuantityString(R.plurals.w_unlocks, d.unlocks, d.unlocks) to m.GREY
        square(s(R.string.w_screen_today), m.GREY, hm(d.today), sub, color, d.week)
    }

    // ── 2×1: etiqueta y número de puntos a la izquierda, gráfico cuadrado a la derecha ──

    private fun mini(label: String, labelColor: Int, big: String): RectF {
        val pad = m.dp(14f)
        val side = m.h - 2 * pad
        val gx = m.w - pad - side
        m.label(label, pad, pad + m.dp(8f), labelColor, 9f, maxW = gx - pad - m.dp(6f))
        val top = pad + m.dp(16f)
        val pitch = m.fit(big, gx - pad - m.dp(10f), m.h - pad - top)
        m.dots(big, pad, top + (m.h - pad - top - 7 * pitch) / 2, pitch)
        return RectF(gx, pad, gx + side, pad + side)
    }

    private fun miniRing(r: RectF, n: Int, color: (Int) -> Int) {
        val dotR = r.width() * 0.05f
        m.ring(r.centerX(), r.centerY(), r.width() / 2 - dotR, n, dotR, color)
    }

    /** 7 columnas de puntos que llenan el cuadro; la última (hoy) en acento. */
    private fun miniColumns(r: RectF, v: LongArray) {
        // cuadrícula 7×6 de puntos gordos, como el resto de minis
        val rows = 6
        val p = min(r.width() / 7f, r.height() / rows)
        val left = r.right - 7 * p
        val max = v.max().coerceAtLeast(1)
        for (i in v.indices) {
            val lit = if (v[i] > 0) ceil(v[i].toDouble() / max * rows).toInt().coerceAtLeast(1) else 0
            m.column(left + i * p + p / 2, r.bottom - p / 2, p, rows, lit, if (i == v.size - 1) m.ACC else m.ON)
        }
    }

    fun miniStatus() {
        val st = d.st
        if (!st.locked) {
            val r = mini(s(R.string.app_name), m.GREY, s(R.string.w_free_big))
            miniRing(r, 24) { if (it == 0) m.ACC else m.OFF }
            return
        }
        val sp = span()
        val r = mini(s(R.string.w_focusing), m.ACC, sp?.let { hm(it.first - d.now + 59_999) } ?: hm(d.now - d.lockedSince))
        val lit = sp?.let { (end, from) -> ceil((end - d.now).toDouble() / (end - from).coerceAtLeast(1) * 24).toInt() } ?: 24
        miniRing(r, 24) { if (it < lit) m.ACC else m.OFF }
    }

    fun miniQuick() {
        val st = d.st
        // el botón ocupa el 40 % derecho, igual que la zona táctil
        val pad = m.dp(14f)
        val bx = m.w * 0.6f
        m.label(if (st.locked) s(R.string.w_focusing) else s(R.string.app_name), pad, pad + m.dp(8f), if (st.locked) m.ACC else m.GREY, 9f, maxW = bx - pad)
        val big = if (!st.locked) s(R.string.w_free_big) else span()?.let { hm(it.first - d.now + 59_999) } ?: hm(d.now - d.lockedSince)
        val top = pad + m.dp(16f)
        val pitch = m.fit(big, bx - pad - m.dp(6f), m.h - pad - top)
        m.dots(big, pad, top + (m.h - pad - top - 7 * pitch) / 2, pitch)
        val cx = bx + (m.w - bx) / 2; val cy = m.h / 2f
        val rad = min(m.w - bx, m.h.toFloat()) / 2 - pad * 0.7f
        if (st.locked) {
            m.ring(cx, cy, rad, 20, m.dp(1.5f)) { m.ACC }
            m.label(s(R.string.w_key_btn), cx, cy + m.dp(3.5f), m.GREY, 8.5f, Paint.Align.CENTER)
        } else {
            m.dot(cx, cy, rad, m.ACC)
            m.label(s(R.string.w_key_btn), cx, cy + m.dp(3.5f), m.theme.onAccent(), 9f, Paint.Align.CENTER)
        }
    }

    fun miniFree() {
        if (!d.usageOk) {
            miniRing(mini(s(R.string.w_screen_free), m.GREY, "--:--"), 24) { m.OFF }
            return
        }
        val elapsed = (d.now - d.dayStart).coerceAtLeast(1)
        val free = (elapsed - d.today).coerceAtLeast(0)
        val red = (d.today.toDouble() / elapsed * 24).roundToInt()
        miniRing(mini(s(R.string.w_screen_free), m.GREY, hm(free)), 24) { if (it < 24 - red) m.ON else m.ACC }
    }

    fun miniToday() =
        miniColumns(mini(s(R.string.w_screen_today), m.GREY, if (d.usageOk) hm(d.today) else "--:--"), d.week)

    fun miniFocus() =
        miniColumns(mini(s(R.string.w_focus_today), m.ACC, hm(d.focusWeek[6])), d.focusWeek)

    /** Desbloqueos de hoy y una cuadrícula 5×5 con las 24 horas: encendida si usaste el móvil. */
    fun miniUnlocks() {
        val r = mini(s(R.string.w_unlocks_title), m.GREY, if (d.usageOk) "${d.unlocks}" else "--")
        val p = r.width() / 5f
        val nowHour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        for (hr in 0 until 24) {
            val color = when {
                hr == nowHour -> m.ACC
                hr > nowHour -> m.FAINT
                d.hourly[hr] >= 5 * 60_000L -> m.ON
                else -> m.OFF
            }
            m.dot(r.left + (hr % 5) * p + p / 2, r.top + (hr / 5) * p + p / 2, p * 0.36f, color)
        }
    }

    /** Hoy frente a ayer a la misma hora: dos columnas de puntos. Menos es mejor. */
    fun miniVs() {
        val y = d.yesterdaySoFar
        val diff = if (y > 0) ((d.today - y) * 100 / y).toInt() else null
        val big = diff?.let { "${signed(it)}%" } ?: "--"
        val r = mini(s(R.string.w_vs_yesterday), if (diff != null && diff > 0) m.ACC else m.GREY, big)
        val p = r.width() / 7f
        val rows = (r.height() / p).toInt()
        val max = maxOf(y, d.today).coerceAtLeast(1)
        fun col(i: Int, v: Long, color: Int) {
            val lit = if (v > 0) ceil(v.toDouble() / max * rows).toInt().coerceAtLeast(1) else 0
            for (k in 0 until 2) m.column(r.left + (i + k) * p + p / 2, r.bottom - p / 2, p, rows, lit, color)
        }
        col(1, y, m.ON)
        col(4, d.today, m.ACC)
    }

    /** La app que más se lleva hoy y su parte del total en un anillo. */
    fun miniTop() {
        val top = d.topApp
        if (top == null) {
            miniRing(mini(s(if (d.usageOk) R.string.w_top_app else R.string.w_need_usage), m.GREY, "--:--"), 24) { m.OFF }
            return
        }
        val (name, ms) = top
        val r = mini(name.take(12), m.ON, hm(ms))
        val lit = (ms.toDouble() / d.today.coerceAtLeast(1) * 24).roundToInt()
        miniRing(r, 24) { if (it < lit) m.ACC else m.OFF }
    }
}

/** Texto encima del botón de acento: blanco si el acento es oscuro, casi negro si es claro. */
private fun WTheme.onAccent() =
    if (android.graphics.Color.luminance(accent) < 0.5f) android.graphics.Color.WHITE else android.graphics.Color.parseColor("#141414")
