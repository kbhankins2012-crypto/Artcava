package com.artcava.android

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.os.SystemClock
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.view.MotionEvent
import android.view.View
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

private val DIM = Color.rgb(110, 110, 125)

private fun mixC(a: Int, b: Int, t: Float): Int {
    val k = t.coerceIn(0f, 1f)
    return Color.rgb(
        (Color.red(a) + (Color.red(b) - Color.red(a)) * k).roundToInt().coerceIn(0, 255),
        (Color.green(a) + (Color.green(b) - Color.green(a)) * k).roundToInt().coerceIn(0, 255),
        (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * k).roundToInt().coerceIn(0, 255)
    )
}

private fun fmtTime(sec: Double): String {
    val s = max(0, sec.toInt())
    val h = s / 3600
    val m = (s % 3600) / 60
    val x = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, x) else "%d:%02d".format(m, x)
}

private fun bisectRight(a: DoubleArray, x: Double): Int {
    var lo = 0
    var hi = a.size
    while (lo < hi) {
        val m = (lo + hi) / 2
        if (x < a[m]) hi = m else lo = m + 1
    }
    return lo
}

/** Port of lyric_fill_count(): characters already "sung" in the current line. */
private fun lyricFillCount(length: Int, pos: Double, start: Double, endIn: Double, marks: List<Pair<Double, Int>>): Int {
    if (length <= 0 || pos < start) return 0
    val end = max(start + 0.05, endIn)
    val mk = marks.filter { it.first >= start && it.first <= end && it.second in 0..length }
    val monotonic = mk.isNotEmpty() && (1 until mk.size).all {
        mk[it].first >= mk[it - 1].first && mk[it].second >= mk[it - 1].second
    }
    if (monotonic) {
        if (pos < mk[0].first) return 0
        var idx = 0
        for (j in mk.indices) if (mk[j].first <= pos) idx = j
        val begin = mk[idx].first
        val ch = mk[idx].second
        val finish = if (idx + 1 < mk.size) mk[idx + 1].first else end
        val nextCh = if (idx + 1 < mk.size) mk[idx + 1].second else length
        val frac = ((pos - begin) / max(0.001, finish - begin)).coerceIn(0.0, 1.0)
        return min(length, (ch + (nextCh - ch) * frac).toInt())
    }
    return min(length, (length * ((pos - start) / (end - start)).coerceIn(0.0, 1.0)).toInt())
}

private class LyricHit(val rect: RectF, val time: Double)

/** Draws everything: spectrum (bars/mirror/reflection/flying lyrics), header, progress bar and lyrics. */
class ArtcavaView(ctx: Context) : View(ctx) {
    var onBackgroundTap: (() -> Unit)? = null

    private val density = resources.displayMetrics.density
    @Suppress("DEPRECATION")
    private val scaled = resources.displayMetrics.scaledDensity
    private fun dp(v: Float) = v * density
    private val cell = 3f * density

    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fillP = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokeP = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val tp = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val path = Path()
    private val faces = HashMap<Int, Typeface>()

    private var analyzer: Analyzer? = null
    private var current = FloatArray(0)
    private var target = FloatArray(0)
    private val samples = FloatArray(FFT_SIZE)
    private var last = System.nanoTime()
    private var accent = Color.rgb(105, 190, 255)

    // touch targets, rebuilt every frame
    private val prevBtn = RectF()
    private val playBtn = RectF()
    private val nextBtn = RectF()
    private val progressHit = RectF()
    private val lyricHits = ArrayList<LyricHit>()
    private var barFirstX = 0f
    private var barW = 1f
    private var barDuration = 0.0

    // flying lyrics layout cache
    private var flyKey: String? = null
    private var flyLayout: StaticLayout? = null
    private var flyPaint: TextPaint? = null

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

        val mid = nbars / 2
        val mr = current[mid * 3]; val mg = current[mid * 3 + 1]; val mb = current[mid * 3 + 2]
        accent = Color.rgb(
            (mr + (255 - mr) * 0.35f).toInt().coerceIn(0, 255),
            (mg + (255 - mg) * 0.35f).toInt().coerceIn(0, 255),
            (mb + (255 - mb) * 0.35f).toInt().coerceIn(0, 255)
        )

