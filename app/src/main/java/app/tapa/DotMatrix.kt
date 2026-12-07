package app.tapa

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import java.text.Normalizer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Lienzo de matriz de puntos para los widgets. Los colores salen del tema (Themes.kt);
 * square = píxeles cuadrados en vez de puntos redondos.
 */
class DotMatrix(val w: Int, val h: Int, val d: Float, val theme: WTheme, val square: Boolean = false) {
    /** Encendido, acento, apagado, apagado tenue y etiquetas. */
    val ON get() = theme.on
    val ACC get() = theme.accent
    val OFF get() = theme.off
    val FAINT get() = theme.faint
    val GREY get() = theme.label

    companion object {
        /** Fuente de puntos 5×7 (algunos signos más estrechos). */
        private val FONT: Map<Char, Array<String>> = mapOf(
            '0' to arrayOf(".###.", "#...#", "#..##", "#.#.#", "##..#", "#...#", ".###."),
            '1' to arrayOf("..#..", ".##..", "..#..", "..#..", "..#..", "..#..", ".###."),
            '2' to arrayOf(".###.", "#...#", "....#", "...#.", "..#..", ".#...", "#####"),
            '3' to arrayOf("#####", "...#.", "..#..", "...#.", "....#", "#...#", ".###."),
            '4' to arrayOf("...#.", "..##.", ".#.#.", "#..#.", "#####", "...#.", "...#."),
            '5' to arrayOf("#####", "#....", "####.", "....#", "....#", "#...#", ".###."),
            '6' to arrayOf("..##.", ".#...", "#....", "####.", "#...#", "#...#", ".###."),
            '7' to arrayOf("#####", "....#", "...#.", "..#..", ".#...", ".#...", ".#..."),
            '8' to arrayOf(".###.", "#...#", "#...#", ".###.", "#...#", "#...#", ".###."),
            '9' to arrayOf(".###.", "#...#", "#...#", ".####", "....#", "...#.", ".##.."),
            'A' to arrayOf(".###.", "#...#", "#...#", "#####", "#...#", "#...#", "#...#"),
            'B' to arrayOf("####.", "#...#", "#...#", "####.", "#...#", "#...#", "####."),
            'C' to arrayOf(".###.", "#...#", "#....", "#....", "#....", "#...#", ".###."),
            'D' to arrayOf("####.", "#...#", "#...#", "#...#", "#...#", "#...#", "####."),
            'E' to arrayOf("#####", "#....", "#....", "####.", "#....", "#....", "#####"),
            'F' to arrayOf("#####", "#....", "#....", "####.", "#....", "#....", "#...."),
            'G' to arrayOf(".###.", "#...#", "#....", "#.###", "#...#", "#...#", ".####"),
            'H' to arrayOf("#...#", "#...#", "#...#", "#####", "#...#", "#...#", "#...#"),
            'I' to arrayOf("###", ".#.", ".#.", ".#.", ".#.", ".#.", "###"),
            'J' to arrayOf("..###", "...#.", "...#.", "...#.", "...#.", "#..#.", ".##.."),
            'K' to arrayOf("#...#", "#..#.", "#.#..", "##...", "#.#..", "#..#.", "#...#"),
            'L' to arrayOf("#....", "#....", "#....", "#....", "#....", "#....", "#####"),
            'M' to arrayOf("#...#", "##.##", "#.#.#", "#.#.#", "#...#", "#...#", "#...#"),
            'N' to arrayOf("#...#", "#...#", "##..#", "#.#.#", "#..##", "#...#", "#...#"),
            'Ñ' to arrayOf("#####", ".....", "#...#", "##..#", "#.#.#", "#..##", "#...#"),
            'O' to arrayOf(".###.", "#...#", "#...#", "#...#", "#...#", "#...#", ".###."),
            'P' to arrayOf("####.", "#...#", "#...#", "####.", "#....", "#....", "#...."),
            'Q' to arrayOf(".###.", "#...#", "#...#", "#...#", "#.#.#", "#..#.", ".##.#"),
            'R' to arrayOf("####.", "#...#", "#...#", "####.", "#.#..", "#..#.", "#...#"),
            'S' to arrayOf(".####", "#....", "#....", ".###.", "....#", "....#", "####."),
            'T' to arrayOf("#####", "..#..", "..#..", "..#..", "..#..", "..#..", "..#.."),
            'U' to arrayOf("#...#", "#...#", "#...#", "#...#", "#...#", "#...#", ".###."),
            'V' to arrayOf("#...#", "#...#", "#...#", "#...#", "#...#", ".#.#.", "..#.."),
            'W' to arrayOf("#...#", "#...#", "#...#", "#.#.#", "#.#.#", "#.#.#", ".#.#."),
            'X' to arrayOf("#...#", "#...#", ".#.#.", "..#..", ".#.#.", "#...#", "#...#"),
            'Y' to arrayOf("#...#", "#...#", ".#.#.", "..#..", "..#..", "..#..", "..#.."),
            'Z' to arrayOf("#####", "....#", "...#.", "..#..", ".#...", "#....", "#####"),
            ':' to arrayOf(".", ".", "#", ".", ".", "#", "."),
            '.' to arrayOf(".", ".", ".", ".", ".", ".", "#"),
            '\'' to arrayOf("#", "#", ".", ".", ".", ".", "."),
            '-' to arrayOf("...", "...", "...", "###", "...", "...", "..."),
            '+' to arrayOf(".....", "..#..", "..#..", "#####", "..#..", "..#..", "....."),
            '%' to arrayOf("##...", "##..#", "...#.", "..#..", ".#...", "#..##", "...##"),
            '/' to arrayOf("....#", "....#", "...#.", "..#..", ".#...", "#....", "#...."),
            ' ' to arrayOf("..", "..", "..", "..", "..", "..", ".."),
        )

        private fun glyph(c: Char): Array<String> {
            FONT[c]?.let { return it }
            val plain = Normalizer.normalize(c.toString(), Normalizer.Form.NFD).firstOrNull() ?: ' '
            return FONT[plain] ?: FONT[' ']!!
        }
    }

