package com.artcava.android

import android.app.Activity
import android.app.AlertDialog
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.util.Locale
import kotlin.math.roundToInt

/** Replaces the btop-style settings_menu(). Changes apply immediately and are saved. */
object SettingsDialog {
    private var open: AlertDialog? = null

    fun show(a: Activity) {
        open?.dismiss()
        val pad = (16 * a.resources.displayMetrics.density).toInt()
        val root = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setPadding(pad, pad, pad, pad) }

        section(a, root, "LOOK")
        val themes = COLOR_PRESETS.keys.toList() + Prefs.customThemes.keys
        choice(a, root, "Color theme", themes, Prefs.colorMode) { Prefs.colorMode = it }
        val themeRow = LinearLayout(a).apply { orientation = LinearLayout.HORIZONTAL }
        themeRow.addView(Button(a).apply {
            text = "Save colors…"
            setOnClickListener { askThemeName(a) }
        })
        themeRow.addView(Button(a).apply {
            text = "Delete theme"
            isEnabled = Prefs.colorMode in Prefs.customThemes
            setOnClickListener { confirmDelete(a) }
        })
        root.addView(themeRow)
        choice(a, root, "Visualization", listOf("Bars", "Mirror"), Prefs.visualization) { Prefs.visualization = it }
        toggle(a, root, "Flying lyrics (replaces bars and lower lyrics)", Prefs.flyingLyrics) { Prefs.flyingLyrics = it }
        seek(a, root, "Bar width", 3, Prefs.barWidth - 1, { "${it + 1}" }) { Prefs.barWidth = it + 1 }
        seek(a, root, "Bar spacing", 4, Prefs.gap, { "$it" }) { Prefs.gap = it }
        seek(a, root, "Sensitivity", 20, ((Prefs.sensitivity - 0.5) / 0.1).roundToInt(),
            { f1(0.5 + it * 0.1) + "x" }) { Prefs.sensitivity = 0.5 + it * 0.1 }
        seek(a, root, "Bar smoothing", 22, ((Prefs.releaseTime - 0.06) / 0.02).roundToInt(),
            { f2(0.06 + it * 0.02) + "s" }) { Prefs.releaseTime = 0.06 + it * 0.02 }
        seek(a, root, "Beat flash", 20, (Prefs.beatFlash / 0.05).roundToInt(),
            { f2(it * 0.05) }) { Prefs.beatFlash = it * 0.05 }

        section(a, root, "LYRICS & TITLE")
        toggle(a, root, "Lyrics", Prefs.lyrics) { Prefs.lyrics = it }
        seek(a, root, "Lyrics timing", 40, ((Prefs.lyricsOffset + 5.0) / 0.25).roundToInt(),
            { String.format(Locale.US, "%+.2fs", -5.0 + it * 0.25) }) { Prefs.lyricsOffset = -5.0 + it * 0.25 }
        choice(a, root, "Lyric animation", LYRIC_ANIMATIONS, Prefs.lyricAnimation) { Prefs.lyricAnimation = it }
        choice(a, root, "Lyric font", LYRIC_FONTS, Prefs.lyricFont) { Prefs.lyricFont = it }
        toggle(a, root, "Song title, progress bar and buttons", Prefs.showTitle) { Prefs.showTitle = it }

        section(a, root, "WATER REFLECTION (Bars only)")
        toggle(a, root, "Reflection", Prefs.reflection) { Prefs.reflection = it }
        seek(a, root, "Reflection strength", 18, ((Prefs.reflectionStrength - 0.10) / 0.05).roundToInt(),
            { "${((0.10 + it * 0.05) * 100).roundToInt()}%" }) { Prefs.reflectionStrength = 0.10 + it * 0.05 }
        seek(a, root, "Reflection length", 16, ((Prefs.reflectionLength - 0.20) / 0.05).roundToInt(),
            { "${((0.20 + it * 0.05) * 100).roundToInt()}%" }) { Prefs.reflectionLength = 0.20 + it * 0.05 }
        seek(a, root, "Water distortion", 20, (Prefs.waterDistortion / 0.05).roundToInt(),
            { "${(it * 5)}%" }) { Prefs.waterDistortion = it * 0.05 }

        open = AlertDialog.Builder(a)
            .setTitle("Artcava settings")
            .setView(ScrollView(a).apply { addView(root) })
            .setPositiveButton("Done", null)
            .show()
    }

    private fun f1(x: Double) = String.format(Locale.US, "%.1f", x)
    private fun f2(x: Double) = String.format(Locale.US, "%.2f", x)

    private fun section(a: Activity, root: LinearLayout, title: String) {
        root.addView(TextView(a).apply {
            text = title
            textSize = 13f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(0, 40, 0, 0)
        })
    }

    private fun choice(a: Activity, root: LinearLayout, title: String, options: List<String>, current: String, onPick: (String) -> Unit) {
        root.addView(TextView(a).apply { text = title; setPadding(0, 20, 0, 0) })
        root.addView(Spinner(a).apply {
            adapter = ArrayAdapter(a, android.R.layout.simple_spinner_dropdown_item, options)
            setSelection(options.indexOf(current).coerceAtLeast(0))
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                    onPick(options[pos]); Prefs.save()
                }
                override fun onNothingSelected(p: AdapterView<*>?) {}
            }
        })
    }

    private fun toggle(a: Activity, root: LinearLayout, title: String, value: Boolean, onChange: (Boolean) -> Unit) {
        root.addView(Switch(a).apply {
            text = title
            isChecked = value
            setPadding(0, 20, 0, 0)
            setOnCheckedChangeListener { _, on -> onChange(on); Prefs.save() }
        })
    }

    private fun seek(a: Activity, root: LinearLayout, title: String, max: Int, start: Int,
                     fmt: (Int) -> String, onChange: (Int) -> Unit) {
        val label = TextView(a).apply { text = "$title: ${fmt(start)}"; setPadding(0, 24, 0, 0) }
        val sb = SeekBar(a).apply { this.max = max; progress = start.coerceIn(0, max) }
        sb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                label.text = "$title: ${fmt(p)}"
                onChange(p)
                Prefs.save()
            }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        root.addView(label)
        root.addView(sb)
    }

    private fun askThemeName(a: Activity) {
        val input = EditText(a).apply { hint = "Theme name" }
        AlertDialog.Builder(a)
            .setTitle("Save the current colors as a theme")
            .setView(input)
            .setPositiveButton("Save") { _, _ ->
                val name = input.text.toString().trim().take(40)
                if (name.isEmpty() || COLOR_PRESETS.keys.any { it.equals(name, ignoreCase = true) }) {
                    Toast.makeText(a, "Choose a different name (built-in names are taken).", Toast.LENGTH_SHORT).show()
                } else {
                    val existing = Prefs.customThemes.keys.firstOrNull { it.equals(name, ignoreCase = true) }
                    val palette = activePalette(ArtState.palette).toList()
                    if (existing != null) Prefs.customThemes.remove(existing)
                    Prefs.customThemes[name] = palette
                    Prefs.colorMode = name
                    Prefs.save()
                    show(a)
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun confirmDelete(a: Activity) {
        val name = Prefs.colorMode
        AlertDialog.Builder(a)
            .setTitle("Delete \"$name\"?")
            .setPositiveButton("Delete") { _, _ ->
                Prefs.customThemes.remove(name)
                Prefs.colorMode = "Album art"
                Prefs.save()
                show(a)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }
}
