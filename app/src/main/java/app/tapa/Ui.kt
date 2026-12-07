package app.tapa

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.animation.DecelerateInterpolator
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

/* ───────────── Sistema de diseño ───────────── */

object C {
    val BG = Color.parseColor("#0B0B0C")
    val SURFACE = Color.parseColor("#151517")
    val SURFACE2 = Color.parseColor("#1E1E21")
    val LINE = Color.parseColor("#2A2A2E")
    val TEXT = Color.parseColor("#F5F5F7")
    val DIM = Color.parseColor("#8E8E93")
    val FAINT = Color.parseColor("#5A5A60")
    val ACCENT = Color.parseColor("#FF6A3D")
    val OK = Color.parseColor("#34C759")
}

object F {
    val light: Typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
    val regular: Typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    val medium: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
}

fun alpha(c: Int, a: Int) = Color.argb(a, Color.red(c), Color.green(c), Color.blue(c))

fun Context.dp(v: Int) = (v * resources.displayMetrics.density).toInt()
fun Context.dpf(v: Int) = v * resources.displayMetrics.density
fun Context.toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
fun Context.toast(id: Int, vararg args: Any) = toast(s(id, *args))

/**
 * Texto traducido (res/values/strings.xml y values-es). Sin argumentos no se formatea:
 * un «57 %» literal haría saltar a String.format.
 */
fun Context.s(id: Int, vararg args: Any): String = if (args.isEmpty()) getString(id) else getString(id, *args)
/** Texto con plural: «1 app» / «3 apps». */
fun Context.q(id: Int, n: Int): String = resources.getQuantityString(id, n, n)

/**
 * Botón Atrás. En Android 13+ va por OnBackInvokedCallback (con targetSdk 36 ya no llega
 * onBackPressed); en versiones anteriores, la actividad llama a f desde onBackPressed.
 */
fun Activity.onBack(f: () -> Unit) {
    if (android.os.Build.VERSION.SDK_INT >= 33)
        onBackInvokedDispatcher.registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT) { f() }
}

fun rounded(color: Int, radius: Float, stroke: Int = 0, strokeColor: Int = 0) = GradientDrawable().apply {
    setColor(color); cornerRadius = radius
    if (stroke > 0) setStroke(stroke, strokeColor)
}

fun roundedTop(color: Int, radius: Float) = GradientDrawable().apply {
    setColor(color)
    cornerRadii = floatArrayOf(radius, radius, radius, radius, 0f, 0f, 0f, 0f)
}

/** Fondo con efecto de pulsación. */
fun ripple(content: Drawable?, radius: Float, onLight: Boolean = false): Drawable =
    RippleDrawable(
        ColorStateList.valueOf(if (onLight) 0x33000000 else 0x1FFFFFFF),
        content, rounded(Color.WHITE, radius)
    )

fun Context.text(s: String = "", size: Float = 15f, color: Int = C.TEXT, font: Typeface = F.regular) =
    TextView(this).apply {
        text = s; textSize = size; setTextColor(color); typeface = font
        includeFontPadding = false
        setLineSpacing(dpf(3), 1f)
    }

fun Context.caption(s: String, color: Int = C.DIM) = text(s.uppercase(), 11f, color, F.medium).apply { letterSpacing = 0.12f }

fun View.tap(haptic: Boolean = true, f: () -> Unit) {
    isClickable = true
    setOnClickListener {
        if (haptic) it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        f()
    }
}

enum class Btn { PRIMARY, SECONDARY, GHOST }

fun Context.button(label: String, style: Btn = Btn.PRIMARY, f: () -> Unit) = text(label, 15f, font = F.medium).apply {
    gravity = Gravity.CENTER
    minHeight = dp(52)
    setPadding(dp(20), dp(14), dp(20), dp(14))
    restyle(this, style)
    tap(f = f)
}

fun Context.restyle(v: TextView, style: Btn) {
    val r = dpf(14)
    when (style) {
        Btn.PRIMARY -> { v.background = ripple(rounded(C.TEXT, r), r, onLight = true); v.setTextColor(C.BG) }
        Btn.SECONDARY -> { v.background = ripple(rounded(C.SURFACE2, r), r); v.setTextColor(C.TEXT) }
        Btn.GHOST -> { v.background = ripple(null, r); v.setTextColor(C.DIM) }
    }
}

/** Control segmentado: una sola barra, el elegido resaltado. */
class Segmented(val view: LinearLayout, val items: List<TextView>, private val ctx: Context) {
    var selected = -1
        private set

    fun select(i: Int) {
        selected = i
        items.forEachIndexed { j, t ->
            t.background = if (j == i) rounded(C.SURFACE2, ctx.dpf(10)) else null
            t.setTextColor(if (j == i) C.TEXT else C.DIM)
        }
    }
}

fun Context.segmented(labels: List<String>, selected: Int, onSelect: (Int) -> Unit): Segmented {
    val bar = row().apply {
        background = rounded(C.SURFACE, dpf(13))
        setPadding(dp(3), dp(3), dp(3), dp(3))
    }
    val items = labels.map { l ->
        text(l, 13f, font = F.medium).apply {
            gravity = Gravity.CENTER
            setPadding(dp(4), dp(10), dp(4), dp(10))
            setSingleLine(true)
        }
    }
    val seg = Segmented(bar, items, this)
    items.forEachIndexed { i, t ->
        t.tap { seg.select(i); onSelect(i) }
        bar.addView(t, lp(0, weight = 1f))
    }
    seg.select(selected)
    return seg
}

