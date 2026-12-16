package com.jarvis.drive

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sin

/**
 * A live sound wave under the cloud: bars that jump with your voice while Jarvis listens,
 * ripple while it speaks, and lie flat when it is off. So you can see it is listening.
 */
class WaveView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {

    var state = JarvisState.OFF
        set(value) { field = value; invalidate() }

    private var target = 0f
    private var level = 0f
    private var t = 0f
    private val bars = 29
    private val history = FloatArray(bars)

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }

    private val animator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1000
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener { tick() }
    }

    /** Mic loudness, 0..1. */
    fun setLevel(v: Float) { target = v.coerceIn(0f, 1f) }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); animator.start() }
    override fun onDetachedFromWindow() { animator.cancel(); super.onDetachedFromWindow() }

    private fun tick() {
        t += 0.016f
        level += (target - level) * 0.35f
        // Scroll the wave: newest loudness enters in the middle and spreads outwards.
        for (i in 0 until bars / 2) history[i] = history[i + 1]
        for (i in bars - 1 downTo bars / 2 + 1) history[i] = history[i - 1]
        history[bars / 2] = level
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val gap = w / (bars + 1)
        paint.strokeWidth = gap * 0.55f
        val mid = h / 2
        val listening = state == JarvisState.LISTENING || state == JarvisState.HEARING
        val speaking = state == JarvisState.SPEAKING
        paint.color = when {
            listening -> 0xFF0A6CFF.toInt()
            speaking -> 0xFFFF5A6E.toInt()
            state == JarvisState.THINKING -> 0xFFF5B83D.toInt()
            else -> 0x55FFFFFF
        }
        for (i in 0 until bars) {
            val x = gap * (i + 1)
            val edge = 1f - abs(i - bars / 2f) / (bars / 2f) * 0.6f
            val amp = when {
                listening -> 0.08f + history[i] * 0.92f + 0.04f * sin(t * 6f + i * 0.7f)
                speaking -> (0.25f + 0.35f * abs(sin(t * 9f + i * 0.55f))) * edge
                state == JarvisState.THINKING -> 0.12f + 0.1f * abs(sin(t * 5f + i * 0.4f))
                else -> 0.04f
            }
            val half = max(paint.strokeWidth / 2, amp * edge * (h / 2 - paint.strokeWidth))
            canvas.drawLine(x, mid - half, x, mid + half, paint)
        }
    }
}
