package app.tapa

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.widget.RemoteViews
import java.io.File
import java.util.Calendar
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.roundToInt

/* ───────────── Widgets de la pantalla de inicio, en matriz de puntos ───────────── */

abstract class BaseWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, m: AppWidgetManager, ids: IntArray) = Widgets.refresh(ctx)
    override fun onAppWidgetOptionsChanged(ctx: Context, m: AppWidgetManager, id: Int, o: Bundle) = Widgets.refresh(ctx)
}

class StatusWidget : BaseWidget()
class QuickWidget : BaseWidget()
class FreeWidget : BaseWidget()
class WeekWidget : BaseWidget()
class HoursWidget : BaseWidget()
class LimitsWidget : BaseWidget()
class FocusWidget : BaseWidget()
class TodaySquareWidget : BaseWidget()
class MiniStatusWidget : BaseWidget()
class MiniQuickWidget : BaseWidget()
class MiniFreeWidget : BaseWidget()
class MiniTodayWidget : BaseWidget()
class MiniFocusWidget : BaseWidget()
class MiniUnlocksWidget : BaseWidget()
class MiniVsWidget : BaseWidget()
class MiniTopWidget : BaseWidget()

/** Botones de los widgets y refresco programado (no exportado). */
class WidgetActions : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) {
        when (i.action) {
            Widgets.ACTION_TIMER -> {
                val min = i.getIntExtra(Widgets.EXTRA_MIN, 30)
                Lock.addTimer(ctx, min * 60_000L)
                ctx.toast(R.string.toast_locked_for, MainActivity.shortDur(min))
            }
            Widgets.ACTION_KEY -> {
                Lock.startManual(ctx)
                ctx.toast(R.string.toast_locked_until_key)
            }
        }
        Widgets.refresh(ctx)
    }
}

/** Datos que pintan los widgets. Se calculan sólo si algún widget los pide. */
open class WData(private val c: Context, val now: Long = System.currentTimeMillis()) {
    private val s by lazy { Store(c) }
    open val st: LockState by lazy { Lock.state(c, now) }
    open val lockedSince: Long by lazy { s.lockedSince }
    open val timerFrom: Long by lazy { s.timerFrom }
    open val blocked: Int by lazy { s.blockedApps.size }
    open val canLock: Boolean by lazy { s.blockedApps.isNotEmpty() || s.strict }
    open val paired: Boolean by lazy { s.tagId != null }
    open val usageOk: Boolean by lazy { Usage.hasPermission(c) }
    private val todayUsage: DayUsage by lazy { if (usageOk) Usage.today(c) else DayUsage(emptyMap(), 0) }
    open val today: Long by lazy { todayUsage.total }
    open val unlocks: Int by lazy { todayUsage.unlocks }
    /** 7 días: [0] = hace 6 días … [6] = hoy. */
    open val week: LongArray by lazy { LongArray(7) { if (it == 6) today else Usage.day(c, 6 - it).total } }
    open val hourly: LongArray by lazy { Usage.hourly(c) }
    open val focusWeek: LongArray by lazy {
        LongArray(7) { s.focusOn(6 - it) + if (it == 6 && s.lockedSince > 0) now - s.lockedSince else 0L }
    }
    /** Ayer hasta esta misma hora, para comparar justo. */
    open val yesterdaySoFar: Long by lazy {
        if (usageOk) Usage.range(c, Usage.startOfDay(1), now - 86_400_000L).total else 0L
    }
    open val topApp: Pair<String, Long>? by lazy {
        todayUsage.perApp.maxByOrNull { it.value }?.let { c.appName(it.key) to it.value }
    }
    open val avoided: Int by lazy { s.avoidedToday }
    open val attempts: Int by lazy { s.attemptsToday }
    open val limits: List<Triple<String, Int, Long>> by lazy {
        s.limitsToday.map { (pkg, min) -> Triple(c.appName(pkg), min, todayUsage.perApp[pkg] ?: 0L) }
            .sortedByDescending { (_, min, ms) -> ms.toDouble() / (min * 60_000L) }
    }
    val dayStart get() = Usage.startOfDay()
}

