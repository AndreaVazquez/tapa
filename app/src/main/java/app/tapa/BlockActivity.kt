package app.tapa

import android.app.Activity
import android.content.Intent
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Pantalla que tapa una app. Tres modos:
 *  - lock:  bloqueada hasta pasar la llave (o fin de temporizador/horario).
 *  - limit: límite diario alcanzado; la llave da 10 min extra y luego vuelve a taparse.
 *  - pause: 6 s respirando y luego eliges: "mejor no" o abrir 10 min.
 *  - pin:   control parental; Ajustes, tienda o instalador piden el PIN (o la llave).
 */
class BlockActivity : Activity(), NfcAdapter.ReaderCallback {
    companion object {
        const val EXTRA_PKG = "pkg"
        const val EXTRA_MODE = "mode"
        const val PAUSE_MS = 6_000L
        const val PASS_PAUSE = 10 * 60_000L
        /** Lo que da la llave con el límite agotado; después el límite vuelve. */
        const val PASS_LIMIT = 10 * 60_000L
    }

    private val h = Handler(Looper.getMainLooper())
    private lateinit var store: Store
    private var pkg = ""
    private var mode = BlockerService.MODE_LOCK
    private var pauseStart = 0L
    private var choicesShown = false

    private lateinit var ring: RingView
    private lateinit var ringFrame: FrameLayout
    private lateinit var ringIcon: android.widget.ImageView
    private lateinit var titleTv: TextView
    private lateinit var subTv: TextView
    private lateinit var footTv: TextView
    private lateinit var actions: LinearLayout

    private val tick = object : Runnable {
        override fun run() {
            refresh()
            h.postDelayed(this, if (mode == BlockerService.MODE_PAUSE) 100 else 1000)
        }
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        store = Store(this)
        val root = col().apply {
            gravity = Gravity.CENTER_HORIZONTAL
            setBackgroundColor(C.BG)
            setPadding(dp(28), dp(72), dp(28), dp(36))
        }
        val frame = FrameLayout(this)
        ringFrame = frame
        ring = RingView(this)
        ringIcon = icon(R.drawable.ic_lock, C.TEXT, 40)
        frame.addView(ring, FrameLayout.LayoutParams(-1, -1))
        frame.addView(ringIcon, FrameLayout.LayoutParams(dp(40), dp(40), Gravity.CENTER))
        root.addView(frame, LinearLayout.LayoutParams(dp(220), dp(220)).apply { bottomMargin = dp(40) })

        titleTv = text("", 26f, font = F.medium).apply { gravity = Gravity.CENTER }
        subTv = text("", 15f, C.DIM).apply { gravity = Gravity.CENTER; setPadding(0, dp(10), 0, 0) }
        root.addView(titleTv, lp()); root.addView(subTv, lp())
        root.addView(android.view.View(this), lp(h = 0, weight = 1f))
        actions = col()
        root.addView(actions, lp())
        footTv = text("", 12f, C.FAINT).apply { gravity = Gravity.CENTER; setPadding(0, dp(18), 0, 0) }
        root.addView(footTv, lp())
        // con el teclado del PIN no cabe todo en móviles bajos: se puede desplazar
        // fitsSystemWindows va en el contenedor: en root sustituiría su margen por el de las barras
        setContentView(android.widget.ScrollView(this).apply {
            isFillViewport = true; isVerticalScrollBarEnabled = false; setBackgroundColor(C.BG); fitsSystemWindows = true
            addView(root)
        })
        // Atrás nunca puede destapar la app: lleva al inicio
        onBack { goHome() }
        handle(intent)
    }

    override fun onNewIntent(i: Intent) {
        super.onNewIntent(i)
        setIntent(i)
        handle(i)
    }

    private fun handle(i: Intent) {
        pkg = i.getStringExtra(EXTRA_PKG) ?: ""
        mode = i.getStringExtra(EXTRA_MODE) ?: BlockerService.MODE_LOCK
        build()
    }

