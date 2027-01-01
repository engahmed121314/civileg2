package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.beam.RcDevelopmentLength

/**
 * ECP 203-2025 anchorage and splice lengths for tank reinforcement.
 *
 * The formulas are not written here. [RcDevelopmentLength] is the app's one ECP implementation of Eq [4-66] with
 * Eq [4-67], the Tables 4-7/4-8 coefficients, the clause 4-2-5-1 (ج) minimums and the clause 4-2-5-4-1 lap rule, and
 * the DXF detailing helper already delegates to it for that reason. This object is the tank's call site: it names the
 * coefficients the tank takes and hands them over, so a tank lap and a beam lap cannot drift apart.
 *
 * What the tank takes, and why:
 * - alpha: Table (4-7)'s straight end, 1.00. The engine designs no hook geometry, and the straight end is the longest
 *   row of that table, so the number errs long rather than short.
 * - beta: Table (4-8)'s ribbed bar in tension, 0.75. Tank bars are deformed.
 * - eta: clause 4-2-5-1 (ب), 1.30 for a horizontal bar in tension with more than 300 mm of concrete cast below it and
 *   1.00 otherwise. A wall's horizontal or hoop bars stand under the whole height of the lift, so they take 1.30; a
 *   vertical bar takes 1.00; a base bar takes 1.30 only when the base slab is thicker than 300 mm.
 * - lap: clause 4-2-5-4-1, 1.3 Ld unless the steel at the section is at least twice the required area and no more than
 *   half of it is spliced.
 */
object EcpTankBondLength {

    /** Clause 4-2-5-1 (ب): a horizontal bar in tension with more than 300 mm of concrete cast below it. */
    const val ETA_HORIZONTAL = 1.30

    /** Clause 4-2-5-1 (ب): every other bar position. */
    const val ETA_OTHER = 1.00

    /**
     * Eq [4-66] with Eq [4-67] and the clause 4-2-5-1 (ج) minimum, in mm, for a ribbed bar with a straight end.
     *
     * @param eta 1.30 for a horizontal bar with more than 300 mm of concrete cast below it, 1.00 otherwise.
     */
    fun developmentLengthMm(
        diameterMm: Double,
        fcu: Double,
        fy: Double,
        eta: Double = ETA_OTHER
    ): Double = RcDevelopmentLength.ecpTension(
        fcuMpa = fcu,
        fyMpa = fy,
        dbMm = diameterMm,
        topBarWithMoreThan300mmBelow = eta >= ETA_HORIZONTAL,
        endShapeAlpha = 1.0,
        surface = RcDevelopmentLength.BarSurface.DEFORMED
    ).length

    /** Eq [4-67] alone, N/mm2, kept for the test that pins the stress the length is built on. */
    fun bondStress(fcu: Double): Double = 0.30 * kotlin.math.sqrt(fcu / RcDevelopmentLength.ECP_GAMMA_C)

    /**
     * Clause 4-2-5-4-1: the tension lap is Ld where the splices are staggered, with the
     * axes of adjacent splices at least 1.3 lap lengths apart, AND the steel at the section is at least twice the
     * required area with no more than half of it spliced in one section; it is 1.3 Ld otherwise.
     *
     * The stagger is passed as null - not known here - so this page takes 1.3 Ld, which is the fail-closed answer.
     * Nothing in the tank design establishes the splice layout, and a lap may not be shortened on a layout nobody
     * stated.
     *
     * @param splicedFraction the fraction of the section's bars spliced at the same section, 0..1.
     */
    fun lapLengthMm(
        developmentLengthMm: Double,
        asProvided: Double,
        asRequired: Double,
        splicedFraction: Double
    ): Double = RcDevelopmentLength.ecpTensionLap(
        ld = developmentLengthMm,
        asProvidedOverRequired = if (asRequired > 0.0) asProvided / asRequired else null,
        fractionLapped = splicedFraction,
        staggered = null
    )
}
