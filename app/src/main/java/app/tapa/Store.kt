package app.tapa

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Locale

/** Horario semanal. start/end en minutos desde las 00:00. days: bit 0 = lunes … bit 6 = domingo. */
data class Schedule(val start: Int, val end: Int, val days: Int) {
    fun has(day: Int) = (days shr day) and 1 == 1

    /** «Todos los días», «Lunes a viernes»… o las iniciales de los días elegidos. */
    fun daysLabel(ctx: Context): String = when (days) {
        0x7F -> ctx.getString(R.string.days_all)
        0x1F -> ctx.getString(R.string.days_weekdays)
        0x60 -> ctx.getString(R.string.days_weekend)
        else -> ctx.resources.getStringArray(R.array.day_letters).filterIndexed { i, _ -> has(i) }.joinToString(" ")
    }

    companion object {
        fun hhmm(m: Int) = String.format(Locale.ROOT, "%02d:%02d", m / 60, m % 60)
    }
}

/** Día de la semana de hoy: 0 = lunes … 6 = domingo. */
fun weekday(): Int = (java.util.Calendar.getInstance().get(java.util.Calendar.DAY_OF_WEEK) + 5) % 7

/** Todo el estado persistente de la app. */
class Store(ctx: Context) {
    private val p = ctx.applicationContext.getSharedPreferences("tapa", Context.MODE_PRIVATE)

    var tagId: String?
        get() = p.getString("tag", null)
        set(v) = p.edit().putString("tag", v).apply()

    var manual: Boolean
        get() = p.getBoolean("manual", false)
        set(v) = p.edit().putBoolean("manual", v).apply()

    var manualSince: Long
        get() = p.getLong("manualSince", 0)
        set(v) = p.edit().putLong("manualSince", v).apply()

    var timerUntil: Long
        get() = p.getLong("timerUntil", 0)
        set(v) = p.edit().putLong("timerUntil", v).apply()

    var timerFrom: Long
        get() = p.getLong("timerFrom", 0)
        set(v) = p.edit().putLong("timerFrom", v).apply()

    /** Si desbloqueas con la llave en mitad de un horario, se salta hasta que ese tramo termine. */
    var skipUntil: Long
        get() = p.getLong("skipUntil", 0)
        set(v) = p.edit().putLong("skipUntil", v).apply()

    var emergencyAt: Long
        get() = p.getLong("emergencyAt", 0)
        set(v) = p.edit().putLong("emergencyAt", v).apply()

    /** La versión de Google Play no lleva modo estricto (ver build.gradle.kts). */
    var strict: Boolean
        get() = BuildConfig.STRICT_MODE && p.getBoolean("strict", false)
        set(v) = p.edit().putBoolean("strict", v).apply()

    /** Aceptó el aviso de qué hace el servicio de accesibilidad antes de ir a activarlo. */
    var a11yConsent: Boolean
        get() = p.getBoolean("a11yConsent", false)
        set(v) = p.edit().putBoolean("a11yConsent", v).apply()

    var blockedApps: Set<String>
        get() = p.getStringSet("apps", emptySet())!!.toSet()
        set(v) = p.edit().putStringSet("apps", v).apply()

    var schedules: List<Schedule>
        get() {
            val arr = JSONArray(p.getString("schedules", "[]"))
            return (0 until arr.length()).map {
                val o = arr.getJSONObject(it)
                Schedule(o.getInt("s"), o.getInt("e"), o.getInt("d"))
            }
        }
        set(v) {
            val arr = JSONArray()
            v.forEach { arr.put(JSONObject().put("s", it.start).put("e", it.end).put("d", it.days)) }
            p.edit().putString("schedules", arr.toString()).apply()
        }

    private fun today() = dayKey(0)
    fun dayKey(daysAgo: Int) = SimpleDateFormat("yyyyMMdd", Locale.ROOT)
        .format(java.util.Calendar.getInstance().apply { add(java.util.Calendar.DAY_OF_YEAR, -daysAgo) }.time)

    val attemptsToday: Int get() = p.getInt("att_" + today(), 0)
    fun attemptsOn(daysAgo: Int): Int = p.getInt("att_" + dayKey(daysAgo), 0)
    /** Veces que Tapa frenó una app (también por app, para las estadísticas). */
    fun addAttempt(pkg: String? = null) {
        val k = "att_" + today()
        p.edit().putInt(k, p.getInt(k, 0) + 1).apply {
            if (pkg != null) { val kp = "${k}_$pkg"; putInt(kp, p.getInt(kp, 0) + 1) }
        }.apply()
    }
    fun attemptsOn(daysAgo: Int, pkg: String): Int = p.getInt("att_${dayKey(daysAgo)}_$pkg", 0)

