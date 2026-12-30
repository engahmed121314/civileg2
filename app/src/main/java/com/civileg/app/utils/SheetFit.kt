package com.civileg.app.utils

/**
 * The extent and the plot scale the last sheet fitted at, for the artifact.
 *
 * notes() already computes both - `lastSheetExtent` and `fit.denominator` - and nothing printed them, so every argument
 * about why a sheet landed on one scale rather than another was made from a bound derived from the scale ladder instead
 * of from the sheet's own numbers. This holds the pair and formats it; it computes nothing and moves nothing.
 */
object SheetFit {

    @Volatile
    private var extent: DoubleArray? = null

    @Volatile
    private var denominator: Int = 0

    fun recordFit(e: DoubleArray, d: Int) {
        extent = e.copyOf()
        denominator = d
    }

    /** left right top height in model millimetres, or "none" before any sheet has fitted. */
    fun extentText(): String {
        val e = extent ?: return "none"
        val base = String.format(java.util.Locale.US, "%.0f %.0f %.0f %.0f", e[0], e[1], e[2], e[3])
        // The four numbers stay first and unchanged, so every reader of this line keeps reading it; the split follows
        // after a bar and adds no field to them.
        val split = partsText()
        return if (split == "none") base else base + " | " + split
    }

    /** The paper denominator the sheet fitted at, or "none". */
    fun denominatorText(): String = if (denominator <= 0) "none" else denominator.toString()

    @Volatile
    private var parts: DoubleArray? = null

    /**
     * The band split into the parts whose sum is the extent's height.
     *
     * The extent says how tall the sheet came out and nothing about why: a sheet that misses a scale by 7,369 mm gives
     * no way to tell whether the drawing, the notes or the title block is the term to move. These are the numbers the
     * band already computes, in the order they stack, so the question is answered by arithmetic.
     */
    fun recordParts(p: DoubleArray) {
        parts = p.copyOf()
    }

    /** top, contentBottom, notesTop, blockTop, blockBottom, blockHeight in model millimetres, or "none". */
    fun partsText(): String {
        val p = parts ?: return "none"
        return String.format(java.util.Locale.US, "top=%.0f contentBottom=%.0f notesTop=%.0f blockTop=%.0f blockBottom=%.0f blockH=%.0f", p[0], p[1], p[2], p[3], p[4], p[5])
    }
}
