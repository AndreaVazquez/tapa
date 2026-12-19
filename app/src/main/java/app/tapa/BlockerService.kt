package app.tapa

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent

/**
 * Mira qué app pasa a primer plano y, si toca, la tapa con BlockActivity.
 * Prioridad: bloqueo con la llave > PIN parental (Ajustes, tienda) > límite diario > pausa consciente.
 * Mientras sigues dentro de una app con reglas, vuelve a mirar cuando algo pueda cambiar
 * (se agota el límite, caduca un pase, empieza un horario).
 */
class BlockerService : AccessibilityService() {
    private val h = Handler(Looper.getMainLooper())
    private var fg = ""
    private var lastPkg = ""
    private var lastAt = 0L
    private val recheck = Runnable { Usage.invalidate(); check(fg) }

    /**
     * Al encender la pantalla, los widgets se ponen al día (las alarmas inexactas pueden llegar tarde).
     * Al apagarla, el PIN parental deja de valer: quien coja el móvil después tendrá que saberlo.
     */
    private val screen = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (i.action == Intent.ACTION_SCREEN_OFF) Store(c).pinPassUntil = 0
            else Widgets.refresh(c)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        registerReceiver(screen, IntentFilter().apply { addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_SCREEN_OFF) })
        // si alguien lo apagó, queda en el registro para el adulto
        val s = Store(this)
        if (s.serviceOffAt > 0) {
            if (s.parental) s.log("off", s.serviceOffAt, System.currentTimeMillis())
            s.serviceOffAt = 0
        }
    }

    override fun onUnbind(intent: Intent?): Boolean {
        Store(this).serviceOffAt = System.currentTimeMillis()
        return super.onUnbind(intent)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        // el teclado y la barra del sistema no cambian la app que estás usando
        if (pkg in IGNORE || pkg == keyboard()) return
        fg = pkg
        h.removeCallbacks(recheck)
        if (pkg != packageName) check(pkg)
    }

    private fun check(pkg: String) {
        if (pkg.isEmpty() || pkg == packageName) return
        if (!getSystemService(PowerManager::class.java).isInteractive) { h.postDelayed(recheck, 60_000); return }

        val s = Store(this)
        val now = System.currentTimeMillis()
        val guarded = pkg in s.blockedApps || (s.strict && pkg in STRICT)
        val limitLeft = s.limitToday(pkg).takeIf { it > 0 }?.let { it * 60_000L - (Usage.today(this).perApp[pkg] ?: 0L) }
        val limitPass = s.limitPassUntil(pkg)
        val pausePass = maxOf(s.passUntil(pkg), limitPass)

        val system = Parental.guardsSystem(s) && pkg in Parental.SYSTEM

        val mode: String? = when {
            guarded && Lock.state(this, now).locked -> MODE_LOCK
            system && now >= s.pinPassUntil -> MODE_PIN
            limitLeft != null && limitLeft <= 0 && now >= limitPass -> MODE_LIMIT
            pkg in s.pauseApps && now >= pausePass -> MODE_PAUSE
            else -> null
        }

        if (mode == null) {
            var next = Long.MAX_VALUE
            if (guarded) next = 30_000L
            if (system) next = minOf(next, s.pinPassUntil - now)
            if (limitLeft != null) next = minOf(next, if (now < limitPass) limitPass - now else limitLeft)
            if (pkg in s.pauseApps && pausePass > now) next = minOf(next, pausePass - now)
            if (next != Long.MAX_VALUE) h.postDelayed(recheck, next.coerceIn(3_000L, 300_000L))
            return
        }

        // un mismo intento genera varios eventos: contamos uno cada 3 s
        if (mode != MODE_PIN && (pkg != lastPkg || now - lastAt > 3000)) s.addAttempt(pkg)
        lastPkg = pkg; lastAt = now

        startActivity(
            Intent(this, BlockActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(BlockActivity.EXTRA_PKG, pkg)
                .putExtra(BlockActivity.EXTRA_MODE, mode)
        )
    }

    private fun keyboard() =
        Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)?.substringBefore('/')

    override fun onInterrupt() {}

    override fun onDestroy() {
        h.removeCallbacksAndMessages(null)
        runCatching { unregisterReceiver(screen) }
        super.onDestroy()
    }

    companion object {
        const val MODE_LOCK = "lock"
        const val MODE_LIMIT = "limit"
        const val MODE_PAUSE = "pause"
        const val MODE_PIN = "pin"
        val IGNORE = setOf("com.android.systemui", "android")
        /** Modo estricto: tampoco se puede entrar a Ajustes ni desinstalar mientras está bloqueado. */
        val STRICT = setOf(
            "com.android.settings",
            "com.google.android.packageinstaller",
            "com.android.packageinstaller",
            "com.samsung.android.settings",
        )
    }
}
