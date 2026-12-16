package com.jarvis.drive

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Jarvis's face: a puffy little cloud.
 * Sleeps when off, blinks and looks up while listening, opens its mouth when it
 * hears you, looks around while thinking, and talks while speaking.
 */
class CloudFaceView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null,
) : View(context, attrs) {

    var state = JarvisState.OFF
        set(value) { field = value; invalidate() }

    private var level = 0f
    private var targetLevel = 0f
    private var t = 0f
    private var nextBlink = 2.5f
    private var blinkStart = -10f

    private val shadow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val body = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shine = Paint(Paint.ANTI_ALIAS_FLAG)
    private val eye = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF14182B.toInt() }
    private val eyeLight = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF14182B.toInt(); style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND
    }
    private val mouth = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF2A1F3D.toInt() }
    private val tongue = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFF8FA3.toInt() }
    private val blush = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x55FF9EB5 }
    private val zz = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xCCFFFFFF.toInt(); isFakeBoldText = true }
    private val path = Path()
    private val oval = RectF()

    private val animator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1000
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            t += 1f / 60f
            level += (targetLevel - level) * 0.2f
            invalidate()
        }
    }

    init {
        setLayerType(LAYER_TYPE_SOFTWARE, null) // soft shadow/glow
    }

    fun setLevel(v: Float) { targetLevel = v.coerceIn(0f, 1f) }

    private val sleeping get() = state == JarvisState.OFF || state == JarvisState.STANDBY

    override fun onAttachedToWindow() { super.onAttachedToWindow(); animator.start() }
    override fun onDetachedFromWindow() { animator.cancel(); super.onDetachedFromWindow() }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val r = min(w, h) * 0.24f
        val bob = sin(t * 1.6f) * r * 0.06f
        val squash = 1f + level * 0.06f + if (state == JarvisState.SPEAKING) abs(sin(t * 7f)) * 0.03f else 0f
        val cx = w / 2
        val cy = h * 0.46f + bob

        // Soft shadow on the "ground".
        shadow.color = 0x33103A6B
        shadow.maskFilter = BlurMaskFilter(r * 0.25f, BlurMaskFilter.Blur.NORMAL)
        val sw = r * (1.25f - bob / r * 0.8f)
        oval.set(cx - sw, h * 0.46f + r * 1.55f - r * 0.12f, cx + sw, h * 0.46f + r * 1.55f + r * 0.12f)
        canvas.drawOval(oval, shadow)

        // Halo behind the cloud (stronger while listening/speaking).
        // Green while Jarvis is off or stopped, red while it is on and listening.
        val on = !sleeping
        val tint = if (on) 0xFFFF8A8A.toInt() else 0xFF9BF0B4.toInt()
        val halo = when (state) {
            JarvisState.OFF, JarvisState.STANDBY -> 0.35f
            JarvisState.SPEAKING -> 0.75f + 0.2f * sin(t * 6f)
            else -> 0.6f + level * 0.3f
        }
        glow.shader = RadialGradient(cx, cy, r * 2.3f,
            intArrayOf(Color.argb((halo * 200).toInt(), Color.red(tint), Color.green(tint), Color.blue(tint)),
                Color.argb(0, Color.red(tint), Color.green(tint), Color.blue(tint))),
            null, Shader.TileMode.CLAMP)
        canvas.drawCircle(cx, cy, r * 2.3f, glow)

        canvas.save()
        canvas.scale(squash, 2f - squash, cx, cy + r)

        // Puffy body: a centre plus six round lobes.
        path.reset()
        path.addCircle(cx, cy, r, Path.Direction.CW)
        for (i in 0 until 6) {
            val a = Math.toRadians(i * 60.0 - 90.0 + sin(t * 0.8f) * 3.0)
            val wobble = 1f + 0.03f * sin(t * 2.2f + i)
            path.addCircle(cx + cos(a).toFloat() * r * 0.62f, cy + sin(a).toFloat() * r * 0.62f, r * 0.58f * wobble, Path.Direction.CW)
        }
        body.shader = RadialGradient(cx - r * 0.35f, cy - r * 0.45f, r * 2.1f,
            if (on) intArrayOf(0xFFFFE3E3.toInt(), 0xFFFF8F8F.toInt(), 0xFFE5484D.toInt())
            else intArrayOf(0xFFE6FFEE.toInt(), 0xFF8EE6AA.toInt(), 0xFF34B465.toInt()),
            floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        body.setShadowLayer(r * 0.18f, 0f, r * 0.08f, if (on) 0x50A01E24 else 0x40186B38)
        canvas.drawPath(path, body)
        body.clearShadowLayer()
        shine.shader = RadialGradient(cx - r * 0.55f, cy - r * 0.75f, r * 0.55f,
            0xCCFFFFFF.toInt(), 0x00FFFFFF, Shader.TileMode.CLAMP)
        canvas.drawCircle(cx - r * 0.55f, cy - r * 0.75f, r * 0.55f, shine)

        drawFace(canvas, cx, cy, r)
        canvas.restore()

        if (sleeping) {
            zz.textSize = r * 0.32f
            val p = (t * 0.5f) % 1f
            zz.alpha = ((1f - p) * 220).toInt()
            canvas.drawText("z", cx + r * 1.05f + p * r * 0.3f, cy - r * 0.9f - p * r * 0.6f, zz)
            zz.textSize = r * 0.22f
            canvas.drawText("z", cx + r * 0.9f + p * r * 0.2f, cy - r * 0.6f - p * r * 0.4f, zz)
        }
    }

    private fun drawFace(canvas: Canvas, cx: Float, cy: Float, r: Float) {
        // Where the eyes look.
        val (lookX, lookY) = when (state) {
            JarvisState.THINKING -> sin(t * 3f) * r * 0.06f to -r * 0.05f
            JarvisState.LISTENING, JarvisState.HEARING -> 0f to -r * 0.04f
            else -> sin(t * 0.4f) * r * 0.02f to 0f
        }
        val ex = r * 0.3f
        val ey = cy - r * 0.08f + lookY
        val ew = r * 0.13f
        val eh = r * 0.22f

        // Blink every few seconds.
        if (t > nextBlink) { blinkStart = t; nextBlink = t + 2.5f + (t * 7.3f % 2.5f) }
        val bp = ((t - blinkStart) / 0.16f).coerceIn(0f, 1f)
        val blink = if (bp < 1f) 1f - sin(bp * Math.PI.toFloat()) * 0.9f else 1f

        if (sleeping) {
            // Sleeping: closed, curved eyes.
            line.strokeWidth = r * 0.06f
            for (s in listOf(-1, 1)) {
                oval.set(cx + s * ex - ew * 1.2f, ey - eh * 0.4f, cx + s * ex + ew * 1.2f, ey + eh * 0.5f)
                canvas.drawArc(oval, 20f, 140f, false, line)
            }
        } else {
            for (s in listOf(-1, 1)) {
                val x = cx + s * ex + lookX
                oval.set(x - ew, ey - eh * blink, x + ew, ey + eh * blink)
                canvas.drawOval(oval, eye)
                if (blink > 0.6f) canvas.drawCircle(x - ew * 0.3f, ey - eh * 0.45f * blink, ew * 0.38f, eyeLight)
            }
        }

        // Rosy cheeks.
        for (s in listOf(-1, 1)) {
            oval.set(cx + s * r * 0.55f - r * 0.13f, cy + r * 0.14f, cx + s * r * 0.55f + r * 0.13f, cy + r * 0.25f)
            canvas.drawOval(oval, blush)
        }

        // Mouth.
        val my = cy + r * 0.28f
        when (state) {
            JarvisState.SPEAKING -> {
                val open = 0.25f + 0.75f * abs(sin(t * 9f) * cos(t * 3.3f))
                val mw = r * 0.2f
                val mh = r * 0.04f + r * 0.16f * open
                oval.set(cx - mw, my - mh * 0.4f, cx + mw, my + mh)
                canvas.drawOval(oval, mouth)
                oval.set(cx - mw * 0.55f, my + mh * 0.3f, cx + mw * 0.55f, my + mh * 0.95f)
                canvas.drawOval(oval, tongue)
            }
            JarvisState.HEARING -> {
                val mh = r * (0.06f + level * 0.08f)
                oval.set(cx - r * 0.08f, my - mh, cx + r * 0.08f, my + mh)
                canvas.drawOval(oval, mouth)
            }
            else -> {
                // Smile (a bit wider while listening).
                val sw = if (sleeping) r * 0.14f else r * 0.2f
                line.strokeWidth = r * 0.06f
                oval.set(cx - sw, my - r * 0.14f, cx + sw, my + r * 0.08f)
                canvas.drawArc(oval, 20f, 140f, false, line)
            }
        }
    }
}
