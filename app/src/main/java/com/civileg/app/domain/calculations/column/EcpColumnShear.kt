package com.civileg.app.domain.calculations.column

import android.os.Parcelable
import kotlin.math.sqrt
import kotlinx.parcelize.Parcelize

/**
 * Shear design of a column section to ECP 203/2025 4-2-2-1, printed pages 4-17 to 4-21.
 *
 * The code has no column shear clause: chapter 6 (التحليل الإنشائي) covers axial force, minimum eccentricity, short
 * columns, slenderness (6-4-5) and biaxial bending (6-4-6) and never mentions shear. Shear at the ultimate limit state
 * is 4-2-2-1, which is written for beams. What reaches a column section is the clause's own axial-force factor, Eq [4-31]:
 * δc = 1 + 0.07 (Pu/Ac) <= 1.5 in compression. Applying a beam clause to a column is therefore a reading, and the page
 * says so wherever this result is printed.
 *
 * Every number below carries its clause:
 *  - q_u = Q_u / (b·d)                                        Eq [4-24]
 *  - q_umax = 0.70 √(f_cu/γ_c)                                Eq [4-27] (Table 4-3)
 *  - q_cu(cracked) = 0.12 √(f_cu/γ_c)                         Eq [4-30]
 *  - δ_c = 1 + 0.07 (P_u/A_c) <= 1.5, compression             Eq [4-31]
 *  - q_su = q_u − q_cu(cracked)                               Eq [4-33]
 *  - A_st/(b·s) = q_su / (f_y/γ_s)                            Eq [4-34]
 *  - link diameter >= max(d_b,largest / 4, 8 mm)              6-4-7 (ح)
 *  - link spacing  <= min(15 d_b,smallest, 200 mm)            6-4-7 (ز)
 *  - link volume   >= 0.25% of the concrete volume            6-4-7 (ح) - computed when the perimeter is supplied
 *
 * The two rules above are the column clause's own. This file used to take the beam chapter's minimum web steel,
 * μ_min = 0.4/f_y with a 0.15%/0.10% floor keyed to a 240 MPa threshold (4-2-2-1-6, Eq [4-40]). That item is written
 * for beams: it is an area ratio of b s, its floors key to steel type, and none of it appears in 6-4-7. The column
 * clause asks for a link VOLUME of 0.25% of the concrete, and this engine reports it as not computed when the caller
 * cannot supply the section's link perimeter rather than substituting one from another member.
 *
 * The length that volume is measured over does not have to be stated, because it cancels: over any length L the links'
 * volume is (bar area x perimeter) x L/s and the concrete volume is Ag x L, so the ratio is (a x p)/(Ag x s) and L is
 * in neither the numerator nor the denominator. The clause naming no length is why the ratio is well defined, not why
 * it cannot be computed. The minimum that follows is A_st/s >= 0.0025 x Ag / p, in the same mm2/mm this result already
 * reports, and it is compared against the design's own A_st/s like any other minimum.
 *
 * Q_u is the shear force on the section. A slanted column's vertical load puts Nv·sin(theta) across the section, and an
 * entered horizontal force would put its own component on the same section; they are components of one section shear, so
 * they belong in one force before q_u is formed - not in two separate checks. 4-2-2-1-1 says the shear force
 * to design for is the largest shear force at the section, which is that single force; it does not itself address two
 * components, so the vector sum is the reading stated here and on the page.
 */
object EcpColumnShear {

    /** What the section came out as. */
    @Parcelize
    enum class Verdict : Parcelable {
        /** q_u <= q_cu: the concrete carries the shear; only the minimum ties of 4-2-2-1-6 are required. */
        CONCRETE_ALONE,
        /** q_u > q_cu: shear reinforcement is required and A_st/s below is the requirement. */
        REINFORCEMENT_REQUIRED,
        /** q_u > q_umax: the section is too small for the shear whatever the reinforcement (Eq [4-27]). */
        SECTION_INADEQUATE
    }

    @Parcelize
    data class Result(
        val shearKn: Double,
        val qU: Double,
        val qUMax: Double,
        val qCuCracked: Double,
        val deltaC: Double,
        /** Eq [4-32] factor in tension, 1 - 0.3 (Pu/Ac) clamped at zero. 1.0 whenever the section is in compression. */
        val deltaT: Double = 1.0,
        val qCu: Double,
        val qSu: Double,
        /** A_st/s in mm²/mm from Eq [4-34]. Zero when the concrete carries the shear alone. */
        val requiredSteelPerSpacingMm2PerMm: Double,
        /**
         * 6-4-7 (ح): the links' volume is at least 0.25 per cent of the concrete volume, which over any length is
         * A_st/s >= 0.0025 x Ag / p - the length cancels, so the ratio needs no length from the clause. Null only when
         * the caller did not supply the section's link perimeter; a number formed from another member's clause would
         * still be the defect this comment used to guard against.
         */
        val minimumSteelPerSpacingMm2PerMm: Double? = null,
        /** 6-4-7 (ح): at least a quarter of the largest longitudinal bar, and at least 8 mm. */
        val minLinkDiameterMm: Double? = null,
        /** 6-4-7 (ز): at most 15 times the smallest longitudinal bar, and at most 200 mm. */
        val maxLinkSpacingMm: Double? = null,
        val verdict: Verdict
    ) : Parcelable

