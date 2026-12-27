// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

/**
 * What the ECP wind page's sheet says, kept out of the drawing so the words can be tested without the DXF.
 *
 * The drawing itself is [com.civileg.app.utils.ElementDxfDrawings.windEcpSheet]; it takes these lines and lays them
 * out. The page had no export at all, so nothing here had to match a printed form - what it had to match is the
 * result the page shows, face by face, so a sheet cannot say something the screen does not.
 */
object EcpWindSheet {

    fun title(): String = "WIND PRESSURE - ECP 201 CHAPTER 7"

    /** The one line under the title: what the pressures were computed from. */
    fun line1(r: EcpWindPressure.Result): String = String.format(
        java.util.Locale.US,
        "q = %.3f kN/m2 (Eq 7-4)   C_s = %.3f   C_t = %.2f   OPENINGS %s",
        r.qKnM2, r.structuralFactor.cs, r.ct,
        r.openings.signs.joinToString(" and ") { String.format(java.util.Locale.US, "%+.1f", it) }
    )

    /**
     * One line per face, with the external pressure, the internal pressure at its own height, and the net the face is
     * designed for. The net with the largest magnitude is marked, because that is the one the screen highlights and a
     * sheet that leaves the reader to compare four numbers is a sheet that gets read wrong.
     */
    fun summaryLines(r: EcpWindPressure.Result, routeLines: List<String> = emptyList()): List<String> {
        val lines = mutableListOf<String>()
        for (f in r.faces) {
            val pi = f.piKnM2.joinToString(" / ") { String.format(java.util.Locale.US, "%+.2f", it) }
            val net = f.netKnM2.joinToString(" / ") { String.format(java.util.Locale.US, "%+.2f", it) }
            val mark = if (kotlin.math.abs(f.governingNetKnM2 - f.netKnM2.maxByOrNull { kotlin.math.abs(it) }!!) < 1e-9) " (GOVERNS)" else ""
            lines += String.format(
                java.util.Locale.US,
                "%s: P_e %+.2f kN/m2 at %.1f m (Eq 7-1), P_i %s kN/m2 at %.1f m (Eq 7-2), NET %s kN/m2%s",
                f.face.displayName, f.peKnM2, r.externalHeightM, pi, r.internalHeightM, net, mark
            )
        }
        // The route sentence in the page's own words rather than a second wording for the sheet: two wordings for one
        // fact is how they drift. English only - the sheet's glyph map is WinAnsi and an Arabic line would be replaced
        // whole by the withheld marker, so the page prints both languages and the paper prints the one it can draw.
        lines += routeLines
        lines += "PRESSURES ARE THE DESIGN VALUES THIS CALCULATION APPLIED. NO COMBINATION WITH DEAD OR LIVE LOAD IS DRAWN."
        lines += r.unavailableEn
        return lines
    }

    fun summaryLinesAr(r: EcpWindPressure.Result): List<String> {
        val lines = mutableListOf<String>()
        for (f in r.faces) {
            val pi = f.piKnM2.joinToString(" / ") { String.format(java.util.Locale.US, "%+.2f", it) }
            val net = f.netKnM2.joinToString(" / ") { String.format(java.util.Locale.US, "%+.2f", it) }
            lines += String.format(
                java.util.Locale.US,
                "%s: الضغط الخارجي %+.2f ك.ن/م2 عند %.1f م (معادلة 7-1)، والداخلي %s عند %.1f م (معادلة 7-2)، والصافي %s ك.ن/م2",
                f.face.displayNameAr, f.peKnM2, r.externalHeightM, pi, r.internalHeightM, net
            )
        }
        lines += "الضغوط هي قيم التصميم التي طبّقتها هذه الحسابات. ولا تُرسم مع تركيبة أحمال ميتة أو حية."
        lines += r.unavailableAr
        return lines
    }
}
