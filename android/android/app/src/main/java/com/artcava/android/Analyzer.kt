package com.artcava.android

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** Tiny radix-2 FFT (replaces numpy.fft). */
object Fft {
    private val cosT = DoubleArray(N_FFT / 2) { cos(2 * PI * it / N_FFT) }
    private val sinT = DoubleArray(N_FFT / 2) { -sin(2 * PI * it / N_FFT) }
    private val rev = IntArray(N_FFT).also {
        val bits = Integer.numberOfTrailingZeros(N_FFT)
        for (i in it.indices) it[i] = Integer.reverse(i) ushr (32 - bits)
    }

    fun transform(re: DoubleArray, im: DoubleArray) {
        val n = N_FFT
        for (i in 0 until n) {
            val j = rev[i]
            if (j > i) {
                val tr = re[i]; re[i] = re[j]; re[j] = tr
                val ti = im[i]; im[i] = im[j]; im[j] = ti
            }
        }
        var size = 2
        while (size <= n) {
            val half = size / 2
            val step = n / size
            var i = 0
            while (i < n) {
                var k = 0
                for (j in i until i + half) {
                    val wr = cosT[k]; val wi = sinT[k]
                    val tr = re[j + half] * wr - im[j + half] * wi
                    val ti = re[j + half] * wi + im[j + half] * wr
                    re[j + half] = re[j] - tr; im[j + half] = im[j] - ti
                    re[j] += tr; im[j] += ti
                    k += step
                }
                i += size
            }
            size = size shl 1
        }
    }
}

/** Port of the Python Analyzer class. */
class Analyzer(val nbars: Int) {
    private val half = N_FFT / 2
    private val binHz = RATE.toDouble() / N_FFT
    private val window = DoubleArray(FFT_SIZE) { 0.5 - 0.5 * cos(2 * PI * it / (FFT_SIZE - 1)) }
    private val re = DoubleArray(N_FFT)
    private val im = DoubleArray(N_FFT)
    private val mag = DoubleArray(half + 1)

    private val centers = DoubleArray(nbars)
    private val lo = IntArray(nbars)
    private val hi = IntArray(nbars)
    private val tilt = DoubleArray(nbars) { if (nbars == 1) 1.0 else 1.0 + 1.5 * it / (nbars - 1) }

    var peak = 2.0
    val vals = DoubleArray(nbars)
    private val bassN = max(1, nbars / 8)
    private var bassAvg = 0.0
    var pulse = 0.0

    private val raw = DoubleArray(nbars)
    private val v = DoubleArray(nbars)
    private val sm = DoubleArray(nbars)

    init {
        val ratio = FREQ_HI / FREQ_LO
        val edges = DoubleArray(nbars + 1) { FREQ_LO * ratio.pow(it.toDouble() / nbars) }
        for (i in 0 until nbars) {
            centers[i] = sqrt(edges[i] * edges[i + 1])
            lo[i] = Math.ceil(edges[i] / binHz).toInt().coerceIn(0, half + 1)
            hi[i] = Math.ceil(edges[i + 1] / binHz).toInt().coerceIn(0, half + 1)
        }
    }

    private fun interp(x: Double): Double {
        val pos = x / binHz
        val i0 = pos.toInt().coerceIn(0, half)
        val i1 = min(i0 + 1, half)
        val f = pos - i0
        return mag[i0] * (1 - f) + mag[i1] * f
    }

    fun update(samples: FloatArray, dt: Double) {
        for (i in 0 until FFT_SIZE) { re[i] = samples[i] * window[i]; im[i] = 0.0 }
        for (i in FFT_SIZE until N_FFT) { re[i] = 0.0; im[i] = 0.0 }
        Fft.transform(re, im)
        for (k in 0..half) mag[k] = sqrt(re[k] * re[k] + im[k] * im[k])

        var rawMax = 0.0
        for (i in 0 until nbars) {
            var r = if (hi[i] - lo[i] >= 2) {
                var s = 0.0
                for (k in lo[i] until hi[i]) s += mag[k]
                s / (hi[i] - lo[i])
            } else interp(centers[i])
            r *= tilt[i] * Prefs.sensitivity
            raw[i] = r
            if (r > rawMax) rawMax = r
        }
        peak = max(max(peak * 0.5.pow(dt / 4), rawMax), 2.0)
        for (i in 0 until nbars) v[i] = (raw[i] / peak).pow(0.7)

        // neighbour smoothing ("monstercat" hills)
        System.arraycopy(v, 0, sm, 0, nbars)
        for (d in 1..4) {
            if (d >= nbars) break
            val f = SPREAD.pow(d)
            for (i in d until nbars) sm[i] = max(sm[i], v[i - d] * f)
            for (i in 0 until nbars - d) sm[i] = max(sm[i], v[i + d] * f)
        }
        for (i in 0 until nbars) v[i] = sm[i].coerceIn(0.0, 1.0)

        val attack = 1.0 - exp(-dt / ATTACK_TIME)
        val release = 1.0 - exp(-dt / Prefs.releaseTime)
        for (i in 0 until nbars) {
            val coeff = if (v[i] > vals[i]) attack else release
            vals[i] += (v[i] - vals[i]) * coeff
        }

        var bass = 0.0
        for (i in 0 until bassN) bass += v[i]
        bass /= bassN
        val hit = max(0.0, bass - bassAvg * 1.15)
        bassAvg += (bass - bassAvg) * min(1.0, dt * 6)
        pulse = max(pulse * 0.82.pow(dt * 60), min(1.0, hit * 5))
    }
}
