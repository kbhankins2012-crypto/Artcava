package com.artcava.android

/** Rolling mono buffer shared between the capture thread and the view (replaces AudioReader.buf). */
object AudioBus {
    private val lock = Any()
    private val buf = FloatArray(FFT_SIZE)

    @Volatile var active = false
    @Volatile var error: String? = null

    fun push(s: ShortArray, n: Int) = synchronized(lock) {
        if (n >= FFT_SIZE) {
            for (i in 0 until FFT_SIZE) buf[i] = s[n - FFT_SIZE + i] / 32768f
        } else {
            System.arraycopy(buf, n, buf, 0, FFT_SIZE - n)
            for (i in 0 until n) buf[FFT_SIZE - n + i] = s[i] / 32768f
        }
    }

    fun snapshot(out: FloatArray) = synchronized(lock) { System.arraycopy(buf, 0, out, 0, FFT_SIZE) }

    fun clear() = synchronized(lock) { buf.fill(0f) }
}
