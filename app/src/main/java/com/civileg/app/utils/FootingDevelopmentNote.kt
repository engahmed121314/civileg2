// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import com.civileg.app.domain.calculations.beam.RcDevelopmentLength

/**
 * The anchorage note every footing sheet prints, built once.
 *
 * Three sheets - the isolated footing, the combined footing and the strap footing - each need to say whether a bar can
 * develop from the column face to the end of the footing. Three copies of that sentence would be the same mistake in
 * triplicate, and the copy that drifts is the one nobody re-reads, so the sentence is built here and the sheets call it.
 *
 * The length is the app's canonical ECP implementation, [RcDevelopmentLength.ecpTension] - ECP 203 Eq. 4-66 with
 * Tables 4-7, 4-8 and the item (ج) minimum of max(40 phi, 300 mm). The drawing file used to carry a private factor table
 * (Table 4-9 read as a bare multiple of db) with no minimum in it, which printed 560 mm for a 16 mm bar at fy 240 where
 * the code requires 640 mm: that is why the private table is gone and this is the only route.
 *
 * SBC 304 and ACI 318 need f'c. The pages take cube strength fcu and no cube-to-cylinder conversion is cited for a
 * drawing, so on those codes no ld is printed and the note says why. An ld computed from an invented strength is worse
 * than a blank line with a reason.
 */
object FootingDevelopmentNote {

    /** One bar mark: its number as the sheet calls it, its diameter, and the length it has to develop in. */
    data class Bar(val mark: String, val diaMm: Double, val availableMm: Double)

    private fun mm(v: Double) = "%.0f".format(v)

    /**
     * The note lines for one sheet. Empty when the sheet has no steel grade or no concrete strength to work from, so a
     * page that does not take materials prints nothing rather than a sentence full of zeros.
     *
     * ECP: one line per mark, each carrying the required length, the clause and factors that produced it, the available
     * length and the verdict. SBC and ACI: one line naming the code table that needs f'c and the available lengths, and
     * no required length at all.
     */
    fun notes(code: String, fyMpa: Double, fcuMpa: Double, bars: List<Bar>): List<String> {
        if (fyMpa <= 0.0 || fcuMpa <= 0.0 || bars.isEmpty()) return emptyList()
        // A bar with no length to develop is a geometry that does not exist, not a small number: a negative or zero
        // available length prints the reason and stops, with no length and no comparison, and the other bars are still
        // checked. This fires on the strap page for every design, where pad 1 is flush with the property line.
        val noLength = bars.filter { it.availableMm <= 0.0 }
        val measured = bars.filter { it.availableMm > 0.0 }
        val reason = noLength.map { bar ->
            "Anchorage of ${bar.mark}: NOT COMPUTED - the column face is at the bar's end, so the bar has no length to " +
                "develop there and cannot be anchored within the pad"
        }
        if (measured.isEmpty()) return reason
        if (code == "ECP") {
            return reason + measured.map { bar ->
                val ld = RcDevelopmentLength.ecpTension(fcuMpa, fyMpa, bar.diaMm)
                "Anchorage of mark ${bar.mark} from the column face: required ld ${mm(ld.length)} mm (${ld.basis}), " +
                    "available ${mm(bar.availableMm)} mm: " + if (bar.availableMm >= ld.length) "OK" else "NOT SATISFIED"
            }
        }
        val table = if (code == "ACI") "ACI 318 25.4.2.3" else "SBC Table 25.4.2.2"
        val marks = if (measured.size == 1) "mark ${measured[0].mark}" else "marks ${measured.dropLast(1).joinToString(", ") { it.mark }} and ${measured.last().mark}"
        val available = if (measured.size == 1) "${mm(measured[0].availableMm)} mm"
        else measured.dropLast(1).joinToString(", ") { mm(it.availableMm) + " mm" } + " and " + mm(measured.last().availableMm) + " mm"
        return reason + listOf(
            "Anchorage of $marks from the column face: required ld NOT COMPUTED (the concrete input on this page is " +
                "cube strength fcu = ${"%.1f".format(fcuMpa)} MPa and $table needs f'c); available $available"
        )
    }
}
