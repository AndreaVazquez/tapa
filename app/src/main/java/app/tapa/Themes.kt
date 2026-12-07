package app.tapa

import android.content.Context
import android.graphics.Color
import android.os.Build

/**
 * Paleta de un widget de puntos.
 * on: puntos encendidos y cifras · accent: lo importante (hoy, bloqueado, pasado de límite) ·
 * off/faint: puntos apagados (faint = lo que aún no ha llegado) · label: etiquetas pequeñas.
 */
class WTheme(
    val id: String,
    val name: Int,
    val bg: Int,
    val on: Int,
    val accent: Int,
    val off: Int,
    val faint: Int,
    val label: Int,
    /** Sin fondo: los puntos van directamente sobre el fondo de pantalla. */
    val clear: Boolean = false,
)

object Themes {
    const val DEFAULT = "graphite"
    private fun c(s: String) = Color.parseColor(s)

    private val fixed = listOf(
        WTheme("graphite", R.string.theme_graphite, c("#1B1B1B"), Color.WHITE, c("#D71921"), c("#3A3A3A"), c("#262626"), c("#8A8A8A")),
        WTheme("paper", R.string.theme_paper, c("#EFEDE8"), c("#161616"), c("#D71921"), c("#D3D0C9"), c("#E3E0DA"), c("#77736C")),
        WTheme("phosphor", R.string.theme_phosphor, c("#050F07"), c("#4BFF7E"), c("#E2FFE9"), c("#123A1D"), c("#0B2213"), c("#2FAF56")),
        WTheme("amber", R.string.theme_amber, c("#120B03"), c("#FFB547"), c("#FF5E1A"), c("#3A2709"), c("#231707"), c("#B07A26")),
        WTheme("ice", R.string.theme_ice, c("#0B1220"), c("#EAF2FF"), c("#4C9AFF"), c("#1F2B45"), c("#151E33"), c("#7083A8")),
        WTheme("sakura", R.string.theme_sakura, c("#FFF0F3"), c("#3A1F2B"), c("#FF4F7B"), c("#F2D3DB"), c("#F8E2E8"), c("#A07784")),
        WTheme("glass", R.string.theme_glass, Color.TRANSPARENT, Color.WHITE, c("#FF4D4D"), c("#59FFFFFF"), c("#2EFFFFFF"), c("#D9FFFFFF"), clear = true),
    )

    /** Material You: sale de los colores del fondo de pantalla (Android 12+). */
    private fun dynamic(ctx: Context): WTheme? {
        if (Build.VERSION.SDK_INT < 31) return null
        fun r(id: Int) = ctx.getColor(id)
        return WTheme(
            "dynamic", R.string.theme_dynamic,
            bg = r(android.R.color.system_neutral1_900),
            on = r(android.R.color.system_accent1_100),
            accent = r(android.R.color.system_accent3_300),
            off = r(android.R.color.system_neutral2_700),
            faint = r(android.R.color.system_neutral1_800),
            label = r(android.R.color.system_neutral2_400),
        )
    }

    fun all(ctx: Context): List<WTheme> = listOfNotNull(fixed[0], dynamic(ctx)) + fixed.drop(1)

    fun get(ctx: Context, id: String?): WTheme =
        (if (id == "dynamic") dynamic(ctx) else fixed.firstOrNull { it.id == id }) ?: fixed[0]
}
