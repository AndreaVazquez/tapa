package app.tapa

import android.content.Intent
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import kotlin.concurrent.thread
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Pestaña Uso: vista de día, semana o mes, con desglose por horas, categorías y apps,
 * un informe con lo más destacado y la ficha de cada app.
 */
class StatsPage(private val a: MainActivity, private val box: LinearLayout) {
    private var mode = DAY
    /** Día (o final de la semana) que se está viendo: 0 = hoy. */
    private var ago = 0
    private val content = a.col()
    private val store = Store(a)
    private var generation = 0
    private lateinit var seg: Segmented

    companion object {
        const val DAY = 0
        const val WEEK = 1
        const val MONTH = 2
        /** Hasta dónde se puede ir hacia atrás (los días sin datos salen vacíos). */
        const val MAX_AGO = 59
    }

    init {
        seg = a.segmented(listOf(a.s(R.string.st_day), a.s(R.string.st_week), a.s(R.string.st_month)), DAY) { i -> mode = i; ago = 0; load() }
        box.addView(seg.view, lp().apply { topMargin = a.dp(20) })
        box.addView(content, lp())
    }

    private val loc get() = a.resources.configuration.locales[0]
    private fun fmt(pattern: String, t: Long) =
        SimpleDateFormat(android.text.format.DateFormat.getBestDateTimePattern(loc, pattern), loc).format(Date(t))
    private fun hhmm(t: Long) = fmt("Hm", t)
    private fun letters() = a.resources.getStringArray(R.array.day_letters)
    private fun weekday(t: Long) = (Calendar.getInstance().apply { timeInMillis = t }.get(Calendar.DAY_OF_WEEK) + 5) % 7
    private fun dayName(d: DayStats) = when (d.ago) {
        0 -> a.s(R.string.today); 1 -> a.s(R.string.st_yesterday)
        else -> fmt("EEEEdMMM", d.start).replaceFirstChar { it.uppercase(loc) }
    }
    /** Como Lock.dur, pero con segundos por debajo de un minuto (en estadísticas «0 min» no dice nada). */
    private fun dur(ms: Long) = if (ms in 1 until 60_000) "${ms / 1000} s" else Lock.dur(ms)
    private fun durShort(ms: Long) = if (ms in 1 until 60_000) "${ms / 1000} s" else Lock.durShort(ms)
    private fun pct(part: Long, whole: Long) = if (whole > 0) (part * 100 / whole).toInt() else 0
    private fun change(now: Long, before: Long) = if (before > 0) ((now - before) * 100 / before).toInt() else null

    fun load() {
        if (!Usage.hasPermission(a)) { noPermission(); return }
        val g = ++generation
        content.removeAllViews()
        content.addView(a.text(a.s(R.string.st_loading), 14f, C.DIM).apply { setPadding(a.dp(4), a.dp(28), 0, 0) })
        val m = mode; val from = ago
        thread {
            Usage.invalidate()
            val days = when (m) {
                DAY -> Stats.days(a, from, 8)
                WEEK -> Stats.days(a, from, 14)
                else -> Stats.days(a, 0, 60)
            }
            a.runOnUiThread {
                if (g != generation) return@runOnUiThread
                content.removeAllViews()
                when (m) { DAY -> day(days); WEEK -> week(days); else -> month(days) }
                content.fadeIn()
            }
        }
    }

    private fun noPermission() {
        content.removeAllViews()
        val c = a.card().margins(t = a.dp(24))
        c.addView(a.icon(R.drawable.ic_chart, C.ACCENT, 28))
        c.addView(a.text(a.s(R.string.usage_need_t), 18f, font = F.medium).apply { setPadding(0, a.dp(14), 0, a.dp(6)) })
        c.addView(a.text(a.s(R.string.usage_need_s), 14f, C.DIM))
        c.addView(a.button(a.s(R.string.grant_access)) { a.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }.margins(t = a.dp(18)))
        content.addView(c)
    }

    // ═══════════ Piezas ═══════════

