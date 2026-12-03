package com.artcava.android

import android.content.Context
import android.content.SharedPreferences

/** Port of SETTINGS / load_settings / save_settings (SharedPreferences instead of settings.json). */
object Prefs {
    private lateinit var sp: SharedPreferences

    var colorMode = "Album art"
    var barWidth = 2
    var gap = 1
    var sensitivity = 1.0
    var releaseTime = 0.19
    var beatFlash = 0.32

    fun init(ctx: Context) {
        sp = ctx.getSharedPreferences("artcava", Context.MODE_PRIVATE)
        colorMode = sp.getString("color_mode", colorMode) ?: colorMode
        if (colorMode !in COLOR_PRESETS) colorMode = "Album art"
        barWidth = sp.getInt("bar_width", barWidth).coerceIn(1, 4)
        gap = sp.getInt("gap", gap).coerceIn(0, 4)
        sensitivity = sp.getFloat("sensitivity", sensitivity.toFloat()).toDouble().coerceIn(0.5, 2.5)
        releaseTime = sp.getFloat("release_time", releaseTime.toFloat()).toDouble().coerceIn(0.06, 0.5)
        beatFlash = sp.getFloat("beat_flash", beatFlash.toFloat()).toDouble().coerceIn(0.0, 1.0)
    }

    fun save() {
        sp.edit()
            .putString("color_mode", colorMode)
            .putInt("bar_width", barWidth)
            .putInt("gap", gap)
            .putFloat("sensitivity", sensitivity.toFloat())
            .putFloat("release_time", releaseTime.toFloat())
            .putFloat("beat_flash", beatFlash.toFloat())
            .apply()
    }
}