fun Context.card(pad: Int = 18) = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    background = rounded(C.SURFACE, dpf(22))
    setPadding(dp(pad), dp(pad), dp(pad), dp(pad))
}

fun Context.row() = LinearLayout(this).apply {
    orientation = LinearLayout.HORIZONTAL
    gravity = Gravity.CENTER_VERTICAL
}

fun Context.col() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

fun Context.divider() = View(this).apply {
    setBackgroundColor(C.LINE)
    layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1)
}

fun Context.section(title: String, action: String? = null, onAction: (() -> Unit)? = null): View {
    val r = row().apply { setPadding(dp(4), dp(32), dp(4), dp(12)) }
    r.addView(caption(title), lp(0, weight = 1f))
    if (action != null && onAction != null) {
        r.addView(text(action, 14f, C.ACCENT, F.medium).apply { setPadding(dp(8), dp(4), 0, dp(4)); tap(f = onAction) })
    }
    return r
}

fun Context.icon(res: Int, color: Int = C.TEXT, size: Int = 22) = ImageView(this).apply {
    setImageResource(res)
    imageTintList = ColorStateList.valueOf(color)
    layoutParams = LinearLayout.LayoutParams(dp(size), dp(size))
}

fun Context.toggle(on: Boolean, onChange: (Switch, Boolean) -> Unit) = Switch(this).apply {
    thumbTintList = ColorStateList.valueOf(C.TEXT)
    trackTintList = ColorStateList(
        arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
        intArrayOf(C.ACCENT, C.LINE)
    )
    isChecked = on
    setOnCheckedChangeListener { v, b -> v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); onChange(v as Switch, b) }
}

fun lp(w: Int = LinearLayout.LayoutParams.MATCH_PARENT, h: Int = LinearLayout.LayoutParams.WRAP_CONTENT, weight: Float = 0f) =
    LinearLayout.LayoutParams(w, h, weight)

fun <T : View> T.margins(l: Int = 0, t: Int = 0, r: Int = 0, b: Int = 0): T {
    val p = (layoutParams as? LinearLayout.LayoutParams) ?: lp()
    p.setMargins(l, t, r, b); layoutParams = p; return this
}

fun View.fadeIn() {
    alpha = 0f; translationY = context.dpf(10)
    animate().alpha(1f).translationY(0f).setDuration(240).setInterpolator(DecelerateInterpolator()).start()
}

/** Panel que sube desde abajo (sustituye a los diálogos). */
fun Activity.sheet(title: String? = null, build: LinearLayout.(Dialog) -> Unit): Dialog {
    val d = Dialog(this)
    d.requestWindowFeature(Window.FEATURE_NO_TITLE)
    val body = col().apply {
        background = roundedTop(C.SURFACE, dpf(28))
        setPadding(dp(22), dp(10), dp(22), dp(28))
    }
    val handle = View(this).apply { background = rounded(C.LINE, dpf(3)) }
    body.addView(handle, LinearLayout.LayoutParams(dp(40), dp(5)).apply { gravity = Gravity.CENTER_HORIZONTAL; bottomMargin = dp(18) })
    if (title != null) body.addView(text(title, 22f, font = F.medium).apply { setPadding(0, 0, 0, dp(16)) })
    body.build(d)
    val scroll = ScrollView(this).apply { addView(body); isVerticalScrollBarEnabled = false }
    d.setContentView(scroll)
    d.window?.apply {
        setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        setGravity(Gravity.BOTTOM)
        setWindowAnimations(android.R.style.Animation_InputMethod)
        setDimAmount(0.65f)
    }
    d.show()
    d.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    return d
}

/* ───────────── NFC y utilidades ───────────── */

fun Tag.hex() = id.joinToString("") { "%02X".format(it) }

fun Activity.enableReader(cb: NfcAdapter.ReaderCallback) {
    NfcAdapter.getDefaultAdapter(this)?.enableReaderMode(
        this, cb,
        NfcAdapter.FLAG_READER_NFC_A or NfcAdapter.FLAG_READER_NFC_B or
            NfcAdapter.FLAG_READER_NFC_F or NfcAdapter.FLAG_READER_NFC_V or
            NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK,
        null
    )
}

fun Activity.disableReader() {
    NfcAdapter.getDefaultAdapter(this)?.disableReaderMode(this)
}

/** ¿Está activado el servicio de accesibilidad de Tapa? */
fun Context.blockerEnabled(): Boolean {
    val s = android.provider.Settings.Secure.getString(contentResolver, android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
    return s.contains("$packageName/")
}

fun Context.nfcOn() = NfcAdapter.getDefaultAdapter(this)?.isEnabled == true

fun Context.appName(pkg: String): String = try {
    packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
} catch (e: Exception) { pkg }

fun Context.appIcon(pkg: String): Drawable? = try { packageManager.getApplicationIcon(pkg) } catch (e: Exception) { null }

/** 1:05:09 / 4:32 */
fun clock(ms: Long): String {
    val s = (ms.coerceAtLeast(0) + 999) / 1000
    val h = s / 3600; val m = (s % 3600) / 60; val sec = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
}