    private fun section(title: String, sub: String? = null) {
        content.addView(a.section(title))
        if (sub != null) content.addView(a.text(sub, 13f, C.DIM).apply { setPadding(a.dp(4), 0, a.dp(4), a.dp(12)) })
    }

    /** ‹ título › para moverse por días o semanas. */
    private fun navigator(title: String, step: Int) {
        val r = a.row().apply { setPadding(0, a.dp(16), 0, 0) }
        fun arrow(text: String, enabled: Boolean, f: () -> Unit) = a.text(text, 22f, if (enabled) C.TEXT else C.FAINT, F.light).apply {
            gravity = Gravity.CENTER; setPadding(a.dp(14), a.dp(4), a.dp(14), a.dp(4))
            if (enabled) { background = ripple(null, a.dpf(14)); tap(f = f) }
        }
        r.addView(arrow("‹", ago + step <= MAX_AGO) { ago += step; load() })
        r.addView(a.text(title, 16f, font = F.medium).apply { gravity = Gravity.CENTER }, lp(0, weight = 1f))
        r.addView(arrow("›", ago > 0) { ago = maxOf(0, ago - step); load() })
        content.addView(r, lp())
    }

    /** Número grande con su comparación debajo. */
    private fun hero(caption: String, total: Long, compare: Pair<Int, String>?, extra: (LinearLayout) -> Unit = {}) {
        val c = a.card(22).margins(t = a.dp(16))
        c.addView(a.caption(caption))
        c.addView(a.text(dur(total), 46f, font = F.light).apply { setPadding(0, a.dp(10), 0, a.dp(8)) })
        compare?.let { (diff, text) ->
            val line = a.row()
            line.addView(a.text("${if (diff > 0) "+" else "−"}${abs(diff)} %", 14f, if (diff <= 0) C.OK else C.ACCENT, F.medium))
            line.addView(a.text("  $text", 14f, C.DIM), lp(0, weight = 1f))
            c.addView(line)
        }
        extra(c)
        content.addView(c)
    }

    /** Barra de progreso hacia el objetivo diario, o la invitación a poner uno. */
    private fun goalBlock(c: LinearLayout, used: Long, average: Boolean = false) {
        val goal = store.screenGoal
        if (goal <= 0) {
            c.addView(a.text(a.s(R.string.st_set_goal), 14f, C.ACCENT, F.medium).apply { setPadding(0, a.dp(14), 0, 0); tap { pickGoal() } })
            return
        }
        val limit = goal * 60_000L
        val over = used > limit
        val track = a.row().apply { background = rounded(C.SURFACE2, a.dpf(3)) }
        val f = (used.toFloat() / limit).coerceIn(0f, 1f)
        track.addView(View(a).apply { background = rounded(if (over) C.ACCENT else C.TEXT, a.dpf(3)) }, LinearLayout.LayoutParams(0, a.dp(6), f))
        track.addView(View(a), LinearLayout.LayoutParams(0, a.dp(6), 1f - f))
        c.addView(track, lp().apply { topMargin = a.dp(16) })
        val g = MainActivity.shortDur(goal)
        val text = when {
            average && over -> a.s(R.string.st_goal_avg_over, g, dur(used - limit))
            average -> a.s(R.string.st_goal_avg_under, g, dur(limit - used))
            over -> a.s(R.string.st_goal_over, g, dur(used - limit))
            else -> a.s(R.string.st_goal_left, g, dur(limit - used))
        }
        c.addView(a.text(text, 13f, C.DIM).apply { setPadding(0, a.dp(8), 0, 0); tap { pickGoal() } })
    }

    private fun pickGoal() = a.pickGoal { load() }

