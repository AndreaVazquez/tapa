package app.tapa

import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/**
 * Lo que pasó en un día, para la pestaña Uso. Sale de los eventos de Android (detalle completo)
 * o, si ese día ya no está en el sistema, del resumen que Tapa guardó (sólo totales y horas).
 */
class DayStats(
    /** Días atrás: 0 = hoy. */
    val ago: Int,
    val start: Long,
    val sessions: List<Usage.Session>,
    val unlockTimes: List<Long>,
    private val saved: JSONObject? = null,
) {
    /** No hay ni eventos ni resumen de ese día. */
    val empty get() = sessions.isEmpty() && saved == null
    /** Sólo hay el resumen guardado: no hay sesiones, ni aperturas, ni primer desbloqueo. */
    val summaryOnly get() = sessions.isEmpty() && saved != null

    val perApp: Map<String, Long> by lazy {
        if (summaryOnly) saved!!.optJSONObject("a")?.let { o -> o.keys().asSequence().associateWith { o.getLong(it) } } ?: emptyMap()
        else sessions.groupBy { it.pkg }.mapValues { (_, l) -> l.sumOf { it.length } }.filterValues { it >= 5_000 }
    }

    val total: Long by lazy { if (summaryOnly) saved!!.optLong("t") else perApp.values.sum() }

    val unlocks: Int get() = if (summaryOnly) saved!!.optInt("u") else unlockTimes.size

    /** Veces que se abrió cada app (tramos de 2 s o más). */
    val opens: Map<String, Int> by lazy { sessions.filter { it.length >= 2_000 }.groupingBy { it.pkg }.eachCount() }

    /** Uso por horas (0–23), en ms. */
    val hourly: LongArray by lazy {
        if (summaryOnly) LongArray(24) { h -> (saved!!.optJSONArray("h")?.optLong(h) ?: 0L) * 60_000L }
        else hourlyOf(sessions)
    }

    fun hourlyOf(list: List<Usage.Session>): LongArray {
        val a = LongArray(24)
        list.forEach {
            var t = it.start
            while (t < it.end) {
                val h = ((t - start) / 3_600_000L).toInt().coerceIn(0, 23)
                val e = minOf(it.end, start + (h + 1) * 3_600_000L)
                a[h] += e - t
                t = if (e > t) e else it.end
            }
        }
        return a
    }

    fun appHourly(pkg: String) = hourlyOf(sessions.filter { it.pkg == pkg })
    fun appLongest(pkg: String) = sessions.filter { it.pkg == pkg }.maxOfOrNull { it.length } ?: 0L
    fun appFirst(pkg: String) = sessions.filter { it.pkg == pkg }.minOfOrNull { it.start }
    fun appLast(pkg: String) = sessions.filter { it.pkg == pkg }.maxOfOrNull { it.end }

    val firstUnlock: Long? get() = unlockTimes.minOrNull()

    /** Uso entre las 00:00 y las 06:00. */
    val night: Long get() = hourly.take(6).sum()

    /** El rato más largo seguido con el móvil: tramos de apps unidos si entre ellos hay menos de un minuto. */
    val longestStretch: Long by lazy {
        var best = 0L; var curStart = -1L; var curEnd = -1L
        sessions.sortedBy { it.start }.forEach {
            if (curStart < 0 || it.start - curEnd > 60_000L) { curStart = it.start; curEnd = it.end }
            else curEnd = maxOf(curEnd, it.end)
            best = maxOf(best, curEnd - curStart)
        }
        best
    }

    fun toJson(): String = JSONObject()
        .put("t", total).put("u", unlocks)
        .put("a", JSONObject().apply { perApp.entries.sortedByDescending { it.value }.take(25).forEach { put(it.key, it.value) } })
        .put("h", JSONArray().apply { hourly.forEach { put(it / 60_000L) } })
        .toString()
}