    fun design(
        shearKn: Double,
        axialKn: Double,
        widthMm: Double,
        effectiveDepthMm: Double,
        grossAreaMm2: Double,
        fcuMpa: Double,
        fyMpa: Double,
        /** Largest longitudinal bar of the section, for 6-4-7 (ح)'s quarter-diameter rule. */
        largestLongitudinalBarMm: Double? = null,
        /** Smallest longitudinal bar of the section, for 6-4-7 (ز)'s 15-diameter rule. */
        smallestLongitudinalBarMm: Double? = null,
        /**
         * The link's own perimeter on its centreline, in mm, for 6-4-7 (ح)'s volume ratio: 2 x ((b - 2c) + (h - 2c))
         * for a rectangular section, pi x (D - 2c) for a circular one. Optional because a caller that does not know
         * the section's outline must get "not computed" rather than a ratio formed on an invented perimeter.
         */
        linkPerimeterMm: Double? = null,
        gammaC: Double = 1.5,
        gammaS: Double = 1.15
    ): Result {
        require(shearKn >= 0.0) { "Shear force cannot be negative." }
        require(widthMm > 0.0 && effectiveDepthMm > 0.0) { "Section dimensions must be positive." }
        require(grossAreaMm2 > 0.0) { "Gross area must be positive." }
        require(fcuMpa > 0.0 && fyMpa > 0.0) { "Material strengths must be positive." }
        require(gammaC > 0.0 && gammaS > 0.0) { "Partial factors must be positive." }

        val qU = shearKn * 1000.0 / (widthMm * effectiveDepthMm)                 // Eq [4-24]
        val qUMax = 0.70 * sqrt(fcuMpa / gammaC)                                  // Eq [4-27]
        val qCuCracked = 0.12 * sqrt(fcuMpa / gammaC)                             // Eq [4-30]
        // Eq [4-31] in compression and Eq [4-32] in tension. Both are the clause's own axial factor on the concrete
        // contribution, and the two are not interchangeable: 4-31 raises it, caps it at 1.5 and applies only in
        // compression; 4-32 lowers it, has no cap and no floor of its own, and applies only in tension, where Pu is the
        // tensile force on the section and Ac the concrete area, so Pu/Ac is a stress in N/mm2. Above 3.33 N/mm2 of
        // tension the factor goes negative; it is clamped at zero here, which is the clause's own first option - the
        // concrete shear resistance is taken as zero. The print puts shrinkage and temperature strains in the same bucket
        // as external loads as sources of that tension, so this is not a load-case-only check: any net tension counts.
        val axialStress = axialKn * 1000.0 / grossAreaMm2                          // N/mm², compression positive
        val deltaC = if (axialStress >= 0.0) minOf(1.5, 1.0 + 0.07 * axialStress) else 1.0   // Eq [4-31]
        val deltaT = if (axialStress < 0.0) maxOf(0.0, 1.0 - 0.3 * -axialStress) else 1.0    // Eq [4-32]
        val qCu = qCuCracked * (if (axialStress < 0.0) deltaT else deltaC)

        // 6-4-7 (ح): the link diameter is at least a quarter of the largest longitudinal bar and at least 8 mm.
        // 6-4-7 (ز): the link spacing is at most 15 times the smallest longitudinal bar and at most 200 mm.
        // Both need the longitudinal bars, which the section shear does not otherwise use, so they are optional here
        // and come back as null when the caller has not supplied them.
        val minLinkDiameter = largestLongitudinalBarMm?.let { maxOf(it / 4.0, 8.0) }
        val maxLinkSpacing = smallestLongitudinalBarMm?.let { minOf(15.0 * it, 200.0) }
        // 6-4-7 (ح): the links' volume at 0.25 per cent of the concrete volume, in the mm2/mm this result reports.
        // A_st/s >= 0.0025 x Ag / p, because the length the volumes are measured over cancels out of the ratio.
        val minSteelPerSpacingForVolume = linkPerimeterMm
            ?.takeIf { it > 0.0 }
            ?.let { 0.0025 * grossAreaMm2 / it }

        if (qU > qUMax) {
            return Result(
                shearKn, qU, qUMax, qCuCracked, deltaC, deltaT, qCu, 0.0,
                requiredSteelPerSpacingMm2PerMm = 0.0,
                minimumSteelPerSpacingMm2PerMm = minSteelPerSpacingForVolume,
                minLinkDiameterMm = minLinkDiameter,
                maxLinkSpacingMm = maxLinkSpacing,
                verdict = Verdict.SECTION_INADEQUATE
            )
        }
        if (qU <= qCu) {
            return Result(
                shearKn, qU, qUMax, qCuCracked, deltaC, deltaT, qCu, 0.0,
                requiredSteelPerSpacingMm2PerMm = 0.0,
                minimumSteelPerSpacingMm2PerMm = minSteelPerSpacingForVolume,
                minLinkDiameterMm = minLinkDiameter,
                maxLinkSpacingMm = maxLinkSpacing,
                verdict = Verdict.CONCRETE_ALONE
            )
        }
        val qSu = qU - qCu                                                          // Eq [4-33]
        val computed = qSu * widthMm / (fyMpa / gammaS)                             // Eq [4-34] rearranged for A_st/s
        return Result(
            shearKn, qU, qUMax, qCuCracked, deltaC, deltaT, qCu, qSu,
            requiredSteelPerSpacingMm2PerMm = computed,
            minimumSteelPerSpacingMm2PerMm = minSteelPerSpacingForVolume,
            minLinkDiameterMm = minLinkDiameter,
            maxLinkSpacingMm = maxLinkSpacing,
            verdict = Verdict.REINFORCEMENT_REQUIRED
        )
    }
}
