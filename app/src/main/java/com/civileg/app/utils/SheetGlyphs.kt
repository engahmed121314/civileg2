package com.civileg.app.utils

/**
 * The one place a sheet's text is made safe for the font that will print it.
 *
 * The PDF writers use Standard-14 Helvetica, whose encoding is WinAnsi: Latin-1 and not much else. iText drops a
 * character it cannot encode without a word, and a Canvas drops a glyph its Typeface lacks the same way, so a sheet
 * can lose a diameter sign or a clause's item letter and still look like a sheet. Both failures this class exists for
 * were silent: "32\u230014 @ 250" printed as "3214 @ 250", and "6-5-3-6 (\u0623)" printed as "6-5-3-6 ()".
 *
 * So: map what has a WinAnsi form, replace what has not with a visible marker, and return what was replaced so the
 * caller can record it. A replacement nobody can see is the defect. A replacement the artifact asserts at zero is a
 * check.
 */
object SheetGlyphs {

    /** What a character with no printable form becomes. Visible on purpose: it must never be read as content. */
    const val REPLACEMENT = '?'

    /** The form WinAnsi carries, and the only diameter glyph a standard PDF font can print. */
    private const val DIAMETER = '\u00D8'

    data class Converted(val text: String, val replaced: List<Char>)

    /** The text as the font can print it, plus the characters that had no printable form. */
    fun toWinAnsi(text: String): Converted {
        if (text.isEmpty()) return Converted(text, emptyList())
        val out = StringBuilder(text.length)
        val replaced = ArrayList<Char>(0)
        for (ch in text) {
            val mapped: Char? = when {
                // Every diameter glyph the engines write: Greek capital and small phi, the mathematical diameter
                // sign, and Latin O with and without stroke. WinAnsi has only the last-named, so they all become it.
                ch == '\u03A6' || ch == '\u03C6' || ch == '\u2300' || ch == '\u00D8' || ch == '\u00F8' -> DIAMETER
                ch in '\u0660'..'\u0669' -> ('0'.code + (ch.code - 0x0660)).toChar()
                ch in '\u06F0'..'\u06F9' -> ('0'.code + (ch.code - 0x06F0)).toChar()
                ch == '\u066B' -> '.'
                ch == '\u066C' -> ','
                // The separator the report subtitles use. WinAnsi has no bullet, so it prints as the middle dot
                // rather than becoming a '?' - which is what every subtitle header printed until this line existed.
                ch == '\u2022' -> '\u00B7'
                ch == '\n' || ch == '\t' -> ch
                ch.code in 0x20..0x7E -> ch
                ch.code in 0xA0..0xFF -> ch
                else -> null
            }
            if (mapped != null) out.append(mapped) else {
                out.append(REPLACEMENT)
                replaced.add(ch)
            }
        }
        return Converted(out.toString(), replaced)
    }

    /** The text alone, for a caller that has nowhere to record what it lost. */
    fun printable(text: String): String = toWinAnsi(text).text
}