    /**
     * Rejilla de cifras de dos en dos: (valor, título, detalle). Todas las tarjetas miden lo mismo:
     * la línea de detalle se reserva aunque esté vacía, y las de una fila se estiran a la más alta.
     */
    private fun grid(items: List<Triple<String, String, String?>>) {
        items.chunked(2).forEachIndexed { ri, pair ->
            val r = a.row().apply { gravity = Gravity.TOP }
            pair.forEachIndexed { i, (v, k, sub) ->
                val c = a.card(16)
                c.addView(a.text(v, 22f, font = F.medium).apply { maxLines = 1 })
                c.addView(a.text(k, 12f, C.DIM).apply { setPadding(0, a.dp(6), 0, 0); maxLines = 1 })
                c.addView(a.text(sub ?: " ", 12f, C.FAINT).apply { setPadding(0, a.dp(3), 0, 0); maxLines = 1 })
                r.addView(c, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply { if (i == 0 && pair.size > 1) rightMargin = a.dp(10) })
            }
            if (pair.size == 1) r.addView(View(a), lp(0, weight = 1f).apply { leftMargin = a.dp(10) })
            content.addView(r, lp().apply { topMargin = a.dp(10) })
        }
    }

    private fun chartCard(view: View, height: Int? = null, top: View? = null, bottom: View? = null): LinearLayout {
        val c = a.card(16)
        top?.let { c.addView(it, lp().apply { bottomMargin = a.dp(8) }) }
        c.addView(view, if (height != null) lp(h = a.dp(height)) else lp())
        bottom?.let { c.addView(it, lp().apply { topMargin = a.dp(12) }) }
        content.addView(c)
        return c
    }

    /** Categorías: barra apilada y lista con tiempo y porcentaje (el color nunca va solo). */
    private fun categories(perApp: Map<String, Long>) {
        val cats = Stats.byCategory(a, perApp)
        if (cats.isEmpty()) return
        section(a.s(R.string.st_categories))
        val total = cats.sumOf { it.second }
        val list = a.col()
        cats.sortedByDescending { it.second }.forEach { (cat, ms) ->
            val r = a.row().apply { setPadding(0, a.dp(7), 0, a.dp(7)) }
            r.addView(View(a).apply { background = rounded(Stats.color(cat), a.dpf(5)) }, LinearLayout.LayoutParams(a.dp(10), a.dp(10)).apply { rightMargin = a.dp(12) })
            r.addView(a.text(Stats.categoryName(a, cat), 14f), lp(0, weight = 1f))
            r.addView(a.text(dur(ms), 14f, font = F.medium))
            r.addView(a.text("${pct(ms, total)} %", 13f, C.DIM).apply { gravity = Gravity.END }, LinearLayout.LayoutParams(a.dp(52), -2))
            list.addView(r)
        }
        chartCard(StackBar(a).apply { parts = cats.map { Stats.color(it.first) to it.second } }, 12, bottom = list)
    }

    /** Lista de apps con tiempo, porcentaje y, si hay, aperturas o tendencia. */
    private fun appList(perApp: Map<String, Long>, dayAgo: Int, detail: (String) -> String?) {
        val sorted = perApp.entries.sortedByDescending { it.value }
        if (sorted.isEmpty()) return
        val total = sorted.sumOf { it.value }
        val top = sorted.first().value
        val list = a.card(0)
        var shown = 0
        fun add(n: Int) {
            sorted.drop(shown).take(n).forEach { (pkg, ms) ->
                if (list.childCount > 0) list.addView(a.divider().margins(l = a.dp(70)))
                val r = a.row().apply { setPadding(a.dp(18), a.dp(14), a.dp(18), a.dp(14)); background = ripple(null, a.dpf(22)) }
                r.addView(ImageView(a).apply { setImageDrawable(a.appIcon(pkg)) }, LinearLayout.LayoutParams(a.dp(36), a.dp(36)).apply { rightMargin = a.dp(16) })
                val cc = a.col()
                val line = a.row()
                line.addView(a.text(a.appName(pkg), 15f).apply { setSingleLine(true) }, lp(0, weight = 1f))
                line.addView(a.text(dur(ms), 13f, C.TEXT, F.medium))
                cc.addView(line)
                val sub = listOfNotNull("${pct(ms, total)} %", detail(pkg)).joinToString("  ·  ")
                cc.addView(a.text(sub, 12f, C.DIM).apply { setPadding(0, a.dp(3), 0, 0) })
                val track = a.row().apply { background = rounded(C.SURFACE2, a.dpf(3)) }
                track.addView(View(a).apply { background = rounded(Stats.color(Stats.category(a, pkg)), a.dpf(3)) }, LinearLayout.LayoutParams(0, a.dp(5), ms.toFloat() / top))
                track.addView(View(a), LinearLayout.LayoutParams(0, a.dp(5), 1f - ms.toFloat() / top))
                cc.addView(track, lp().apply { topMargin = a.dp(8) })
                r.addView(cc, lp(0, weight = 1f))
                r.tap { appDetail(pkg, dayAgo) }
                list.addView(r)
            }
            shown = minOf(sorted.size, shown + n)
        }
        add(8)
        content.addView(list)
        if (sorted.size > shown) {
            val more = a.text(a.s(R.string.st_show_all, sorted.size), 14f, C.ACCENT, F.medium).apply { setPadding(a.dp(4), a.dp(12), 0, 0) }
            more.tap { add(sorted.size); more.visibility = View.GONE }
            content.addView(more)
        }
    }

