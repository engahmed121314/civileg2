package com.civileg.app.domain.calculations.ecp

/**
 * ECP 203-2025, البند ٤-٣-٢ (التحكم في اتساع الشروخ), printed pages 4-67 to 4-70.
 *
 *   Eq 4-83  wk = β · s_rm · ε_sm
 *   Eq 4-84  s_rm = 50 + 0.25 · k1 · k2 · φ / ρ_r
 *   Eq 4-85  ε_sm = (f_s / E_s) · [1 − β1 · β2 · (f_sr / f_s)²]
 *   Eq 4-86  k2 = (ε1 + ε2) / (2 ε1)
 *   condition: wk ≤ wk,max from Table 4-12
 *
 * ρ_r = A_s / A_cef, A_cef = b · h_eff, and h_eff = 2.5 × the distance from the tension face to the
 * centroid of the tension steel; in slabs h_eff is not to exceed (t − c)/3 (printed 4-70).
 *
 * The factor values carried by the enums below are the ones printed on 4-69 and 4-70:
 *   β   = 1.70 for cracks caused by loads; for cracks caused by restraint 1.30 when the smaller of the
 *         width and the depth is 300 mm or less and 1.70 when it is 800 mm or more, interpolated between.
 *   β1  = 0.80 deformed bars, 0.50 plain bars.
 *   β2  = 1.00 short-term load, 0.50 permanent or repeated load.
 *   k1  = 0.80 deformed bars, 1.60 plain bars; under imposed deformation k1 is replaced by k, which is
 *         1.00 for extrinsic restraint, and 0.80 / 0.50 by the same 300 / 800 mm dimensions.
 *   k2  = 1.00 under a bending moment, 0.50 under pure axial tension (Eq 4-86 gives it generally).
 *
 * This object is the only place the three equations are evaluated. A member with no exposure class
 * declared has no crack-width result: compute() returns null rather than a width against a default limit.
 */
object EcpCrackWidth {

    /** Table 4-12 (printed 4-69), classes named by Table 4-11 (printed 4-68). Limits in mm. */
    enum class ExposureClass(val number: Int, val limitMm: Double) {
        CLASS_1(1, 0.30),
        CLASS_2(2, 0.20),
        CLASS_3(3, 0.15),
        CLASS_4(4, 0.10);

        companion object {
            fun of(number: Int): ExposureClass? = entries.firstOrNull { it.number == number }
        }
    }

    enum class BarType(val beta1: Double, val k1: Double) {
        DEFORMED(0.80, 0.80),
        PLAIN(0.50, 1.60)
    }

    enum class LoadDuration(val beta2: Double) {
        SHORT_TERM(1.00),
        PERMANENT_OR_REPEATED(0.50)
    }

    enum class CrackOrigin { LOADS, EXTRINSIC_RESTRAINT, IMPOSED_DEFORMATION }

    data class Section(
        /** null means no exposure class has been declared, and the result is null. */
        val exposureClass: ExposureClass?,
        val barDiameterMm: Double,
        val tensionSteelMm2: Double,
        val widthMm: Double,
        /** Distance from the tension face to the centroid of the tension steel, mm. */
        val tensionFaceToSteelCentroidMm: Double,
        /** f_s, the steel stress at the section under the service loads, MPa. */
        val serviceSteelStressMpa: Double,
        /** f_sr, the steel stress at the section under the action that causes the first crack, MPa. */
        val firstCrackSteelStressMpa: Double,
        val barType: BarType = BarType.DEFORMED,
        val loadDuration: LoadDuration = LoadDuration.SHORT_TERM,
        val crackOrigin: CrackOrigin = CrackOrigin.LOADS,
        /** The smaller of the width and the depth, mm; read only by the restraint cases. */
        val lesserDimensionMm: Double = 0.0,
        /** Slab only: t and c, for the h_eff cap of (t − c)/3. */
        val slabThicknessMm: Double? = null,
        val neutralAxisDepthMm: Double? = null,
        val steelModulusMpa: Double = 200_000.0,
        /** Eq 4-86; 1.00 under a bending moment, 0.50 under pure axial tension. */
        val k2: Double = 1.00
    ) {
        /** h_eff of printed 4-70: 2.5 × the cover to the tension steel centroid, capped in slabs. */
        val effectiveTensionDepthMm: Double
            get() {
                val fromCentroid = 2.5 * tensionFaceToSteelCentroidMm
                val cap = slabThicknessMm?.let { t -> neutralAxisDepthMm?.let { c -> (t - c) / 3.0 } }
                return if (cap != null && cap > 0.0) minOf(fromCentroid, cap) else fromCentroid
            }

        val rhoR: Double
            get() {
                val acef = widthMm * effectiveTensionDepthMm
                return if (acef > 0.0) tensionSteelMm2 / acef else 0.0
            }
    }

