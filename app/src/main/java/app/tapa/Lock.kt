package app.tapa

import android.content.Context
import java.util.Calendar

data class LockState(
    val manual: Boolean,
    val timerUntil: Long,
    val scheduleEnd: Long?,
    val emergencyAt: Long,
) {
    val locked get() = manual || timerUntil > 0 || scheduleEnd != null
}

object Lock {
    const val EMERGENCY_WAIT = 10 * 60_000L

    fun state(ctx: Context, now: Long = System.currentTimeMillis()): LockState {
        val s = Store(ctx)
        if (s.emergencyAt in 1..now) unlockAll(ctx, now)
        if (s.timerUntil in 1..now) s.timerUntil = 0
        val end = scheduleEnd(s.schedules, now)
        val st = LockState(
            manual = s.manual,
            timerUntil = s.timerUntil,
            scheduleEnd = if (end != null && now >= s.skipUntil) end else null,
            emergencyAt = s.emergencyAt,
        )
        // contabilidad del tiempo de foco; los widgets se repintan en cada cambio
        if (st.locked && s.lockedSince == 0L) {
            s.lockedSince = now; Widgets.refresh(ctx)
        }
        if (!st.locked && s.lockedSince != 0L) {
            s.addFocus(now - s.lockedSince); s.lockedSince = 0; Widgets.refresh(ctx)
        }
        return st
    }

    fun startManual(ctx: Context) {
        Store(ctx).manual = true
        state(ctx)
    }

    fun addTimer(ctx: Context, ms: Long) {
        val s = Store(ctx)
        val now = System.currentTimeMillis()
        if (s.timerUntil <= now) s.timerFrom = now
        s.timerUntil = maxOf(s.timerUntil, now) + ms
        state(ctx)
        Widgets.refresh(ctx)
    }

    fun unlockAll(ctx: Context, now: Long = System.currentTimeMillis()) {
        val s = Store(ctx)
        s.manual = false
        s.timerUntil = 0
        s.emergencyAt = 0
        scheduleEnd(s.schedules, now)?.let { s.skipUntil = it }
        state(ctx, now)
    }

    /** Si ahora mismo cae dentro de algún horario, devuelve cuándo termina. */
    fun scheduleEnd(list: List<Schedule>, now: Long): Long? {
        val c = Calendar.getInstance().apply { timeInMillis = now }
        val minute = c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE)
        val today = (c.get(Calendar.DAY_OF_WEEK) + 5) % 7 // lunes = 0
        val yesterday = (today + 6) % 7
        var best: Long? = null
        for (sc in list) {
            val end: Long? = when {
                sc.start < sc.end ->
                    if (sc.has(today) && minute >= sc.start && minute < sc.end) at(now, 0, sc.end) else null
                sc.start > sc.end -> when { // cruza la medianoche
                    sc.has(today) && minute >= sc.start -> at(now, 1, sc.end)
                    sc.has(yesterday) && minute < sc.end -> at(now, 0, sc.end)
                    else -> null
                }
                else -> null
            }
            if (end != null && (best == null || end > best)) best = end
        }
        return best
    }

    private fun at(now: Long, dayOffset: Int, minuteOfDay: Int): Long =
        Calendar.getInstance().apply {
            timeInMillis = now
            add(Calendar.DAY_OF_YEAR, dayOffset)
            set(Calendar.HOUR_OF_DAY, minuteOfDay / 60)
            set(Calendar.MINUTE, minuteOfDay % 60)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

    fun endOfToday(): Long = Calendar.getInstance().apply {
        add(Calendar.DAY_OF_YEAR, 1)
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    fun left(ms: Long): String {
        val s = (ms + 999) / 1000
        return when {
            s >= 3600 -> "${s / 3600} h ${(s % 3600) / 60} min"
            s >= 60 -> "${(s + 59) / 60} min"
            else -> "$s s"
        }
    }

    fun dur(ms: Long): String {
        val m = ms / 60_000
        return if (m >= 60) "${m / 60} h ${m % 60} min" else "$m min"
    }

    /** Para cifras grandes en poco ancho: «4h 32m», «35 min». */
    fun durShort(ms: Long): String {
        val m = ms / 60_000
        return if (m >= 60) "${m / 60}h ${m % 60}m" else "$m min"
    }
}