    /** Minutos de foco acumulados hoy (sesiones ya terminadas). */
    val focusToday: Long get() = p.getLong("focus_" + today(), 0)
    fun focusOn(daysAgo: Int): Long = p.getLong("focus_" + dayKey(daysAgo), 0)
    fun addFocus(ms: Long) {
        if (ms <= 0) return
        val k = "focus_" + today()
        p.edit().putLong(k, p.getLong(k, 0) + ms).apply()
    }

    var lockedSince: Long
        get() = p.getLong("lockedSince", 0)
        set(v) = p.edit().putLong("lockedSince", v).apply()

    /** Apps con "pausa consciente" (respirar antes de abrir). */
    var pauseApps: Set<String>
        get() = p.getStringSet("pauseApps", emptySet())!!.toSet()
        set(v) = p.edit().putStringSet("pauseApps", v).apply()

    /** Límite diario en minutos por app. */
    var limits: Map<String, Int>
        get() {
            val o = JSONObject(p.getString("limits", "{}")!!)
            return o.keys().asSequence().associateWith { o.getInt(it) }
        }
        set(v) = p.edit().putString("limits", JSONObject(v as Map<*, *>).toString()).apply()

    /**
     * Excepciones por día de la semana al límite diario (day: 0 = lunes … 6 = domingo).
     * Un 0 quiere decir «sin límite ese día». Los días sin excepción usan el límite general.
     */
    var limitDays: Map<String, Map<Int, Int>>
        get() {
            val o = JSONObject(p.getString("limitDays", "{}")!!)
            return o.keys().asSequence().associateWith { pkg ->
                val d = o.getJSONObject(pkg)
                d.keys().asSequence().associate { it.toInt() to d.getInt(it) }
            }
        }
        set(v) {
            val o = JSONObject()
            v.filterValues { it.isNotEmpty() }.forEach { (pkg, days) ->
                o.put(pkg, JSONObject().apply { days.forEach { (d, m) -> put(d.toString(), m) } })
            }
            p.edit().putString("limitDays", o.toString()).apply()
        }

    /** Límite de un día concreto (0 = sin límite). */
    fun limitOn(pkg: String, day: Int): Int = limitDays[pkg]?.get(day) ?: limits[pkg] ?: 0

    fun limitToday(pkg: String): Int = limitOn(pkg, weekday())

    /** Apps con límite hoy y cuántos minutos. */
    val limitsToday: Map<String, Int>
        get() {
            val day = weekday()
            val days = limitDays
            return (limits.keys + days.keys).associateWith { days[it]?.get(day) ?: limits[it] ?: 0 }.filterValues { it > 0 }
        }

    fun hasLimit(pkg: String) = limits.containsKey(pkg) || limitDays[pkg].orEmpty().isNotEmpty()

    /** Guarda el límite general (0 = ninguno) y las excepciones por día de una app. */
    fun setLimit(pkg: String, base: Int, days: Map<Int, Int>) {
        limits = limits.toMutableMap().apply { if (base == 0) remove(pkg) else put(pkg, base) }
        limitDays = limitDays.toMutableMap().apply { if (days.isEmpty()) remove(pkg) else put(pkg, days) }
    }

    /** Pase temporal tras la pausa consciente («abrir 10 min»). */
    fun passUntil(pkg: String) = p.getLong("pass_$pkg", 0)
    fun setPass(pkg: String, until: Long) = p.edit().putLong("pass_$pkg", until).apply()

    /** Tiempo extra tras pasar la llave con el límite diario agotado. */
    fun limitPassUntil(pkg: String) = p.getLong("lpass_$pkg", 0)
    fun setLimitPass(pkg: String, until: Long) = p.edit().putLong("lpass_$pkg", until).apply()

    /** Ya vio la bienvenida. Quien ya tenía llave y apps no la necesita. */
    var onboarded: Boolean
        get() = p.getBoolean("onboarded", tagId != null && blockedApps.isNotEmpty())
        set(v) = p.edit().putBoolean("onboarded", v).apply()

