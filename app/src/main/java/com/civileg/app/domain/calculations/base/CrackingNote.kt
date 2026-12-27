// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.base

import com.civileg.app.domain.entities.DesignCode
import java.util.Locale

/**
 * The cracking family: one builder for the three ways a page settles crack control, which differ by
 * code rather than by structure, so there is no per-condition row to look up.
 *
 * ECP 203-2025: 4-3-2-4 item a.1 is the exemption (fy <= 420, exposure class 1 or 2, live load <= 5 kN/m2,
 * solid slab t <= 160 mm); outside it the limit state is satisfied by calculation under 4-3-2-2 with
 * Eq 4-83 to 4-85.
 * SBC 304-CR-2018: crack control is a bar-spacing limit (7.7.2.3 for one-way, 8.7.2.2 for a two-way panel)
 * with the Table 24.3.2 spacing computed for fs = 2/3 fy (24.3.2.1); a computed width is compared with
 * its allowable where a page does that calculation.
 * ACI: no print is held for this family here, so this file writes no ACI number; a site passes its own
 * clause through, and a site with none is recorded with [NoteGap.NO_PRINT] and its name.
 */
object CrackingNote {

    private fun mm(v: Double): String = String.format(Locale.US, "%.0f", v)
    private fun mm3(v: Double): String = String.format(Locale.US, "%.3f", v)

    /** ECP 203-2025 4-3-2-4 item a.1 holds: no crack-width calculation is required. */
    fun exemptEcp(sentence: String, site: String): ServiceabilityNote = ServiceabilityNote(
        text = sentence,
        state = NoteState.EXEMPT,
        clauses = listOf("ECP 203 4-3-2-4"),
        gap = NoteGap.NONE,
        passes = true,
        site = site
    )

    /**
     * The exemption does not hold and the width has to be calculated. [reasons] are the conditions that
     * failed, so the reader is sent to the rule that applies to his case.
     */
    fun ecpCalculationRequired(reasons: List<String>, site: String): ServiceabilityNote = ServiceabilityNote(
        text = "crack-width check required per ECP 203 4-3-2-2, Eq 4-83 to 4-85 (" + reasons.joinToString(", ") +
            ") and not implemented",
        state = NoteState.NOT_CALCULATED,
        clauses = listOf("ECP 203 4-3-2-2", "ECP 203 4-3-2-4"),
        gap = NoteGap.METHOD_NOT_IMPLEMENTED,
        site = site
    )

    /** A spacing limit governs crack control: the note names the limit, the spacing provided and the clause. */
    fun spacing(
        code: DesignCode,
        twoWay: Boolean,
        providedMm: Double,
        limitMm: Double,
        site: String,
        extraClauses: List<String> = emptyList()
    ): ServiceabilityNote {
        val clause = when (code) {
            DesignCode.SBC -> if (twoWay) "SBC 304 8.7.2.2" else "SBC 304 7.7.2.3"
            DesignCode.ECP -> "ECP 203 4-3-2-2"
            DesignCode.ACI -> ""
        }
        val tableClause = when (code) {
            DesignCode.SBC -> listOf("SBC 304 Table 24.3.2", "SBC 304 24.3.2.1")
            DesignCode.ECP -> listOf("ECP 203 4-3-2-2")
            DesignCode.ACI -> emptyList()
        }
        return ServiceabilityNote(
            text = "bar spacing ${mm(providedMm)} mm against the limit ${mm(limitMm)} mm" +
                (if (clause.isNotEmpty()) " ($clause)" else ""),
            state = NoteState.CALCULATED,
            clauses = (if (clause.isNotEmpty()) listOf(clause) else emptyList()) + tableClause + extraClauses,
            value = providedMm,
            limit = limitMm,
            unit = "mm",
            gap = NoteGap.NONE,
            passes = providedMm <= limitMm + 1e-9,
            site = site
        )
    }

    /**
     * A cover floor that governs crack control: the code's table value or the largest-bar floor, whichever
     * binds. Not a spacing or a width, so it is its own member rather than a sentence written at the site.
     */
    fun cover(
        code: DesignCode,
        providedMm: Double,
        requiredMm: Double,
        subject: String,
        clause: String,
        site: String
    ): ServiceabilityNote = ServiceabilityNote(
        text = "$subject ${mm(providedMm)} mm is below the crack-control minimum ${mm(requiredMm)} mm " +
            "($clause, the table value or the largest-bar floor, whichever binds)",
        state = NoteState.CALCULATED,
        clauses = if (clause.isEmpty()) emptyList() else listOf(clause),
        value = providedMm,
        limit = requiredMm,
        unit = "mm",
        gap = NoteGap.NONE,
        passes = providedMm >= requiredMm - 1e-9,
        site = site
    )

    /** A crack width was computed and compared with an allowable. */
    fun width(
        code: DesignCode,
        widthMm: Double,
        allowableMm: Double,
        site: String,
        extraClauses: List<String> = emptyList()
    ): ServiceabilityNote = ServiceabilityNote(
        text = "crack width ${mm3(widthMm)} mm against the allowable ${mm3(allowableMm)} mm" +
            (if (code == DesignCode.ECP) " (ECP 203 4-3-2-2, Eq 4-83 to 4-85)" else ""),
        state = NoteState.CALCULATED,
        clauses = when (code) {
            DesignCode.ECP -> listOf("ECP 203 4-3-2-2")
            DesignCode.SBC -> listOf("SBC 304 24.3.2")
            DesignCode.ACI -> emptyList()
        } + extraClauses,
        value = widthMm,
        limit = allowableMm,
        unit = "mm",
        gap = NoteGap.NONE,
        passes = widthMm <= allowableMm + 1e-9,
        site = site
    )

    /** The page carries the requirement without a number, because no print of that code is held here. */
    fun noClause(code: DesignCode, sentence: String, site: String): ServiceabilityNote = ServiceabilityNote(
        text = sentence,
        state = NoteState.NOT_CALCULATED,
        clauses = emptyList(),
        gap = NoteGap.NO_PRINT,
        site = site
    )
}
