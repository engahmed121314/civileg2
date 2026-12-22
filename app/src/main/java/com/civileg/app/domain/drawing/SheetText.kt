package com.civileg.app.domain.drawing

/**
 * Text that has to fit a fixed width on a sheet: one wrap rule for every note block, so the sheet notes, the PDF and an
 * element drawing cannot wrap the same sentence differently. The notes block in ElementDxfDrawings and the inclined
 * column elevation both call this.
 */
object SheetText {

    /** The character advance the sheet notes have always been wrapped to, as a fraction of the text height. */
    private const val ADVANCE_PER_HEIGHT = 0.62

    /**
     * Wrap one note line to [maxChars]. A bulleted line ("- ") hangs its continuation lines under the bullet text, so a
     * continuation reads as the tail of the warning above and not as a new note.
     */
    fun wrapNote(line: String, maxChars: Int): List<String> {
        val out = mutableListOf<String>()
        val hang = if (line.startsWith("- ")) "    " else ""
        var cur = ""
        // The line is wrapped in atoms, not words: a code citation is one atom, so a wrap cannot leave half of
        // "ACI 318-14 TABLE 20.6.1.3.1" at the end of one line and half at the start of the next. An atom longer than
        // [maxChars] still takes a line of its own rather than being broken.
        atoms(line).forEach { atom ->
            if (cur.isNotEmpty() && cur.length + 1 + atom.length > maxChars) { out.add(cur); cur = hang + atom }
            else cur = if (cur.isEmpty()) atom else "$cur $atom"
        }
        if (cur.isNotEmpty()) out.add(cur)
        return out
    }

    /**
     * The words of [line] grouped so a citation cannot be split: a code family, its edition, the word TABLE and the
     * clause number that follows stay together, as does any clause number with the word before it. A negation and the
     * word it negates stay together too: "NOT ISSUED" is one statement, and a wrap that leaves "ISSUED" alone on a
     * line prints a document status the sheet never wrote.
     */
    internal fun atoms(line: String): List<String> {
        val out = mutableListOf<String>()
        for (word in line.split(' ')) {
            if (out.isEmpty()) {
                out.add(word)
                continue
            }
            val previous = out.last()
            val lastWord = previous.substringAfterLast(' ')
            if (continuesCitation(lastWord, word)) out[out.lastIndex] = "$previous $word" else out.add(word)
        }
        return out
    }

    private val CODE_FAMILIES = setOf("ACI", "SBC", "ECP", "BS", "EN", "ISO", "ASTM", "AISC", "CSA")
    private val CLAUSE = Regex("^[0-9]+([.-][0-9]+)+[.,:]?$")

    /** The words a negation carries: "NOT ISSUED", "NOT CHECKED", "NOT FOR FABRICATION". */
    private val NEGATED_WORDS = setOf("ISSUED", "CHECKED", "VERIFIED", "ASSESSED", "DESIGNED", "CONFIRMED", "PRICED", "FOR")

    /** The tail of the one phrase a sheet prints about fabrication, kept whole once "FOR" is joined to it. */
    private val AFTER_FOR = setOf("FABRICATION")

    private fun continuesCitation(previousWord: String, nextWord: String): Boolean = when {
        previousWord in CODE_FAMILIES -> true
        previousWord.equals("TABLE", ignoreCase = true) -> true
        nextWord.equals("TABLE", ignoreCase = true) -> true
        CLAUSE.matches(nextWord) -> true
        previousWord.equals("NOT", ignoreCase = true) && nextWord.uppercase() in NEGATED_WORDS -> true
        previousWord.equals("FOR", ignoreCase = true) && nextWord.uppercase() in AFTER_FOR -> true
        else -> false
    }

    /**
     * The advance of each character of the sheet's working font, per 1000 em.
     *
     * The exporter writes every entity against [com.civileg.app.utils.OfficeTextStyles.WORKING], arial_5.ttf, and
     * Arial is proportional: a title of wide capitals is not the width of the same number of narrow ones. The
     * character-count estimates used for annotations (0.62, 0.73) are averages over mixed text and under-measure a
     * string like "COLUMN RECTANGULAR" by enough to run it into the next cell. These are the font's own advances.
     */
    private val ARIAL_ADVANCE_PER_EM: Map<Char, Int> = buildMap {
        fun adv(chars: String, advance: Int) = chars.forEach { put(it, advance) }
        adv(" ", 278); adv("!", 278); adv("\"", 355); adv("#", 556); adv("$", 556); adv("%", 889)
        adv("&", 667); adv("'", 191); adv("(", 333); adv(")", 333); adv("*", 389); adv("+", 584)
        adv(",", 278); adv("-", 333); adv(".", 278); adv("/", 278)
        adv("0123456789", 556); adv(":", 278); adv(";", 278); adv("<", 584); adv("=", 584); adv(">", 584)
        adv("?", 556); adv("@", 1015)
        adv("A", 667); adv("B", 667); adv("C", 722); adv("D", 722); adv("E", 667); adv("F", 611)
        adv("G", 778); adv("H", 722); adv("I", 278); adv("J", 500); adv("K", 667); adv("L", 556)
        adv("M", 833); adv("N", 722); adv("O", 778); adv("P", 667); adv("Q", 778); adv("R", 722)
        adv("S", 667); adv("T", 611); adv("U", 722); adv("V", 667); adv("W", 944); adv("X", 667)
        adv("Y", 667); adv("Z", 611)
        adv("[", 278); adv("\\", 278); adv("]", 278); adv("^", 469); adv("_", 556); adv("`", 333)
        adv("a", 556); adv("b", 556); adv("c", 500); adv("d", 556); adv("e", 556); adv("f", 278)
        adv("g", 556); adv("h", 556); adv("i", 222); adv("j", 222); adv("k", 500); adv("l", 222)
        adv("m", 833); adv("n", 556); adv("o", 556); adv("p", 556); adv("q", 556); adv("r", 333)
        adv("s", 500); adv("t", 278); adv("u", 556); adv("v", 500); adv("w", 722); adv("x", 500)
        adv("y", 500); adv("z", 500)
        adv("{", 334); adv("|", 260); adv("}", 334); adv("~", 584)
        adv("\u00B0", 400); adv("\u00D8", 778); adv("\u00D7", 584); adv("\u2013", 556); adv("\u2014", 1000)
    }

    /** Arial's cap height as a fraction of the em: a DXF text height is the cap height, not the em. */
    private const val ARIAL_CAP_HEIGHT = 0.718

    /** The advance an unknown character is given: the font's digit advance, which is its commonest width. */
    private const val ARIAL_DEFAULT_ADVANCE = 556

    /**
     * The width of [text] set at [textHeightMm] in the sheet's working font, in the same millimetres as the height.
     * This is the measurement a fixed cell needs: a title that overflows a cell is a title set wider than the cell,
     * and no character count says that.
     */
    fun widthMm(text: String, textHeightMm: Double): Double {
        if (text.isEmpty()) return 0.0
        val advancePerEm = text.sumOf { (ARIAL_ADVANCE_PER_EM[it] ?: ARIAL_DEFAULT_ADVANCE).toDouble() }
        return advancePerEm / 1000.0 / ARIAL_CAP_HEIGHT * textHeightMm
    }

    /** How many characters of [textHeightMm] text fit in [roomMm], on the same advance the notes are wrapped to. */
    fun charsFor(roomMm: Double, textHeightMm: Double): Int =
        (roomMm / (textHeightMm * ADVANCE_PER_HEIGHT)).toInt().coerceAtLeast(8)
}