    private fun build() {
        val name = appName(pkg)
        actions.removeAllViews()
        // tamaño normal del anillo (el modo PIN lo encoge)
        ringFrame.layoutParams = (ringFrame.layoutParams as LinearLayout.LayoutParams).apply { width = dp(220); height = dp(220); bottomMargin = dp(40) }
        ring.visibility = android.view.View.VISIBLE
        ringIcon.setImageResource(R.drawable.ic_lock)
        ringIcon.visibility = android.view.View.VISIBLE
        choicesShown = false
        ring.pulsing = false
        when (mode) {
            BlockerService.MODE_LOCK -> {
                ring.color = C.ACCENT
                ringIcon.setImageResource(R.drawable.ic_lock)
                ringIcon.visibility = android.view.View.VISIBLE
                titleTv.text = s(R.string.block_locked_title, name)
                footTv.text = s(R.string.block_locked_foot)
                actions.addView(button(s(R.string.block_go_home), Btn.SECONDARY) { goHome() }, lp())
            }
            BlockerService.MODE_LIMIT -> {
                ring.color = C.ACCENT
                ring.setProgress(1f)
                ring.setLabel("", "")
                ringIcon.setImageResource(R.drawable.ic_lock)
                ringIcon.visibility = android.view.View.VISIBLE
                titleTv.text = s(R.string.block_limit_title)
                subTv.text = s(R.string.block_limit_sub, MainActivity.shortDur(store.limitToday(pkg)), name)
                footTv.text = s(R.string.block_limit_foot)
                actions.addView(button(s(R.string.close)) { store.addAvoided(pkg); goHome() }, lp())
            }
            BlockerService.MODE_PIN -> {
                // sólo el candado, pequeño: el teclado necesita el sitio
                ringFrame.layoutParams = (ringFrame.layoutParams as LinearLayout.LayoutParams).apply { width = dp(72); height = dp(72); bottomMargin = dp(20) }
                ring.visibility = android.view.View.INVISIBLE
                titleTv.text = s(R.string.pin_guard_title)
                subTv.text = s(R.string.pin_guard_sub, name)
                footTv.text = s(R.string.pin_guard_foot)
                lateinit var pad: PinPad
                pad = PinPad(this) { pin -> if (pad.verify(pin)) close() }
                actions.addView(pad.view, lp())
                actions.addView(button(s(R.string.block_go_home), Btn.GHOST) { goHome() }.margins(t = dp(8)))
            }
            else -> {
                ring.color = C.TEXT
                ring.setProgress(0f, animate = false)
                ring.pulsing = true
                ringIcon.visibility = android.view.View.GONE
                titleTv.text = s(R.string.block_breathe)
                subTv.text = s(R.string.block_about_to_open, name)
                footTv.text = ""
                pauseStart = System.currentTimeMillis()
                ring.setProgress(1f, ms = PAUSE_MS)
            }
        }
        refresh()
    }

    private fun showPauseChoices() {
        choicesShown = true
        ring.pulsing = false
        ring.setLabel("", "")
        titleTv.text = s(R.string.block_still_want)
        subTv.text = q(R.plurals.block_avoided_today, store.avoidedToday)
        actions.addView(button(s(R.string.better_not)) { store.addAvoided(pkg); goHome() }, lp())
        actions.addView(button(s(R.string.block_open_for, appName(pkg)), Btn.GHOST) {
            store.setPass(pkg, System.currentTimeMillis() + PASS_PAUSE)
            close()
        }.margins(t = dp(8)))
        actions.fadeIn()
    }

    private fun refresh() {
        val now = System.currentTimeMillis()
        when (mode) {
            BlockerService.MODE_LOCK -> {
                val st = Lock.state(this, now)
                if (!st.locked) { close(); return }
                val lines = mutableListOf<String>()
                when {
                    st.timerUntil > 0 -> {
                        val total = (st.timerUntil - store.timerFrom).coerceAtLeast(1L)
                        ring.setProgress((st.timerUntil - now).toFloat() / total)
                        lines += s(R.string.block_time_left, clock(st.timerUntil - now))
                    }
                    st.scheduleEnd != null -> {
                        ring.setProgress(1f)
                        lines += s(R.string.block_schedule_until, hhmm(st.scheduleEnd))
                    }
                    else -> { ring.setProgress(1f); ring.pulsing = true; lines += s(R.string.block_until_key) }
                }
                if (st.emergencyAt > 0) lines += s(R.string.block_emergency_in, clock(st.emergencyAt - now))
                lines += q(R.plurals.block_attempts_today, store.attemptsToday)
                subTv.text = lines.joinToString("\n")
            }
            BlockerService.MODE_PAUSE -> {
                if (choicesShown) return
                val left = PAUSE_MS - (now - pauseStart)
                if (left <= 0) { showPauseChoices(); return }
                ring.setLabel(s(if (ring.pulseValue < 0.5f) R.string.breathe_out else R.string.breathe_in), "")
            }
        }
    }

    private fun hhmm(t: Long): String {
        val c = java.util.Calendar.getInstance().apply { timeInMillis = t }
        return Schedule.hhmm(c.get(java.util.Calendar.HOUR_OF_DAY) * 60 + c.get(java.util.Calendar.MINUTE))
    }

    override fun onTagDiscovered(tag: Tag) {
        val id = tag.hex()
        runOnUiThread {
            if (id != store.tagId) { toast(R.string.toast_wrong_key); return@runOnUiThread }
            ring.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            when (mode) {
                BlockerService.MODE_LOCK -> { Lock.unlockAll(this); toast(R.string.toast_unlocked) }
                BlockerService.MODE_LIMIT -> { store.setLimitPass(pkg, System.currentTimeMillis() + PASS_LIMIT); toast(R.string.toast_10_more) }
                // la llave la guarda el adulto: también abre lo protegido por el PIN
                BlockerService.MODE_PIN -> store.pinPassUntil = System.currentTimeMillis() + Parental.PASS_MS
                else -> store.setPass(pkg, System.currentTimeMillis() + PASS_PAUSE)
            }
            close()
        }
    }

    private fun close() {
        h.removeCallbacksAndMessages(null)
        finish()
    }

    private fun goHome() {
        h.removeCallbacksAndMessages(null)
        startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() = goHome()

    override fun onResume() {
        super.onResume()
        enableReader(this)
        h.removeCallbacks(tick); h.post(tick)
    }

    override fun onPause() {
        super.onPause()
        disableReader()
        h.removeCallbacks(tick)
    }

    override fun onStop() {
        super.onStop()
        // si sales sin elegir, la próxima vez la pausa empieza de cero
        if (!isFinishing) finish()
    }
}
