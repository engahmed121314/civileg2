// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.validation

/**
 * The code bounds the beam input page offers, exactly as the approved census of code bounds records them.
 *
 * One census row is one [CodeBound]: the range, the clause and the code it belongs to. Nothing here is inferred
 * from a comment, rounded to a convenient number, or copied from another page's guard. A bound the census does not
 * carry has no entry here, and that absence is the whole point: an input with no entry stays free on the page,
 * because a plausible-looking limit nobody can cite is the defect this change exists to end.
 *
 * Two of Ahmed's rules shape what a row may carry. No year goes in front of a clause and no reference page number
 * appears in the app, so a bound names the code and the clause and nothing else; the census document keeps the
 * printed page for whoever checks the reading. And nothing without a code basis is written at all, which is why
 * the ACI and Saudi fields on this page have no bound here rather than a number that looks like one.
 *
 * Source: the census delivered 7 December 2026 and acknowledged by Ahmed the same evening ("تمام"). When a bound
 * changes it changes in the census first and here second, so the page cannot drift from the document he approved.
 *
 * The Table 2-13 pair rule (which concrete grade may sit with which steel grade) is deliberately NOT here. The
 * census and the beam engine read that table's tiers differently - the census puts the lower bound of the bands
 * above fy 420 at 25, 30 and 35, while the engine refuses 25 with fy 500 and asks for 30 - so the page does not
 * restate either reading. The engine still refuses the pair at design time, with its own citation, and that
 * disagreement is reported rather than papered over with a number this file would have to choose.
 */
data class CodeBound(
    /** The field the bound belongs to, as the page's field id. */
    val fieldId: String,
    /** Inclusive lower limit, or null when the clause sets no floor this page needs. */
    val min: Double?,
    /** Inclusive upper limit, or null when the clause sets no ceiling this page needs. */
    val max: Double?,
    /** The clause, as the census prints it. */
    val clause: String,
    /** The code the clause belongs to, named without an edition year. */
    val code: String
) {
    /** True when [value] lies outside the bound. Never used to move the value: an outside value is refused. */
    fun isOutside(value: Double): Boolean =
        (min != null && value < min) || (max != null && value > max)
}

object BeamCodeBounds {

    const val ECP = "ECP 203"

    /**
     * ECP 203 clause 2-3-2-1-2: the design strength of reinforced concrete is not below 20 N/mm2 and in no case
     * above 60 N/mm2. The 15 N/mm2 floor in the same sentence is for plain concrete, which a beam is not, so the
     * beam page takes the reinforced floor.
     */
    val FCU = CodeBound(
        fieldId = "fcu",
        min = 20.0,
        max = 60.0,
        clause = "2-3-2-1-2",
        code = ECP
    )

    /**
     * ECP 203 clause 2-5-2-1 with Tables 2-7 and 2-8: plain bars at 240 N/mm2 only, ribbed bars at 350, 400, 420,
     * 500, 600 and 700 N/mm2. The page offers those seven grades as a choice; the range below is what the printed
     * grades span, so the same control can print a bound beside the choice instead of only the chips.
     */
    val FY = CodeBound(
        fieldId = "fy",
        min = 240.0,
        max = 700.0,
        clause = "2-5-2-1",
        code = ECP
    )

    /**
     * The bound the page shows for [fieldId] under the Egyptian code, or null when the census carries none.
     *
     * Only the Egyptian rows exist. ACI 318 and the Saudi code are held as a text layer but their concrete-grade
     * clauses have not been read against the print, so an ACI or SBC field gets no bound here: the page keeps it
     * free and says no bound is sourced for that code rather than showing a number that looks like one.
     */
    fun ecpBound(fieldId: String): CodeBound? = when (fieldId) {
        FCU.fieldId -> FCU
        FY.fieldId -> FY
        else -> null
    }
}
