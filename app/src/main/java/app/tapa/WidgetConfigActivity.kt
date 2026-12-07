package app.tapa

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView

/**
 * Estilo de un widget concreto. Android 12+ la abre al mantener pulsado el widget → Reconfigurar;
 * en versiones anteriores sale al añadirlo. Salir sin elegir deja el widget con el estilo general.
 */
class WidgetConfigActivity : Activity() {
    private var id = AppWidgetManager.INVALID_APPWIDGET_ID

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        // aceptado desde el principio: cancelar no debe quitar el widget recién puesto
        setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
        if (id == AppWidgetManager.INVALID_APPWIDGET_ID) { finish(); return }

        val store = Store(this)
        val kind = Widgets.kindOf(AppWidgetManager.getInstance(this).getAppWidgetInfo(id)?.provider) ?: Widgets.Kind.MINI_STATUS
        val current = store.widgetThemeOf(id)

        val body = col().apply { setPadding(dp(20), dp(24), dp(20), dp(32)) }
        body.addView(text(s(R.string.widget_style_one), 28f, font = F.medium))
        body.addView(text(s(R.string.widget_style_one_sub), 14f, C.DIM).apply { setPadding(0, dp(8), 0, dp(12)) })

        fun option(label: String, theme: WTheme, selected: Boolean, pick: () -> Unit) {
            val cell = col().apply {
                setPadding(dp(10), dp(10), dp(10), dp(12))
                background = rounded(C.SURFACE, dpf(22), dp(2), if (selected) C.ACCENT else Color.TRANSPARENT)
                tap { pick(); Widgets.refresh(this@WidgetConfigActivity); finish() }
            }
            val img = ImageView(this).apply {
                setImageBitmap(Widgets.preview(this@WidgetConfigActivity, kind, theme, store.widgetSquare))
                adjustViewBounds = true
                if (theme.clear) background = GradientDrawable(
                    GradientDrawable.Orientation.TL_BR, intArrayOf(Color.parseColor("#3A4E7A"), Color.parseColor("#8A5A7A"))
                ).apply { cornerRadius = dpf(16) }
            }
            // los anchos (4×1, 4×2) a todo lo ancho; los pequeños, a la mitad para que no se vean enormes
            val wide = kind.wDp > 200
            cell.addView(img, LinearLayout.LayoutParams(if (wide) -1 else dp(170), -2).apply { gravity = Gravity.CENTER_HORIZONTAL })
            cell.addView(text(label, 14f, if (selected) C.TEXT else C.DIM, F.medium).apply { gravity = Gravity.CENTER; setPadding(0, dp(10), 0, 0) }, lp())
            body.addView(cell, lp().apply { topMargin = dp(12) })
        }

        val general = Themes.get(this, store.widgetTheme)
        option(s(R.string.widget_style_general, s(general.name)), general, current == null) { store.setWidgetThemeOf(id, null) }
        Themes.all(this).forEach { t ->
            option(s(t.name), t, current == t.id) { store.setWidgetThemeOf(id, t.id) }
        }

        val root = ScrollView(this).apply {
            setBackgroundColor(C.BG); fitsSystemWindows = true; isVerticalScrollBarEnabled = false
            addView(body)
        }
        setContentView(root)
    }
}
