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
        line.split(' ').forEach { w ->
            if (cur.isNotEmpty() && cur.length + 1 + w.length > maxChars) { out.add(cur); cur = hang + w }
            else cur = if (cur.isEmpty()) w else "$cur $w"
        }
        if (cur.isNotEmpty()) out.add(cur)
        return out
    }

    /** How many characters of [textHeightMm] text fit in [roomMm], on the same advance the notes are wrapped to. */
    fun charsFor(roomMm: Double, textHeightMm: Double): Int =
        (roomMm / (textHeightMm * ADVANCE_PER_HEIGHT)).toInt().coerceAtLeast(8)

    /**
     * How wide [text] sets at [textHeightMm], mm, on the same advance the notes are wrapped to. A caller that has to
     * centre a label on a point, or decide whether a label fits a gap, measures with this rather than its own guess.
     */
    fun widthMm(text: String, textHeightMm: Double): Double = text.length * textHeightMm * ADVANCE_PER_HEIGHT
}