    val avoidedToday: Int get() = p.getInt("avoid_" + today(), 0)
    fun avoidedOn(daysAgo: Int): Int = p.getInt("avoid_" + dayKey(daysAgo), 0)
    /** Aperturas evitadas («Mejor no», cerrar con el límite agotado), también por app. */
    fun addAvoided(pkg: String? = null) {
        val k = "avoid_" + today()
        p.edit().putInt(k, p.getInt(k, 0) + 1).apply {
            if (pkg != null) { val kp = "${k}_$pkg"; putInt(kp, p.getInt(kp, 0) + 1) }
        }.apply()
    }
    fun avoidedOn(daysAgo: Int, pkg: String): Int = p.getInt("avoid_${dayKey(daysAgo)}_$pkg", 0)

    /** Objetivo de tiempo de pantalla al día, en minutos (0 = ninguno). */
    var screenGoal: Int
        get() = p.getInt("screenGoal", 0)
        set(v) = p.edit().putInt("screenGoal", v).apply()

    /**
     * Resumen de días pasados, para que las estadísticas del mes no dependan de los pocos días
     * de detalle que guarda Android. Clave: yyyyMMdd.
     */
    fun history(key: String): String? = p.getString("hist_$key", null)
    fun saveHistory(key: String, json: String) = p.edit().putString("hist_$key", json).apply()

    // ── Control parental (ver Parental.kt) ──

    var pinHash: String?
        get() = p.getString("pinHash", null)
        set(v) = p.edit().putString("pinHash", v).apply()

    var pinSalt: String?
        get() = p.getString("pinSalt", null)
        set(v) = p.edit().putString("pinSalt", v).apply()

    val parental get() = pinHash != null

    var pinFails: Int
        get() = p.getInt("pinFails", 0)
        set(v) = p.edit().putInt("pinFails", v).apply()

    var pinWaitUntil: Long
        get() = p.getLong("pinWaitUntil", 0)
        set(v) = p.edit().putLong("pinWaitUntil", v).apply()

    /** Hasta cuándo vale el último PIN correcto (se corta al apagar la pantalla). */
    var pinPassUntil: Long
        get() = p.getLong("pinPassUntil", 0)
        set(v) = p.edit().putLong("pinPassUntil", v).apply()

    /** Ajustes, tienda e instalador también piden el PIN (versión completa). */
    var guardSystem: Boolean
        get() = p.getBoolean("guardSystem", false)
        set(v) = p.edit().putBoolean("guardSystem", v).apply()

    /** Cuándo se apagó el servicio de accesibilidad, para anotarlo al volver. */
    var serviceOffAt: Long
        get() = p.getLong("serviceOffAt", 0)
        set(v) = p.edit().putLong("serviceOffAt", v).apply()

    /** Registro para el adulto (máximo 30, lo último primero). type: "off" = servicio apagado de from a to; "pin" = PIN incorrecto. */
    fun log(type: String, from: Long, to: Long = from) {
        val arr = JSONArray(p.getString("log", "[]"))
        val out = JSONArray().put(JSONObject().put("t", type).put("a", from).put("b", to))
        for (i in 0 until minOf(arr.length(), 29)) out.put(arr.get(i))
        p.edit().putString("log", out.toString()).apply()
    }

    fun logEntries(): List<Triple<String, Long, Long>> {
        val arr = JSONArray(p.getString("log", "[]"))
        return (0 until arr.length()).map { arr.getJSONObject(it).let { o -> Triple(o.getString("t"), o.getLong("a"), o.getLong("b")) } }
    }

    // ── Estilo de los widgets ──

    /** Tema de todos los widgets que no tengan uno propio. */
    var widgetTheme: String
        get() = p.getString("wtheme", Themes.DEFAULT)!!
        set(v) = p.edit().putString("wtheme", v).apply()

    /** Puntos redondos o píxeles cuadrados. */
    var widgetSquare: Boolean
        get() = p.getBoolean("wsquare", false)
        set(v) = p.edit().putBoolean("wsquare", v).apply()

    /** Tema propio de un widget concreto (al reconfigurarlo); null = el general. */
    fun widgetThemeOf(id: Int): String? = p.getString("wtheme_$id", null)
    fun setWidgetThemeOf(id: Int, theme: String?) =
        p.edit().apply { if (theme == null) remove("wtheme_$id") else putString("wtheme_$id", theme) }.apply()
}
