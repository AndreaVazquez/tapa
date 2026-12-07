package app.tapa

import android.content.Intent
import android.graphics.Color
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import kotlin.concurrent.thread

/** Bienvenida de la primera vez: qué es Tapa, permisos, qué llave usar, vincularla y apps. Se dibuja encima de la app. */
class Onboarding(
    private val a: MainActivity,
    private val apps: () -> List<AppItem>,
    private val onDone: () -> Unit,
) {
    companion object {
        private const val WELCOME = 0
        private const val PERMS = 1
        private const val KEY = 2
        private const val PAIR = 3
        private const val APPS = 4
        private const val DONE = 5
        private const val PAGES = 6
    }

    private val store = Store(a)
    private var page = WELCOME
    private var key = ""
    private val picked = store.blockedApps.toMutableSet()
    private var weekUsage: Map<String, Long>? = null
    private var loadingUsage = false

    private val dots = a.row().apply { gravity = Gravity.CENTER }
    private val body = a.col().apply { setPadding(a.dp(24), a.dp(8), a.dp(24), a.dp(24)) }
    private val scroll = ScrollView(a).apply { isVerticalScrollBarEnabled = false; isFillViewport = true; addView(body) }
    private val foot = a.col().apply { setPadding(a.dp(24), a.dp(8), a.dp(24), a.dp(20)) }

    val view: View = a.col().apply {
        setBackgroundColor(C.BG)
        isClickable = true
        fitsSystemWindows = true
        addView(dots, lp().apply { topMargin = a.dp(20); bottomMargin = a.dp(8) })
        addView(scroll, lp(h = 0, weight = 1f))
        addView(foot, lp())
    }

    /** Está en el paso de vincular: una etiqueta leída ahora se guarda como llave. */
    val pairing get() = page == PAIR

    fun start() { page = WELCOME; render() }

    /** Devuelve false si ya está en el primer paso. */
    fun back(): Boolean {
        if (page == WELCOME) return false
        page--; render(); return true
    }

    /** Llamado cada segundo: repinta si se ha concedido algo fuera (Ajustes). */
    fun tick() { if (stateKey() != key) render() }

    fun appsLoaded() { if (page == APPS) render() }

    private fun stateKey() = "${a.blockerEnabled()}${Usage.hasPermission(a)}${a.nfcOn()}${store.tagId}"

    private fun go(p: Int) {
        page = p; render()
        scroll.scrollTo(0, 0)
    }

    fun render() {
        key = stateKey()
        body.removeAllViews(); foot.removeAllViews()
        dots.removeAllViews()
        repeat(PAGES) { i ->
            val on = i == page
            dots.addView(View(a).apply { background = rounded(if (on) C.ACCENT else C.SURFACE2, a.dpf(3)) },
                LinearLayout.LayoutParams(a.dp(if (on) 22 else 6), a.dp(6)).apply { leftMargin = a.dp(3); rightMargin = a.dp(3) })
        }
        when (page) {
            WELCOME -> welcome()
            PERMS -> perms()
            KEY -> keyGuide()
            PAIR -> pair()
            APPS -> pickApps()
            else -> done()
        }
        body.fadeIn()
    }

    // ── Pasos ──

    private fun welcome() {
        // el primer plano del icono, sin fondo: el squircle empieza a 32/108 del borde
        body.addView(ImageView(a).apply { setImageResource(R.drawable.ic_logo_fg) },
            LinearLayout.LayoutParams(a.dp(120), a.dp(120)).apply { topMargin = a.dp(12); leftMargin = -a.dp(36); bottomMargin = -a.dp(24) })
        title(a.s(R.string.ob_welcome_title))
        sub(a.s(R.string.ob_welcome_sub))
        feature(R.drawable.ic_lock, a.s(R.string.ob_feat_lock_t), a.s(R.string.ob_feat_lock_s))
        feature(R.drawable.ic_focus, a.s(R.string.ob_feat_pause_t), a.s(R.string.ob_feat_pause_s))
        feature(R.drawable.ic_chart, a.s(R.string.ob_feat_limit_t), a.s(R.string.ob_feat_limit_s))
        next(a.s(R.string.ob_start)) { go(PERMS) }
    }

    private fun perms() {
        val service = a.blockerEnabled()
        title(a.s(R.string.ob_perms_title))
        sub(a.s(R.string.ob_perms_sub))
        val c = a.card(0).margins(t = a.dp(28))
        c.addView(check(a.s(R.string.perm_service), a.s(R.string.ob_perm_service_sub), service) { a.accessibilitySheet() })
        c.addView(a.divider().margins(l = a.dp(58)))
        c.addView(check(a.s(R.string.perm_usage), a.s(R.string.ob_perm_usage_sub), Usage.hasPermission(a)) {
            a.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
        })
        body.addView(c)
        if (!service) body.addView(a.text(a.s(R.string.ob_perms_help), 13f, C.DIM).apply { setPadding(a.dp(4), a.dp(16), a.dp(4), 0) })
        if (service) next(a.s(R.string.next)) { go(KEY) }
        else next(a.s(R.string.later), Btn.SECONDARY) { go(KEY) }
    }

    private fun keyGuide() {
        title(a.s(R.string.guide_title))
        sub(a.s(R.string.guide_sub))
        KeyGuide.addTo(a, body)
        if (store.tagId != null) next(a.s(R.string.next)) { go(PAIR) }
        else {
            next(a.s(R.string.ob_have_key)) { go(PAIR) }
            next(a.s(R.string.ob_no_key_yet), Btn.GHOST) { go(APPS) }
        }
    }

    private fun pair() {
        val paired = store.tagId != null
        val nfc = a.nfcOn()
        val frame = FrameLayout(a)
        val ring = RingView(a).apply {
            setLabel("", "")
            color = if (paired) C.OK else C.ACCENT
            setProgress(if (paired) 1f else 0f, false)
            pulsing = !paired && nfc
        }
        frame.addView(ring, FrameLayout.LayoutParams(a.dp(170), a.dp(170), Gravity.CENTER))
        frame.addView(a.icon(if (paired) R.drawable.ic_check else R.drawable.ic_nfc, if (paired) C.OK else C.TEXT, 48),
            FrameLayout.LayoutParams(a.dp(48), a.dp(48), Gravity.CENTER))
        body.addView(frame, lp(h = a.dp(200)).apply { topMargin = a.dp(24) })
        when {
            paired -> {
                title(a.s(R.string.ob_paired_title), center = true)
                sub(a.s(R.string.ob_paired_sub), center = true)
                next(a.s(R.string.next)) { go(APPS) }
            }
            !nfc -> {
                title(a.s(R.string.ob_nfc_title), center = true)
                sub(a.s(R.string.ob_nfc_sub), center = true)
                body.addView(a.button(a.s(R.string.open_nfc_settings), Btn.SECONDARY) {
                    a.startActivity(Intent(Settings.ACTION_NFC_SETTINGS))
                }.margins(t = a.dp(24)))
                next(a.s(R.string.later), Btn.GHOST) { go(APPS) }
            }
            else -> {
                title(a.s(R.string.pair_title), center = true)
                sub(a.s(R.string.pair_hint), center = true)
                next(a.s(R.string.ob_no_key_yet), Btn.GHOST) { go(APPS) }
            }
        }
    }

    private fun pickApps() {
        title(a.s(R.string.ob_apps_title))
        sub(a.s(R.string.ob_apps_sub))
        val list = apps()
        if (list.isEmpty()) {
            body.addView(a.text(a.s(R.string.loading_apps), 14f, C.DIM).apply { setPadding(a.dp(4), a.dp(28), 0, 0) })
        } else {
            if (weekUsage == null && !loadingUsage && Usage.hasPermission(a)) {
                loadingUsage = true
                thread {
                    val u = Usage.range(a, Usage.startOfDay(6), System.currentTimeMillis()).perApp
                    a.runOnUiThread { weekUsage = u; if (page == APPS) render() }
                }
            }
            val usage = weekUsage.orEmpty()
            val sorted = list.sortedWith(compareByDescending<AppItem> { it.pkg in picked }.thenByDescending { usage[it.pkg] ?: 0L })
            val c = a.card(0).margins(t = a.dp(24))
            sorted.forEachIndexed { i, app ->
                if (i > 0) c.addView(a.divider().margins(l = a.dp(68)))
                val r = a.row().apply { setPadding(a.dp(16), a.dp(12), a.dp(16), a.dp(12)); background = ripple(null, a.dpf(22)) }
                r.addView(ImageView(a).apply { setImageDrawable(app.icon) }, LinearLayout.LayoutParams(a.dp(38), a.dp(38)).apply { rightMargin = a.dp(14) })
                val t = a.col()
                t.addView(a.text(app.name, 15f).apply { setSingleLine(true) })
                usage[app.pkg]?.let { t.addView(a.text(a.s(R.string.per_day, Lock.dur(it / 7)), 12f, C.DIM).apply { setPadding(0, a.dp(3), 0, 0) }) }
                r.addView(t, lp(0, weight = 1f))
                val box = FrameLayout(a)
                fun paint() {
                    val on = app.pkg in picked
                    box.removeAllViews()
                    box.background = if (on) rounded(C.ACCENT, a.dpf(8)) else rounded(Color.TRANSPARENT, a.dpf(8), a.dp(2), C.LINE)
                    if (on) box.addView(a.icon(R.drawable.ic_check, C.BG, 16), FrameLayout.LayoutParams(a.dp(16), a.dp(16), Gravity.CENTER))
                }
                paint()
                r.addView(box, LinearLayout.LayoutParams(a.dp(24), a.dp(24)))
                r.tap {
                    if (!picked.remove(app.pkg)) picked += app.pkg
                    paint(); appsButton()
                }
                c.addView(r)
            }
            body.addView(c)
        }
        appsButton()
    }

    private fun appsButton() {
        foot.removeAllViews()
        val n = picked.size
        if (n == 0) next(a.s(R.string.ob_skip), Btn.SECONDARY) { go(DONE) }
        else next(a.q(R.plurals.ob_block_n_apps, n)) {
            store.blockedApps = picked.toSet()
            go(DONE)
        }
    }

    private fun done() {
        val frame = FrameLayout(a)
        frame.addView(RingView(a).apply { setLabel("", ""); color = C.ACCENT; setProgress(1f) },
            FrameLayout.LayoutParams(a.dp(150), a.dp(150), Gravity.CENTER))
        frame.addView(a.icon(R.drawable.ic_check, C.TEXT, 44), FrameLayout.LayoutParams(a.dp(44), a.dp(44), Gravity.CENTER))
        body.addView(frame, lp(h = a.dp(180)).apply { topMargin = a.dp(24) })
        title(a.s(R.string.ob_done_title), center = true)
        sub(a.s(R.string.ob_done_sub), center = true)
        feature(R.drawable.ic_lock, a.s(R.string.ob_done_lock_t), a.s(R.string.ob_done_lock_s))
        feature(R.drawable.ic_nfc, a.s(R.string.ob_done_unlock_t), a.s(R.string.ob_done_unlock_s))
        feature(R.drawable.ic_apps, a.s(R.string.ob_done_tune_t), a.s(R.string.ob_done_tune_s))
        next(a.s(R.string.ob_go)) {
            store.onboarded = true
            onDone()
        }
    }

    // ── Piezas ──

    private fun title(s: String, center: Boolean = false) =
        body.addView(a.text(s, 28f, font = F.medium).apply {
            setPadding(0, a.dp(20), 0, 0); if (center) gravity = Gravity.CENTER
        }, lp())

    private fun sub(s: String, center: Boolean = false) =
        body.addView(a.text(s, 15f, C.DIM).apply {
            setPadding(0, a.dp(10), 0, 0); if (center) gravity = Gravity.CENTER
        }, lp())

    private fun feature(icon: Int, t: String, s: String) = body.addView(a.featureRow(icon, t, s))

    private fun check(t: String, s: String, done: Boolean, action: () -> Unit): View {
        val r = a.row().apply {
            setPadding(a.dp(18), a.dp(16), a.dp(16), a.dp(16))
            if (!done) { background = ripple(null, a.dpf(22)); tap(f = action) }
        }
        val dot = FrameLayout(a).apply {
            background = if (done) rounded(C.OK, a.dpf(13)) else rounded(Color.TRANSPARENT, a.dpf(13), a.dp(2), C.LINE)
        }
        if (done) dot.addView(a.icon(R.drawable.ic_check, C.BG, 16), FrameLayout.LayoutParams(a.dp(16), a.dp(16), Gravity.CENTER))
        r.addView(dot, LinearLayout.LayoutParams(a.dp(26), a.dp(26)).apply { rightMargin = a.dp(14) })
        val c = a.col()
        c.addView(a.text(t, 15f, font = F.medium))
        c.addView(a.text(s, 12f, C.DIM).apply { setPadding(0, a.dp(4), 0, 0) })
        r.addView(c, lp(0, weight = 1f))
        r.addView(a.text(a.s(if (done) R.string.done else R.string.turn_on), 14f, if (done) C.OK else C.ACCENT, F.medium).apply { setPadding(a.dp(14), 0, 0, 0) })
        return r
    }

    private fun next(label: String, style: Btn = Btn.PRIMARY, f: () -> Unit) =
        foot.addView(a.button(label, style, f), lp().apply { if (foot.childCount > 0) topMargin = a.dp(8) })
}
