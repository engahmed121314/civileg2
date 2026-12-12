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
     * clause number that follows stay together, as does any clause number with the word before it.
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

    private fun continuesCitation(previousWord: String, nextWord: String): Boolean = when {
        previousWord in CODE_FAMILIES -> true
        previousWord.equals("TABLE", ignoreCase = true) -> true
        nextWord.equals("TABLE", ignoreCase = true) -> true
        CLAUSE.matches(nextWord) -> true
        else -> false
    }

    /** How many characters of [textHeightMm] text fit in [roomMm], on the same advance the notes are wrapped to. */
    fun charsFor(roomMm: Double, textHeightMm: Double): Int =
        (roomMm / (textHeightMm * ADVANCE_PER_HEIGHT)).toInt().coerceAtLeast(8)
}