        prevBtn.setEmpty(); playBtn.setEmpty(); nextBtn.setEmpty(); progressHit.setEmpty()
        barDuration = 0.0
        lyricHits.clear()

        val roomy = h >= dp(360f)
        val showTitle = Prefs.showTitle && roomy
        val showLyrics = Prefs.lyrics && !Prefs.flyingLyrics && roomy
        val headerH = if (showTitle) dp(88f) else 0f
        val lyricsH = if (showLyrics) dp(150f) else 0f
        val lyricsTop = h - lyricsH
        val areaTop = headerH
        val areaBottom = if (showLyrics) lyricsTop - dp(4f) else h - dp(8f)

        val total = nbars * bw + (nbars - 1) * gap
        val x0 = (w - total) / 2f
        when {
            Prefs.flyingLyrics -> drawFlying(canvas, w, areaTop, areaBottom)
            Prefs.visualization == "Mirror" -> drawMirror(canvas, an, nbars, bw, gap, x0, areaTop, areaBottom)
            else -> drawBars(canvas, an, nbars, bw, gap, x0, areaTop, areaBottom)
        }
        if (showTitle) drawHeader(canvas, w)
        if (showLyrics) drawLyrics(canvas, w, lyricsTop, an.pulse)

        postInvalidateOnAnimation()
    }

    // ------------------------------------------------------------------ spectrum
    private fun barColor(i: Int, flash: Float): Int {
        val r = current[i * 3]; val g = current[i * 3 + 1]; val b = current[i * 3 + 2]
        return Color.rgb(
            (r + (255 - r) * flash).toInt().coerceIn(0, 255),
            (g + (255 - g) * flash).toInt().coerceIn(0, 255),
            (b + (255 - b) * flash).toInt().coerceIn(0, 255)
        )
    }

    private fun drawBars(canvas: Canvas, an: Analyzer, nbars: Int, bw: Float, gap: Float, x0: Float, top: Float, bottom: Float) {
        val areaH = bottom - top
        val reflOn = Prefs.reflection && areaH >= dp(160f)
        val len = Prefs.reflectionLength.toFloat()
        val reflH = if (reflOn) min(areaH * len / (1f + len), areaH * 0.5f) else 0f
        val barsH = areaH - reflH
        val water = top + barsH
        val flash = (an.pulse * Prefs.beatFlash).toFloat()
        val r = bw * 0.4f

        canvas.save()
        canvas.clipRect(0f, top, width.toFloat(), water)
        for (i in 0 until nbars) {
            val bh = (an.vals[i] * barsH).toFloat()
            if (bh < 1f) continue
            barPaint.color = barColor(i, flash)
            val x = x0 + i * (bw + gap)
            rect.set(x, water - bh, x + bw, water + r)
            canvas.drawRoundRect(rect, r, r, barPaint)
        }
        canvas.restore()

        if (reflOn) {
            val strips = 28
            val stripH = reflH / strips
            val strength = Prefs.reflectionStrength.toFloat()
            val distortion = Prefs.waterDistortion.toFloat()
            val t = SystemClock.uptimeMillis() / 1000.0
            for (k in 0 until strips) {
                val depth = (k + 0.5f) / strips
                val fade = strength * (1f - depth).pow(1.5f)
                if (fade < 0.03f) continue
                val amp = distortion * (0.35f + 1.65f * depth)
                val wave = 0.7 * sin(2 * PI * (0.115 * k - 0.85 * t)) + 0.3 * sin(2 * PI * (0.3 * k + 0.5 * t + 0.3))
                val shift = (amp * wave * cell * 1.5).toFloat()
                val alpha = (fade * 255f).toInt().coerceIn(0, 255)
                val dist = (k + 0.5f) * stripH
                val y = water + k * stripH
                for (i in 0 until nbars) {
                    if (an.vals[i] * barsH < dist) continue
                    barPaint.color = (barColor(i, flash) and 0x00FFFFFF) or (alpha shl 24)
                    val x = x0 + i * (bw + gap) + shift
                    canvas.drawRect(x, y, x + bw, y + stripH + 1f, barPaint)
                }
            }
        }
    }

    private fun drawMirror(canvas: Canvas, an: Analyzer, nbars: Int, bw: Float, gap: Float, x0: Float, top: Float, bottom: Float) {
        val cy = (top + bottom) / 2f
        val half = (bottom - top) / 2f
        val flash = (an.pulse * Prefs.beatFlash).toFloat()
        val r = bw * 0.4f
        for (i in 0 until nbars) {
            val bh = (an.vals[i] * half).toFloat()
            if (bh < 1f) continue
            barPaint.color = barColor(i, flash)
            val x = x0 + i * (bw + gap)
            rect.set(x, cy - bh, x + bw, cy + bh)
            canvas.drawRoundRect(rect, r, r, barPaint)
        }
    }

    // ------------------------------------------------------------------ text helpers
    private fun face(style: Int): Typeface = faces.getOrPut(style) { Typeface.create(Typeface.DEFAULT, style) }

    /** Styles the text, sets up `tp`, shrinks/truncates to fit; returns the string to draw. */
    private fun prepareText(text: String, sizeSp: Float, maxW: Float, bold: Boolean): String {
        val font = Prefs.lyricFont
        val style = when {
            bold && font == "Italic" -> Typeface.BOLD_ITALIC
            bold || font == "Bold" -> Typeface.BOLD
            font == "Italic" -> Typeface.ITALIC
            else -> Typeface.NORMAL
        }
        tp.typeface = face(style)
        val base = sizeSp * scaled
        tp.textSize = base
        var s = LyricFont.style(text, font)
        val wd = tp.measureText(s)
        if (wd > maxW) tp.textSize = max(base * 0.6f, base * maxW / wd)
        if (tp.measureText(s) > maxW) {
            while (s.isNotEmpty() && tp.measureText("$s…") > maxW) s = s.substring(0, s.offsetByCodePoints(s.length, -1))
            s = "$s…"
        }
        return s
    }

    private fun drawLine(canvas: Canvas, text: String, baseline: Float, sizeSp: Float, color: Int, bold: Boolean, shift: Float, w: Float): RectF? {
        if (text.isEmpty()) return null
        val s = prepareText(text, sizeSp, w - dp(32f), bold)
        val tw = tp.measureText(s)
        val left = ((w - tw) / 2f + shift).coerceIn(dp(8f), max(dp(8f), w - dp(8f) - tw))
        tp.color = color
        canvas.drawText(s, left, baseline, tp)
        return RectF(left, baseline - tp.textSize, left + tw, baseline + tp.textSize * 0.35f)
    }

    private fun drawKaraoke(canvas: Canvas, text: String, baseline: Float, sizeSp: Float, color: Int,
                            pos: Double, start: Double, end: Double, marks: List<Pair<Double, Int>>,
                            shift: Float, w: Float): RectF? {
        if (text.isEmpty()) return null
        val s = prepareText(text, sizeSp, w - dp(32f), true)
        val tw = tp.measureText(s)
        val left = ((w - tw) / 2f + shift).coerceIn(dp(8f), max(dp(8f), w - dp(8f) - tw))
        val cps = s.codePointCount(0, s.length)
        val done = min(cps, lyricFillCount(text.length, pos, start, end, marks))
        val idx = s.offsetByCodePoints(0, done)
        val headEnd = if (idx < s.length) s.offsetByCodePoints(idx, 1) else idx
        val sungW = tp.measureText(s, 0, idx)
        val headW = tp.measureText(s, 0, headEnd)
        val top = baseline - tp.textSize
        val bottom = baseline + tp.textSize * 0.4f

        tp.color = mixC(DIM, color, 0.40f)
        canvas.drawText(s, left, baseline, tp)
        if (sungW > 0f) {
            canvas.save()
            canvas.clipRect(left - 4f, top, left + sungW, bottom)
            tp.color = color
            canvas.drawText(s, left, baseline, tp)
            canvas.restore()
        }
        if (headW > sungW) {
            canvas.save()
            canvas.clipRect(left + sungW, top, left + headW, bottom)
            tp.color = mixC(color, Color.WHITE, 0.65f)
            canvas.drawText(s, left, baseline, tp)
            canvas.restore()
        }
        return RectF(left, top, left + tw, bottom)
    }

    // ------------------------------------------------------------------ lyrics
    private fun drawLyrics(canvas: Canvas, w: Float, top0: Float, pulse: Double) {
        val track = NowPlaying.track ?: return
        val prevBase = top0 + dp(44f)
        val curBase = top0 + dp(88f)
        val nextBase = top0 + dp(128f)
        val state = Lyrics.state
        if (state == "loading" || state == "none") {
            val msg = if (state == "loading") "Searching for lyrics…" else "No synced lyrics found"
            drawLine(canvas, msg, curBase, 16f, DIM, false, 0f, w)
            return
        }
        val data = Lyrics.data
        if (state != "ok" || data == null || Lyrics.forKey != track.key) return

        val pos = NowPlaying.position() + Prefs.lyricsOffset
        val times = data.times
        val i = bisectRight(times, pos) - 1
        val prev = if (i >= 1) data.lines[i - 1] else ""
        var cur = if (i >= 0) data.lines[i] else ""
        val nxt = if (i + 1 < times.size) data.lines[i + 1] else ""
        val isNote = i >= 0 && cur.isEmpty()
        if (isNote) cur = "♪"
        val mode = Prefs.lyricAnimation

        fun addHit(r: RectF?, idx: Int) {
            if (r != null && idx >= 0 && idx < times.size && data.lines[idx].isNotBlank()) lyricHits.add(LyricHit(r, times[idx]))
        }

        if (mode == "Off") {
            addHit(drawLine(canvas, prev, prevBase, 15f, DIM, false, 0f, w), i - 1)
            addHit(drawLine(canvas, cur, curBase, 20f, accent, true, 0f, w), i)
            addHit(drawLine(canvas, nxt, nextBase, 15f, DIM, false, 0f, w), i + 1)
            return
        }

        val age = if (i >= 0) pos - times[i] else 1e9
        val progress = (age / 0.45).coerceIn(0.0, 1.0).toFloat()
        val ease = 1f - (1f - progress).pow(3)
        var color = accent
        if (mode == "Lively") {
            val breath = 1f + 0.05f * sin(2 * PI * 0.4 * SystemClock.uptimeMillis() / 1000.0).toFloat()
            val glow = mixC(accent, Color.WHITE, (pulse * 0.35).toFloat())
            color = Color.rgb(
                min(255, (Color.red(glow) * breath).toInt()),
                min(255, (Color.green(glow) * breath).toInt()),
                min(255, (Color.blue(glow) * breath).toInt())
            )
        }
        val shift = if (mode == "Slide" || mode == "Lively") (1f - ease) * dp(60f) else 0f
        val prevColor = mixC(accent, DIM, ease)
        val curColor = mixC(DIM, color, ease)
        val nextColor = mixC(Color.BLACK, DIM, ease)

        addHit(drawLine(canvas, prev, prevBase, 15f, prevColor, false, 0f, w), i - 1)
        if ((mode == "Karaoke" || mode == "Lively") && i >= 0 && !isNote) {
            val end = if (i + 1 < times.size) times[i + 1] else (if (track.length > times[i]) track.length else times[i] + 5.0)
            addHit(drawKaraoke(canvas, cur, curBase, 20f, curColor, pos, times[i], end, data.marks[i], shift, w), i)
        } else {
            addHit(drawLine(canvas, cur, curBase, 20f, curColor, true, shift, w), i)
        }
        addHit(drawLine(canvas, nxt, nextBase, 15f, nextColor, false, 0f, w), i + 1)
    }

    /** Flying lyrics: the current line grows toward you over the time it is sung (replaces the bars). */
    private fun drawFlying(canvas: Canvas, w: Float, top: Float, bottom: Float) {
        val track = NowPlaying.track
        val state = Lyrics.state
        val data = Lyrics.data
        val cy = (top + bottom) / 2f
        if (track == null) {
            drawLine(canvas, "Play a song with synced lyrics", cy, 16f, DIM, false, 0f, w)
            return
        }
        if (state != "ok" || data == null || Lyrics.forKey != track.key) {
            val msg = when (state) {
                "loading" -> "Searching for synced lyrics…"
                "none" -> "No synced lyrics available"
                else -> "Play a song with synced lyrics"
            }
            drawLine(canvas, msg, cy, 16f, DIM, false, 0f, w)
            return
        }
        val pos = max(0.0, NowPlaying.position() + Prefs.lyricsOffset)
        val i = bisectRight(data.times, pos) - 1
        if (i < 0) return
        val text = data.lines[i]
        if (text.isBlank()) return
        val end = if (i + 1 < data.times.size) data.times[i + 1] else data.times[i] + 5.0
        val progress = ((pos - data.times[i]) / max(0.2, end - data.times[i])).coerceIn(0.0, 1.0).toFloat()

        val areaW = (w - dp(32f)).toInt()
        val areaH = (bottom - top - dp(16f)).toInt()
        if (areaW < 10 || areaH < 10) return
        val styled = LyricFont.style(text, Prefs.lyricFont)
        val key = "$styled|$areaW|$areaH"
        if (key != flyKey) {
            var lo = dp(14f).toInt()
            var hi = max(lo, areaH)
            var bestSize = lo
            val probe = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.DEFAULT_BOLD }
            while (lo <= hi) {
                val m = (lo + hi) / 2
                probe.textSize = m.toFloat()
                val l = StaticLayout.Builder.obtain(styled, 0, styled.length, probe, areaW)
                    .setAlignment(Layout.Alignment.ALIGN_CENTER).build()
                if (l.height <= areaH) { bestSize = m; lo = m + 1 } else hi = m - 1
            }
            val p = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.DEFAULT_BOLD; textSize = bestSize.toFloat() }
            flyPaint = p
            flyLayout = StaticLayout.Builder.obtain(styled, 0, styled.length, p, areaW)
                .setAlignment(Layout.Alignment.ALIGN_CENTER).build()
            flyKey = key
        }
        val layout = flyLayout ?: return
        flyPaint?.color = accent
        val factor = 0.58f + 0.42f * progress
        val centerY = top + (bottom - top) * (0.42f + 0.16f * progress)
        canvas.save()
        canvas.translate(w / 2f, centerY)
        canvas.scale(factor, factor)
        canvas.translate(-layout.width / 2f, -layout.height / 2f)
        layout.draw(canvas)
        canvas.restore()
    }

    // ------------------------------------------------------------------ header
    private fun triangle(canvas: Canvas, x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float) {
        path.reset(); path.moveTo(x1, y1); path.lineTo(x2, y2); path.lineTo(x3, y3); path.close()
        canvas.drawPath(path, fillP)
    }

    private fun drawHeader(canvas: Canvas, w: Float) {
        val track = NowPlaying.track
        val btn = dp(44f)
        val cy1 = dp(30f)
        nextBtn.set(w - dp(6f) - btn, cy1 - btn / 2, w - dp(6f), cy1 + btn / 2)
        playBtn.set(nextBtn.left - btn, nextBtn.top, nextBtn.left, nextBtn.bottom)
        prevBtn.set(playBtn.left - btn, nextBtn.top, playBtn.left, nextBtn.bottom)

        fillP.color = Color.rgb(220, 220, 235)
        val s = dp(7f)
        val bar = dp(2.5f)
        // previous
        var cx = prevBtn.centerX()
        rect.set(cx - s, cy1 - s, cx - s + bar, cy1 + s); canvas.drawRect(rect, fillP)
        triangle(canvas, cx + s, cy1 - s, cx + s, cy1 + s, cx - s + dp(4f), cy1)
        // play / pause
        cx = playBtn.centerX()
        if (NowPlaying.playing) {
            rect.set(cx - s * 0.8f, cy1 - s, cx - s * 0.2f, cy1 + s); canvas.drawRect(rect, fillP)
            rect.set(cx + s * 0.2f, cy1 - s, cx + s * 0.8f, cy1 + s); canvas.drawRect(rect, fillP)
        } else {
            triangle(canvas, cx - s * 0.8f, cy1 - s, cx - s * 0.8f, cy1 + s, cx + s, cy1)
        }
        // next
        cx = nextBtn.centerX()
        triangle(canvas, cx - s, cy1 - s, cx - s, cy1 + s, cx + s - dp(4f), cy1)
        rect.set(cx + s - bar, cy1 - s, cx + s, cy1 + s); canvas.drawRect(rect, fillP)

        // title — artist — album
        var meta = "Nothing playing"
        if (track != null) {
            val t = TITLE_NOISE.replace(track.title, "").trim().ifEmpty { track.title }
            var album = track.album.replace(Regex("\\s*-\\s*(single|ep)$", RegexOption.IGNORE_CASE), "").trim()
            if (album.equals(t, ignoreCase = true)) album = ""
            val rest = listOf(track.artist, album).filter { it.isNotEmpty() }
            meta = t + (if (rest.isNotEmpty()) " — " + rest.joinToString(" — ") else "")
        }
        tp.typeface = face(Typeface.BOLD)
        tp.textSize = 15f * scaled
        tp.color = accent
        val maxW = prevBtn.left - dp(24f)
        if (tp.measureText(meta) > maxW) {
            while (meta.isNotEmpty() && tp.measureText("$meta…") > maxW) meta = meta.substring(0, meta.offsetByCodePoints(meta.length, -1))
            meta = "$meta…"
        }
        canvas.drawText(meta, dp(12f), cy1 + dp(5f), tp)

        if (track == null) return
        // progress bar
        val cy2 = dp(66f)
        val dur = track.length
        val pos = if (dur > 0) min(NowPlaying.position(), dur) else NowPlaying.position()
        val elapsed = fmtTime(pos)
        val totalText = if (dur > 0) fmtTime(dur) else "--:--"
        tp.typeface = face(Typeface.NORMAL)
        tp.textSize = 12f * scaled
        tp.color = DIM
        val ew = tp.measureText(elapsed)
        val tw = tp.measureText(totalText)
        canvas.drawText(elapsed, dp(12f), cy2 + dp(4f), tp)
        canvas.drawText(totalText, w - dp(12f) - tw, cy2 + dp(4f), tp)
        val x1 = dp(12f) + ew + dp(10f)
        val x2 = w - dp(12f) - tw - dp(10f)
        barFirstX = x1
        barW = max(1f, x2 - x1)
        barDuration = dur
        strokeP.strokeWidth = dp(3f)
        strokeP.color = Color.rgb(70, 74, 92)
        canvas.drawLine(x1, cy2, x2, cy2, strokeP)
        val frac = if (dur > 0) (pos / dur).toFloat().coerceIn(0f, 1f) else 0f
        strokeP.color = accent
        canvas.drawLine(x1, cy2, x1 + frac * barW, cy2, strokeP)
        if (dur > 0) {
            fillP.color = Color.WHITE
            canvas.drawCircle(x1 + frac * barW, cy2, dp(5f), fillP)
        }
        progressHit.set(x1 - dp(10f), cy2 - dp(20f), x2 + dp(10f), cy2 + dp(20f))
    }

    // ------------------------------------------------------------------ touch
    private var touchTarget = 0   // 1 prev, 2 play/pause, 3 next, 4 seek bar, 5 lyric line, 6 background
    private var lyricTime = 0.0
    private var downX = 0f
    private var downY = 0f

    private fun seekTarget(x: Float): Double = ((x - barFirstX) / barW).coerceIn(0f, 1f) * barDuration

    @Suppress("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.x; downY = e.y
                touchTarget = when {
                    prevBtn.contains(e.x, e.y) -> 1
                    playBtn.contains(e.x, e.y) -> 2
                    nextBtn.contains(e.x, e.y) -> 3
                    barDuration > 0 && progressHit.contains(e.x, e.y) -> 4
                    else -> {
                        val hit = lyricHits.firstOrNull { it.rect.contains(e.x, e.y) }
                        if (hit != null) { lyricTime = hit.time; 5 } else 6
                    }
                }
                if (touchTarget == 4) NowPlaying.seekPreview = seekTarget(e.x)
            }
            MotionEvent.ACTION_MOVE -> if (touchTarget == 4) NowPlaying.seekPreview = seekTarget(e.x)
            MotionEvent.ACTION_UP -> {
                val slop = dp(14f)
                val still = abs(e.x - downX) < slop && abs(e.y - downY) < slop
                when (touchTarget) {
                    1 -> if (still) NowPlaying.prev()
                    2 -> if (still) NowPlaying.playPause()
                    3 -> if (still) NowPlaying.next()
                    4 -> { val t = seekTarget(e.x); NowPlaying.seekPreview = null; NowPlaying.seek(t) }
                    5 -> if (still) NowPlaying.seek(lyricTime - Prefs.lyricsOffset + 0.01, resume = true)
                    6 -> if (still) onBackgroundTap?.invoke()
                }
                touchTarget = 0
            }
            MotionEvent.ACTION_CANCEL -> {
                if (touchTarget == 4) NowPlaying.seekPreview = null
                touchTarget = 0
            }
        }
        return true
    }
}