    /** Lista de frases del informe, cada una con su icono. */
    private fun report(lines: List<Pair<Int, String>>) {
        if (lines.isEmpty()) return
        val c = a.card(18)
        lines.forEachIndexed { i, (icon, text) ->
            val r = a.row().apply { gravity = Gravity.TOP; setPadding(0, if (i == 0) 0 else a.dp(14), 0, 0) }
            r.addView(a.icon(icon, C.ACCENT, 18).margins(r = a.dp(14), t = a.dp(1)))
            r.addView(a.text(text, 14f), lp(0, weight = 1f))
            c.addView(r)
        }
        content.addView(c)
    }

    private fun export(days: List<DayStats>, title: String) {
        content.addView(a.button(a.s(R.string.st_export), Btn.SECONDARY) { a.shareCsv(days, title) }.margins(t = a.dp(24)))
    }

    // ═══════════ Día ═══════════

    private fun day(days: List<DayStats>) {
        val d = days[0]
        navigator(dayName(d), 1)
        if (d.empty) { emptyDay(); return }
        val before = days.drop(1).filter { !it.empty }
        val avg = if (before.isEmpty()) 0L else before.sumOf { it.total } / before.size
        hero(a.s(R.string.st_screen_time), d.total, change(d.total, avg)?.let { it to a.s(R.string.st_vs_avg, dur(avg)) }) { goalBlock(it, d.total) }

        val opens = d.opens.values.sum()
        val avgSession = if (opens > 0) d.total / opens else 0L
        val dash = "—"
        val focus = store.focusOn(d.ago) + if (d.ago == 0 && store.lockedSince > 0) System.currentTimeMillis() - store.lockedSince else 0L
        grid(listOf(
            Triple("${d.unlocks}", a.s(R.string.st_unlocks), d.firstUnlock?.let { a.s(R.string.st_first_at, hhmm(it)) }),
            Triple(if (d.summaryOnly) dash else "$opens", a.s(R.string.st_opens), if (opens > 0) a.s(R.string.st_avg_session, dur(avgSession)) else null),
            Triple(if (d.summaryOnly) dash else durShort(d.longestStretch), a.s(R.string.st_longest), a.s(R.string.st_longest_sub)),
            Triple(durShort(d.night), a.s(R.string.st_night), a.s(R.string.st_night_sub)),
            Triple("${store.attemptsOn(d.ago)}", a.s(R.string.st_stopped), a.s(R.string.st_avoided_n, store.avoidedOn(d.ago))),
            Triple(durShort(focus), a.s(R.string.st_focus), null),
        ))

        if (!d.summaryOnly) {
            section(a.s(R.string.st_timeline), a.s(R.string.st_timeline_sub))
            val tl = DayTimeline(a).apply {
                spans = d.sessions.map { Triple(it.start - d.start, it.end - d.start, Stats.color(Stats.category(a, it.pkg))) }
                now = if (d.ago == 0) System.currentTimeMillis() - d.start else -1
            }
            val legend = a.text("", 12f, C.DIM).apply { setLineSpacing(a.dpf(6), 1f) }
            // el punto de la leyenda lleva el color de su categoría; el nombre, el color del texto
            legend.text = android.text.SpannableStringBuilder().apply {
                Stats.byCategory(a, d.perApp).forEach { (cat, _) ->
                    val s = length; append("●"); setSpan(android.text.style.ForegroundColorSpan(Stats.color(cat)), s, s + 1, 0)
                    append("\u00A0${Stats.categoryName(a, cat).replace(' ', '\u00A0')}   ")
                }
            }
            chartCard(tl, 44, bottom = legend)
        }

        val peak = d.hourly.indices.maxByOrNull { d.hourly[it] }?.takeIf { d.hourly[it] > 0 }
        section(a.s(R.string.st_by_hour), peak?.let { a.s(R.string.st_peak, "%02d:00".format(it), dur(d.hourly[it])) })
        chartCard(BarChart(a).apply {
            values = d.hourly
            labels = List(24) { if (it % 6 == 0) "%02d".format(it) else "" }
            highlight = if (d.ago == 0) Calendar.getInstance().get(Calendar.HOUR_OF_DAY) else -1
            tipText = { "%02d:00 · %s".format(it, dur(values[it])) }
        }, 170)

        categories(d.perApp)
        section(a.s(R.string.st_apps), if (d.summaryOnly) a.s(R.string.st_summary_only) else null)
        appList(d.perApp, d.ago) { pkg -> d.opens[pkg]?.let { a.q(R.plurals.st_times, it) } }
        export(listOf(d), dayName(d))
    }

