package app.tapa

import android.app.Activity
import android.app.Dialog
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.NumberPicker
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread

data class AppItem(val pkg: String, val name: String, val icon: Drawable?)

class MainActivity : Activity(), NfcAdapter.ReaderCallback {

    private class AppRow(val item: AppItem, val view: View, val sub: TextView, val rules: TextView)

    companion object {
        private val MODES = listOf(0, 30, 60, 120, -1)
        /** 0 = sin límite; OTHER = a medida (abre un selector) */
        private const val OTHER = -1
        /** En el límite de un día: «como los demás días». */
        private const val SAME_AS_BASE = -2
        private val LIMITS = listOf(0, 15, 30, 45, 60, 90, 120, 180, OTHER)
        fun shortDur(m: Int) = if (m < 60) "$m min" else if (m % 60 == 0) "${m / 60} h" else "${m / 60} h ${m % 60}"
    }

    private val h = Handler(Looper.getMainLooper())
    private lateinit var store: Store
    private var tab = 0
    private var lastLocked: Boolean? = null
    private var setupKey = ""
    private var selectedMin = 0            // 0 = hasta pasar la llave
    private var pairSheet: Dialog? = null
    /** Acción que espera a que se pase la llave (por ejemplo, aflojar un límite ya cumplido). */
    private var keyWaiter: (() -> Unit)? = null
    private var keySheet: Dialog? = null
    private var apps: List<AppItem> = emptyList()
    private val appRows = mutableListOf<AppRow>()
    private var todayUsage: Map<String, Long> = emptyMap()
    private var onlyRules = false
    private var onboarding: Onboarding? = null

    // vistas
    private lateinit var pages: List<ScrollView>
    private lateinit var nav: List<Pair<ImageView, TextView>>
    private lateinit var greet: TextView
    private lateinit var dateTv: TextView
    private lateinit var screen: FrameLayout
    private lateinit var alertBox: LinearLayout
    private lateinit var ring: RingView
    private lateinit var modeBox: LinearLayout
    private lateinit var modeSeg: Segmented
    private lateinit var modeHint: TextView
    private lateinit var cta: TextView
    private lateinit var lockedActions: LinearLayout
    private lateinit var addTimeBtn: TextView
    private lateinit var emergencyBtn: TextView
    private lateinit var statScreen: TextView
    private lateinit var statAvoided: TextView
    private lateinit var statFocus: TextView
    private lateinit var schedBox: LinearLayout
    private lateinit var keyValue: TextView
    private lateinit var parentalBox: LinearLayout
    private lateinit var strictSw: Switch
    private lateinit var svcValue: TextView
    private lateinit var usageValue: TextView
    private lateinit var nfcValue: TextView
    private lateinit var usageBox: LinearLayout
    private lateinit var appsBox: LinearLayout
    private lateinit var appsCount: TextView
    private lateinit var search: EditText
    private lateinit var filterSeg: Segmented

    private val tick = object : Runnable {
        override fun run() {
            refresh()
            h.postDelayed(this, 1000)
        }
    }

