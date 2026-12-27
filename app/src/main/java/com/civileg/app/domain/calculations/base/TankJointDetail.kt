// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.base

/**
 * The wall-base construction joint: the lap the drawing carries, taken from the number the engine computed.
 *
 * The DXF section printed "BARS ARE DRAWN STRAIGHT. ANCHORAGE, LAPS AND BENDS BY THE DETAILER. PRELIMINARY." on every
 * tank, because the engine computed no anchorage length. Once it does ([TankBondLengths]), the joint draws that lap and
 * says so. The drawing never derives a lap of its own: a second derivation is how a sheet and a calculation drift
 * apart, and a lap is the one dimension a contractor cuts to.
 *
 * When the result records no length the joint draws no lap, rather than a default that would look like a design.
 */
object TankJointDetail {

    /** Printed when the engine recorded no length: the joint draws no lap rather than a default. */
    const val NO_LAP_NOTE =
        "WALL-BASE JOINT: NO LAP DRAWN. THE ENGINE RECORDED NO DEVELOPMENT LENGTH FOR THIS DESIGN."

    /** The clause the lap factor comes from, printed with the drawn lap. */
    private const val LAP_BASIS = "1.3 Ld, ECP 203 CLAUSE 4-2-5-4-1"

    /** The vertical lap the joint draws (mm), or null when the engine recorded none. */
    fun lapMm(bondLengths: TankBondLengths): Double? =
        bondLengths.wallVerticalLapMm.takeIf { bondLengths.isRecorded && it > 0.0 }

    /** The label the drawn lap carries, or null when there is no lap to draw. */
    fun lapText(bondLengths: TankBondLengths): String? =
        lapMm(bondLengths)?.let { "LAP ${Math.round(it)} mm ($LAP_BASIS)" }

    /** The level the lap reaches, measured from the top of the base slab; null when there is no lap. */
    fun lapTopMm(baseTopMm: Double, bondLengths: TankBondLengths): Double? =
        lapMm(bondLengths)?.let { baseTopMm + it }

    /**
     * The cutting length of a wall bar that is spliced once at the joint: the straight length the engine designed plus
     * the lap it recorded. A straight-bar cut is a quantity short by one lap per spliced bar, and the take-off is what
     * reaches the BOQ, so this is the number the schedule must carry.
     *
     * With no recorded lap the straight length is returned unchanged - the caller prints [cutBasis] beside it so the
     * schedule says the lap is missing instead of looking like a complete cut.
     */
    fun cutLengthMm(straightMm: Double, bondLengths: TankBondLengths): Double =
        straightMm + (lapMm(bondLengths) ?: 0.0)

    /** The line the schedule prints under a cut length: the lap it carries, or that none could be counted. */
    fun cutBasis(bondLengths: TankBondLengths): String =
        lapText(bondLengths)?.let { "CUT INCLUDES ONE $it AT THE WALL-BASE JOINT." }
            ?: "CUT EXCLUDES ANY LAP: THE ENGINE RECORDED NO DEVELOPMENT LENGTH FOR THIS DESIGN."
}
