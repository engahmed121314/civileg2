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
        return String.format(java.util.Locale.US, "%.0f %.0f %.0f %.0f", e[0], e[1], e[2], e[3])
    }

    /** The paper denominator the sheet fitted at, or "none". */
    fun denominatorText(): String = if (denominator <= 0) "none" else denominator.toString()
}
