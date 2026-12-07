package app.tapa

import android.app.Activity
import android.content.Context
import android.util.Base64
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.DateFormat
import java.util.Date
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Control parental: un PIN que pide todo lo que afloje las reglas y, en la versión completa,
 * también abrir Ajustes, la tienda o el instalador (así no se puede apagar el servicio ni desinstalar).
 * El PIN no se guarda: sólo su hash PBKDF2 con sal.
 */
object Parental {
    const val PIN_LEN = 4
    /** Tras acertar el PIN, unos minutos sin volver a pedirlo (se corta al apagar la pantalla). */
    const val PASS_MS = 3 * 60_000L
    private const val ITERATIONS = 20_000
    private const val FREE_TRIES = 5

    /** Ajustes, tienda e instaladores: desde ahí se apaga el servicio o se desinstala. */
    val SYSTEM = BlockerService.STRICT + setOf("com.android.vending")

    sealed class Check {
        object Ok : Check()
        class Wrong(val triesLeft: Int) : Check()
        class Wait(val ms: Long) : Check()
    }

    private fun hash(pin: String, salt: ByteArray): ByteArray =
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(PBEKeySpec(pin.toCharArray(), salt, ITERATIONS, 256)).encoded

    private fun b64(b: ByteArray) = Base64.encodeToString(b, Base64.NO_WRAP)

    fun setPin(ctx: Context, pin: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val s = Store(ctx)
        s.pinSalt = b64(salt)
        s.pinHash = b64(hash(pin, salt))
        s.pinFails = 0; s.pinWaitUntil = 0
    }

    fun clear(ctx: Context) {
        val s = Store(ctx)
        s.pinHash = null; s.pinSalt = null; s.guardSystem = false; s.pinPassUntil = 0
    }

    /** Comprueba el PIN. Cada 5 fallos seguidos hay que esperar: 1 min, 2, 4… hasta 1 h. */
    fun check(ctx: Context, pin: String): Check {
        val s = Store(ctx)
        val now = System.currentTimeMillis()
        if (now < s.pinWaitUntil) return Check.Wait(s.pinWaitUntil - now)
        val salt = Base64.decode(s.pinSalt ?: return Check.Ok, Base64.NO_WRAP)
        val ok = MessageDigest.isEqual(hash(pin, salt), Base64.decode(s.pinHash, Base64.NO_WRAP))
        if (ok) {
            s.pinFails = 0; s.pinPassUntil = now + PASS_MS
            return Check.Ok
        }
        val fails = s.pinFails + 1
        s.pinFails = fails
        s.log("pin", now)
        if (fails % FREE_TRIES == 0) {
            val wait = (60_000L shl (fails / FREE_TRIES - 1).coerceAtMost(6)).coerceAtMost(3_600_000L)
            s.pinWaitUntil = now + wait
            return Check.Wait(wait)
        }
        return Check.Wrong(FREE_TRIES - fails % FREE_TRIES)
    }

    /** Hace falta el PIN ahora mismo (hay control parental y no se acaba de introducir). */
    fun needed(ctx: Context): Boolean {
        val s = Store(ctx)
        return s.parental && System.currentTimeMillis() >= s.pinPassUntil
    }

    /** Ajustes y compañía tapados por el PIN (sólo versión completa: Google Play no lo permite). */
    fun guardsSystem(s: Store) = BuildConfig.STRICT_MODE && s.parental && s.guardSystem

    /** Registro para el adulto: servicio apagado (de a hasta b) y PIN incorrectos, lo más reciente primero. */
    fun logLines(ctx: Context): List<String> {
        val df = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
        return Store(ctx).logEntries().map { (type, a, b) ->
            when (type) {
                "off" -> ctx.getString(R.string.log_service_off, df.format(Date(a)), Lock.dur(b - a))
                else -> ctx.getString(R.string.log_wrong_pin, df.format(Date(a)))
            }
        }
    }
}

/** Teclado numérico con los puntos del PIN encima. Llama a onDone al completar los 4 dígitos. */
class PinPad(private val a: Activity, private val onDone: (String) -> Unit) {
    private var typed = ""
    private val dots = a.row().apply { gravity = Gravity.CENTER }
    val message: TextView = a.text("", 13f, C.DIM).apply { gravity = Gravity.CENTER; minHeight = a.dp(20) }

