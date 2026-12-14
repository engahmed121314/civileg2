package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.ecp.DoublyReinforcedBeamResult

/**
 * The doubly reinforced beam design, one entry per code, with the strength basis fixed at the door.
 *
 * The three engines in this family take their concrete strength on three different bases - ECP works in fcu and
 * divides by gamma_c itself, ACI works in the cylinder strength f'c, and the SBC wrapper takes fcu and converts
 * with 0.8 inside - so a caller that mixes them moves the compression steel from 237 mm2 to 0 on the same
 * section, silently. This interface takes the cube strength and says so in the name of the method, and each
 * implementation records the conversion it makes.
 *
 * [cover] is clear cover to the outermost bar; each engine forms d and d' from it with its own stirrup and bar
 * geometry.
 */
interface DoublyReinforcedDesign {

    /** The concrete strength basis every call through this interface is on: the cube strength fcu, in MPa. */
    fun designFromFcu(
        muKNm: Double,
        b: Double,
        h: Double,
        fcu: Double,
        fy: Double,
        cover: Double = 50.0,
        tensionBarDia: Int = 20,
        compBarDia: Int = 16
    ): DoublyReinforcedBeamResult
}