    // ═════════════════════ Ciclo de vida ═════════════════════

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        store = Store(this)
        onBack { handleBack() }
        buildUi()
        loadApps()
        if (!store.onboarded) showOnboarding()
        openTabFrom(intent)
        handleNfcIntent(intent)
        if (applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0 && intent.hasExtra("render_widgets"))
            Widgets.renderSamples(this)
    }

    override fun onNewIntent(i: Intent) {
        super.onNewIntent(i)
        openTabFrom(i)
        handleNfcIntent(i)
    }

    override fun onResume() {
        super.onResume()
        enableReader(this)
        lastLocked = null; setupKey = ""
        h.removeCallbacks(tick); h.post(tick)
        loadTodayStats()
        if (tab == 1) loadUsage()
    }

    override fun onPause() {
        super.onPause()
        disableReader()
        h.removeCallbacks(tick)
        Widgets.refresh(this)   // apps, límites o ajustes pueden haber cambiado
    }

    /** Los widgets abren la app en una pestaña concreta. */
    private fun openTabFrom(i: Intent?) {
        val t = i?.getIntExtra(Widgets.EXTRA_TAB, -1) ?: -1
        if (t >= 0 && onboarding == null) selectTab(t, animate = false)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() = handleBack()

    private fun handleBack() {
        when {
            onboarding?.back() == true -> {}
            onboarding == null && tab != 0 -> selectTab(0)
            else -> moveTaskToBack(true)
        }
    }

    private fun handleNfcIntent(i: Intent?) {
        if (i?.action != NfcAdapter.ACTION_TECH_DISCOVERED) return
        val tag: Tag? = if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(NfcAdapter.EXTRA_TAG, Tag::class.java)
        else @Suppress("DEPRECATION") i.getParcelableExtra(NfcAdapter.EXTRA_TAG)
        tag?.let { onTag(it.hex()) }
    }

    override fun onTagDiscovered(tag: Tag) {
        val id = tag.hex()
        runOnUiThread { onTag(id) }
    }

    private fun onTag(id: String) {
        val locked = Lock.state(this).locked
        ring.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        keyWaiter?.let { waiting ->
            if (id == store.tagId) { keyWaiter = null; keySheet?.dismiss(); waiting() } else toast(R.string.toast_wrong_key)
            return
        }
        when {
            onboarding != null && onboarding?.pairing != true -> return
            onboarding != null || pairSheet != null || store.tagId == null -> {
                if (locked) { toast(R.string.toast_cant_change_key); return }
                store.tagId = id
                pairSheet?.dismiss(); pairSheet = null
                toast(R.string.toast_key_paired)
            }
            id != store.tagId -> toast(R.string.toast_wrong_key)
            locked -> { Lock.unlockAll(this); toast(R.string.toast_unlocked) }
            else -> startLock(fromTag = true)
        }
        lastLocked = null; setupKey = ""
        refresh()
        onboarding?.render()
    }

    // ═════════════════════ Estructura ═════════════════════

    private fun buildUi() {
        val root = col().apply { setBackgroundColor(C.BG); fitsSystemWindows = true }
        screen = FrameLayout(this)
        screen.addView(root, FrameLayout.LayoutParams(-1, -1))
        val content = FrameLayout(this)
        root.addView(content, lp(h = 0, weight = 1f))

        pages = List(4) {
            ScrollView(this).apply {
                isVerticalScrollBarEnabled = false
                isFillViewport = true
                addView(col().apply { setPadding(dp(20), dp(16), dp(20), dp(40)) })
            }
        }
        pages.forEach { content.addView(it, FrameLayout.LayoutParams(-1, -1)) }
        buildFocus(page(0))
        buildUsage(page(1))
        buildApps(page(2))
        buildSettings(page(3))

        // barra de navegación inferior
        root.addView(divider())
        val bar = row().apply { setPadding(dp(8), dp(6), dp(8), dp(6)); setBackgroundColor(C.BG) }
        nav = listOf(R.drawable.ic_focus to s(R.string.tab_focus), R.drawable.ic_chart to s(R.string.tab_usage), R.drawable.ic_apps to s(R.string.tab_apps), R.drawable.ic_settings to s(R.string.tab_settings))
            .mapIndexed { i, (res, name) ->
                val item = col().apply {
                    gravity = Gravity.CENTER
                    setPadding(0, dp(8), 0, dp(8))
                    background = ripple(null, dpf(16))
                    tap { selectTab(i) }
                }
                val ic = icon(res, C.FAINT, 24)
                val tv = text(name, 11f, C.FAINT, F.medium).apply { gravity = Gravity.CENTER; setPadding(0, dp(4), 0, 0) }
                item.addView(ic); item.addView(tv)
                bar.addView(item, lp(0, weight = 1f))
                ic to tv
            }
        root.addView(bar, lp())
        setContentView(screen)
        selectTab(0, animate = false)
    }

    private fun showOnboarding() {
        val o = Onboarding(this, { apps }) {
            onboarding?.let { screen.removeView(it.view) }
            onboarding = null
            selectTab(0, animate = false); page(0).fadeIn()
            lastLocked = null; setupKey = ""; refresh()
        }
        onboarding = o
        screen.addView(o.view, FrameLayout.LayoutParams(-1, -1))
        o.start()
    }

    private fun page(i: Int) = pages[i].getChildAt(0) as LinearLayout

    private fun selectTab(i: Int, animate: Boolean = true) {
        tab = i
        pages.forEachIndexed { j, p -> p.visibility = if (j == i) View.VISIBLE else View.GONE }
        if (animate) page(i).fadeIn()
        nav.forEachIndexed { j, (ic, tv) ->
            val c = if (j == i) C.TEXT else C.FAINT
            ic.imageTintList = android.content.res.ColorStateList.valueOf(c); tv.setTextColor(c)
        }
        if (i == 1) loadUsage()
        if (i == 2) loadUsageForApps()
    }

    // ═════════════════════ FOCO ═════════════════════

    private fun buildFocus(p: LinearLayout) {
        greet = text("", 30f, font = F.medium)
        dateTv = text("", 15f, C.DIM).apply { setPadding(0, dp(6), 0, 0) }
        p.addView(greet); p.addView(dateTv)

        alertBox = col()
        p.addView(alertBox, lp())

        ring = RingView(this).apply {
            background = ripple(null, dpf(150))
            tap { if (!Lock.state(this@MainActivity).locked) startLock() else toast(R.string.toast_tap_key_back) }
        }
        p.addView(ring, LinearLayout.LayoutParams(dp(264), dp(264)).apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = dp(28); bottomMargin = dp(24) })

        // selector de modo
        modeBox = col()
        modeBox.addView(caption(s(R.string.duration)).apply { setPadding(dp(4), 0, 0, dp(10)) })
        modeSeg = segmented(listOf(s(R.string.mode_key), "30 min", "1 h", "2 h", s(R.string.other)), 0) { i ->
            if (MODES[i] == -1) customTimer() else selectedMin = MODES[i]
            styleModes()
        }
        modeBox.addView(modeSeg.view, lp())
        modeHint = text("", 13f, C.DIM).apply { setPadding(dp(4), dp(12), dp(4), dp(20)) }
        modeBox.addView(modeHint)
        p.addView(modeBox, lp())

        cta = button("") { startLock() }
        p.addView(cta, lp())

        lockedActions = row().apply { visibility = View.GONE }
        addTimeBtn = button("+15 min", Btn.SECONDARY) { Lock.addTimer(this, 15 * 60_000L); refresh() }
        emergencyBtn = button(s(R.string.emergency), Btn.GHOST) { onEmergency() }
        lockedActions.addView(addTimeBtn, lp(0, weight = 1f).apply { rightMargin = dp(10) })
        lockedActions.addView(emergencyBtn, lp(0, weight = 1f))
        p.addView(lockedActions, lp().apply { topMargin = dp(10) })

        // resumen de hoy
        p.addView(section(s(R.string.today), s(R.string.see_usage)) { selectTab(1) })
        val stats = card(16).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        fun stat(label: String): TextView {
            if (stats.childCount > 0) stats.addView(View(this).apply { setBackgroundColor(C.LINE) }, LinearLayout.LayoutParams(1, dp(36)))
            val c = col().apply { gravity = Gravity.CENTER_HORIZONTAL }
            // tres columnas iguales: la cifra encoge antes que pisar la de al lado
            val v = text("—", 22f, font = F.medium).apply {
                gravity = Gravity.CENTER; maxLines = 1
                setAutoSizeTextTypeUniformWithConfiguration(13, 22, 1, android.util.TypedValue.COMPLEX_UNIT_SP)
            }
            c.addView(v, lp(h = dp(30)).apply { leftMargin = dp(6); rightMargin = dp(6) })
            c.addView(text(label, 12f, C.DIM).apply { gravity = Gravity.CENTER; setPadding(0, dp(6), 0, 0) }, lp())
            stats.addView(c, lp(0, weight = 1f))
            return v
        }
        statScreen = stat(s(R.string.stat_screen)); statAvoided = stat(s(R.string.stat_avoided)); statFocus = stat(s(R.string.stat_focus))
        p.addView(stats)

        // horarios
        p.addView(section(s(R.string.schedules), s(R.string.add)) { scheduleSheet() })
        schedBox = col()
        p.addView(schedBox, lp())

    }

    // ═════════════════════ AJUSTES ═════════════════════

    private fun buildSettings(p: LinearLayout) {
        p.addView(text(s(R.string.tab_settings), 30f, font = F.medium))

        p.addView(section(s(R.string.sec_key)))
        val b = card(0)
        keyValue = text("", 14f, C.DIM)
        b.addView(settingRow(s(R.string.your_key), keyValue) { pairingSheet() })
        b.addView(divider().margins(l = dp(18)))
        b.addView(settingRow(s(R.string.which_tag), icon(R.drawable.ic_chevron, C.FAINT, 18), s(R.string.which_tag_sub)) { KeyGuide.sheet(this) })
        strictSw = toggle(store.strict) { sw, on ->
            if (!on && Lock.state(this).locked) { sw.isChecked = true; toast(R.string.toast_unlock_first_key); return@toggle }
            if (!on && Parental.needed(this)) { sw.isChecked = true; askPin { sw.isChecked = false }; return@toggle }
            store.strict = on
        }
        // la versión de Google Play no lleva modo estricto (política de Accesibilidad)
        if (BuildConfig.STRICT_MODE) {
            b.addView(divider().margins(l = dp(18)))
            b.addView(settingRow(s(R.string.strict_mode), strictSw, s(R.string.strict_mode_sub)))
        }
        p.addView(b)

        p.addView(section(s(R.string.sec_parental)))
        parentalBox = card(0)
        p.addView(parentalBox)
        renderParental()

        p.addView(section(s(R.string.sec_permissions)))
        val perms = card(0)
        svcValue = text("", 14f, font = F.medium)
        perms.addView(settingRow(s(R.string.perm_service), svcValue, s(R.string.perm_service_sub)) { accessibilitySheet() })
        perms.addView(divider().margins(l = dp(18)))
        usageValue = text("", 14f, font = F.medium)
        perms.addView(settingRow(s(R.string.perm_usage), usageValue, s(R.string.perm_usage_sub)) {
            startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
        })
        perms.addView(divider().margins(l = dp(18)))
        nfcValue = text("", 14f, font = F.medium)
        perms.addView(settingRow("NFC", nfcValue, s(R.string.perm_nfc_sub)) { startActivity(Intent(Settings.ACTION_NFC_SETTINGS)) })
        p.addView(perms)

        p.addView(section(s(R.string.sec_widgets)))
        val w = card(0)
        w.addView(settingRow(s(R.string.widget_style), icon(R.drawable.ic_palette, C.ACCENT, 20), s(R.string.widget_style_sub)) { widgetStyleSheet() })
        val mini = s(R.string.mini_suffix)
        listOf(
            Triple(R.string.w_status, R.string.w_status_desc, StatusWidget::class.java),
            Triple(R.string.w_quick, R.string.w_quick_desc, QuickWidget::class.java),
            Triple(R.string.w_free, R.string.w_free_desc, FreeWidget::class.java),
            Triple(R.string.w_week, R.string.w_week_desc, WeekWidget::class.java),
            Triple(R.string.w_hours, R.string.w_hours_desc, HoursWidget::class.java),
            Triple(R.string.w_limits, R.string.w_limits_desc, LimitsWidget::class.java),
            Triple(R.string.w_focus, R.string.w_focus_desc, FocusWidget::class.java),
            Triple(R.string.w_today_square, R.string.w_today_square_desc, TodaySquareWidget::class.java),
            Triple(R.string.w_mini_status, R.string.w_mini_status_desc, MiniStatusWidget::class.java),
            Triple(R.string.w_mini_quick, R.string.w_mini_quick_desc, MiniQuickWidget::class.java),
            Triple(R.string.w_mini_free, R.string.w_mini_free_desc, MiniFreeWidget::class.java),
            Triple(R.string.w_mini_today, R.string.w_mini_today_desc, MiniTodayWidget::class.java),
            Triple(R.string.w_mini_focus, R.string.w_mini_focus_desc, MiniFocusWidget::class.java),
            Triple(R.string.w_mini_unlocks, R.string.w_mini_unlocks_desc, MiniUnlocksWidget::class.java),
            Triple(R.string.w_mini_vs, R.string.w_mini_vs_desc, MiniVsWidget::class.java),
            Triple(R.string.w_mini_top, R.string.w_mini_top_desc, MiniTopWidget::class.java),
        ).forEach { (name, sub, cls) ->
            w.addView(divider().margins(l = dp(18)))
            val small = cls.simpleName.startsWith("Mini")
            w.addView(settingRow(s(name) + if (small) mini else "", text(s(R.string.add), 14f, C.ACCENT, F.medium), s(sub)) { pinWidget(cls) })
        }
        p.addView(w)

        p.addView(section(s(R.string.sec_more)))
        val more = card(0)
        more.addView(settingRow(s(R.string.grayscale), icon(R.drawable.ic_chevron, C.FAINT, 18), s(R.string.grayscale_sub)) { grayscaleSheet() })
        more.addView(divider().margins(l = dp(18)))
        more.addView(settingRow(s(R.string.why_it_works), icon(R.drawable.ic_chevron, C.FAINT, 18)) { scienceSheet() })
        more.addView(divider().margins(l = dp(18)))
        more.addView(settingRow(s(R.string.show_welcome), icon(R.drawable.ic_chevron, C.FAINT, 18)) {
            // en la bienvenida se cambia la llave y las apps: con control parental, pide el PIN
            guard { if (onboarding == null) showOnboarding() }
        })
        more.addView(divider().margins(l = dp(18)))
        more.addView(settingRow(s(R.string.source_code), icon(R.drawable.ic_chevron, C.FAINT, 18), s(R.string.source_code_sub, BuildConfig.VERSION_NAME)) {
            runCatching { startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(s(R.string.repo_url)))) }
        })
        p.addView(more)
    }

    /** Tema y forma de los puntos para todos los widgets (cada uno se puede cambiar aparte al reconfigurarlo). */
    private fun widgetStyleSheet() = sheet(s(R.string.widget_style)) { d ->
        addView(text(s(R.string.widget_style_help), 13f, C.DIM).apply { setPadding(0, 0, 0, dp(16)) })
        val grid = col()
        val cells = mutableListOf<Pair<String, View>>()
        fun paintSel() = cells.forEach { (id, v) ->
            v.background = rounded(Color.TRANSPARENT, dpf(20), dp(2), if (id == store.widgetTheme) C.ACCENT else Color.TRANSPARENT)
        }
        fun fill() {
            grid.removeAllViews(); cells.clear()
            Themes.all(this@MainActivity).chunked(2).forEach { pair ->
                val r = row()
                pair.forEachIndexed { i, t ->
                    val cell = col().apply { gravity = Gravity.CENTER_HORIZONTAL; setPadding(dp(6), dp(6), dp(6), dp(8)) }
                    val img = ImageView(this@MainActivity).apply {
                        setImageBitmap(Widgets.preview(this@MainActivity, Widgets.Kind.MINI_STATUS, t, store.widgetSquare))
                        adjustViewBounds = true
                        // Cristal no tiene fondo: se enseña sobre un degradado que hace de fondo de pantalla
                        if (t.clear) background = android.graphics.drawable.GradientDrawable(
                            android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                            intArrayOf(Color.parseColor("#3A4E7A"), Color.parseColor("#8A5A7A"))
                        ).apply { cornerRadius = dpf(16) }
                    }
                    cell.addView(img, lp())
                    cell.addView(text(s(t.name), 13f, C.DIM, F.medium).apply { gravity = Gravity.CENTER; setPadding(0, dp(8), 0, 0) }, lp())
                    cell.tap { store.widgetTheme = t.id; paintSel(); Widgets.refresh(this@MainActivity) }
                    cells += t.id to cell
                    r.addView(cell, lp(0, weight = 1f).apply { if (i == 0) rightMargin = dp(6) })
                }
                if (pair.size == 1) r.addView(View(this@MainActivity), lp(0, weight = 1f))
                grid.addView(r, lp().apply { bottomMargin = dp(6) })
            }
            paintSel()
        }
        fill()
        addView(grid, lp())
        addView(caption(s(R.string.dot_shape)).apply { setPadding(dp(4), dp(18), 0, dp(10)) })
        addView(segmented(listOf(s(R.string.shape_dots), s(R.string.shape_pixels)), if (store.widgetSquare) 1 else 0) { i ->
            store.widgetSquare = i == 1; fill(); Widgets.refresh(this@MainActivity)
        }.view, lp())
        addView(button(s(R.string.done)) { d.dismiss() }.margins(t = dp(24)))
    }

    /** Con control parental, lo que afloja las reglas pide antes el PIN. */
    private fun guard(f: () -> Unit) = if (Parental.needed(this)) { askPin { f() }; Unit } else f()

    // ── Control parental ──

    private fun renderParental() {
        val c = parentalBox
        c.removeAllViews()
        if (!store.parental) {
            c.addView(settingRow(s(R.string.parental), text(s(R.string.turn_on), 14f, C.ACCENT, F.medium), s(R.string.parental_sub)) { parentalIntro() })
            return
        }
        c.addView(settingRow(s(R.string.parental), text(s(R.string.active), 14f, C.OK, F.medium), s(R.string.parental_on_sub)))
        if (BuildConfig.STRICT_MODE) {
            c.addView(divider().margins(l = dp(18)))
            val sw = toggle(store.guardSystem) { sw, on ->
                if (!on && Parental.needed(this)) { sw.isChecked = true; askPin { sw.isChecked = false }; return@toggle }
                store.guardSystem = on
                // recién activado: hasta apagar la pantalla puedes seguir en Ajustes sin el PIN
                if (on) store.pinPassUntil = System.currentTimeMillis() + Parental.PASS_MS
            }
            c.addView(settingRow(s(R.string.guard_system), sw, s(R.string.guard_system_sub)))
        }
        c.addView(divider().margins(l = dp(18)))
        c.addView(settingRow(s(R.string.parental_log), icon(R.drawable.ic_chevron, C.FAINT, 18), s(R.string.parental_log_sub)) { parentalLog() })
        c.addView(divider().margins(l = dp(18)))
        c.addView(settingRow(s(R.string.parental_tips), icon(R.drawable.ic_chevron, C.FAINT, 18)) { parentalTips() })
        c.addView(divider().margins(l = dp(18)))
        c.addView(settingRow(s(R.string.pin_change), icon(R.drawable.ic_chevron, C.FAINT, 18)) { guard { createPin { renderParental() } } })
        c.addView(divider().margins(l = dp(18)))
        c.addView(settingRow(s(R.string.parental_off), icon(R.drawable.ic_chevron, C.FAINT, 18)) {
            guard { Parental.clear(this); toast(R.string.parental_removed); renderParental() }
        })
    }

    private fun parentalIntro() = sheet(s(R.string.parental)) { d ->
        addView(text(s(R.string.parental_intro), 14f, C.DIM))
        addView(featureRow(R.drawable.ic_lock, s(R.string.parental_f1_t), s(R.string.parental_f1_s)))
        addView(featureRow(R.drawable.ic_key, s(R.string.parental_f2_t), s(R.string.parental_f2_s)))
        if (BuildConfig.STRICT_MODE) addView(featureRow(R.drawable.ic_settings, s(R.string.parental_f3_t), s(R.string.parental_f3_s)))
        addView(featureRow(R.drawable.ic_chart, s(R.string.parental_f4_t), s(R.string.parental_f4_s)))
        addView(button(s(R.string.pin_create_btn)) { d.dismiss(); createPin { renderParental() } }.margins(t = dp(28)))
        addView(button(s(R.string.not_now), Btn.GHOST) { d.dismiss() }.margins(t = dp(8)))
    }

    private fun parentalLog() = sheet(s(R.string.parental_log)) { d ->
        val lines = Parental.logLines(this@MainActivity)
        if (lines.isEmpty()) addView(text(s(R.string.parental_log_empty), 14f, C.DIM))
        lines.forEach { addView(text("• $it", 14f, C.TEXT).apply { setPadding(0, dp(6), 0, dp(6)) }) }
        addView(button(s(R.string.ok_got_it), Btn.SECONDARY) { d.dismiss() }.margins(t = dp(24)))
    }

    private fun parentalTips() = sheet(s(R.string.parental_tips)) { d ->
        addView(text(s(if (BuildConfig.STRICT_MODE) R.string.parental_tips_body else R.string.parental_tips_body_play), 14f, C.DIM))
        addView(button(s(R.string.ok_got_it), Btn.SECONDARY) { d.dismiss() }.margins(t = dp(24)))
    }

    private fun pinWidget(cls: Class<*>) {
        val m = android.appwidget.AppWidgetManager.getInstance(this)
        if (m.isRequestPinAppWidgetSupported) m.requestPinAppWidget(android.content.ComponentName(this, cls), null, null)
        else toast(R.string.toast_add_widget_manually)
    }

    private fun status(v: TextView, ok: Boolean, off: String = s(R.string.turn_on)) {
        v.text = if (ok) s(R.string.active) else off
        v.setTextColor(if (ok) C.OK else C.ACCENT)
    }

    private fun settingRow(title: String, right: View, sub: String? = null, onClick: (() -> Unit)? = null): View {
        val r = row().apply {
            setPadding(dp(18), dp(16), dp(16), dp(16))
            if (onClick != null) { background = ripple(null, dpf(22)); tap(f = onClick) }
        }
        val c = col()
        c.addView(text(title, 15f))
        if (sub != null) c.addView(text(sub, 12f, C.DIM).apply { setPadding(0, dp(4), 0, 0) })
        r.addView(c, lp(0, weight = 1f))
        r.addView(right)
        return r
    }

    private fun styleModes() {
        val idx = MODES.indexOf(selectedMin).takeIf { it >= 0 } ?: MODES.indexOf(-1)
        modeSeg.select(idx)
        val custom = MODES.indexOf(-1)
        modeSeg.items[custom].text = if (idx == custom) shortDur(selectedMin) else s(R.string.other)
        modeHint.text = if (selectedMin == 0) s(R.string.mode_hint_key)
        else s(R.string.mode_hint_timer, shortDur(selectedMin))
        cta.text = if (selectedMin == 0) s(R.string.lock) else s(R.string.lock_for, shortDur(selectedMin))
    }

    private fun startLock(fromTag: Boolean = false) {
        if (store.blockedApps.isEmpty() && !store.strict) {
            toast(R.string.toast_pick_apps_first); selectTab(2); return
        }
        if (fromTag || selectedMin == 0) {
            if (store.tagId == null) { pairingSheet(); return }
            Lock.startManual(this)
        } else Lock.addTimer(this, selectedMin * 60_000L)
        ring.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        lastLocked = null; refresh()
    }

    private fun refresh() {
        val now = System.currentTimeMillis()
        val st = Lock.state(this, now)

        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        greet.text = s(when { hour < 6 -> R.string.greet_night; hour < 13 -> R.string.greet_morning; hour < 20 -> R.string.greet_afternoon; else -> R.string.greet_evening })
        // el idioma de la app (puede no ser el del sistema: Ajustes → Apps → Idioma)
        val loc = resources.configuration.locales[0]
        val pattern = android.text.format.DateFormat.getBestDateTimePattern(loc, "EEEEdMMMM")
        dateTv.text = SimpleDateFormat(pattern, loc).format(Date()).replaceFirstChar { it.uppercase(loc) }

        if (st.locked) {
            ring.color = C.ACCENT
            when {
                st.timerUntil > 0 -> {
                    val total = (st.timerUntil - store.timerFrom).coerceAtLeast(1L)
                    ring.setProgress((st.timerUntil - now).toFloat() / total)
                    ring.setLabel(clock(st.timerUntil - now), s(R.string.ring_left))
                    ring.pulsing = false
                }
                st.scheduleEnd != null && !st.manual -> {
                    val from = store.lockedSince.takeIf { it > 0 } ?: now
                    ring.setProgress((st.scheduleEnd - now).toFloat() / (st.scheduleEnd - from).coerceAtLeast(1L))
                    ring.setLabel(clock(st.scheduleEnd - now), s(R.string.ring_schedule))
                    ring.pulsing = false
                }
                else -> {
                    ring.setProgress(1f)
                    ring.setLabel(clock(now - store.lockedSince), s(R.string.ring_focus))
                    ring.pulsing = true
                }
            }
            cta.text = s(if (store.tagId != null) R.string.cta_tap_key else R.string.cta_locked)
            restyle(cta, Btn.SECONDARY)
            addTimeBtn.visibility = if (st.timerUntil > 0) View.VISIBLE else View.GONE
            emergencyBtn.text = when {
                st.emergencyAt > 0 -> s(R.string.cancel_countdown, clock(st.emergencyAt - now))
                store.parental -> s(R.string.pin_unlock_btn)
                else -> s(R.string.emergency)
            }
        } else {
            ring.color = C.TEXT
            ring.setProgress(0f)
            ring.setLabel(s(R.string.ring_free), q(R.plurals.apps_in_list, store.blockedApps.size))
            ring.pulsing = false
        }

        if (lastLocked != st.locked) {
            lastLocked = st.locked
            modeBox.visibility = if (st.locked) View.GONE else View.VISIBLE
            lockedActions.visibility = if (st.locked) View.VISIBLE else View.GONE
            if (!st.locked) { restyle(cta, Btn.PRIMARY); styleModes() }
            renderSchedules()
            appRows.forEach { styleRow(it) }
            strictSw.isChecked = store.strict
        }
        keyValue.text = store.tagId?.let { "···" + it.takeLast(4) } ?: s(R.string.pair)
        status(svcValue, blockerEnabled())
        status(usageValue, Usage.hasPermission(this), s(R.string.grant_access))
        status(nfcValue, nfcOn(), s(R.string.switch_on))
        refreshAlerts()
        onboarding?.tick()
    }

    // ── Avisos: sólo lo que falta para que Tapa funcione; cada uno desaparece al resolverlo ──

    private data class Alert(val title: String, val sub: String, val action: () -> Unit)

    private fun refreshAlerts() {
        val alerts = mutableListOf<Alert>().apply { addAll(listOfNotNull(
            Alert(s(R.string.alert_service_t), s(R.string.alert_service_s)) { accessibilitySheet() }.takeIf { !blockerEnabled() },
            Alert(s(R.string.alert_key_t), s(R.string.alert_key_s)) { pairingSheet() }.takeIf { store.tagId == null },
            Alert(s(R.string.alert_nfc_t), s(R.string.alert_nfc_s)) { startActivity(Intent(Settings.ACTION_NFC_SETTINGS)) }.takeIf { !nfcOn() },
        )) }
        // capturas para las tiendas en el emulador (sin NFC): sólo en depuración y con -e shots
        if (BuildConfig.DEBUG && intent.hasExtra("shots")) alerts.clear()
        val key = alerts.joinToString("|") { it.title }
        if (key == setupKey) return
        setupKey = key
        alertBox.removeAllViews()
        if (alerts.isEmpty()) return

        val c = card(0).margins(t = dp(20))
        alerts.forEachIndexed { i, al ->
            if (i > 0) c.addView(divider().margins(l = dp(42)))
            val r = row().apply { setPadding(dp(18), dp(14), dp(16), dp(14)); background = ripple(null, dpf(22)); tap(f = al.action) }
            r.addView(View(this).apply { background = rounded(C.ACCENT, dpf(4)) }, LinearLayout.LayoutParams(dp(8), dp(8)).apply { rightMargin = dp(16) })
            val t = col()
            t.addView(text(al.title, 15f, font = F.medium))
            t.addView(text(al.sub, 12f, C.DIM).apply { setPadding(0, dp(3), 0, 0) })
            r.addView(t, lp(0, weight = 1f))
            r.addView(icon(R.drawable.ic_chevron, C.FAINT, 18))
            c.addView(r)
        }
        alertBox.addView(c)
    }

    // ── Paneles ──

    private fun pairingSheet() {
        if (Lock.state(this).locked) { toast(R.string.toast_unlock_first); return }
        if (store.tagId != null && Parental.needed(this)) { askPin { pairingSheet() }; return }
        pairSheet = sheet {
            val r = RingView(this@MainActivity).apply {
                color = C.ACCENT; pulsing = true; setLabel("", ""); setProgress(0f, false)
            }
            val frame = FrameLayout(this@MainActivity)
            frame.addView(r, FrameLayout.LayoutParams(dp(150), dp(150), Gravity.CENTER))
            frame.addView(icon(R.drawable.ic_nfc, C.TEXT, 44), FrameLayout.LayoutParams(dp(44), dp(44), Gravity.CENTER))
            addView(frame, lp(h = dp(170)))
            addView(text(s(if (store.tagId == null) R.string.pair_title else R.string.pair_title_new), 22f, font = F.medium).apply { gravity = Gravity.CENTER; setPadding(0, dp(12), 0, 0) }, lp())
            addView(text(s(R.string.pair_hint), 14f, C.DIM).apply {
                gravity = Gravity.CENTER; setPadding(dp(8), dp(10), dp(8), dp(16))
            }, lp())
            addView(text(s(R.string.no_key_yet_link), 14f, C.ACCENT, F.medium).apply {
                gravity = Gravity.CENTER; setPadding(0, 0, 0, dp(20)); tap { KeyGuide.sheet(this@MainActivity) }
            }, lp())
            addView(button(s(R.string.cancel), Btn.GHOST) { it.dismiss() }, lp())
            it.setOnDismissListener { pairSheet = null }
        }
    }

    /** Pide pasar la llave antes de f. Sin llave vinculada no hay forma: explica por qué y no hace nada. */
    private fun withKey(title: String, sub: String, unpaired: String, f: () -> Unit) {
        if (store.tagId == null) { sheet(title) { addView(text(unpaired, 14f, C.DIM)); addView(button(s(R.string.ok_got_it), Btn.SECONDARY) { it.dismiss() }.margins(t = dp(24))) }; return }
        keyWaiter = f
        keySheet = sheet {
            val r = RingView(this@MainActivity).apply { color = C.ACCENT; pulsing = true; setLabel("", ""); setProgress(0f, false) }
            val frame = FrameLayout(this@MainActivity)
            frame.addView(r, FrameLayout.LayoutParams(dp(150), dp(150), Gravity.CENTER))
            frame.addView(icon(R.drawable.ic_nfc, C.TEXT, 44), FrameLayout.LayoutParams(dp(44), dp(44), Gravity.CENTER))
            addView(frame, lp(h = dp(170)))
            addView(text(title, 22f, font = F.medium).apply { gravity = Gravity.CENTER; setPadding(0, dp(12), 0, 0) }, lp())
            addView(text(if (nfcOn()) sub else s(R.string.key_nfc_off), 14f, C.DIM).apply { gravity = Gravity.CENTER; setPadding(dp(8), dp(10), dp(8), dp(24)) }, lp())
            addView(button(s(R.string.cancel), Btn.GHOST) { it.dismiss() }, lp())
            it.setOnDismissListener { keyWaiter = null; keySheet = null }
        }
    }

    /**
     * Aviso destacado que exige Google Play antes de mandar a activar un servicio de accesibilidad:
     * qué datos usa, para qué, y un «Acepto» explícito. Cerrar el panel no cuenta como aceptar.
     */
    fun accessibilitySheet() = sheet(s(R.string.a11y_title)) {
        addView(text(s(R.string.a11y_disclosure), 14f, C.TEXT))
        addView(text(s(R.string.a11y_steps), 14f, C.DIM).apply { setPadding(0, dp(16), 0, 0) })
        addView(button(s(if (store.a11yConsent) R.string.open_settings else R.string.a11y_accept)) {
            store.a11yConsent = true
            it.dismiss(); startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }.margins(t = dp(24)))
        if (!store.a11yConsent) addView(button(s(R.string.not_now), Btn.GHOST) { it.dismiss() }.margins(t = dp(8)))
    }

    private fun grayscaleSheet() = sheet(s(R.string.grayscale)) {
        addView(text(s(R.string.grayscale_body), 14f, C.DIM))
        addView(button(s(R.string.open_accessibility)) { it.dismiss(); startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }.margins(t = dp(24)))
    }

    private fun scienceSheet() = sheet(s(R.string.why_it_works)) {
        listOf(
            R.string.sci_pause_t to R.string.sci_pause_s,
            R.string.sci_friction_t to R.string.sci_friction_s,
            R.string.grayscale to R.string.sci_gray_s,
            R.string.sci_sleep_t to R.string.sci_sleep_s,
            R.string.sci_measure_t to R.string.sci_measure_s,
        ).forEach { (t, d) ->
            addView(text(s(t), 16f, font = F.medium).apply { setPadding(0, dp(14), 0, dp(4)) })
            addView(text(s(d), 14f, C.DIM))
        }
        addView(button(s(R.string.ok_got_it), Btn.SECONDARY) { it.dismiss() }.margins(t = dp(28)))
    }

    private fun onEmergency() {
        if (store.emergencyAt > 0) { store.emergencyAt = 0; refresh(); return }
        // con control parental no hay cuenta atrás que esperar: desbloquea un adulto con el PIN
        if (store.parental) { askPin(s(R.string.pin_unlock_title)) { Lock.unlockAll(this); toast(R.string.toast_unlocked); refresh() }; return }
        sheet(s(R.string.emergency_title)) {
            addView(text(s(R.string.emergency_body), 14f, C.DIM))
            addView(button(s(R.string.better_not)) { it.dismiss() }.margins(t = dp(24)))
            addView(button(s(R.string.emergency_start), Btn.GHOST) {
                store.emergencyAt = System.currentTimeMillis() + Lock.EMERGENCY_WAIT
                it.dismiss(); refresh()
            }.margins(t = dp(10)))
        }
    }

    /** Límite de un día de la semana. onPick(null) = como los demás días; 0 = sin límite. */
    private fun dayLimitSheet(dayName: String, current: Int?, base: Int, onPick: (Int?) -> Unit) = sheet(s(R.string.limit_on_day, dayName)) { d ->
        val options = listOf(SAME_AS_BASE, 0, 15, 30, 45, 60, 90, 120, OTHER)
        val sameLabel = s(R.string.day_same, if (base == 0) s(R.string.no_limit).lowercase() else shortDur(base))
        val r = col()
        options.chunked(3).forEachIndexed { ri, chunk ->
            val line = row()
            chunk.forEachIndexed { ci, m ->
                val on = when (m) { SAME_AS_BASE -> current == null; OTHER -> current != null && current != 0 && current !in options; else -> current == m }
                val label = when (m) {
                    SAME_AS_BASE -> s(R.string.day_same_short); 0 -> s(R.string.no_limit)
                    OTHER -> if (on) shortDur(current!!) else s(R.string.other); else -> shortDur(m)
                }
                val t = text(label, 14f, if (on) C.BG else C.TEXT, F.medium).apply {
                    gravity = Gravity.CENTER; setSingleLine(true); setPadding(0, dp(13), 0, dp(13))
                    background = ripple(rounded(if (on) C.TEXT else C.SURFACE2, dpf(12)), dpf(12), onLight = on)
                    tap {
                        when (m) {
                            SAME_AS_BASE -> { d.dismiss(); onPick(null) }
                            OTHER -> pickDuration(s(R.string.limit_on_day, dayName), current?.takeIf { it > 0 } ?: 60) { v -> d.dismiss(); onPick(v) }
                            else -> { d.dismiss(); onPick(m) }
                        }
                    }
                }
                line.addView(t, lp(0, weight = 1f).apply { if (ci < 2) rightMargin = dp(8) })
            }
            r.addView(line, lp().apply { if (ri > 0) topMargin = dp(8) })
        }
        addView(text(sameLabel, 13f, C.DIM).apply { setPadding(dp(4), 0, 0, dp(14)) })
        addView(r, lp())
        addView(button(s(R.string.cancel), Btn.GHOST) { d.dismiss() }.margins(t = dp(16)))
    }

    private fun picker(min: Int, max: Int, value: Int, labels: Array<String>? = null) = NumberPicker(this).apply {
        minValue = min; maxValue = max
        if (labels != null) displayedValues = labels
        this.value = value
        wrapSelectorWheel = true
    }

    private fun customTimer() = pickDuration(s(R.string.how_long), 60) { m -> selectedMin = m; styleModes() }

    /** Selector de horas y minutos (de 5 en 5). Sólo llama a onPick con más de 0 min. */
    private fun pickDuration(title: String, initialMin: Int, onPick: (Int) -> Unit) = sheet(title) {
        val hours = picker(0, 23, initialMin / 60)
        val mins = picker(0, 11, (initialMin % 60) / 5, Array(12) { "%02d".format(it * 5) })
        val r = row().apply { gravity = Gravity.CENTER }
        r.addView(hours); r.addView(text("h", 18f, C.DIM).apply { setPadding(dp(8), 0, dp(28), 0) })
        r.addView(mins); r.addView(text("min", 18f, C.DIM).apply { setPadding(dp(8), 0, 0, 0) })
        addView(r, lp())
        addView(button(s(R.string.choose)) {
            val m = hours.value * 60 + mins.value * 5
            if (m > 0) onPick(m) else toast(R.string.toast_min_5)
            if (m > 0) it.dismiss()
        }.margins(t = dp(20)))
    }

    // ── Horarios ──

    private fun renderSchedules() {
        schedBox.removeAllViews()
        val list = store.schedules
        if (list.isEmpty()) {
            val c = card()
            c.addView(text(s(R.string.sched_empty), 14f, C.DIM))
            val r = row().apply { setPadding(0, dp(14), 0, 0) }
            r.addView(button(s(R.string.sched_night), Btn.SECONDARY) { addPreset(Schedule(23 * 60, 7 * 60, 0x7F)) }, lp(0, weight = 1f).apply { rightMargin = dp(8) })
            r.addView(button(s(R.string.sched_work), Btn.SECONDARY) { addPreset(Schedule(9 * 60, 14 * 60, 0x1F)) }, lp(0, weight = 1f))
            c.addView(r)
            schedBox.addView(c)
            return
        }
        val c = card(0)
        val now = System.currentTimeMillis()
        list.forEachIndexed { i, sc ->
            if (i > 0) c.addView(divider().margins(l = dp(18)))
            val active = Lock.scheduleEnd(listOf(sc), now) != null
            val r = row().apply { setPadding(dp(18), dp(16), dp(16), dp(16)); background = ripple(null, dpf(22)) }
            val ic = icon(if (sc.start > sc.end) R.drawable.ic_moon else R.drawable.ic_lock, if (active) C.ACCENT else C.DIM, 20)
            r.addView(ic.margins(r = dp(14)))
            val t = col()
            t.addView(text("${Schedule.hhmm(sc.start)} – ${Schedule.hhmm(sc.end)}", 17f, font = F.medium))
            t.addView(text(sc.daysLabel(this@MainActivity) + if (active) s(R.string.sched_active_now) else "", 12f, if (active) C.ACCENT else C.DIM).apply { setPadding(0, dp(4), 0, 0) })
            r.addView(t, lp(0, weight = 1f))
            r.addView(icon(R.drawable.ic_chevron, C.FAINT, 18))
            r.tap { scheduleSheet(i) }
            c.addView(r)
        }
        schedBox.addView(c)
    }

    private fun addPreset(s: Schedule) {
        store.schedules = store.schedules + s
        lastLocked = null; refresh()
        toast(R.string.toast_schedule_added)
    }

    /** Crear (index = -1) o editar un horario. */
    private fun scheduleSheet(index: Int = -1) {
        val locked = Lock.state(this).locked
        if (index >= 0 && locked) { toast(R.string.toast_cant_change_schedule); return }
        if (index >= 0 && Parental.needed(this)) { askPin { scheduleSheet(index) }; return }
        val cur = store.schedules.getOrNull(index) ?: Schedule(22 * 60, 7 * 60, 0x7F)
        sheet(s(if (index < 0) R.string.sched_new else R.string.sched_edit)) { d ->
            val mins = Array(12) { "%02d".format(it * 5) }
            fun timeRow(label: String, m: Int): Pair<NumberPicker, NumberPicker> {
                val r = row().apply { gravity = Gravity.CENTER_VERTICAL }
                r.addView(text(label, 15f, C.DIM), lp(dp(70)))
                val hp = picker(0, 23, m / 60, Array(24) { "%02d".format(it) })
                val mp = picker(0, 11, (m % 60) / 5, mins)
                r.addView(hp); r.addView(text(":", 22f, C.DIM).apply { setPadding(dp(10), 0, dp(10), 0) }); r.addView(mp)
                addView(r, lp())
                return hp to mp
            }
            val (sh, sm) = timeRow(s(R.string.sched_from), cur.start)
            val (eh, em) = timeRow(s(R.string.sched_to), cur.end)

            addView(caption(s(R.string.sched_days)).apply { setPadding(0, dp(20), 0, dp(10)) })
            var mask = cur.days
            val days = row().apply { background = rounded(C.SURFACE2, dpf(14)); setPadding(dp(6), dp(4), dp(6), dp(4)) }
            resources.getStringArray(R.array.day_letters).forEachIndexed { i, n ->
                val cell = col().apply { gravity = Gravity.CENTER; setPadding(0, dp(10), 0, dp(8)); background = ripple(null, dpf(10)) }
                val letter = text(n, 15f, font = F.medium).apply { gravity = Gravity.CENTER }
                val mark = View(this@MainActivity)
                cell.addView(letter, lp())
                cell.addView(mark, LinearLayout.LayoutParams(dp(14), dp(2)).apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = dp(6) })
                fun paint() {
                    val on = (mask shr i) and 1 == 1
                    letter.setTextColor(if (on) C.TEXT else C.FAINT)
                    mark.background = if (on) rounded(C.ACCENT, dpf(1)) else null
                }
                paint()
                cell.tap { mask = mask xor (1 shl i); paint() }
                days.addView(cell, lp(0, weight = 1f))
            }
            addView(days, lp())

            addView(button(s(R.string.save)) {
                val sc = Schedule(sh.value * 60 + sm.value * 5, eh.value * 60 + em.value * 5, mask)
                if (mask == 0 || sc.start == sc.end) { toast(R.string.toast_sched_invalid); return@button }
                val l = store.schedules.toMutableList()
                if (index < 0) l += sc else l[index] = sc
                store.schedules = l
                d.dismiss(); lastLocked = null; refresh()
            }.margins(t = dp(24)))
            if (index >= 0) addView(button(s(R.string.sched_delete), Btn.GHOST) {
                store.schedules = store.schedules.toMutableList().also { it.removeAt(index) }
                d.dismiss(); lastLocked = null; refresh()
            }.margins(t = dp(10)))
        }
    }

    // ═════════════════════ USO ═════════════════════

    private fun buildUsage(p: LinearLayout) {
        p.addView(text(s(R.string.usage_title), 30f, font = F.medium))
        p.addView(text(s(R.string.usage_sub), 15f, C.DIM).apply { setPadding(0, dp(6), 0, 0) })
        usageBox = col()
        p.addView(usageBox, lp())
    }

    private fun loadTodayStats() {
        thread {
            val u = if (Usage.hasPermission(this)) Usage.today(this) else null
            runOnUiThread {
                statScreen.text = u?.let { Lock.durShort(it.total) } ?: "—"
                statAvoided.text = "${store.avoidedToday}"
                statFocus.text = Lock.durShort(store.focusToday + if (store.lockedSince > 0) System.currentTimeMillis() - store.lockedSince else 0L)
            }
        }
    }

    private fun loadUsage() {
        if (!Usage.hasPermission(this)) {
            usageBox.removeAllViews()
            val c = card().margins(t = dp(24))
            c.addView(icon(R.drawable.ic_chart, C.ACCENT, 28))
            c.addView(text(s(R.string.usage_need_t), 18f, font = F.medium).apply { setPadding(0, dp(14), 0, dp(6)) })
            c.addView(text(s(R.string.usage_need_s), 14f, C.DIM))
            c.addView(button(s(R.string.grant_access)) { startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }.margins(t = dp(18)))
            usageBox.addView(c)
            return
        }
        thread {
            Usage.invalidate()
            val days = (0..6).map { Usage.day(this, it) }
            runOnUiThread { renderUsage(days) }
        }
    }

    private fun renderUsage(days: List<DayUsage>) {
        usageBox.removeAllViews()
        val today = days[0]; val yesterday = days[1]
        todayUsage = today.perApp

        // héroe
        val hero = card(22).margins(t = dp(24))
        hero.addView(caption(s(R.string.usage_today_screen)))
        hero.addView(text(Lock.dur(today.total), 48f, font = F.light).apply { setPadding(0, dp(10), 0, dp(10)) })
        if (yesterday.total > 0) {
            val diff = ((today.total - yesterday.total) * 100 / yesterday.total).toInt()
            val good = diff <= 0
            val line = row()
            line.addView(text("${if (diff > 0) "+" else "−"}${kotlin.math.abs(diff)} %", 14f, if (good) C.OK else C.ACCENT, F.medium))
            line.addView(text(s(R.string.usage_vs_yesterday, Lock.dur(yesterday.total)), 14f, C.DIM))
            hero.addView(line)
        }
        usageBox.addView(hero)

        // tarjetas pequeñas
        val grid = row().margins(t = dp(10))
        listOf(
            "${today.unlocks}" to s(R.string.stat_unlocks),
            "${store.avoidedToday}" to s(R.string.stat_avoided),
            "${store.attemptsToday}" to s(R.string.stat_stopped),
        ).forEachIndexed { i, (v, k) ->
            val c = card(16)
            c.addView(text(v, 24f, font = F.medium))
            c.addView(text(k, 12f, C.DIM).apply { setPadding(0, dp(6), 0, 0) })
            grid.addView(c, lp(0, weight = 1f).apply { rightMargin = if (i < 2) dp(10) else 0 })
        }
        usageBox.addView(grid)

        // semana
        val avg = days.drop(1).filter { it.total > 0 }.map { it.total }.average().takeIf { !it.isNaN() }?.toLong() ?: 0L
        usageBox.addView(section(s(R.string.usage_last7)))
        val chart = card(18)
        if (avg > 0) chart.addView(text(s(R.string.usage_avg_day, Lock.dur(avg)), 13f, C.DIM).apply { setPadding(0, 0, 0, dp(14)) })
        val bars = row().apply { gravity = Gravity.BOTTOM }
        val max = days.maxOf { it.total }.coerceAtLeast(1L)
        val letters = resources.getStringArray(R.array.day_letters)
        days.reversed().forEachIndexed { idx, d ->
            val ago = 6 - idx
            val cal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -ago) }
            val dow = (cal.get(Calendar.DAY_OF_WEEK) + 5) % 7
            val cv = col().apply { gravity = Gravity.CENTER_HORIZONTAL or Gravity.BOTTOM }
            cv.addView(text(if (d.total > 0) "%.1f".format(d.total / 3_600_000.0) else "", 10f, if (ago == 0) C.TEXT else C.FAINT).apply { gravity = Gravity.CENTER })
            val hgt = (dp(120) * d.total / max).toInt().coerceAtLeast(dp(4))
            val bar = View(this).apply { background = rounded(if (ago == 0) C.ACCENT else C.SURFACE2, dpf(8)) }
            cv.addView(bar, LinearLayout.LayoutParams(dp(26), hgt).apply { topMargin = dp(6) })
            cv.addView(text(letters[dow], 12f, if (ago == 0) C.TEXT else C.DIM, F.medium).apply { gravity = Gravity.CENTER; setPadding(0, dp(8), 0, 0) })
            bars.addView(cv, LinearLayout.LayoutParams(0, dp(166), 1f))
            bar.scaleY = 0f; bar.pivotY = hgt.toFloat()
            bar.animate().scaleY(1f).setStartDelay(idx * 40L).setDuration(380).start()
        }
        chart.addView(bars)
        usageBox.addView(chart)

        // top apps
        usageBox.addView(section(s(R.string.usage_top_today)))
        val top = today.perApp.entries.sortedByDescending { it.value }.take(8)
        val list = card(0)
        if (top.isEmpty()) list.addView(text(s(R.string.usage_no_data), 14f, C.DIM).apply { setPadding(dp(18), dp(18), dp(18), dp(18)) })
        val topMax = top.firstOrNull()?.value ?: 1L
        val limits = store.limitsToday
        val icons = apps.associate { it.pkg to it.icon }
        top.forEachIndexed { i, (pkg, ms) ->
            if (i > 0) list.addView(divider().margins(l = dp(70)))
            val r = row().apply { setPadding(dp(18), dp(14), dp(18), dp(14)); background = ripple(null, dpf(22)) }
            r.addView(ImageView(this).apply { setImageDrawable(icons[pkg] ?: appIcon(pkg)) }, LinearLayout.LayoutParams(dp(36), dp(36)).apply { rightMargin = dp(16) })
            val cc = col()
            val line = row()
            line.addView(text(appName(pkg), 15f), lp(0, weight = 1f))
            val lim = limits[pkg]
            val over = lim != null && ms >= lim * 60_000L
            line.addView(text(Lock.dur(ms) + (lim?.let { " / $it min" } ?: ""), 13f, if (over) C.ACCENT else C.DIM, F.medium))
            cc.addView(line)
            val track = row().apply { background = rounded(C.SURFACE2, dpf(3)) }
            track.addView(View(this).apply { background = rounded(if (over) C.ACCENT else C.TEXT, dpf(3)) }, LinearLayout.LayoutParams(0, dp(5), ms.toFloat() / topMax))
            track.addView(View(this), LinearLayout.LayoutParams(0, dp(5), 1f - ms.toFloat() / topMax))
            cc.addView(track, lp().apply { topMargin = dp(10) })
            r.addView(cc, lp(0, weight = 1f))
            r.tap { apps.firstOrNull { it.pkg == pkg }?.let { appSheet(it) } }
            list.addView(r)
        }
        usageBox.addView(list)
        usageBox.addView(text(s(R.string.usage_tap_app), 12f, C.FAINT).apply { setPadding(dp(4), dp(12), 0, 0) })
        usageBox.fadeIn()
    }

    // ═════════════════════ APPS ═════════════════════

    private fun buildApps(p: LinearLayout) {
        p.addView(text(s(R.string.tab_apps), 30f, font = F.medium))
        appsCount = text(s(R.string.apps_sub), 15f, C.DIM).apply { setPadding(0, dp(6), 0, 0) }
        p.addView(appsCount)

        val box = row().apply {
            background = rounded(C.SURFACE, dpf(16))
            setPadding(dp(14), 0, dp(14), 0)
        }
        box.addView(icon(R.drawable.ic_search, C.DIM, 20))
        search = EditText(this).apply {
            hint = s(R.string.search)
            setHintTextColor(C.FAINT); setTextColor(C.TEXT); textSize = 16f
            background = null
            setPadding(dp(10), dp(14), dp(10), dp(14))
            setSingleLine(true)
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) { filterApps() }
            })
        }
        box.addView(search, lp(0, weight = 1f))
        p.addView(box, lp().apply { topMargin = dp(20) })

        filterSeg = segmented(listOf(s(R.string.apps_all), s(R.string.apps_with_rules)), 0) { i -> onlyRules = i == 1; filterApps() }
        p.addView(filterSeg.view, lp().apply { topMargin = dp(12); bottomMargin = dp(16) })

        appsBox = card(0)
        appsBox.addView(text(s(R.string.loading_apps), 14f, C.DIM).apply { setPadding(dp(18), dp(18), dp(18), dp(18)) })
        p.addView(appsBox, lp())
    }

    private fun styleFilters() {
        val n = apps.count { hasRules(it.pkg) }
        filterSeg.items[1].text = if (n > 0) s(R.string.apps_with_rules_n, n) else s(R.string.apps_with_rules)
    }

    private fun hasRules(pkg: String) = pkg in store.blockedApps || pkg in store.pauseApps || store.hasLimit(pkg)

    private fun loadApps() {
        thread {
            val pm = packageManager
            val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val list = pm.queryIntentActivities(i, 0)
                .map { it.activityInfo.packageName }
                .distinct()
                .filter { it != packageName }
                .map { AppItem(it, appName(it), appIcon(it)) }
                .sortedBy { it.name.lowercase() }
            runOnUiThread { apps = list; renderApps(); onboarding?.appsLoaded() }
        }
    }

    private fun loadUsageForApps() {
        if (!Usage.hasPermission(this)) return
        thread {
            val u = Usage.today(this).perApp
            runOnUiThread { todayUsage = u; appRows.forEach { styleRow(it) } }
        }
    }

    private fun renderApps() {
        appsBox.removeAllViews(); appRows.clear()
        val sorted = apps.sortedByDescending { hasRules(it.pkg) }
        sorted.forEach { a ->
            val r = row().apply { setPadding(dp(16), dp(12), dp(16), dp(12)); background = ripple(null, dpf(22)) }
            r.addView(ImageView(this).apply { setImageDrawable(a.icon) }, LinearLayout.LayoutParams(dp(40), dp(40)).apply { rightMargin = dp(14) })
            val t = col()
            t.addView(text(a.name, 15f).apply { setSingleLine(true) })
            val line = row().apply { setPadding(0, dp(4), 0, 0) }
            val rules = text("", 12f, C.ACCENT, F.medium).apply { setSingleLine(true) }
            val sub = text("", 12f, C.DIM).apply { setSingleLine(true) }
            line.addView(rules); line.addView(sub)
            t.addView(line)
            r.addView(t, lp(0, weight = 1f))
            r.addView(icon(R.drawable.ic_chevron, C.FAINT, 16))
            val ar = AppRow(a, r, sub, rules)
            r.tap { appSheet(a) }
            styleRow(ar)
            appRows += ar
            appsBox.addView(r)
        }
        styleFilters(); filterApps()
    }

    private fun styleRow(r: AppRow) {
        val pkg = r.item.pkg
        val rules = mutableListOf<String>()
        if (pkg in store.blockedApps) rules += s(R.string.rule_lock)
        if (pkg in store.pauseApps) rules += s(R.string.rule_pause)
        if (store.limitDays[pkg].orEmpty().isNotEmpty()) {
            val today = store.limitToday(pkg)
            rules += if (today > 0) s(R.string.rule_limit_today, shortDur(today)) else s(R.string.rule_no_limit_today)
        } else store.limits[pkg]?.let { rules += s(R.string.rule_limit, shortDur(it)) }
        val used = todayUsage[pkg]
        r.rules.text = rules.joinToString(" · ")
        r.sub.text = when {
            used == null -> if (rules.isEmpty()) s(R.string.no_rules) else ""
            rules.isEmpty() -> s(R.string.today_x, Lock.dur(used))
            else -> s(R.string.today_x_suffix, Lock.dur(used))
        }
    }

    private fun filterApps() {
        val q = search.text.toString().trim().lowercase()
        var shown = 0
        appRows.forEach {
            val ok = (q.isEmpty() || it.item.name.lowercase().contains(q)) && (!onlyRules || hasRules(it.item.pkg))
            it.view.visibility = if (ok) View.VISIBLE else View.GONE
            if (ok) shown++
        }
        appsBox.visibility = if (shown == 0 && appRows.isNotEmpty()) View.GONE else View.VISIBLE
    }

    /** Mientras está bloqueado sólo se pueden endurecer las reglas, nunca relajarlas. */
    private fun lockedGuard(): Boolean {
        if (Lock.state(this).locked) { toast(R.string.toast_only_tighten); return true }
        return false
    }

    private fun warning(msg: String, action: String, f: () -> Unit): View {
        val c = card(16).apply { background = rounded(alpha(C.ACCENT, 28), dpf(16)) }
        c.addView(text(msg, 13f, C.TEXT))
        c.addView(text(action, 14f, C.ACCENT, F.medium).apply { setPadding(0, dp(10), 0, 0); tap(f = f) })
        return c
    }

    private fun appSheet(a: AppItem) = sheet { d ->
        val head = row()
        head.addView(ImageView(this@MainActivity).apply { setImageDrawable(a.icon) }, LinearLayout.LayoutParams(dp(52), dp(52)).apply { rightMargin = dp(16) })
        val ht = col()
        ht.addView(text(a.name, 22f, font = F.medium))
        ht.addView(text(todayUsage[a.pkg]?.let { s(R.string.today_x, Lock.dur(it)) } ?: s(R.string.no_use_today), 14f, C.DIM).apply { setPadding(0, dp(4), 0, 0) })
        head.addView(ht, lp(0, weight = 1f))
        addView(head, lp().apply { bottomMargin = dp(20) })

        val c = card(0).apply { background = rounded(C.SURFACE2, dpf(20)) }
        fun option(title: String, sub: String, on: Boolean, set: (Boolean) -> Unit) {
            val sw = toggle(on) { s, v ->
                if (!v && lockedGuard()) { s.isChecked = true; return@toggle }
                if (!v && Parental.needed(this@MainActivity)) { s.isChecked = true; askPin { s.isChecked = false }; return@toggle }
                set(v); appRows.firstOrNull { it.item.pkg == a.pkg }?.let { styleRow(it) }; styleFilters()
            }
            val r = row().apply { setPadding(dp(18), dp(16), dp(14), dp(16)) }
            val t = col()
            t.addView(text(title, 15f, font = F.medium))
            t.addView(text(sub, 12f, C.DIM).apply { setPadding(0, dp(4), dp(8), 0) })
            r.addView(t, lp(0, weight = 1f)); r.addView(sw)
            r.tap(haptic = false) { sw.toggle() }
            c.addView(r)
        }
        option(s(R.string.opt_lock_t), s(R.string.opt_lock_s), a.pkg in store.blockedApps) { v ->
            store.blockedApps = store.blockedApps.toMutableSet().apply { if (v) add(a.pkg) else remove(a.pkg) }
        }
        c.addView(divider().margins(l = dp(18)))
        option(s(R.string.opt_pause_t), s(R.string.opt_pause_s), a.pkg in store.pauseApps) { v ->
            store.pauseApps = store.pauseApps.toMutableSet().apply { if (v) add(a.pkg) else remove(a.pkg) }
        }
        addView(c, lp())

        addView(caption(s(R.string.daily_limit)).apply { setPadding(dp(4), dp(24), 0, dp(4)) })
        addView(text(s(R.string.daily_limit_sub), 12f, C.DIM).apply { setPadding(dp(4), 0, 0, dp(12)) })
        var cur = store.limits[a.pkg] ?: 0
        val days = store.limitDays[a.pkg].orEmpty().toMutableMap()
        val today = weekday()
        val hint = text("", 13f, C.DIM).apply { setPadding(dp(4), dp(12), dp(4), 0) }
        val cells = mutableListOf<TextView>()
        val dayCells = mutableListOf<Pair<TextView, TextView>>()
        val custom = { cur != 0 && cur !in LIMITS }
        fun paint() {
            cells.forEachIndexed { i, t ->
                val on = LIMITS[i] == cur || (LIMITS[i] == OTHER && custom())
                t.background = ripple(rounded(if (on) C.TEXT else C.SURFACE2, dpf(12)), dpf(12), onLight = on)
                t.setTextColor(if (on) C.BG else C.TEXT)
                // la casilla «Otro» enseña el valor a medida cuando lo hay
                if (LIMITS[i] == OTHER) t.text = if (custom()) shortDur(cur) else s(R.string.other)
            }
            dayCells.forEachIndexed { d, (letter, value) ->
                val own = days[d]
                value.text = when { own == null -> "·"; own == 0 -> s(R.string.day_no_limit); else -> shortDur(own) }
                value.setTextColor(if (own == null) C.FAINT else C.ACCENT)
                letter.setTextColor(if (d == today) C.TEXT else C.DIM)
            }
            val lim = days[today] ?: cur
            val used = todayUsage[a.pkg] ?: 0L
            hint.text = when {
                lim == 0 -> if (cur != 0 || days.isNotEmpty()) s(R.string.no_limit_today) else ""
                used >= lim * 60_000L -> s(R.string.limit_over)
                else -> s(R.string.limit_progress, Lock.dur(used), shortDur(lim), Lock.dur(lim * 60_000L - used))
            }
            hint.visibility = if (hint.text.isEmpty()) View.GONE else View.VISIBLE
        }

        /**
         * Cambia el límite general y las excepciones por día. Endurecer siempre se puede. Aflojar
         * (alargar o quitar) no se puede con el bloqueo puesto, pide el PIN con control parental y,
         * si el límite de hoy ya se ha cumplido, pide además la llave.
         */
        fun change(newBase: Int, newDays: Map<Int, Int>) {
            if (newBase == cur && newDays == days) return
            fun eff(base: Int, ds: Map<Int, Int>, d: Int) = ds[d] ?: base
            fun looser(from: Int, to: Int) = from != 0 && (to == 0 || to > from)
            val anyLooser = (0..6).any { looser(eff(cur, days, it), eff(newBase, newDays, it)) }
            if (anyLooser && lockedGuard()) return
            val commit = {
                cur = newBase; days.clear(); days.putAll(newDays)
                store.setLimit(a.pkg, newBase, newDays)
                appRows.firstOrNull { it.item.pkg == a.pkg }?.let { styleRow(it) }; styleFilters()
                paint()
            }
            val withPin = { if (anyLooser && Parental.needed(this@MainActivity)) askPin { commit() } else commit() }
            val todayLimit = eff(cur, days, today)
            val used = if (Usage.hasPermission(this@MainActivity)) Usage.today(this@MainActivity).perApp[a.pkg] ?: 0L else 0L
            val spent = todayLimit > 0 && used >= todayLimit * 60_000L
            if (spent && looser(todayLimit, eff(newBase, newDays, today)))
                withKey(s(R.string.key_to_change_t), s(R.string.key_to_change_s), s(R.string.key_to_change_unpaired)) { withPin() }
            else withPin()
        }

        LIMITS.chunked(3).forEachIndexed { ri, chunk ->
            val r = row()
            chunk.forEachIndexed { ci, m ->
                val t = text(when (m) { 0 -> s(R.string.no_limit); OTHER -> s(R.string.other); else -> shortDur(m) }, 14f, font = F.medium).apply {
                    gravity = Gravity.CENTER; setSingleLine(true); setPadding(0, dp(13), 0, dp(13))
                }
                t.tap {
                    if (m == OTHER) pickDuration(s(R.string.limit_for, a.name), if (cur > 0) cur else 40) { change(it, days.toMap()) }
                    else change(m, days.toMap())
                }
                cells += t
                r.addView(t, lp(0, weight = 1f).apply { if (ci < 2) rightMargin = dp(8) })
            }
            addView(r, lp().apply { if (ri > 0) topMargin = dp(8) })
        }
        addView(hint, lp())

        // excepciones por día: «más tiempo los sábados»
        addView(caption(s(R.string.by_day)).apply { setPadding(dp(4), dp(24), 0, dp(4)) })
        addView(text(s(R.string.by_day_sub), 12f, C.DIM).apply { setPadding(dp(4), 0, 0, dp(12)) })
        val week = row().apply { background = rounded(C.SURFACE2, dpf(14)); setPadding(dp(4), dp(4), dp(4), dp(4)) }
        val names = resources.getStringArray(R.array.day_names)
        resources.getStringArray(R.array.day_letters).forEachIndexed { d, l ->
            val cell = col().apply { gravity = Gravity.CENTER; setPadding(0, dp(10), 0, dp(10)); background = ripple(null, dpf(10)) }
            val letter = text(l, 14f, font = F.medium).apply { gravity = Gravity.CENTER }
            val value = text("", 11f, font = F.medium).apply { gravity = Gravity.CENTER; setSingleLine(true); setPadding(0, dp(4), 0, 0) }
            cell.addView(letter, lp()); cell.addView(value, lp())
            cell.tap { dayLimitSheet(names[d], days[d], cur) { v -> change(cur, days.toMutableMap().apply { if (v == null) remove(d) else put(d, v) }) } }
            dayCells += letter to value
            week.addView(cell, lp(0, weight = 1f))
        }
        addView(week, lp())
        paint()

        // sin estos permisos ni la pausa ni el límite pueden funcionar
        if (!Usage.hasPermission(this@MainActivity)) addView(warning(
            s(R.string.warn_usage), s(R.string.grant_access)
        ) { d.dismiss(); startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }, lp().apply { topMargin = dp(16) })
        if (!blockerEnabled()) addView(warning(
            s(R.string.warn_service), s(R.string.turn_on)
        ) { d.dismiss(); accessibilitySheet() }, lp().apply { topMargin = dp(12) })

        addView(button(s(R.string.done)) { d.dismiss() }.margins(t = dp(28)))
    }
}
