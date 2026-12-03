package com.artcava.android

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/** Port of SETTINGS / load_settings / save_settings (SharedPreferences instead of settings.json). */
object Prefs {
    private lateinit var sp: SharedPreferences

    var colorMode = "Album art"
    var visualization = "Bars"
    var flyingLyrics = false
    var barWidth = 2
    var gap = 1
    var sensitivity = 1.0
    var releaseTime = 0.19
    var beatFlash = 0.32
    var lyrics = true
    var lyricsOffset = 0.0
    var lyricAnimation = "Lively"
    var lyricFont = "Normal"
    var showTitle = true
    var reflection = false
    var reflectionStrength = 0.55
    var reflectionLength = 0.50
    var waterDistortion = 0.35
    val customThemes = LinkedHashMap<String, List<Int>>()

    fun init(ctx: Context) {
        sp = ctx.getSharedPreferences("artcava", Context.MODE_PRIVATE)
        colorMode = sp.getString("color_mode", colorMode) ?: colorMode
        visualization = sp.getString("visualization", visualization) ?: visualization
        if (visualization != "Bars" && visualization != "Mirror") visualization = "Bars"
        flyingLyrics = sp.getBoolean("flying_lyrics", flyingLyrics)
        barWidth = sp.getInt("bar_width", barWidth).coerceIn(1, 4)
        gap = sp.getInt("gap", gap).coerceIn(0, 4)
        sensitivity = sp.getFloat("sensitivity", sensitivity.toFloat()).toDouble().coerceIn(0.5, 2.5)
        releaseTime = sp.getFloat("release_time", releaseTime.toFloat()).toDouble().coerceIn(0.06, 0.5)
        beatFlash = sp.getFloat("beat_flash", beatFlash.toFloat()).toDouble().coerceIn(0.0, 1.0)
        lyrics = sp.getBoolean("lyrics", lyrics)
        lyricsOffset = sp.getFloat("lyrics_offset", lyricsOffset.toFloat()).toDouble().coerceIn(-5.0, 5.0)
        lyricAnimation = sp.getString("lyric_animation", lyricAnimation) ?: lyricAnimation
        if (lyricAnimation !in LYRIC_ANIMATIONS) lyricAnimation = "Lively"
        lyricFont = sp.getString("lyric_font", lyricFont) ?: lyricFont
        if (lyricFont !in LYRIC_FONTS) lyricFont = "Normal"
        showTitle = sp.getBoolean("show_title", showTitle)
        reflection = sp.getBoolean("reflection", reflection)
        reflectionStrength = sp.getFloat("reflection_strength", reflectionStrength.toFloat()).toDouble().coerceIn(0.10, 1.0)
        reflectionLength = sp.getFloat("reflection_length", reflectionLength.toFloat()).toDouble().coerceIn(0.20, 1.0)
        waterDistortion = sp.getFloat("water_distortion", waterDistortion.toFloat()).toDouble().coerceIn(0.0, 1.0)

        customThemes.clear()
        try {
            val o = JSONObject(sp.getString("custom_themes", "{}") ?: "{}")
            for (k in o.keys()) {
                val arr = o.getJSONArray(k)
                val l = ArrayList<Int>()
                for (j in 0 until arr.length()) l.add(arr.getInt(j))
                if (l.size >= 2) customThemes[k] = l
            }
        } catch (e: Exception) {}
        if (colorMode !in COLOR_PRESETS && colorMode !in customThemes) colorMode = "Album art"
    }

    fun save() {
        val o = JSONObject()
        for ((k, v) in customThemes) o.put(k, JSONArray(v))
        sp.edit()
            .putString("color_mode", colorMode)
            .putString("visualization", visualization)
            .putBoolean("flying_lyrics", flyingLyrics)
            .putInt("bar_width", barWidth)
            .putInt("gap", gap)
            .putFloat("sensitivity", sensitivity.toFloat())
            .putFloat("release_time", releaseTime.toFloat())
            .putFloat("beat_flash", beatFlash.toFloat())
            .putBoolean("lyrics", lyrics)
            .putFloat("lyrics_offset", lyricsOffset.toFloat())
            .putString("lyric_animation", lyricAnimation)
            .putString("lyric_font", lyricFont)
            .putBoolean("show_title", showTitle)
            .putBoolean("reflection", reflection)
            .putFloat("reflection_strength", reflectionStrength.toFloat())
            .putFloat("reflection_length", reflectionLength.toFloat())
            .putFloat("water_distortion", waterDistortion.toFloat())
            .putString("custom_themes", o.toString())
            .apply()
    }
}
