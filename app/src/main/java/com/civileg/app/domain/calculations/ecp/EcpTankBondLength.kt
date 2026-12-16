package com.civileg.app.domain.calculations.ecp

import kotlin.math.sqrt

/**
 * ECP 203-2025 anchorage and splice lengths for tank reinforcement.
 *
 * Every coefficient below was read from the ECP 203-2025 scan (6th update, 445 pages, no text layer), page by page,
 * and the clause or table it came from is named beside it. The tank sheet printed no anchorage and no lap at all
 * before this object existed, so a contractor holding the drawing had no length to cut a bar to.
 *
 * - Clause 4-2-5-1 (ب), Eq [4-66]:
 *     Ld = (alpha * beta * eta / (4 * fbu)) * (fy / gammaS) * phi
 * - Eq [4-67]: fbu = 0.30 * sqrt(fcu / gammaC)
 * - Clause 4-2-5-1 (ج): Ld is not less than 40 phi and not less than 300 mm for a deformed bar
 *   (35 phi and 400 mm are the plain-bar-with-hook floor, which no tank bar is).
 * - Table (4-7): alpha, the end-shape factor. The straight end is 1.00 in tension and in
 *   compression; every hooked row is smaller. The tank engine does not design hook geometry, so it takes the
 *   straight-end value, which is the longest and therefore the conservative one.
 * - Table (4-8): beta, the surface factor. Deformed bar 0.75 in tension, 0.45 in compression;
 *   plain bar 1.00 in tension, 0.70 in compression. Tank bars are deformed.
 * - Clause 4-2-5-1 (ب): eta = 1.30 for a horizontal bar in tension with more than 300 mm of
 *   concrete cast below it, 1.00 in every other position.
 * - Clause 4-2-5-4-1 (ب) and (ج): a tension lap is Ld when the steel at the section is
 *   at least twice the required area and no more than half of it is spliced; it is 1.3 Ld otherwise.
 *
 * gammaC and gammaS are the partial factors the tank engine already designs with (1.5 and 1.15); this object does
 * not introduce a second set.
 */
object EcpTankBondLength {

    /** gamma_c, the concrete partial factor the tank engine designs with. */
    const val GAMMA_C = 1.5

    /** gamma_s, the steel partial factor the tank engine designs with. */
    const val GAMMA_S = 1.15

    /** Table (4-7): a straight bar end, tension and compression. */
    const val ALPHA_STRAIGHT = 1.0

    /** Table (4-8): a deformed bar in tension. */
    const val BETA_DEFORMED_TENSION = 0.75

    /** Table (4-8): a deformed bar in compression. */
    const val BETA_DEFORMED_COMPRESSION = 0.45

    /** Clause 4-2-5-1 (ب): a horizontal bar in tension with more than 300 mm of concrete cast below it. */
    const val ETA_HORIZONTAL = 1.30

    /** Clause 4-2-5-1 (ب): every other bar position. */
    const val ETA_OTHER = 1.00

    /** Clause 4-2-5-1 (ج): the deformed-bar floor, 40 phi ... */
    private const val FLOOR_DIAMETERS = 40.0

    /** ... and 300 mm, whichever is greater. */
    private const val FLOOR_MM = 300.0

    /** Eq [4-67]: fbu = 0.30 * sqrt(fcu / gammaC), N/mm2. */
    fun bondStress(fcu: Double): Double = 0.30 * sqrt(fcu / GAMMA_C)

    /**
     * Eq [4-66] with the clause 4-2-5-1 (ج) floor, in mm.
     *
     * @param eta 1.30 for a horizontal bar with more than 300 mm of concrete cast below it, 1.00 otherwise.
     */
    fun developmentLengthMm(
        diameterMm: Double,
        fcu: Double,
        fy: Double,
        beta: Double = BETA_DEFORMED_TENSION,
        eta: Double = ETA_OTHER
    ): Double {
        val ld = ALPHA_STRAIGHT * beta * eta / (4.0 * bondStress(fcu)) * (fy / GAMMA_S) * diameterMm
        return maxOf(ld, FLOOR_DIAMETERS * diameterMm, FLOOR_MM)
    }

    /**
     * Clause 4-2-5-4-1: a tension lap is Ld when the steel at the section is at least twice the required area and no
     * more than half of it is spliced in one section, and 1.3 Ld otherwise.
     *
     * @param splicedFraction the fraction of the section's bars spliced at the same section, 0..1.
     */
    fun lapLengthMm(
        developmentLengthMm: Double,
        asProvided: Double,
        asRequired: Double,
        splicedFraction: Double
    ): Double {
        val plainLapAllowed = asProvided >= 2.0 * asRequired && splicedFraction <= 0.5 + 1e-9
        return if (plainLapAllowed) developmentLengthMm else 1.3 * developmentLengthMm
    }
}