object Widgets {
    const val ACTION_TIMER = "app.tapa.WIDGET_TIMER"
    const val ACTION_KEY = "app.tapa.WIDGET_KEY"
    const val ACTION_REFRESH = "app.tapa.WIDGET_REFRESH"
    const val EXTRA_MIN = "min"
    const val EXTRA_TAB = "tab"

    /** Cada tipo: proveedor, tamaño por defecto (dp), pestaña que abre al tocarlo, y cómo se pinta. */
    enum class Kind(val cls: Class<*>, val wDp: Int, val hDp: Int, val tab: Int) {
        STATUS(StatusWidget::class.java, 170, 170, 0),
        QUICK(QuickWidget::class.java, 340, 90, 0),
        FREE(FreeWidget::class.java, 170, 170, 1),
        WEEK(WeekWidget::class.java, 340, 170, 1),
        HOURS(HoursWidget::class.java, 340, 170, 1),
        LIMITS(LimitsWidget::class.java, 340, 170, 2),
        FOCUS(FocusWidget::class.java, 170, 170, 1),
        TODAY_SQUARE(TodaySquareWidget::class.java, 170, 170, 1),
        MINI_STATUS(MiniStatusWidget::class.java, 170, 80, 0),
        MINI_QUICK(MiniQuickWidget::class.java, 170, 80, 0),
        MINI_FREE(MiniFreeWidget::class.java, 170, 80, 1),
        MINI_TODAY(MiniTodayWidget::class.java, 170, 80, 1),
        MINI_FOCUS(MiniFocusWidget::class.java, 170, 80, 1),
        MINI_UNLOCKS(MiniUnlocksWidget::class.java, 170, 80, 1),
        MINI_VS(MiniVsWidget::class.java, 170, 80, 1),
        MINI_TOP(MiniTopWidget::class.java, 170, 80, 1),
    }

    fun kindOf(provider: android.content.ComponentName?): Kind? = Kind.entries.firstOrNull { it.cls.name == provider?.className }

    /** Todo el pintado va en un hilo propio: consultar el uso de la semana no debe frenar la app. */
    private val h by lazy { Handler(HandlerThread("widgets").apply { start() }.looper) }
    private val pending = java.util.concurrent.atomic.AtomicBoolean(false)
    private var scheduled: Runnable? = null

    /** Repinta todos los widgets puestos. Se puede llamar desde cualquier hilo; las peticiones seguidas se juntan. */
    fun refresh(ctx: Context) {
        val c = ctx.applicationContext
        if (pending.compareAndSet(false, true)) h.post { pending.set(false); paint(c) }
    }

