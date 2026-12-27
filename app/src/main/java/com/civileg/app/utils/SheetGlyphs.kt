// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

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

    /**
     * [text] is what the font can print. [replaced] are the bytes that had no printable form and were printed as
     * [REPLACEMENT]: a stray control character, which is a byte that reached a string by accident and is reported so
     * the caller can say so. [refused] are visible characters with no honest form: they are NOT printed, and [text]
     * carries nothing in their place - a caller that sees a refusal prints [WITHHELD] instead of the string. A
     * printable character a label needs is not a marker in the middle of an arithmetic line; it is a label that has
     * to be rewritten, and refusing is what says so.
     */
    data class Converted(val text: String, val replaced: List<Char>, val refused: List<Char> = emptyList()) {
        /** False when something in the string had no honest form: the caller must not print [text] as it stands. */
        val printable: Boolean get() = refused.isEmpty()
    }

    /**
     * What a caller prints in place of a string that carries a refused character.
     *
     * Not a marker and not a blank: the sheet says a value exists and could not be printed, which is a fact a reader
     * can act on, where "?" inside "4.23 ? 0.75" is a fact they will read as a number.
     */
    const val WITHHELD = "not printed: this line carries a character the sheet cannot draw"

    /** The sentence for a refusal, naming the characters so the label that needs rewriting can be found. */
    fun withheld(refused: List<Char>): String =
        if (refused.isEmpty()) "" else WITHHELD + " (" + refused.joinToString(", ") { "U+%04X".format(it.code) } + ")"

    /** The text as the font can print it, plus the characters that had no printable form. */
    fun toWinAnsi(text: String): Converted {
        if (text.isEmpty()) return Converted(text, emptyList())
        val out = StringBuilder(text.length)
        val replaced = ArrayList<Char>(0)
        val refused = ArrayList<Char>(0)
        for (ch in text) {
            // A mapping is a STRING, not a Char, because two of the characters the engines write have no
            // single-character WinAnsi form: the minus sign and the arrow that means "use this". A one-for-one map
            // could only drop them, and the replacement marker that stood in their place is unreadable.
            val mapped: String? = when {
                // Every diameter glyph the engines write: Greek capital and small phi, the mathematical diameter
                // sign, and Latin O with and without stroke. WinAnsi has only the last-named, so they all become it.
                ch == '\u03A6' || ch == '\u03C6' || ch == '\u2300' || ch == '\u00D8' || ch == '\u00F8' -> DIAMETER.toString()
                ch in '\u0660'..'\u0669' -> ('0'.code + (ch.code - 0x0660)).toChar().toString()
                ch in '\u06F0'..'\u06F9' -> ('0'.code + (ch.code - 0x06F0)).toChar().toString()
                ch == '\u066B' -> "."
                ch == '\u066C' -> ","
                // The separator the report subtitles use. WinAnsi has no bullet, so it prints as the middle dot
                // rather than becoming a '?' - which is what every subtitle header printed until this line existed.
                ch == '\u2022' -> "\u00B7"
                // The arrow means "this gives that", and "->" reads the same, so it has an honest form.
                ch == '\u2192' -> "->"
                // The minus sign becomes the ASCII hyphen, and this line is mapped rather than refused on purpose:
                // a reader sees the same minus, every font carries it, and "-0.5" is the number the row computed.
                // Refusing it printed a withheld sentence in place of a comparison on every sheet that carries one,
                // which is a worse artifact than a hyphen where a minus was meant. Do not delete this again.
                ch == '\u2212' -> "-"
                // The comparison signs, the multiplication and division signs, the superscripts and the dashes have
                // forms that read the same as the glyph they replace.
                ch == '\u2264' -> "<="
                ch == '\u2265' -> ">="
                ch == '\u2248' || ch == '\u2245' -> "~="
                ch == '\u00D7' -> "x"
                ch == '\u00F7' -> "/"
                ch == '\u00B2' -> "^2"
                ch == '\u00B3' -> "^3"
                ch == '\u00B5' -> "u"
                ch == '\u221A' -> "sqrt"
                ch == '\u0394' -> "delta"
                // Lambda is the slenderness ratio on the column sheet, and WinAnsi has no Greek. The engines already
                // spell its neighbours ("alpha1", "alpha2") in the same sentence, so the word is the sheet's own
                // convention. Without it the whole line was refused and the paper lost a design statement.
                ch == '\u03BB' -> "lambda"
                ch == '\u03A3' -> "sum"
                ch == '\u2013' || ch == '\u2014' -> "-"
                ch == '\u2018' || ch == '\u2019' -> "'"
                ch == '\u201C' || ch == '\u201D' -> "\""
                ch == '\u2032' -> "'"
                ch == '\u2033' -> "\""
                ch == '\n' || ch == '\t' -> ch.toString()
                ch.code in 0x20..0x7E -> ch.toString()
                ch.code in 0xA0..0xFF -> ch.toString()
                // A control byte is not text: it is a byte that reached a string by accident. It keeps the visible
                // marker and is reported, so the caller can say a byte got in.
                ch.code < 0x20 || ch.code == 0x7F -> {
                    out.append(REPLACEMENT)
                    replaced.add(ch)
                    null
                }
                // Everything else is a visible character with no honest form. It is refused rather than printed as a
                // marker: a label that needs it has to be rewritten, and a marker would hide which label that is.
                else -> {
                    refused.add(ch)
                    ""
                }
            }
            if (mapped != null) out.append(mapped)
        }
        return Converted(out.toString(), replaced, refused)
    }


    // ==================== The embedded sheet font ====================

    /** True when the text carries Arabic script. A sheet is English-only, so the caller prints its English side. */
    fun carriesArabic(text: String): Boolean = ARABIC.containsMatchIn(text)

    /**
     * The English side of a bilingual string, or null when the string has none.
     *
     * The engines compose a few sentences as an English line and its Arabic twin around " / ", and the twin reached
     * the sheet because nothing at the boundary knew the sheet is English. A sentence that carries Arabic on one
     * side of that separator and none on the other has its English side right there; a string that is Arabic only
     * has no English side, and the caller prints the row that says so instead of prose a checker cannot read.
     */
    fun englishOnly(text: String): String? {
        if (!carriesArabic(text)) return text
        val cut = text.indexOf(" / ")
        if (cut <= 0) return null
        val head = text.substring(0, cut)
        return if (carriesArabic(head)) null else head.trim().ifBlank { null }
    }

    /**
     * The map for the embedded sheet font: only what the font does not carry is touched.
     *
     * IBM Plex Sans carries Latin, the Greek letters the calculations use, the comparison signs, the multiplication
     * sign, the middle dot and the degree and plus-minus signs, so none of those is rewritten here. It has no
     * mathematical diameter sign (U+2300) and no Greek phi in the two forms the engines write, so those become the
     * Latin O-slash it does carry. Arabic-Indic digits become ASCII digits: a number is a number on an English sheet.
     * A control character has no glyph in any font and is reported, never printed: it is a byte that reached a
     * string by accident, and the caller can say so.
     */
    fun forSheet(text: String): Converted {
        if (text.isEmpty()) return Converted(text, emptyList())
        val out = StringBuilder(text.length)
        val replaced = ArrayList<Char>(0)
        for (ch in text) {
            when {
                ch == '\u03A6' || ch == '\u03C6' || ch == '\u2300' || ch == '\u00D8' || ch == '\u00F8' -> out.append(DIAMETER)
                ch in '\u0660'..'\u0669' -> out.append(('0'.code + (ch.code - 0x0660)).toChar())
                ch in '\u06F0'..'\u06F9' -> out.append(('0'.code + (ch.code - 0x06F0)).toChar())
                ch == '\u066B' -> out.append('.')
                ch == '\u066C' -> out.append(',')
                ch.code < 0x20 && ch != '\n' && ch != '\t' -> { out.append(REPLACEMENT); replaced.add(ch) }
                else -> out.append(ch)
            }
        }
        return Converted(out.toString(), replaced)
    }

    private val ARABIC = Regex("[\u0600-\u06FF\u0750-\u077F\u08A0-\u08FF\uFB50-\uFDFF\uFE70-\uFEFF]")

    /**
     * The text alone, for a caller that has nowhere to record what it lost.
     *
     * A string with a refused character prints [WITHHELD] rather than a marker: the caller that cannot record the
     * refusal still must not print a line that reads as arithmetic it is not.
     */
    fun printable(text: String): String {
        val converted = toWinAnsi(text)
        return if (converted.printable) converted.text else withheld(converted.refused)
    }
}
