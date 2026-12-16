package com.jarvis.drive

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import kotlin.math.sin
import kotlin.random.Random

/** Deep-space background: violet gradient, soft nebula glows and slowly twinkling stars. */
class StarfieldView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null,
) : View(context, attrs) {

    private data class Star(val x: Float, val y: Float, val r: Float, val phase: Float, val speed: Float)

    private val bg = Paint()
    private val nebula = Paint(Paint.ANTI_ALIAS_FLAG)
    private val star = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private var stars = emptyList<Star>()
    private val start = System.nanoTime()

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val rnd = Random(7)
        val d = resources.displayMetrics.density
        stars = List(110) {
            Star(rnd.nextFloat() * w, rnd.nextFloat() * h, (0.5f + rnd.nextFloat() * 1.3f) * d,
                rnd.nextFloat() * 6.28f, 0.6f + rnd.nextFloat() * 1.6f)
        }
        bg.shader = LinearGradient(0f, 0f, 0f, h.toFloat(),
            intArrayOf(0xFF0B0820.toInt(), 0xFF07051A.toInt(), 0xFF030210.toInt()), null, Shader.TileMode.CLAMP)
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val time = (System.nanoTime() - start) / 1e9f
        canvas.drawRect(0f, 0f, w, h, bg)

        drawNebula(canvas, w * 0.85f, h * 0.18f, w * 0.7f, 0x557C3AED)
        drawNebula(canvas, w * 0.05f, h * 0.55f, w * 0.65f, 0x334F46E5)
        drawNebula(canvas, w * 0.9f, h * 0.9f, w * 0.6f, 0x336D28D9)

        for (s in stars) {
            val tw = 0.35f + 0.65f * (0.5f + 0.5f * sin(time * s.speed + s.phase))
            star.alpha = (tw * 200).toInt()
            canvas.drawCircle(s.x, s.y, s.r, star)
        }
        postInvalidateDelayed(66) // ~15 fps is plenty for twinkling
    }

    private fun drawNebula(canvas: Canvas, x: Float, y: Float, r: Float, color: Int) {
        nebula.shader = RadialGradient(x, y, r, color, Color.TRANSPARENT, Shader.TileMode.CLAMP)
        canvas.drawCircle(x, y, r, nebula)
    }
}