    private fun emptyDay() {
        val c = a.card(18).margins(t = a.dp(16))
        c.addView(a.text(a.s(R.string.st_no_data_t), 16f, font = F.medium))
        c.addView(a.text(a.s(R.string.st_no_data_s), 14f, C.DIM).apply { setPadding(0, a.dp(6), 0, 0) })
        content.addView(c)
    }

    // ═══════════ Semana ═══════════

    private fun week(days: List<DayStats>) {
        val cur = days.take(7).reversed()          // del más antiguo al más reciente
        val prev = days.drop(7).take(7)
        val title = "${fmt("dMMM", cur.first().start)} – ${fmt("dMMM", cur.last().start)}"
        navigator(title, 7)
        val withData = cur.filter { !it.empty }
        if (withData.isEmpty()) { emptyDay(); return }
        val total = cur.sumOf { it.total }
        val prevTotal = prev.sumOf { it.total }
        val avg = total / withData.size
        hero(a.s(R.string.st_week_total), total, change(total, prevTotal.takeIf { prev.count { !it.empty } >= 5 } ?: 0L)?.let { it to a.s(R.string.st_vs_prev_week) }) { c ->
            c.addView(a.text(a.s(R.string.st_daily_avg, dur(avg)), 14f, C.DIM).apply { setPadding(0, a.dp(6), 0, 0) })
            goalBlock(c, avg, average = true)
        }

        section(a.s(R.string.st_days), a.s(R.string.st_tap_day))
        chartCard(BarChart(a).apply {
            values = LongArray(7) { cur[it].total }
            labels = cur.map { letters()[weekday(it.start)] }
            highlight = cur.indexOfFirst { it.ago == 0 }
            average = avg
            goal = store.screenGoal.takeIf { it > 0 }?.let { it * 60_000L }
            tipText = { "${fmt("EEEd", cur[it].start)} · ${dur(values[it])}" }
            onPick = { i -> mode = DAY; ago = cur[i].ago; seg.select(DAY); load() }
        }, 190)

        section(a.s(R.string.st_heatmap), a.s(R.string.st_heatmap_sub))
        chartCard(HourHeatmap(a).apply {
            rows = cur.map { it.hourly }
            rowLabels = cur.map { letters()[weekday(it.start)] }
            tipText = { r, h -> "${fmt("EEE", cur[r].start)} %02d:00 · %s".format(h, dur(cur[r].hourly[h])) }
        })

        section(a.s(R.string.st_report))
        report(weekReport(cur, prev))

        val perApp = Stats.sum(cur)
        val prevApp = Stats.sum(prev)
        categories(perApp)
        section(a.s(R.string.st_apps))
        appList(perApp, cur.last().ago) { pkg ->
            val before = prevApp[pkg] ?: 0L
            val now = perApp[pkg] ?: 0L
            change(now, before)?.takeIf { prev.count { !it.empty } >= 5 }?.let { "${if (it > 0) "↑" else "↓"} ${abs(it)} %" }
        }
        export(cur, title)
    }

