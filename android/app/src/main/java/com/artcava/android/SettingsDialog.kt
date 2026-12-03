package com.artcava.android

import android.app.Activity
import android.app.AlertDialog
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import java.util.Locale
import kotlin.math.roundToInt

/** Replaces the btop-style settings_menu(). Changes apply immediately and are saved. */
object SettingsDialog {
    fun show(a: Activity) {
        val pad = (16 * a.resources.displayMetrics.density).toInt()
        val root = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setPadding(pad, pad, pad, pad) }

        val names = COLOR_PRESETS.keys.toList()
        root.addView(TextView(a).apply { text = "Color theme" })
        root.addView(Spinner(a).apply {
            adapter = ArrayAdapter(a, android.R.layout.simple_spinner_dropdown_item, names)
            setSelection(names.indexOf(Prefs.colorMode).coerceAtLeast(0))
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                    Prefs.colorMode = names[pos]; Prefs.save()
                }
                override fun onNothingSelected(p: AdapterView<*>?) {}
            }
        })

        seek(a, root, "Bar width", 3, Prefs.barWidth - 1, { "${it + 1}" }) { Prefs.barWidth = it + 1 }
        seek(a, root, "Bar spacing", 4, Prefs.gap, { "$it" }) { Prefs.gap = it }
        seek(a, root, "Sensitivity", 20, ((Prefs.sensitivity - 0.5) / 0.1).roundToInt(),
            { f1(0.5 + it * 0.1) + "x" }) { Prefs.sensitivity = 0.5 + it * 0.1 }
        seek(a, root, "Bar smoothing", 22, ((Prefs.releaseTime - 0.06) / 0.02).roundToInt(),
            { f2(0.06 + it * 0.02) + "s" }) { Prefs.releaseTime = 0.06 + it * 0.02 }
        seek(a, root, "Beat flash", 20, (Prefs.beatFlash / 0.05).roundToInt(),
            { f2(it * 0.05) }) { Prefs.beatFlash = it * 0.05 }

        AlertDialog.Builder(a)
            .setTitle("Artcava settings")
            .setView(ScrollView(a).apply { addView(root) })
            .setPositiveButton("Done", null)
            .show()
    }

    private fun f1(x: Double) = String.format(Locale.US, "%.1f", x)
    private fun f2(x: Double) = String.format(Locale.US, "%.2f", x)

    private fun seek(
        a: Activity, root: LinearLayout, title: String, max: Int, start: Int,
        fmt: (Int) -> String, onChange: (Int) -> Unit,
    ) {
        val label = TextView(a).apply { text = "$title: ${fmt(start)}"; setPadding(0, 24, 0, 0) }
        val sb = SeekBar(a).apply { this.max = max; progress = start }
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
}
