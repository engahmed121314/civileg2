package com.civileg.app.domain.calculations.base

/**
 * The steel row of a strap footing report, as text.
 *
 * A pure function on purpose: the rule that a blocked design never prints a number is executed by
 * StrapFootingReportLineTest rather than asserted in prose, and there is no branch here that turns "not issued" into a
 * zero. [issuedKg] is nullable, so a caller holding no issued weight has nothing to pass but null.
 *
 * The PDF report is English only (the reporter ignores its Arabic title), so the refusal it carries is the English
 * reason. The screen shows the same refusal in the reader's own language.
 */
object StrapFootingReportLine {

    /** A quantity with the sentence that says what it counts, or the refusal with the reason. Never a bare zero. */
    fun steelRowValue(issuedKg: Double?, basisNote: String, reasonEn: String): String =
        if (issuedKg != null) String.format(java.util.Locale.US, "%.1f", issuedKg) + " kg - " + basisNote
        else "not issued - " + reasonEn
}