    private fun weekReport(cur: List<DayStats>, prev: List<DayStats>): List<Pair<Int, String>> {
        val out = mutableListOf<Pair<Int, String>>()
        val withData = cur.filter { !it.empty && it.ago > 0 }   // hoy aún no ha terminado
        if (withData.size >= 2) {
            val best = withData.minBy { it.total }; val worst = withData.maxBy { it.total }
            out += R.drawable.ic_check to a.s(R.string.rp_best_day, fmt("EEEE", best.start), dur(best.total))
            out += R.drawable.ic_chart to a.s(R.string.rp_worst_day, fmt("EEEE", worst.start), dur(worst.total))
        }
        val perApp = Stats.sum(cur); val total = perApp.values.sum()
        perApp.maxByOrNull { it.value }?.let { (pkg, ms) -> out += R.drawable.ic_apps to a.s(R.string.rp_top_app, a.appName(pkg), dur(ms), pct(ms, total)) }
        if (prev.count { !it.empty } >= 5) {
            val prevApp = Stats.sum(prev)
            val deltas = (perApp.keys + prevApp.keys).associateWith { (perApp[it] ?: 0L) - (prevApp[it] ?: 0L) }
            deltas.maxByOrNull { it.value }?.takeIf { it.value >= 10 * 60_000L }?.let { out += R.drawable.ic_chart to a.s(R.string.rp_up, a.appName(it.key), dur(it.value)) }
            deltas.minByOrNull { it.value }?.takeIf { it.value <= -10 * 60_000L }?.let { out += R.drawable.ic_check to a.s(R.string.rp_down, a.appName(it.key), dur(-it.value)) }
        }
        val full = cur.filter { !it.empty && !it.summaryOnly }
        if (full.isNotEmpty()) {
            val unlocks = full.sumOf { it.unlocks } / full.size
            val firsts = full.mapNotNull { it.firstUnlock?.let { t -> t - it.start } }
            val first = if (firsts.isEmpty()) null else firsts.sum() / firsts.size
            out += R.drawable.ic_lock to (a.s(R.string.rp_unlocks, unlocks) + (first?.let { " " + a.s(R.string.rp_first, "%02d:%02d".format(it / 3_600_000, it / 60_000 % 60)) } ?: ""))
        }
        val night = cur.sumOf { it.night }
        if (night >= 10 * 60_000L) out += R.drawable.ic_moon to a.s(R.string.rp_night, dur(night))
        val stopped = cur.sumOf { store.attemptsOn(it.ago) }; val avoided = cur.sumOf { store.avoidedOn(it.ago) }
        val focus = cur.sumOf { store.focusOn(it.ago) }
        if (stopped + avoided > 0 || focus > 0) out += R.drawable.ic_focus to a.s(R.string.rp_tapa, stopped, avoided, dur(focus))
        val goal = store.screenGoal
        if (goal > 0) {
            val done = cur.filter { !it.empty && it.ago > 0 }
            out += R.drawable.ic_check to a.s(R.string.rp_goal, done.count { it.total <= goal * 60_000L }, done.size)
        }
        return out
    }

    // ═══════════ Mes ═══════════

