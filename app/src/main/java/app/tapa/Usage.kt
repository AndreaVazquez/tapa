package app.tapa

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Build
import android.os.Process
import java.util.Calendar

data class DayUsage(val perApp: Map<String, Long>, val unlocks: Int) {
    val total get() = perApp.values.sum()
}

/** Tiempo de uso real a partir de los eventos del sistema (requiere permiso de "Acceso a uso"). */
object Usage {
    private var cache: Pair<Long, DayUsage>? = null

    fun hasPermission(ctx: Context): Boolean {
        val ops = ctx.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = if (Build.VERSION.SDK_INT >= 29)
            ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName)
        else @Suppress("DEPRECATION")
            ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName)
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun startOfDay(daysAgo: Int = 0): Long = Calendar.getInstance().apply {
        add(Calendar.DAY_OF_YEAR, -daysAgo)
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    /** Uso de hoy, cacheado 20 s para no machacar el sistema. */
    fun today(ctx: Context): DayUsage {
        val now = System.currentTimeMillis()
        cache?.let { if (now - it.first < 20_000) return it.second }
        val u = range(ctx, startOfDay(), now)
        cache = now to u
        return u
    }

    /** Los días pasados ya no cambian: se calculan una vez. */
    private val past = java.util.concurrent.ConcurrentHashMap<Long, DayUsage>()

    fun day(ctx: Context, daysAgo: Int): DayUsage {
        val from = startOfDay(daysAgo)
        if (daysAgo == 0) return range(ctx, from, System.currentTimeMillis())
        past[from]?.let { return it }
        return range(ctx, from, startOfDay(daysAgo - 1)).also { if (hasPermission(ctx)) past[from] = it }
    }

    fun invalidate() { cache = null }

    fun range(ctx: Context, from: Long, to: Long): DayUsage {
        if (!hasPermission(ctx)) return DayUsage(emptyMap(), 0)
        val (list, unlocks) = sessions(ctx, from, to).let { it.first to it.second.size }
        val total = HashMap<String, Long>()
        list.forEach { total[it.pkg] = (total[it.pkg] ?: 0L) + (it.end - it.start) }
        // fuera el ruido de < 5 s
        return DayUsage(total.filter { it.value >= 5_000 }, unlocks)
    }

    /** Minutos en pantalla de hoy repartidos por horas (0–23), en ms. */
    fun hourly(ctx: Context): LongArray {
        val a = LongArray(24)
        if (!hasPermission(ctx)) return a
        val day0 = startOfDay()
        sessions(ctx, day0, System.currentTimeMillis()).first.forEach {
            var t = it.start
            while (t < it.end) {
                val h = ((t - day0) / 3_600_000L).toInt().coerceIn(0, 23)
                val e = minOf(it.end, day0 + (h + 1) * 3_600_000L)
                a[h] += e - t
                t = if (e > t) e else it.end
            }
        }
        return a
    }

    /** Tramo en primer plano de una app. */
    class Session(val pkg: String, val start: Long, val end: Long) {
        val length get() = end - start
    }

    /**
     * Tramos en primer plano de cada app, sin contar Tapa, el launcher ni la barra del sistema,
     * y las horas de cada desbloqueo.
     */
    fun sessions(ctx: Context, from: Long, to: Long): Pair<List<Session>, List<Long>> {
        val usm = ctx.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val events = usm.queryEvents(from, to)
        val e = UsageEvents.Event()
        // una app sigue en primer plano mientras alguna de sus pantallas esté activa
        val open = HashMap<String, Long>()
        val screens = HashMap<String, MutableSet<String>>()
        val out = ArrayList<Session>()
        val unlocks = ArrayList<Long>()
        fun close(k: String, at: Long) {
            screens.remove(k)
            open.remove(k)?.let { st -> out += Session(k, st, at) }
        }
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            val k = e.packageName
            when (e.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> {
                    // al saltar a otra app, cerramos la que estuviera abierta
                    open.keys.filter { it != k }.forEach { close(it, e.timeStamp) }
                    screens.getOrPut(k) { mutableSetOf() } += e.className ?: ""
                    if (k !in open) open[k] = e.timeStamp
                }
                UsageEvents.Event.ACTIVITY_PAUSED, UsageEvents.Event.ACTIVITY_STOPPED -> {
                    val left = screens[k] ?: continue
                    left -= e.className ?: ""
                    if (left.isEmpty()) close(k, e.timeStamp)
                }
                UsageEvents.Event.SCREEN_NON_INTERACTIVE -> open.keys.toList().forEach { close(it, e.timeStamp) }
                UsageEvents.Event.KEYGUARD_HIDDEN -> unlocks += e.timeStamp
            }
        }
        open.forEach { (k, st) -> out += Session(k, st, to) }
        val launcher = launcherPackage(ctx)
        // piezas del sistema que asoman en primer plano pero no son «usar una app»
        val skip = setOf(ctx.packageName, launcher, "com.android.systemui", "com.google.android.permissioncontroller",
            "com.android.permissioncontroller", "com.google.android.packageinstaller", "com.android.packageinstaller")
        return out.filter { it.pkg !in skip } to unlocks
    }

    private fun launcherPackage(ctx: Context): String? {
        val i = android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_HOME)
        return ctx.packageManager.resolveActivity(i, 0)?.activityInfo?.packageName
    }
}