    private fun paint(c: Context) {
        val m = AppWidgetManager.getInstance(c) ?: return
        val placed = Kind.entries.associateWith { m.getAppWidgetIds(ComponentName(c, it.cls)) }.filterValues { it.isNotEmpty() }
        if (placed.isEmpty()) return
        val data = WData(c)
        val s = Store(c)
        for ((kind, ids) in placed) for (id in ids) {
            val o = m.getAppWidgetOptions(id)
            val wDp = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH).takeIf { it > 0 } ?: kind.wDp
            val hDp = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT).takeIf { it > 0 } ?: kind.hDp
            val theme = Themes.get(c, s.widgetThemeOf(id) ?: s.widgetTheme)
            m.updateAppWidget(id, views(c, kind, data, draw(c, kind, data, wDp, hDp, theme, s.widgetSquare)))
        }
        scheduleNext(c, data, placed.keys)
    }

    private fun views(c: Context, kind: Kind, data: WData, bmp: Bitmap): RemoteViews {
        val v = RemoteViews(c.packageName, when (kind) {
            Kind.QUICK -> R.layout.widget_quick_canvas
            Kind.MINI_QUICK -> R.layout.widget_mini_quick_canvas
            else -> R.layout.widget_canvas
        })
        v.setImageViewBitmap(R.id.img, bmp)
        // el fondo lo pinta el tema (o no lo hay, en Cristal)
        v.setInt(R.id.root, "setBackgroundColor", Color.TRANSPARENT)
        v.setOnClickPendingIntent(R.id.root, open(c, kind.tab))
        if (kind == Kind.QUICK) {
            val free = !data.st.locked
            // sin apps elegidas o sin llave, los botones llevan a la app para arreglarlo
            v.setOnClickPendingIntent(R.id.zone0, open(c, 0))
            v.setOnClickPendingIntent(R.id.zone1, if (free && data.canLock) timer(c, 30) else open(c, if (free) 2 else 0))
            v.setOnClickPendingIntent(R.id.zone2, if (free && data.canLock) timer(c, 60) else open(c, if (free) 2 else 0))
            v.setOnClickPendingIntent(R.id.zone3, when {
                !free -> open(c, 0)
                !data.canLock -> open(c, 2)
                !data.paired -> open(c, 3)
                else -> action(c, ACTION_KEY, 3)
            })
        }
        if (kind == Kind.MINI_QUICK) {
            val free = !data.st.locked
            v.setOnClickPendingIntent(R.id.zone0, open(c, 0))
            v.setOnClickPendingIntent(R.id.zone3, when {
                !free -> open(c, 0)
                !data.canLock -> open(c, 2)
                !data.paired -> open(c, 3)
                else -> action(c, ACTION_KEY, 3)
            })
        }
        return v
    }

    fun draw(c: Context, kind: Kind, data: WData, wDp: Int, hDp: Int, theme: WTheme, square: Boolean): Bitmap {
        // densidad limitada: los widgets viajan como bitmap y hay un tope de memoria
        val d = min(c.resources.displayMetrics.density, 2.5f)
        val m = DotMatrix((wDp * d).roundToInt().coerceAtLeast(1), (hDp * d).roundToInt().coerceAtLeast(1), d, theme, square)
        m.background()
        with(Painter(c, m, data)) {
            when (kind) {
                Kind.STATUS -> status()
                Kind.QUICK -> quick()
                Kind.FREE -> free()
                Kind.WEEK -> week()
                Kind.HOURS -> hours()
                Kind.LIMITS -> limits()
                Kind.FOCUS -> focus()
                Kind.TODAY_SQUARE -> todaySquare()
                Kind.MINI_STATUS -> miniStatus()
                Kind.MINI_QUICK -> miniQuick()
                Kind.MINI_FREE -> miniFree()
                Kind.MINI_TODAY -> miniToday()
                Kind.MINI_FOCUS -> miniFocus()
                Kind.MINI_UNLOCKS -> miniUnlocks()
                Kind.MINI_VS -> miniVs()
                Kind.MINI_TOP -> miniTop()
            }
        }
        return m.bitmap
    }

    // ═══════════ Intents y refresco ═══════════

    private fun open(c: Context, tab: Int): PendingIntent = PendingIntent.getActivity(
        c, 100 + tab,
        Intent(c, MainActivity::class.java).putExtra(EXTRA_TAB, tab).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private fun action(c: Context, a: String, code: Int, extra: Int = 0): PendingIntent = PendingIntent.getBroadcast(
        c, code,
        Intent(c, WidgetActions::class.java).setAction(a).putExtra(EXTRA_MIN, extra),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private fun timer(c: Context, min: Int) = action(c, ACTION_TIMER, min, min)

    /**
     * Vuelve a pintar cuando algo cambie: cada minuto si hay reloj en marcha, al acabar un
     * temporizador o empezar un horario, y cada 15 min para el uso. La alarma inexacta puede
     * llegar tarde; mientras el proceso vive (el servicio lo mantiene), un Handler llega a tiempo.
     */
    private fun scheduleNext(c: Context, d: WData, kinds: Set<Kind>) {
        val now = d.now
        var next = now + 15 * 60_000L
        fun consider(t: Long?) { if (t != null && t > now && t < next) next = t }
        if (d.st.locked && kinds.any { it in setOf(Kind.STATUS, Kind.QUICK, Kind.MINI_STATUS, Kind.MINI_QUICK) }) consider(now - now % 60_000L + 60_000L)
        consider(d.st.timerUntil.takeIf { it > 0 })
        consider(d.st.scheduleEnd)
        consider(d.st.emergencyAt.takeIf { it > 0 })
        consider(Lock.endOfToday())
        Store(c).schedules.forEach { sc -> for (day in 0..1) for (mm in listOf(sc.start, sc.end)) consider(at(now, day, mm)) }

        // sólo se cancela el repintado programado, no las peticiones encoladas por refresh()
        scheduled?.let { h.removeCallbacks(it) }
        scheduled = Runnable { paint(c) }.also { h.postDelayed(it, next - now + 500) }
        c.getSystemService(AlarmManager::class.java)?.setWindow(AlarmManager.RTC, next + 500, 60_000L, action(c, ACTION_REFRESH, 99))
    }

    fun hhmm(t: Long): String {
        val cal = Calendar.getInstance().apply { timeInMillis = t }
        return Schedule.hhmm(cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE))
    }

    private fun at(now: Long, dayOffset: Int, minuteOfDay: Int) = Calendar.getInstance().apply {
        timeInMillis = now
        add(Calendar.DAY_OF_YEAR, dayOffset)
        set(Calendar.HOUR_OF_DAY, minuteOfDay / 60); set(Calendar.MINUTE, minuteOfDay % 60)
        set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    // ═══════════ Vistas previas ═══════════

    /** Datos inventados para enseñar cómo queda cada widget (selector de estilo, capturas y README). */
    fun sample(c: Context, locked: Boolean): WData {
        val now = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 18); set(Calendar.MINUTE, 40) }.timeInMillis
        val hrs = { h: Double -> (h * 3_600_000).toLong() }
        return object : WData(c, now) {
            override val st = if (locked) LockState(false, now + 83 * 60_000L, null, 0) else LockState(false, 0L, null, 0)
            override val lockedSince = now - 37 * 60_000L
            override val timerFrom = now - 37 * 60_000L
            override val blocked = 5
            override val canLock = true
            override val paired = true
            override val usageOk = true
            override val today = hrs(2.68)
            override val unlocks = 41
            override val week = longArrayOf(hrs(3.2), hrs(4.1), hrs(2.5), hrs(3.8), hrs(2.9), hrs(3.4), hrs(2.68))
            override val hourly = LongArray(24) { h ->
                listOf(0, 0, 0, 0, 0, 0, 0, 8, 22, 12, 6, 9, 18, 30, 14, 7, 10, 16, 25, 0, 0, 0, 0, 0)[h] * 60_000L
            }
            override val focusWeek = longArrayOf(hrs(0.5), hrs(1.2), hrs(0.8), hrs(2.0), hrs(1.1), hrs(0.4), hrs(1.08))
            override val avoided = 7
            override val yesterdaySoFar = hrs(3.3)
            override val topApp = "YouTube" to hrs(1.2)
            override val attempts = 12
            override val limits = listOf(
                Triple("YouTube", 60, hrs(1.2)), Triple("Instagram", 45, 31 * 60_000L),
                Triple("TikTok", 30, 12 * 60_000L), Triple("X", 15, 4 * 60_000L),
            )
        }
    }

    /** Los de estado se enseñan en foco, que es cuando se lucen. */
    fun preview(c: Context, k: Kind, theme: WTheme, square: Boolean): Bitmap =
        draw(c, k, sample(c, k == Kind.STATUS || k == Kind.MINI_STATUS), k.wDp, k.hDp, theme, square)

    /** Pinta cada widget con datos de ejemplo en files/ (sólo depuración): vistas previas del selector y del README. */
    fun renderSamples(c: Context) {
        val dir = c.getExternalFilesDir(null) ?: return
        fun save(name: String, b: Bitmap) = File(dir, name).outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val base = Themes.get(c, Themes.DEFAULT)
        for (k in Kind.entries) save("wp_${k.name.lowercase()}.png", preview(c, k, base, false))
        for (t in Themes.all(c)) for (k in listOf(Kind.STATUS, Kind.WEEK, Kind.MINI_TODAY, Kind.QUICK)) {
            save("theme_${t.id}_${k.name.lowercase()}.png", preview(c, k, t, false))
            save("theme_${t.id}_${k.name.lowercase()}_px.png", preview(c, k, t, true))
        }
    }
}