object Stats {
    private val cache = ConcurrentHashMap<Int, Pair<Long, DayStats>>()

    /** Un día (0 = hoy). Los pasados se guardan en memoria y como resumen en el almacén. */
    fun day(ctx: Context, ago: Int): DayStats {
        val start = Usage.startOfDay(ago)
        cache[ago]?.let { (s, d) -> if (s == start && ago > 0) return d }
        val end = if (ago == 0) System.currentTimeMillis() else Usage.startOfDay(ago - 1)
        val store = Store(ctx)
        val key = store.dayKey(ago)
        val (sessions, unlocks) = if (Usage.hasPermission(ctx)) Usage.sessions(ctx, start, end) else emptyList<Usage.Session>() to emptyList()
        val d = if (sessions.isEmpty() && unlocks.isEmpty()) {
            DayStats(ago, start, emptyList(), emptyList(), store.history(key)?.let { runCatching { JSONObject(it) }.getOrNull() })
        } else {
            DayStats(ago, start, sessions, unlocks).also { if (ago > 0) store.saveHistory(key, it.toJson()) }
        }
        if (ago > 0) cache[ago] = start to d
        return d
    }

    fun days(ctx: Context, from: Int, count: Int) = (from until from + count).map { day(ctx, it) }

    // ── Categorías (Android 8+) ──

    /** Categoría de una app: la de Android, o OTHER si no tiene. */
    fun category(ctx: Context, pkg: String): Int = runCatching {
        if (Build.VERSION.SDK_INT >= 26) ctx.packageManager.getApplicationInfo(pkg, 0).category else ApplicationInfo.CATEGORY_UNDEFINED
    }.getOrDefault(ApplicationInfo.CATEGORY_UNDEFINED).let { if (it in ORDER) it else OTHER }

    const val OTHER = -1

    /**
     * Orden fijo de categorías = orden de colores validado (paleta oscura de la guía dataviz).
     * El color sigue a la categoría, no a su posición en el ranking.
     */
    val ORDER = listOf(
        ApplicationInfo.CATEGORY_SOCIAL, ApplicationInfo.CATEGORY_VIDEO, ApplicationInfo.CATEGORY_GAME,
        ApplicationInfo.CATEGORY_AUDIO, ApplicationInfo.CATEGORY_IMAGE, ApplicationInfo.CATEGORY_PRODUCTIVITY,
        ApplicationInfo.CATEGORY_NEWS, ApplicationInfo.CATEGORY_MAPS,
    )
    private val COLORS = listOf("#3987e5", "#d95926", "#199e70", "#c98500", "#d55181", "#008300", "#9085e9", "#e66767")
        .map { android.graphics.Color.parseColor(it) }

    fun color(cat: Int): Int = ORDER.indexOf(cat).let { if (it >= 0) COLORS[it] else C.FAINT }

    fun categoryName(ctx: Context, cat: Int): String =
        if (cat == OTHER || Build.VERSION.SDK_INT < 26) ctx.getString(R.string.cat_other)
        else ApplicationInfo.getCategoryTitle(ctx, cat)?.toString() ?: ctx.getString(R.string.cat_other)

    /** Tiempo por categoría, en el orden fijo y con «Otras» al final. */
    fun byCategory(ctx: Context, perApp: Map<String, Long>): List<Pair<Int, Long>> {
        val m = HashMap<Int, Long>()
        perApp.forEach { (pkg, ms) -> val c = category(ctx, pkg); m[c] = (m[c] ?: 0L) + ms }
        return (ORDER + OTHER).mapNotNull { c -> m[c]?.takeIf { it > 0 }?.let { c to it } }
    }

    /** Suma de varios días por app. */
    fun sum(days: List<DayStats>): Map<String, Long> {
        val m = HashMap<String, Long>()
        days.forEach { d -> d.perApp.forEach { (k, v) -> m[k] = (m[k] ?: 0L) + v } }
        return m
    }
}
