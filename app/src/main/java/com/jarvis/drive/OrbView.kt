package com.jarvis.drive

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * The glowing glass orb. It slowly swirls when idle, breathes when listening,
 * swells with your voice and pulses while Jarvis speaks.
 */
class OrbView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null,
) : View(context, attrs) {

    var showPlatform = true
    var state = JarvisState.OFF
        set(value) { field = value; invalidate() }

    private var level = 0f          // smoothed mic level 0..1
    private var targetLevel = 0f
    private var t = 0f              // seconds

    private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val sphere = Paint(Paint.ANTI_ALIAS_FLAG)
    private val swirl = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val shine = Paint(Paint.ANTI_ALIAS_FLAG)
    private val platform = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val bubble = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val oval = RectF()

    private val animator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1000
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            t += 1f / 60f
            level += (targetLevel - level) * 0.18f
            invalidate()
        }
    }

    init {
        setLayerType(LAYER_TYPE_SOFTWARE, null) // needed for the soft glow (BlurMaskFilter)
    }

    fun setLevel(v: Float) { targetLevel = v.coerceIn(0f, 1f) }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); animator.start() }
    override fun onDetachedFromWindow() { animator.cancel(); super.onDetachedFromWindow() }

    private fun palette(): IntArray = when (state) {
        JarvisState.OFF -> intArrayOf(0xFF6D5BD0.toInt(), 0xFF3A6FD8.toInt(), 0xFF8E7BFF.toInt())
        JarvisState.LISTENING, JarvisState.HEARING -> intArrayOf(0xFF7C5CFF.toInt(), 0xFF22D3EE.toInt(), 0xFFB794FF.toInt())
        JarvisState.THINKING -> intArrayOf(0xFF9D6BFF.toInt(), 0xFF5B8CFF.toInt(), 0xFFE0C3FF.toInt())
        JarvisState.SPEAKING -> intArrayOf(0xFFB15CFF.toInt(), 0xFF5EEAD4.toInt(), 0xFFF0ABFC.toInt())
        JarvisState.IN_CALL -> intArrayOf(0xFF4ADE80.toInt(), 0xFF22D3EE.toInt(), 0xFFA7F3D0.toInt())
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val (c1, c2, c3) = palette().let { Triple(it[0], it[1], it[2]) }
        val cx = w / 2
        val cy = if (showPlatform) h * 0.44f else h / 2
        val base = min(w, h) * (if (showPlatform) 0.30f else 0.36f)

        val breathe = when (state) {
            JarvisState.OFF -> 0.015f * sin(t * 1.2f)
            JarvisState.SPEAKING -> 0.05f * sin(t * 9f).let { it * it }
            JarvisState.THINKING -> 0.03f * sin(t * 5f)
            else -> 0.025f * sin(t * 2.2f)
        }
        val r = base * (1f + breathe + level * 0.22f)
        val spin = if (state == JarvisState.OFF) 0.25f else if (state == JarvisState.THINKING) 1.6f else 0.7f

        // Platform (the glowing ring the orb floats above).
        if (showPlatform) {
            val py = cy + base * 1.42f
            platform.strokeWidth = base * 0.05f
            platform.maskFilter = BlurMaskFilter(base * 0.12f, BlurMaskFilter.Blur.NORMAL)
            platform.color = withAlpha(c2, 0.55f)
            oval.set(cx - base * 1.35f, py - base * 0.22f, cx + base * 1.35f, py + base * 0.22f)
            canvas.drawOval(oval, platform)
            platform.maskFilter = null
            platform.strokeWidth = base * 0.018f
            platform.color = withAlpha(Color.WHITE, 0.55f)
            canvas.drawOval(oval, platform)
            // Light beam from the platform up into the orb.
            glow.shader = LinearGradient(cx, py, cx, cy, withAlpha(c3, 0.35f), Color.TRANSPARENT, Shader.TileMode.CLAMP)
            path.reset()
            path.moveTo(cx - base * 0.35f, py); path.lineTo(cx + base * 0.35f, py)
            path.lineTo(cx + base * 0.1f, cy); path.lineTo(cx - base * 0.1f, cy); path.close()
            canvas.drawPath(path, glow)
        }

        // Outer glow.
        glow.shader = RadialGradient(cx, cy, r * 1.9f,
            intArrayOf(withAlpha(c1, 0.55f + level * 0.3f), withAlpha(c2, 0.18f), Color.TRANSPARENT),
            floatArrayOf(0.35f, 0.65f, 1f), Shader.TileMode.CLAMP)
        canvas.drawCircle(cx, cy, r * 1.9f, glow)

        // Glass sphere body.
        sphere.shader = RadialGradient(cx - r * 0.3f, cy - r * 0.35f, r * 1.4f,
            intArrayOf(withAlpha(c3, 0.9f), withAlpha(c1, 0.85f), withAlpha(0xFF140A33.toInt(), 0.95f)),
            floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
        canvas.drawCircle(cx, cy, r, sphere)

        // Swirling light ribbons inside.
        canvas.save()
        path.reset(); path.addCircle(cx, cy, r * 0.97f, Path.Direction.CW)
        canvas.clipPath(path)
        for (i in 0 until 3) {
            val phase = t * spin + i * 2.1f
            swirl.strokeWidth = r * (0.22f - i * 0.05f)
            swirl.maskFilter = BlurMaskFilter(r * 0.08f, BlurMaskFilter.Blur.NORMAL)
            swirl.shader = LinearGradient(cx - r, cy, cx + r, cy,
                intArrayOf(Color.TRANSPARENT, withAlpha(if (i == 1) c2 else c3, 0.9f), withAlpha(Color.WHITE, 0.8f), Color.TRANSPARENT),
                null, Shader.TileMode.CLAMP)
            path.reset()
            val amp = r * (0.35f + 0.1f * sin(phase * 0.7f) + level * 0.25f)
            var x = cx - r
            path.moveTo(x, cy + amp * sin(phase))
            while (x <= cx + r) {
                val k = (x - cx) / r
                path.lineTo(x, cy + (i - 1) * r * 0.25f + amp * sin(phase + k * 3.2f) * cos(k * 1.3f))
                x += r / 24f
            }
            canvas.drawPath(path, swirl)
        }
        swirl.maskFilter = null
        canvas.restore()

        // Rim light and specular shine.
        rim.strokeWidth = r * 0.04f
        rim.shader = LinearGradient(cx - r, cy - r, cx + r, cy + r,
            intArrayOf(withAlpha(Color.WHITE, 0.75f), withAlpha(c2, 0.3f), withAlpha(c3, 0.7f)), null, Shader.TileMode.CLAMP)
        canvas.drawCircle(cx, cy, r, rim)
        shine.shader = RadialGradient(cx - r * 0.38f, cy - r * 0.45f, r * 0.42f,
            withAlpha(Color.WHITE, 0.55f), Color.TRANSPARENT, Shader.TileMode.CLAMP)
        canvas.drawCircle(cx - r * 0.38f, cy - r * 0.45f, r * 0.42f, shine)

        // Little orbiting bubbles.
        if (showPlatform) {
            for (i in 0 until 4) {
                val a = t * 0.35f * spin + i * 1.6f
                val orbit = r * (1.45f + 0.12f * i)
                val bx = cx + cos(a) * orbit
                val by = cy + sin(a) * orbit * 0.55f
                val br = r * (0.08f + 0.03f * ((i + 1) % 3))
                bubble.shader = RadialGradient(bx - br * 0.3f, by - br * 0.3f, br,
                    intArrayOf(withAlpha(Color.WHITE, 0.8f), withAlpha(c1, 0.6f), withAlpha(c1, 0.1f)), null, Shader.TileMode.CLAMP)
                canvas.drawCircle(bx, by, br, bubble)
            }
        }
    }

    private fun withAlpha(color: Int, a: Float): Int =
        Color.argb((a.coerceIn(0f, 1f) * 255).toInt(), Color.red(color), Color.green(color), Color.blue(color))
}