    val bitmap: Bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    private val cv = Canvas(bitmap)
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val mono = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        letterSpacing = 0.08f
    }

    fun dp(v: Float) = v * d

    fun background() {
        if (theme.clear) return
        p.color = theme.bg
        cv.drawRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), dp(24f), dp(24f), p)
    }

    private val sq = RectF()

    fun dot(x: Float, y: Float, r: Float, color: Int) {
        p.color = color
        if (!square) { cv.drawCircle(x, y, r, p); return }
        // el píxel cuadrado ocupa casi el mismo hueco que el punto, con la esquina apenas redondeada
        val half = r * 0.92f
        sq.set(x - half, y - half, x + half, y + half)
        cv.drawRoundRect(sq, half * 0.25f, half * 0.25f, p)
    }

    // ── Texto de puntos ──

    /** Ancho en columnas de puntos. */
    fun cols(s: String) = s.uppercase().sumOf { glyph(it)[0].length + 1 } - 1

    /** Paso (px por punto) para que el texto quepa en maxW × maxH. */
    fun fit(s: String, maxW: Float, maxH: Float) = min(maxW / cols(s).coerceAtLeast(1), maxH / 7f)

    /** Dibuja el texto con su esquina superior izquierda en (x, y). Devuelve el ancho. */
    fun dots(s: String, x: Float, y: Float, pitch: Float, color: Int = ON): Float {
        var cx = x
        val r = pitch * 0.42f
        for (c in s.uppercase()) {
            val g = glyph(c)
            for ((row, line) in g.withIndex()) for ((col, ch) in line.withIndex()) {
                if (ch == '#') dot(cx + col * pitch + pitch / 2, y + row * pitch + pitch / 2, r, color)
            }
            cx += (g[0].length + 1) * pitch
        }
        return cols(s) * pitch
    }

    fun dotsCentered(s: String, cx: Float, y: Float, pitch: Float, color: Int = ON) =
        dots(s, cx - cols(s) * pitch / 2, y, pitch, color)

    // ── Etiquetas pequeñas (monoespaciada) ──

    /**
     * Etiqueta en una línea. Nunca se sale del widget ni de maxW: primero encoge la letra
     * (hasta 6,5) y, si aun así no cabe, la recorta con «…».
     */
    fun label(
        s: String, x: Float, baseline: Float, color: Int = GREY, size: Float = 10f,
        align: Paint.Align = Paint.Align.LEFT, maxW: Float = Float.MAX_VALUE,
    ) {
        val margin = dp(14f)
        val room = min(maxW, when (align) {
            Paint.Align.LEFT -> w - margin - x
            Paint.Align.RIGHT -> x - margin
            else -> 2 * min(x, w - x) - 2 * margin
        }).coerceAtLeast(dp(10f))
        var text = s.uppercase()
        mono.color = color; mono.textAlign = align; mono.textSize = dp(size)
        // la medida no escala del todo lineal (redondeos de la fuente): se afina a pasos
        while (mono.measureText(text) > room && mono.textSize > dp(6.5f)) mono.textSize -= dp(0.25f)
        while (text.length > 1 && mono.measureText(text) > room) text = text.dropLast(2) + "…"
        cv.drawText(text, x, baseline, mono)
    }

    fun labelWidth(s: String, size: Float = 10f): Float {
        mono.textSize = dp(size); return mono.measureText(s.uppercase())
    }

    // ── Piezas ──

    /** Anillo de n puntos empezando arriba, en sentido horario. color(i) decide cada punto. */
    fun ring(cx: Float, cy: Float, radius: Float, n: Int, r: Float, color: (Int) -> Int) {
        for (i in 0 until n) {
            val a = -PI / 2 + 2 * PI * i / n
            dot(cx + (radius * cos(a)).toFloat(), cy + (radius * sin(a)).toFloat(), r, color(i))
        }
    }

    /** Barra horizontal de puntos: los primeros `lit` encendidos. */
    fun bar(x: Float, y: Float, width: Float, pitch: Float, lit: Int, on: Int, off: Int = OFF): Int {
        val n = (width / pitch).toInt().coerceAtLeast(1)
        for (i in 0 until n) dot(x + i * pitch + pitch / 2, y, pitch * 0.36f, if (i < lit) on else off)
        return n
    }

    /** Columna vertical de puntos desde abajo (yBottom = centro del punto más bajo). */
    fun column(x: Float, yBottom: Float, pitch: Float, rows: Int, lit: Int, on: Int, off: Int = OFF) {
        for (i in 0 until rows) dot(x, yBottom - i * pitch, pitch * 0.38f, if (i < lit) on else off)
    }
}
