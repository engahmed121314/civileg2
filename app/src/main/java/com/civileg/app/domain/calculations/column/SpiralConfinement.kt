package com.civileg.app.domain.calculations.column

import java.util.Locale
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.min

/**
 * SBC 304-CR-18 / ACI 318-14 25.7.3, the check 10.7.5.2.1(b) hangs the 0.75 compression-lap reduction on.
 *
 * 25.7.3.1: clear spacing between turns at least the greater of 1 in and (4/3) of the maximum aggregate size,
 * and not more than 3 in. 25.7.3.2: spiral bar or wire at least 3/8 in. 25.7.3.3: the volumetric spiral
 * reinforcement ratio, rho_s = 4 Asp / (Dch s), at least 0.45 (Ag/Ach - 1) f'c/fyt, with fyt taken no
 * greater than 100,000 psi.
 *
 * Every number the three clauses compare is an input here. Nothing is assumed: a check with the ratio alone
 * would be a control that cannot be verified, which is what this row exists to remove.
 */
object SpiralConfinement {

    /** 25.7.3.2: 3/8 in, the smallest spiral bar or wire. */
    const val MIN_SPIRAL_BAR_MM = 9.5

    /** 25.7.3.1(a): 1 in, the floor on the clear spacing. */
    const val MIN_CLEAR_MM = 25.4

    /** 25.7.3.1(b): 3 in, the ceiling on the clear spacing. */
    const val MAX_CLEAR_MM = 76.2

    /** 25.7.3.3: fyt is taken no greater than 100,000 psi. */
    const val FYT_CAP_MPA = 690.0

    data class Inputs(
        /** Gross diameter of the section, mm. */
        val grossDiameterMm: Double,
        /** Diameter to the outside of the spiral, mm: the core the ratio is measured on. */
        val coreDiameterMm: Double,
        /** Spiral bar or wire diameter, mm. */
        val spiralBarMm: Double,
        /** Pitch, centre to centre of the turns, mm. */
        val pitchMm: Double,
        /** Specified yield strength of the spiral, MPa. */
        val fytMpa: Double,
        /** Maximum aggregate size, mm, for the clear-spacing floor of 25.7.3.1(a). */
        val maxAggregateMm: Double,
        /** f'c of the concrete, MPa. */
        val fcPrimeMpa: Double
    ) {
        init {
            require(grossDiameterMm > 0.0) { "The gross diameter must be positive." }
            require(coreDiameterMm > 0.0) { "The core diameter must be positive." }
            require(grossDiameterMm > coreDiameterMm) {
                "The core diameter must be smaller than the gross diameter."
            }
            require(spiralBarMm > 0.0) { "The spiral bar diameter must be positive." }
            require(pitchMm > 0.0) { "The spiral pitch must be positive." }
            require(fytMpa > 0.0) { "fyt must be positive." }
            require(maxAggregateMm > 0.0) { "The maximum aggregate size must be positive." }
            require(fcPrimeMpa > 0.0) { "f'c must be positive." }
        }
    }

    data class Result(
        /** True only when all three clauses of 25.7.3 are met. */
        val meets: Boolean,
        val rhoS: Double,
        val rhoRequired: Double,
        val clearSpacingMm: Double,
        /** The numbers each clause was checked against, for the printed row. */
        val basis: String
    )

    fun check(inputs: Inputs): Result {
        val asp = PI * inputs.spiralBarMm * inputs.spiralBarMm / 4.0
        val rhoS = 4.0 * asp / (inputs.coreDiameterMm * inputs.pitchMm)
        val ag = PI * inputs.grossDiameterMm * inputs.grossDiameterMm / 4.0
        val ach = PI * inputs.coreDiameterMm * inputs.coreDiameterMm / 4.0
        val fyt = min(inputs.fytMpa, FYT_CAP_MPA)
        val rhoRequired = 0.45 * (ag / ach - 1.0) * (inputs.fcPrimeMpa / fyt)
        val clear = inputs.pitchMm - inputs.spiralBarMm
        val minClear = max(MIN_CLEAR_MM, 4.0 / 3.0 * inputs.maxAggregateMm)

        val ratioOk = rhoS >= rhoRequired
        val clearOk = clear >= minClear && clear <= MAX_CLEAR_MM
        val barOk = inputs.spiralBarMm >= MIN_SPIRAL_BAR_MM

        val basis = "rho_s = 4 x ${fmt(asp)} / (${fmt(inputs.coreDiameterMm)} x ${fmt(inputs.pitchMm)}) = " +
            "${fmt(rhoS, 4)} against 0.45 (Ag/Ach - 1) f'c/fyt = ${fmt(rhoRequired, 4)}" +
            (if (ratioOk) ", not less" else ", less") + " than that (25.7.3.3); " +
            "clear spacing ${fmt(clear)} mm against not less than ${fmt(minClear)} and not more than " +
            "${fmt(MAX_CLEAR_MM)} mm (25.7.3.1)" +
            (if (clearOk) ", met" else ", not met") + "; spiral Dia ${fmt(inputs.spiralBarMm)} mm against " +
            "not less than ${fmt(MIN_SPIRAL_BAR_MM)} mm (25.7.3.2)" + (if (barOk) ", met" else ", not met")

        return Result(
            meets = ratioOk && clearOk && barOk,
            rhoS = rhoS,
            rhoRequired = rhoRequired,
            clearSpacingMm = clear,
            basis = basis
        )
    }

    private fun fmt(v: Double, decimals: Int = 1): String =
        String.format(Locale.US, "%.${decimals}f", v)
}