    data class Result(
        val exposureClass: ExposureClass,
        val srmMm: Double,
        val epsilonSm: Double,
        val wkMm: Double,
        /** rho_r = A_s / A_cef, printed 4-70. */
        val rhoR: Double,
        /** h_eff = 2.5 x the cover to the tension steel centroid, capped in slabs, printed 4-70. */
        val effectiveTensionDepthMm: Double
    ) {
        val classNumber: Int get() = exposureClass.number
        val limitMm: Double get() = exposureClass.limitMm
        val withinLimit: Boolean get() = wkMm <= limitMm
    }

    fun compute(section: Section): Result? {
        val exposure = section.exposureClass ?: return null
        if (section.barDiameterMm <= 0.0 || section.tensionSteelMm2 <= 0.0) return null
        if (section.widthMm <= 0.0 || section.tensionFaceToSteelCentroidMm <= 0.0) return null
        if (section.serviceSteelStressMpa <= 0.0) return null
        val rhoR = section.rhoR
        if (rhoR <= 0.0) return null

        val srm = 50.0 + 0.25 * k1(section) * section.k2 * section.barDiameterMm / rhoR

        // f_sr ≥ f_s means the section has not cracked under the service load: Eq 4-85's bracket would
        // be negative, and a section that has not cracked has no crack width.
        val ratio = (section.firstCrackSteelStressMpa / section.serviceSteelStressMpa).coerceIn(0.0, 1.0)
        val bracket = (1.0 - section.barType.beta1 * section.loadDuration.beta2 * ratio * ratio)
            .coerceAtLeast(0.0)
        val epsilonSm = section.serviceSteelStressMpa / section.steelModulusMpa * bracket

        val wk = beta(section) * srm * epsilonSm
        return Result(
            exposureClass = exposure,
            srmMm = srm,
            epsilonSm = epsilonSm,
            wkMm = wk,
            rhoR = rhoR,
            effectiveTensionDepthMm = section.effectiveTensionDepthMm
        )
    }

    private fun beta(section: Section): Double = when (section.crackOrigin) {
        CrackOrigin.LOADS -> 1.70
        CrackOrigin.EXTRINSIC_RESTRAINT, CrackOrigin.IMPOSED_DEFORMATION -> when {
            section.lesserDimensionMm <= 300.0 -> 1.30
            section.lesserDimensionMm >= 800.0 -> 1.70
            else -> 1.30 + 0.40 * (section.lesserDimensionMm - 300.0) / 500.0
        }
    }

    private fun k1(section: Section): Double = when (section.crackOrigin) {
        CrackOrigin.LOADS -> section.barType.k1
        CrackOrigin.EXTRINSIC_RESTRAINT -> 1.00
        CrackOrigin.IMPOSED_DEFORMATION -> when {
            section.lesserDimensionMm <= 300.0 -> 0.80
            section.lesserDimensionMm >= 800.0 -> 0.50
            else -> 0.80 - 0.30 * (section.lesserDimensionMm - 300.0) / 500.0
        }
    }
}