    private fun month(days: List<DayStats>) {
        val cur = days.take(30).reversed()
        val prev = days.drop(30)
        content.addView(a.text(a.s(R.string.st_last_30), 16f, font = F.medium).apply { gravity = Gravity.CENTER; setPadding(0, a.dp(20), 0, 0) }, lp())
        val withData = cur.filter { !it.empty }
        if (withData.isEmpty()) { emptyDay(); return }
        val total = cur.sumOf { it.total }
        val avg = total / withData.size
        val prevData = prev.filter { !it.empty }
        val prevAvg = if (prevData.size >= 7) prevData.sumOf { it.total } / prevData.size else 0L
        hero(a.s(R.string.st_month_total), total, change(avg, prevAvg)?.let { it to a.s(R.string.st_vs_prev_month) }) { c ->
            c.addView(a.text(a.s(R.string.st_daily_avg_days, dur(avg), withData.size), 14f, C.DIM).apply { setPadding(0, a.dp(6), 0, 0) })
            goalBlock(c, avg, average = true)
        }
        if (withData.size < 20) content.addView(a.text(a.s(R.string.st_history_note), 12f, C.FAINT).apply { setPadding(a.dp(4), a.dp(10), a.dp(4), 0) })

        section(a.s(R.string.st_calendar), a.s(R.string.st_calendar_sub))
        val goal = store.screenGoal.takeIf { it > 0 }?.let { it * 60_000L }
        chartCard(MonthCalendar(a).apply {
            this.days = cur.map { weekday(it.start) to (if (it.empty) null else it.total) }
            headers = letters().toList()
            this.goal = goal
            tipText = { i -> "${fmt("EEEdMMM", cur[i].start)} · ${if (cur[i].empty) a.s(R.string.st_no_data_short) else dur(cur[i].total)}" }
            onPick = { i -> if (!cur[i].empty) { mode = DAY; ago = cur[i].ago; seg.select(DAY); load() } }
        })

        // racha de días por debajo del objetivo
        if (goal != null) {
            var streak = 0
            for (d in days.drop(1)) { if (!d.empty && d.total <= goal) streak++ else break }
            var best = 0; var run = 0
            cur.filter { it.ago > 0 }.forEach { if (!it.empty && it.total <= goal) { run++; best = maxOf(best, run) } else run = 0 }
            grid(listOf(
                Triple(a.q(R.plurals.st_days_n, streak), a.s(R.string.st_streak), a.s(R.string.st_streak_sub, MainActivity.shortDur(store.screenGoal))),
                Triple(a.q(R.plurals.st_days_n, best), a.s(R.string.st_best_streak), null),
            ))
        }

        // qué días de la semana se usa más el móvil
        val byWeekday = LongArray(7); val count = IntArray(7)
        withData.forEach { val w = weekday(it.start); byWeekday[w] += it.total; count[w]++ }
        val weekdayAvg = LongArray(7) { if (count[it] > 0) byWeekday[it] / count[it] else 0L }
        val maxDay = weekdayAvg.indices.maxByOrNull { weekdayAvg[it] }
        section(a.s(R.string.st_by_weekday), maxDay?.takeIf { weekdayAvg[it] > 0 }?.let { a.s(R.string.st_most_on, a.resources.getStringArray(R.array.day_names)[it]) })
        chartCard(BarChart(a).apply {
            values = weekdayAvg
            labels = letters().toList()
            highlight = maxDay ?: -1
            tipText = { "${a.resources.getStringArray(R.array.day_names)[it]} · ${dur(values[it])}" }
        }, 170)

        val perApp = Stats.sum(cur)
        categories(perApp)
        section(a.s(R.string.st_apps))
        appList(perApp, 0) { pkg -> a.s(R.string.st_per_day, dur((perApp[pkg] ?: 0L) / withData.size)) }
        export(cur, a.s(R.string.st_last_30))
    }

    // ═══════════ Ficha de una app ═══════════

