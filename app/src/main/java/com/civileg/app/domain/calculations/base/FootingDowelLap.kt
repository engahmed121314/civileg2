package com.civileg.app.domain.calculations.base

import com.civileg.app.domain.calculations.beam.RcDevelopmentLength
import com.civileg.app.domain.entities.DesignCode

/**
 * The lap of the column bars onto the footing dowels, as a length and the item of the clause that produced it.
 *
 * It sits beside [FootingDowelDevelopment] and for the same reason: the page prints a length, and a length on a sheet
 * without the clause it came from is the defect the NOT DEFINED rows were. The pair is the return type so the two cannot
 * be separated.
 *
 * Only the ECP path is implemented, because only ECP has the lap rule this app holds: 4-2-5-4-4-1, whose item (b)
 * gives Ld with a centre-spacing condition and whose item (c) gives 1.3 Ld. The footing page enters no centre spacing
 * for the lapped bars, so item (b) is not established and the lap is 1.3 Ld. The lapped bars are vertical, so eta does
 * not enter: the print's 1.30 is for a horizontal bar with more than 300 mm of concrete cast below it.
 *
 * The other codes return null rather than borrowing a number from another code's rule, and the panel then says the lap
 * is not defined for that code, which is what it said before this object existed.
 */
object FootingDowelLap {

    /**
     * @param dowelDiaMm the starter bar diameter. Zero means the dowels were not defined, and no lap is formed for an
     *   undefined bar.
     * @return the lap in mm and the clause item that produced it, or null when it cannot be formed.
     */
    fun forDowel(
        code: DesignCode,
        fcuMpa: Double,
        fyMpa: Double,
        dowelDiaMm: Double,
        centreSpacingMm: Double? = null
    ): Pair<Double, String>? {
        if (code != DesignCode.ECP) return null
        if (fcuMpa <= 0.0 || fyMpa <= 0.0 || dowelDiaMm <= 0.0) return null
        val ld = RcDevelopmentLength.ecpTension(fcuMpa, fyMpa, dowelDiaMm).length
        val lap = RcDevelopmentLength.ecpTensionLapResult(ld, centreSpacingMm, null, null)
        return lap.lengthMm to "ECP 203 ${lap.item}"
    }
}
