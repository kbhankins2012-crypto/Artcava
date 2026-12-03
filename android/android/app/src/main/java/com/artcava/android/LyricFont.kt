package com.artcava.android

val LYRIC_ANIMATIONS = listOf("Off", "Fade", "Slide", "Karaoke", "Lively")
val LYRIC_FONTS = listOf(
    "Normal", "Bold", "Italic", "Script", "Gothic", "Double-struck",
    "Monospace", "Sans bold", "Small caps", "Wide"
)

/** Port of apply_font(): restyles text with Unicode alphabets. Normal/Bold/Italic are handled by the typeface. */
object LyricFont {
    private const val SMALL_CAPS = "ᴀʙᴄᴅᴇꜰɢʜɪᴊᴋʟᴍɴᴏᴘǫʀꜱᴛᴜᴠᴡxʏᴢ"
    private val DOUBLE_STRUCK_HOLES = mapOf(
        'C'.code to 0x2102, 'H'.code to 0x210D, 'N'.code to 0x2115, 'P'.code to 0x2119,
        'Q'.code to 0x211A, 'R'.code to 0x211D, 'Z'.code to 0x2124
    )

    fun style(text: String, font: String): String {
        if (font == "Normal" || font == "Bold" || font == "Italic") return text
        val sb = StringBuilder()
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            i += Character.charCount(cp)
            sb.appendCodePoint(map(cp, font))
        }
        return sb.toString()
    }

    private fun map(cp: Int, font: String): Int {
        val upper = cp in 65..90
        val lower = cp in 97..122
        val digit = cp in 48..57
        fun letters(upperBase: Int, lowerBase: Int) =
            if (upper) upperBase + (cp - 65) else if (lower) lowerBase + (cp - 97) else cp
        return when (font) {
            "Script" -> letters(0x1D4D0, 0x1D4EA)
            "Gothic" -> letters(0x1D56C, 0x1D586)
            "Double-struck" -> when {
                upper -> DOUBLE_STRUCK_HOLES[cp] ?: (0x1D538 + cp - 65)
                lower -> 0x1D552 + cp - 97
                digit -> 0x1D7D8 + cp - 48
                else -> cp
            }
            "Monospace" -> if (digit) 0x1D7F6 + cp - 48 else letters(0x1D670, 0x1D68A)
            "Sans bold" -> if (digit) 0x1D7EC + cp - 48 else letters(0x1D5D4, 0x1D5EE)
            "Small caps" -> if (lower) SMALL_CAPS[cp - 97].code else cp
            "Wide" -> if (cp == 0x20) 0x3000 else if (cp in 0x21..0x7E) cp + 0xFEE0 else cp
            else -> cp
        }
    }
}