    private fun appDetail(pkg: String, dayAgo: Int) = a.sheet { dlg ->
        val head = a.row()
        head.addView(ImageView(a).apply { setImageDrawable(a.appIcon(pkg)) }, LinearLayout.LayoutParams(a.dp(52), a.dp(52)).apply { rightMargin = a.dp(16) })
        val ht = a.col()
        ht.addView(a.text(a.appName(pkg), 22f, font = F.medium))
        ht.addView(a.text(Stats.categoryName(a, Stats.category(a, pkg)), 14f, C.DIM).apply { setPadding(0, a.dp(4), 0, 0) })
        head.addView(ht, lp(0, weight = 1f))
        addView(head, lp())
        val body = a.col()
        addView(body, lp())
        body.addView(a.text(a.s(R.string.st_loading), 14f, C.DIM).apply { setPadding(0, a.dp(20), 0, 0) })
        addView(a.button(a.s(R.string.st_rules), Btn.SECONDARY) { dlg.dismiss(); a.openRules(pkg) }.margins(t = a.dp(20)))
        addView(a.button(a.s(R.string.done)) { dlg.dismiss() }.margins(t = a.dp(10)))

        thread {
            val week = Stats.days(a, dayAgo, 7).reversed()
            a.runOnUiThread {
                body.removeAllViews()
                val d = week.last()
                val ms = d.perApp[pkg] ?: 0L
                val withData = week.filter { !it.empty }
                val avg = if (withData.isEmpty()) 0L else withData.sumOf { it.perApp[pkg] ?: 0L } / withData.size
                val big = a.col().apply { setPadding(0, a.dp(20), 0, 0) }
                big.addView(a.caption(dayName(d)))
                big.addView(a.text(dur(ms), 40f, font = F.light).apply { setPadding(0, a.dp(8), 0, a.dp(4)) })
                big.addView(a.text(a.s(R.string.st_app_share, pct(ms, d.total), dur(avg)), 13f, C.DIM))
                body.addView(big)

                val opens = d.opens[pkg] ?: 0
                fun cell(v: String, k: String) = a.col().apply {
                    background = rounded(C.SURFACE2, a.dpf(16)); setPadding(a.dp(14), a.dp(12), a.dp(14), a.dp(12))
                    addView(a.text(v, 18f, font = F.medium)); addView(a.text(k, 12f, C.DIM).apply { setPadding(0, a.dp(4), 0, 0) })
                }
                val items = listOf(
                    (if (d.summaryOnly) "—" else "$opens") to a.s(R.string.st_app_opens),
                    (if (opens > 0) durShort(ms / opens) else "—") to a.s(R.string.st_avg_session_t),
                    (if (d.summaryOnly) "—" else durShort(d.appLongest(pkg))) to a.s(R.string.st_longest_session),
                    (d.appFirst(pkg)?.let { "${hhmm(it)}–${hhmm(d.appLast(pkg)!!)}" } ?: "—") to a.s(R.string.st_first_last),
                    "${store.attemptsOn(d.ago, pkg)}" to a.s(R.string.st_stopped),
                    "${store.avoidedOn(d.ago, pkg)}" to a.s(R.string.st_avoided),
                )
                items.chunked(2).forEach { pair ->
                    val r = a.row()
                    pair.forEachIndexed { i, (v, k) -> r.addView(cell(v, k), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply { if (i == 0) rightMargin = a.dp(8) }) }
                    body.addView(r, lp().apply { topMargin = a.dp(8) })
                }

                body.addView(a.caption(a.s(R.string.st_last_7)).apply { setPadding(a.dp(4), a.dp(22), 0, a.dp(6)) })
                body.addView(BarChart(a).apply {
                    values = LongArray(week.size) { week[it].perApp[pkg] ?: 0L }
                    labels = week.map { letters()[weekday(it.start)] }
                    highlight = week.size - 1
                    average = avg
                    tipText = { "${fmt("EEEd", week[it].start)} · ${dur(values[it])}" }
                }, lp(h = a.dp(150)))
                if (!d.summaryOnly && ms > 0) {
                    body.addView(a.caption(a.s(R.string.st_by_hour)).apply { setPadding(a.dp(4), a.dp(18), 0, a.dp(6)) })
                    body.addView(BarChart(a).apply {
                        values = d.appHourly(pkg)
                        labels = List(24) { if (it % 6 == 0) "%02d".format(it) else "" }
                        tipText = { "%02d:00 · %s".format(it, dur(values[it])) }
                    }, lp(h = a.dp(130)))
                }
                body.fadeIn()
            }
        }
    }
}
