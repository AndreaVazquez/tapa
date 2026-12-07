package app.tapa

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.DecelerateInterpolator
import kotlin.math.abs
import kotlin.math.min

/** Anillo de progreso con texto central y "respiración" opcional. */
class RingView(ctx: Context) : View(ctx) {
    private val d = ctx.resources.displayMetrics.density
    private val stroke = 9 * d

    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = stroke; color = C.SURFACE2 }
    private val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = stroke; strokeCap = Paint.Cap.ROUND; color = C.ACCENT }
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val big = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = C.TEXT; textAlign = Paint.Align.CENTER; typeface = F.light }
    private val small = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = C.DIM; textAlign = Paint.Align.CENTER; typeface = F.medium; textSize = 11 * d; letterSpacing = 0.15f }
    private val rect = RectF()

    private var title = ""
    private var subtitle = ""
    private var progress = 0f
    private var target = -1f
    private var anim: ValueAnimator? = null
    private var pulse = 0f

    var color: Int = C.ACCENT
        set(v) { field = v; arc.color = v; invalidate() }

    private val pulser = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 3000; repeatMode = ValueAnimator.REVERSE; repeatCount = ValueAnimator.INFINITE
        interpolator = AccelerateDecelerateInterpolator()
        addUpdateListener { pulse = it.animatedValue as Float; invalidate() }
    }

    var pulsing = false
        set(v) {
            if (field == v) return
            field = v
            if (v) pulser.start() else { pulser.cancel(); pulse = 0f; invalidate() }
        }

    /** 0..1 del pulso actual, útil para sincronizar "Inhala/Exhala". */
    val pulseValue get() = pulse

    fun setLabel(t: String, s: String) {
        if (t == title && s == subtitle) return
        title = t; subtitle = s; invalidate()
    }

    fun setProgress(p: Float, animate: Boolean = true, ms: Long = 700) {
        val t = p.coerceIn(0f, 1f)
        if (abs(t - target) < 0.0005f) return
        target = t
        anim?.cancel()
        if (!animate) { progress = t; invalidate(); return }
        anim = ValueAnimator.ofFloat(progress, t).apply {
            duration = ms
            interpolator = if (ms > 2000) null else DecelerateInterpolator()
            addUpdateListener { progress = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        pulser.cancel(); anim?.cancel()
    }

    override fun onDraw(c: Canvas) {
        val cx = width / 2f; val cy = height / 2f
        val r = min(width, height) / 2f - stroke
        if (pulsing) {
            glow.color = alpha(color, (14 + 34 * pulse).toInt())
            c.drawCircle(cx, cy, r * (0.80f + 0.08f * pulse), glow)
        }
        c.drawCircle(cx, cy, r, track)
        if (progress > 0.001f) {
            rect.set(cx - r, cy - r, cx + r, cy + r)
            c.drawArc(rect, -90f, 360f * progress, false, arc)
        }
        big.textSize = (if (title.length > 7) 40 else if (title.length > 5) 48 else 56) * d
        val base = cy + big.textSize * 0.32f - (if (subtitle.isNotEmpty()) 8 * d else 0f)
        c.drawText(title, cx, base, big)
        if (subtitle.isNotEmpty()) c.drawText(subtitle.uppercase(), cx, base + 28 * d, small)
    }
}
