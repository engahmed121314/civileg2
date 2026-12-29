package com.civileg.app.utils

/**
 * The fundamental period the seismic page may print, and what it says when the engine did not form one.
 *
 * The page used to substitute a period: `baseShearResult.fundamentalPeriod.takeIf { it > 0.0 && it.isFinite() } ?: 0.01`,
 * and that 0.01 reached the spectral acceleration at T1, the page's own two result rows, and the sheet's header
 * ("T1 = 0.010 s") and its design point. Nothing computed it, and every one of those surfaces printed it as the
 * engine's number.
 *
 * The substitution is gone. A period the engine did not form is null here; the page prints [NOT_FORMED] where T1 and
 * Sa(T1) would be, and the sheet refuses through [SeismicSheetPiece.PERIOD] instead of drawing a design point at a
 * period nobody entered. A zero in [SeismicSheetData] means the same thing and is refused for the same reason.
 */
object SeismicFundamentalPeriod {

    /** The period the page may use, or null when the engine did not form one. */
    fun formed(raw: Double): Double? = raw.takeIf { it > 0.0 && it.isFinite() }

    /** What the page prints where T1 and Sa(T1) would be. */
    const val NOT_FORMED = "Not formed by the engine: no T1, no Sa(T1) and no sheet are issued"

    /** The T1 row: the engine's own number at the page's precision, or the sentence that says there is none. */
    fun periodLine(period: Double?): String =
        period?.let { "%.3f".format(java.util.Locale.US, it) + " sec" } ?: NOT_FORMED

    /** The Sa(T1) row, on the same rule and at the page's own precision. */
    fun accelLine(accel: Double?): String =
        accel?.let { "%.4f".format(java.util.Locale.US, it) + " g" } ?: NOT_FORMED
}
