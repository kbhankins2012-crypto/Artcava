package com.artcava.android

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.sqrt

private fun c(r: Int, g: Int, b: Int) = Color.rgb(r, g, b)

val DEFAULT_PALETTE = listOf(c(80, 160, 255), c(200, 90, 255), c(255, 90, 160))

val COLOR_PRESETS: LinkedHashMap<String, List<Int>?> = linkedMapOf(
    "Album art" to null,
    "Ocean" to listOf(c(35, 110, 255), c(40, 220, 220), c(190, 245, 255)),
    "Fire" to listOf(c(255, 45, 25), c(255, 145, 25), c(255, 225, 80)),
    "Forest" to listOf(c(20, 110, 55), c(80, 190, 90), c(205, 235, 120)),
    "Purple" to listOf(c(90, 35, 180), c(165, 75, 255), c(235, 175, 255)),
    "Pink" to listOf(c(255, 55, 150), c(255, 125, 195), c(255, 220, 240)),
    "Red" to listOf(c(130, 0, 0), c(230, 25, 35), c(255, 115, 105)),
    "Green" to listOf(c(0, 90, 35), c(20, 180, 75), c(150, 255, 170)),
    "Blue" to listOf(c(0, 45, 130), c(25, 120, 255), c(145, 205, 255)),
    "White" to listOf(c(130, 145, 165), c(210, 220, 235), c(255, 255, 255)),
    "Dreamy" to listOf(c(120, 105, 220), c(175, 150, 245), c(245, 175, 220), c(145, 210, 235)),
    "Halloween" to listOf(c(255, 117, 24), c(20, 12, 28), c(120, 55, 170), c(255, 170, 55)),
    "Christmas" to listOf(c(190, 25, 45), c(20, 125, 65), c(245, 245, 235), c(205, 165, 75)),
    "Valentine's Day" to listOf(c(225, 25, 85), c(255, 90, 150), c(255, 175, 205), c(145, 15, 65)),
)

fun activePalette(album: List<Int>): List<Int> =
    Prefs.customThemes[Prefs.colorMode] ?: COLOR_PRESETS[Prefs.colorMode] ?: album

private fun dist(a: Int, b: Int): Double {
    val dr = Color.red(a) - Color.red(b)
    val dg = Color.green(a) - Color.green(b)
    val db = Color.blue(a) - Color.blue(b)
    return sqrt((dr * dr + dg * dg + db * db).toDouble())
}

private fun channel(px: Int, ch: Int) = when (ch) { 0 -> Color.red(px); 1 -> Color.green(px); else -> Color.blue(px) }

private fun ranges(b: List<Int>): IntArray {
    val mn = intArrayOf(255, 255, 255)
    val mx = intArrayOf(0, 0, 0)
    for (px in b) for (ch in 0..2) {
        val v = channel(px, ch)
        if (v < mn[ch]) mn[ch] = v
        if (v > mx[ch]) mx[ch] = v
    }
    return IntArray(3) { mx[it] - mn[it] }
}

/** Median-cut quantizer (stand-in for Pillow's quantize(method=MEDIANCUT)). Returns (avgColor, pixelCount). */
private fun medianCut(px: IntArray, target: Int): List<Pair<Int, Int>> {
    val boxes = mutableListOf<List<Int>>(px.toList())
    while (boxes.size < target) {
        var bestIdx = -1
        var bestRange = 0
        for ((i, b) in boxes.withIndex()) {
            if (b.size < 2) continue
            val r = ranges(b).max()
            if (r > bestRange) { bestRange = r; bestIdx = i }
        }
        if (bestIdx < 0) break
        val b = boxes.removeAt(bestIdx)
        val rg = ranges(b)
        val ch = rg.indices.maxByOrNull { rg[it] } ?: 0
        val sorted = b.sortedBy { channel(it, ch) }
        val mid = sorted.size / 2
        boxes.add(sorted.subList(0, mid))
        boxes.add(sorted.subList(mid, sorted.size))
    }
    return boxes.map { b ->
        var r = 0L; var g = 0L; var bl = 0L
        for (p in b) { r += Color.red(p); g += Color.green(p); bl += Color.blue(p) }
        val n = b.size
        c((r / n).toInt(), (g / n).toInt(), (bl / n).toInt()) to n
    }
}

/** Port of extract_palette(). */
fun extractPalette(src: Bitmap, n: Int = 4): List<Int> {
    val s = minOf(src.width, src.height)
    val sq = Bitmap.createBitmap(src, (src.width - s) / 2, (src.height - s) / 2, s, s)
    val small = Bitmap.createScaledBitmap(sq, 96, 96, true)
    val px = IntArray(96 * 96)
    small.getPixels(px, 0, 96, 0, 0, 96, 96)
    val total = 96.0 * 96.0

    val cands = ArrayList<Pair<Double, Int>>()
    val hsv = FloatArray(3)
    for ((color, count) in medianCut(px, 12)) {
        Color.colorToHSV(color, hsv)
        var sat = hsv[1]
        var v = hsv[2]
        if (v < 0.15f) continue
        val score = sqrt(count / total) * (0.25 + sat) * (0.4 + v)
        if (sat >= 0.2f) { sat = max(sat, 0.45f); v = max(v, 0.75f) } else v = max(v, 0.65f)
        cands.add(score to Color.HSVToColor(floatArrayOf(hsv[0], sat, v)))
    }
    cands.sortByDescending { it.first }

    val chosen = ArrayList<Int>()
    for ((_, rgb) in cands) {
        if (chosen.all { dist(rgb, it) > 80 }) {
            chosen.add(rgb)
            if (chosen.size == n) break
        }
    }
    if (chosen.isEmpty()) return DEFAULT_PALETTE

    // nearest-neighbour chain so the gradient doesn't jump around the color wheel
    val ordered = arrayListOf(chosen.removeAt(0))
    while (chosen.isNotEmpty()) {
        val nxt = chosen.minByOrNull { dist(it, ordered.last()) }!!
        chosen.remove(nxt)
        ordered.add(nxt)
    }
    if (ordered.size == 1) ordered.add(ordered[0])
    return ordered
}

/** Port of gradient(): fills out[n*3] with interpolated r,g,b (0..255). */
fun gradient(colors: List<Int>, n: Int, out: FloatArray) {
    val last = colors.size - 1
    for (i in 0 until n) {
        val t = if (n == 1) 0.0 else i / (n - 1.0)
        val pos = t * last
        val i0 = floor(pos).toInt().coerceIn(0, max(0, last))
        val i1 = minOf(i0 + 1, last)
        val f = (pos - i0).toFloat()
        val a = colors[i0]
        val b = colors[i1]
        out[i * 3] = Color.red(a) + (Color.red(b) - Color.red(a)) * f
        out[i * 3 + 1] = Color.green(a) + (Color.green(b) - Color.green(a)) * f
        out[i * 3 + 2] = Color.blue(a) + (Color.blue(b) - Color.blue(a)) * f
    }
}
