package com.leviathan.os

import android.content.Context
import android.graphics.*
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.view.View
import kotlin.math.sin
import kotlin.random.Random

class MoonSeaView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    View(context, attrs) {

    private class Particle(var x: Float, var y: Float, val speed: Float, val radius: Float)

    private val particles = List(35) {
        Particle(Random.nextFloat(), Random.nextFloat(), 0.0005f + Random.nextFloat() * 0.001f,
            1f + Random.nextFloat() * 2f)
    }
    private val sky = Paint()
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val wave = Path()
    private val dp = resources.displayMetrics.density
    private var phase = 0f
    private val ticker = Handler(Looper.getMainLooper())
    private val frame = object : Runnable {
        override fun run() {
            phase += 0.05f
            particles.forEach {
                it.y -= it.speed
                if (it.y < 0f) { it.y = 1f; it.x = Random.nextFloat() }
            }
            invalidate()
            ticker.postDelayed(this, 50L) // 20 quadros por segundo
        }
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        ticker.removeCallbacks(frame)
        if (isVisible) ticker.post(frame)
    }

    override fun onDetachedFromWindow() {
        ticker.removeCallbacks(frame)
        super.onDetachedFromWindow()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        if (w == 0 || h == 0) return
        sky.shader = LinearGradient(0f, 0f, 0f, h.toFloat(),
            Color.rgb(3, 8, 20), Color.rgb(12, 42, 58), Shader.TileMode.CLAMP)
        glow.shader = RadialGradient(w * 0.7f, h * 0.18f, w * 0.4f,
            Color.argb(110, 242, 235, 211), Color.TRANSPARENT, Shader.TileMode.CLAMP)
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val sea = h * 0.38f
        canvas.drawRect(0f, 0f, w, h, sky)
        canvas.drawCircle(w * 0.7f, h * 0.18f, w * 0.4f, glow)
        paint.color = Color.rgb(242, 235, 211)
        canvas.drawCircle(w * 0.7f, h * 0.18f, w * 0.11f, paint)

        for (layer in 0..3) {
            val base = sea + layer * h * 0.07f
            wave.rewind()
            wave.moveTo(0f, h)
            var x = 0f
            while (x <= w + 16 * dp) {
                wave.lineTo(x, base + sin(x / (50 * dp) + phase * (1f + layer * 0.3f) + layer) * 6 * dp)
                x += 16 * dp
            }
            wave.lineTo(x, h)
            wave.close()
            paint.color = Color.argb(150, 8, 40 - layer * 7, 62 - layer * 9)
            canvas.drawPath(wave, paint)
        }

        // reflexo do luar
        paint.color = Color.argb(75, 242, 235, 211)
        for (i in 0..9) {
            val y = sea + 14 * dp + i * 18 * dp
            val half = (16 + i * 4) * dp + sin(phase * 2 + i) * 10 * dp
            canvas.drawRoundRect(w * 0.7f - half, y, w * 0.7f + half, y + 2 * dp, dp, dp, paint)
        }

        paint.color = Color.argb(130, 95, 212, 196)
        particles.forEach { canvas.drawCircle(it.x * w, it.y * h, it.radius * dp, paint) }
    }
}
