package com.civileg.app.domain.calculations.beam

/**
 * The two lines the beam sheet prints where it used to draw nothing at all.
 *
 * The sheet drew mark 5 only when the engine had placed bent bars and said nothing when it had not, so a sheet with no
 * mark 5 read as an omission rather than as a state. The engine states three - DESIGNED, NONE_POSSIBLE and
 * NOT_APPLICABLE - and the page's result card prints all three with the engine's own reason (BeamScreen's BentUpRows);
 * the sheet printed one. The top bars have the same shape: mark 2 was drawn only when the result held a top row, and a
 * beam with no top steel printed nothing at all.
 *
 * Written once here so the sheet's notes and the report's notes cannot word one state two ways: the elevation prints
 * these under the drawing, and the report gets the same strings through
 * [com.civileg.app.utils.ElementDxfDrawings.beamSheetReportNotes]. English, because the sheet and the report are
 * English (ADR-005/009).
 *
 * A null return means the mark is drawn and owes no sentence: a line from here is only ever printed where the drawing
 * was silent.
 */
object BeamSheetAbsence {

    /**
     * [BeamBentUpBars.Status]'s own names, held as strings so this object loads on a JVM without the result type's
     * parcel machinery - the sentences are then asserted in a plain unit test. `BeamSheetAbsenceTest` reads the enum's
     * source and fails if one of these stops being an entry, so a rename cannot leave a state silently unmatched.
     */
    const val STATUS_DESIGNED = "DESIGNED"
    const val STATUS_NONE_POSSIBLE = "NONE_POSSIBLE"
    const val STATUS_NOT_APPLICABLE = "NOT_APPLICABLE"

    /**
     * Mark 5 when no bent bar is drawn, from the engine's state and its own reason.
     *
     * [statusName] is the status's name; the call sites pass `bentUp?.status?.name`, so the vocabulary stays the
     * engine's and nothing here maps one status onto another.
     */
    fun bentUpLine(statusName: String?, bars: Int, reason: String): String? = when (statusName) {
        STATUS_DESIGNED -> if (bars > 0) null else DESIGNED_WITHOUT_A_BAR + tail(reason)
        STATUS_NONE_POSSIBLE -> NONE_POSSIBLE + tail(reason)
        STATUS_NOT_APPLICABLE -> NOT_APPLICABLE + tail(reason)
        else -> NOT_COMPUTED
    }

    /** Mark 2 when the result holds no top bars. Null when the mark is drawn. */
    fun topBarsLine(topCount: Int, topDiaMm: Double): String? =
        if (topCount > 0 && topDiaMm > 0.0) null else NO_TOP_BARS

    const val NONE_POSSIBLE = "MARK 5 - BENT-UP: NONE POSSIBLE"
    const val NOT_APPLICABLE = "MARK 5 - BENT-UP: NOT APPLICABLE TO THIS SPAN"
    const val DESIGNED_WITHOUT_A_BAR = "MARK 5 - BENT-UP: DESIGNED WITH NO BAR PLACED"
    const val NOT_COMPUTED = "MARK 5 - BENT-UP: NOT COMPUTED FOR THIS DESIGN"
    const val NO_TOP_BARS = "2 TOP BARS: NONE IN THIS DESIGN"

    private fun tail(reason: String): String = if (reason.isBlank()) "" else " - " + reason.trim()
}
