package app.tapa

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout

/** Fila con icono en una pastilla, título y explicación (bienvenida, guía de la llave). */
fun Activity.featureRow(icon: Int, title: String, sub: String, iconColor: Int = C.ACCENT): View {
    val r = row().apply { gravity = Gravity.TOP; setPadding(0, dp(24), 0, 0) }
    val ic = FrameLayout(this).apply { background = rounded(C.SURFACE, dpf(14)) }
    ic.addView(icon(icon, iconColor, 22), FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER))
    r.addView(ic, LinearLayout.LayoutParams(dp(44), dp(44)).apply { rightMargin = dp(16) })
    val c = col()
    c.addView(text(title, 16f, font = F.medium))
    c.addView(text(sub, 14f, C.DIM).apply { setPadding(0, dp(4), 0, 0) })
    r.addView(c, lp(0, weight = 1f))
    r.layoutParams = lp()
    return r
}

/** Qué etiqueta NFC sirve de llave, dónde conseguirla y dónde dejarla. */
object KeyGuide {
    fun openModels(a: Activity) = runCatching {
        a.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(a.getString(R.string.repo_url) + "/tree/main/stl")))
    }

    fun addTo(a: Activity, box: LinearLayout) {
        box.addView(a.featureRow(R.drawable.ic_tag, a.s(R.string.guide_sticker_t), a.s(R.string.guide_sticker_s)))
        box.addView(a.featureRow(R.drawable.ic_key, a.s(R.string.guide_fob_t), a.s(R.string.guide_fob_s)))
        box.addView(a.featureRow(R.drawable.ic_cube, a.s(R.string.guide_print_t), a.s(R.string.guide_print_s)))
        box.addView(a.text(a.s(R.string.guide_print_btn), 14f, C.ACCENT, F.medium).apply {
            setPadding(a.dp(60), a.dp(10), 0, a.dp(4)); tap { openModels(a) }
        })

        val no = a.card(16).apply { background = rounded(alpha(C.ACCENT, 28), a.dpf(16)) }
        no.addView(a.text(a.s(R.string.guide_no_t), 14f, C.TEXT, F.medium))
        no.addView(a.text(a.s(R.string.guide_no_s), 13f, C.DIM).apply { setPadding(0, a.dp(6), 0, 0) })
        box.addView(no, lp().apply { topMargin = a.dp(24) })

        box.addView(a.featureRow(R.drawable.ic_moon, a.s(R.string.guide_where_t), a.s(R.string.guide_where_s)))
    }

    /** La misma guía en un panel, desde Ajustes o desde «Aún no tengo llave». */
    fun sheet(a: Activity) = a.sheet(a.s(R.string.guide_title)) { d ->
        addView(a.text(a.s(R.string.guide_sub), 14f, C.DIM))
        addTo(a, this)
        addView(a.button(a.s(R.string.ok_got_it), Btn.SECONDARY) { d.dismiss() }.margins(t = a.dp(28)))
    }
}
