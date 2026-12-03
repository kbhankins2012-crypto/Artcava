package com.artcava.android

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import kotlin.math.exp
import kotlin.math.max

/** Replaces the ANSI renderer: draws the bars as real pixels instead of block characters. */
class ArtcavaView(ctx: Context) : View(ctx) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val cell = 3f * resources.displayMetrics.density   // one "character cell" worth of width

    private var analyzer: Analyzer? = null
    private var current = FloatArray(0)
    private var target = FloatArray(0)
    private val samples = FloatArray(FFT_SIZE)
    private var last = System.nanoTime()

    override fun onDraw(canvas: Canvas) {
        val now = System.nanoTime()
        val dt = ((now - last) / 1e9).coerceIn(1e-3, 0.05)
        last = now

        canvas.drawColor(Color.BLACK)
        val w = width.toFloat()
        val h = height.toFloat()
        val bw = Prefs.barWidth * cell
        val gap = Prefs.gap * cell
        val nbars = max(1, ((w + gap) / (bw + gap)).toInt())

        var an = analyzer
        if (an == null || an.nbars != nbars) {
            an = Analyzer(nbars)
            analyzer = an
            current = FloatArray(nbars * 3)
            target = FloatArray(nbars * 3)
            gradient(activePalette(ArtState.palette), nbars, current)
        }

        gradient(activePalette(ArtState.palette), nbars, target)
        val ease = (1.0 - exp(-dt / COLOR_EASE_TIME)).toFloat()
        for (i in current.indices) current[i] += (target[i] - current[i]) * ease

        AudioBus.snapshot(samples)
        an.update(samples, dt)

        val flash = (an.pulse * Prefs.beatFlash).toFloat()
        val total = nbars * bw + (nbars - 1) * gap
        val x0 = (w - total) / 2f
        val r = bw * 0.4f
        for (i in 0 until nbars) {
            val bh = (an.vals[i] * h).toFloat()
            if (bh < 1f) continue
            val cr = current[i * 3]; val cg = current[i * 3 + 1]; val cb = current[i * 3 + 2]
            paint.color = Color.rgb(
                (cr + (255 - cr) * flash).toInt().coerceIn(0, 255),
                (cg + (255 - cg) * flash).toInt().coerceIn(0, 255),
                (cb + (255 - cb) * flash).toInt().coerceIn(0, 255),
            )
            val x = x0 + i * (bw + gap)
            rect.set(x, h - bh, x + bw, h + r)   // bottom corners hang off-screen, only tops look rounded
            canvas.drawRoundRect(rect, r, r, paint)
        }
        postInvalidateOnAnimation()
    }
}