    val view: LinearLayout = a.col().apply {
        gravity = Gravity.CENTER_HORIZONTAL
        addView(dots, lp().apply { bottomMargin = a.dp(12) })
        addView(message, lp().apply { bottomMargin = a.dp(16) })
        listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("", "0", "⌫")).forEach { keys ->
            val r = a.row().apply { gravity = Gravity.CENTER }
            keys.forEach { k ->
                val key = a.text(k, 26f, font = F.light).apply {
                    gravity = Gravity.CENTER
                    if (k.isNotEmpty()) {
                        background = ripple(android.graphics.drawable.GradientDrawable().apply {
                            shape = android.graphics.drawable.GradientDrawable.OVAL; setColor(C.SURFACE2)
                        }, a.dpf(36))
                        tap { press(k) }
                    }
                }
                r.addView(key, LinearLayout.LayoutParams(a.dp(72), a.dp(72)).apply { setMargins(a.dp(10), a.dp(6), a.dp(10), a.dp(6)) })
            }
            addView(r)
        }
    }

    init { paint() }

    private fun press(k: String) {
        if (k == "⌫") typed = typed.dropLast(1)
        else if (typed.length < Parental.PIN_LEN) typed += k
        paint()
        if (typed.length == Parental.PIN_LEN) {
            val pin = typed
            view.postDelayed({ onDone(pin) }, 120)
        }
    }

    private fun paint() {
        dots.removeAllViews()
        repeat(Parental.PIN_LEN) { i ->
            dots.addView(View(a).apply { background = rounded(if (i < typed.length) C.TEXT else C.SURFACE2, a.dpf(7)) },
                LinearLayout.LayoutParams(a.dp(14), a.dp(14)).apply { leftMargin = a.dp(9); rightMargin = a.dp(9) })
        }
    }

    /** Borra lo tecleado y enseña un aviso (PIN incorrecto, espera…). */
    fun reset(msg: String = "", error: Boolean = false) {
        typed = ""; paint()
        message.text = msg
        message.setTextColor(if (error) C.ACCENT else C.DIM)
        if (error) {
            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            dots.animate().translationX(a.dpf(12)).setDuration(50).withEndAction {
                dots.animate().translationX(-a.dpf(12)).setDuration(50).withEndAction { dots.animate().translationX(0f).setDuration(50).start() }.start()
            }.start()
        }
    }

    /** Comprueba el PIN y explica el fallo. Devuelve true si es correcto. */
    fun verify(pin: String): Boolean = when (val r = Parental.check(a, pin)) {
        is Parental.Check.Ok -> true
        is Parental.Check.Wrong -> { reset(a.q(R.plurals.pin_wrong, r.triesLeft), true); false }
        is Parental.Check.Wait -> { reset(a.s(R.string.pin_wait, clock(r.ms)), true); false }
    }
}

/** Pide el PIN en un panel y, si es correcto, ejecuta f. */
fun Activity.askPin(title: String = s(R.string.pin_enter_title), f: () -> Unit) = sheet(title) { d ->
    addView(text(s(R.string.pin_enter_sub), 14f, C.DIM).apply { gravity = Gravity.CENTER; setPadding(0, 0, 0, dp(16)) }, lp())
    lateinit var pad: PinPad
    pad = PinPad(this@askPin) { pin -> if (pad.verify(pin)) { d.dismiss(); f() } }
    addView(pad.view, lp())
    addView(button(s(R.string.cancel), Btn.GHOST) { d.dismiss() }.margins(t = dp(12)))
}

/** Crear o cambiar el PIN: se teclea dos veces. */
fun Activity.createPin(onSet: () -> Unit) = sheet(s(R.string.pin_create_title)) { d ->
    val hint = text(s(R.string.pin_create_sub), 14f, C.DIM).apply { gravity = Gravity.CENTER; setPadding(0, 0, 0, dp(16)) }
    addView(hint, lp())
    var first: String? = null
    lateinit var pad: PinPad
    pad = PinPad(this@createPin) { pin ->
        when {
            first == null -> { first = pin; hint.text = s(R.string.pin_repeat); pad.reset() }
            first == pin -> { Parental.setPin(this@createPin, pin); d.dismiss(); toast(R.string.pin_saved); onSet() }
            else -> { first = null; hint.text = s(R.string.pin_create_sub); pad.reset(s(R.string.pin_mismatch), true) }
        }
    }
    addView(pad.view, lp())
    addView(button(s(R.string.cancel), Btn.GHOST) { d.dismiss() }.margins(t = dp(12)))
}
