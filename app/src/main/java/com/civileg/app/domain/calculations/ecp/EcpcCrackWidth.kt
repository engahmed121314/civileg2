package com.civileg.app.domain.calculations.ecp

import kotlin.math.max
import kotlin.math.min

/**
 * Crack width of a reinforced concrete member to the ECP 203 print.
 *
 *   wk     = beta * s_rm * eps_sm
 *   s_rm   = 50 + 0.25 * k1 * k2 * phi / rho_r
 *   eps_sm = (fs / Es) * (1 - beta1 * beta2 * (fsr / fs)^2)
 *   rho_r  = As / Ac,eff
 *   Ac,eff = b * t_cef
 *   t_cef  = 2.5 * (distance from the tension face to the centroid of the tension steel),
 *            and for a slab not more than (t - c) / 3, with c the neutral axis depth from the
 *            compression face and t the element thickness.
 *
 * Lengths in millimetres, stresses in MPa.
 *
 * Every coefficient is a value the print gives; none is derived, rounded or assumed here. Where a
 * coefficient depends on a condition the caller must name the case, so the same number cannot
 * silently stand for two different situations. This object is the only implementation of this
 * expression in the app; a screen that wants to show the formula asks for [formulaText] rather than
 * retyping it beside its own arithmetic.
 */
object EcpcCrackWidth {

    /** beta: cracks from loading, or from restraint where the value follows the lesser dimension. */
    sealed interface Beta {
        val value: Double

        data object Load : Beta {
            override val value: Double = 1.70
        }

        /** Restraint cracks; [leastDimensionMm] is the lesser of the member width and depth. */
        data class Restraint(val leastDimensionMm: Double) : Beta {
            override val value: Double
                get() = when {
                    leastDimensionMm <= 300.0 -> 1.30
                    leastDimensionMm >= 800.0 -> 1.70
                    else -> 1.30 + (1.70 - 1.30) * (leastDimensionMm - 300.0) / 500.0
                }
        }
    }

    /** beta1: bar surface. */
    enum class Beta1(val value: Double) { RIBBED(0.80), PLAIN(0.50) }

    /** beta2: load duration. */
    enum class Beta2(val value: Double) { SHORT_TERM(1.00), PERMANENT_OR_REPEATED(0.50) }

    /** Bar surface, used by k1. */
    enum class Surface { RIBBED, PLAIN }

    /**
     * k, the factor k1 picks up under imposed deformation. Three cases, because they are three
     * different printed values and not one value with a flag: the audit read this wrong twice in
     * one afternoon, in both directions.
     */
    sealed interface K {
        val value: Double

        /** Tensile stress from restraint, generally. */
        data object GeneralRestraint : K {
            override val value: Double = 0.80
        }

        /** Rectangular section: 0.80 at 300 mm or less deep, 0.50 at 800 mm or more, interpolated between. */
        data class SectionRamp(val leastDimensionMm: Double) : K {
            override val value: Double
                get() = when {
                    leastDimensionMm <= 300.0 -> 0.80
                    leastDimensionMm >= 800.0 -> 0.50
                    else -> 0.80 - (0.80 - 0.50) * (leastDimensionMm - 300.0) / 500.0
                }
        }

        /** Tensile stress from restraint of extrinsic deformations. */
        data object ExtrinsicDeformation : K {
            override val value: Double = 1.000
        }
    }

    /** k1: bar surface, and the factor that applies to it under imposed deformation. */
    sealed interface K1 {
        val value: Double

        data class FromSection(val surface: Surface) : K1 {
            override val value: Double
                get() = if (surface == Surface.RIBBED) 0.80 else 1.60
        }

        data class UnderImposedDeformation(val surface: Surface, val k: K) : K1 {
            override val value: Double
                get() = FromSection(surface).value * k.value
        }
    }

    /**
     * k2: 0.50 for a section under a bending moment, 1.00 for a section under axial tension, and for
     * bending with axial tension the two boundary tension strains at the cracking stage.
     */
    sealed interface K2 {
        val value: Double

        data object Bending : K2 {
            override val value: Double = 0.50
        }

        data object AxialTension : K2 {
            override val value: Double = 1.00
        }

        /** [epsilon1] is the larger of the two boundary tension strains, [epsilon2] the smaller. */
        data class BendingWithAxialTension(val epsilon1: Double, val epsilon2: Double) : K2 {
            init {
                require(epsilon1 > 0.0) { "epsilon1 must be a positive tension strain" }
                require(epsilon2 >= 0.0) { "epsilon2 must not be negative" }
                require(epsilon2 <= epsilon1) { "epsilon1 is the larger of the two boundary tension strains" }
            }

            override val value: Double = (epsilon1 + epsilon2) / (2.0 * epsilon1)
        }
    }

    data class Coefficients(
        val beta: Beta,
        val beta1: Beta1,
        val beta2: Beta2,
        val k1: K1,
        val k2: K2,
    )

    /**
     * Said on the row when the code's limit on fs was not applied. The code requires fs not to exceed
     * the allowable working stress for the steel grade, which the Elastic Method appendix prints as
     * Table (1-م-1): 140, 200, 220 and 230 MPa for grades 24, 35, 40 and 42, the same for every
     * concrete class in the table. A grade the table does not list has no printed allowable stress,
     * and none may be interpolated for it. The sentence itself lives in the string resources, so the
     * row exists in both languages.
     */
    enum class CapNote {
        LIMIT_PRINTED_NOT_APPLIED,
    }

    /** Exposure section and the width the print allows in it. The section names come with the table. */
    enum class Section(val allowableMm: Double) {
        ONE(0.30),
        TWO(0.20),
        THREE(0.15),
        FOUR(0.10),
    }

    /**
     * The tension-zone geometry the print's Ac,eff needs. [neutralAxisDepthMm] is only read for a
     * slab, where t_cef is capped at (t - c) / 3.
     */
    data class Geometry(
        /** b: section width, mm. */
        val widthMm: Double,
        /** t: element thickness, mm. */
        val totalDepthMm: Double,
        /** Distance from the tension face to the centroid of the tension steel, mm. */
        val coverToSteelCentroidMm: Double,
        /** As: tension steel area, mm2. */
        val steelAreaMm2: Double,
        /** c: neutral axis depth from the compression face, mm. Required for a slab. */
        val neutralAxisDepthMm: Double? = null,
        val isSlab: Boolean = false,
    ) {
        init {
            require(widthMm > 0.0) { "section width must be positive" }
            require(totalDepthMm > 0.0) { "element thickness must be positive" }
            require(coverToSteelCentroidMm > 0.0) { "distance to the tension steel must be positive" }
            require(steelAreaMm2 > 0.0) { "tension steel area must be positive" }
            require(!isSlab || (neutralAxisDepthMm != null && neutralAxisDepthMm > 0.0)) {
                "a slab needs the neutral axis depth for the t_cef cap"
            }
        }

        /** t_cef, mm. */
        val tCefMm: Double
            get() {
                val base = 2.5 * coverToSteelCentroidMm
                return if (isSlab) min(base, (totalDepthMm - neutralAxisDepthMm!!) / 3.0) else base
            }

        /** rho_r = As / Ac,eff. */
        val rhoR: Double
            get() = steelAreaMm2 / (widthMm * tCefMm)
    }

    data class Inputs(
        val geometry: Geometry,
        /** phi: bar diameter, mm. */
        val barDiameterMm: Double,
        /** fs: steel stress in service, MPa. Capped at [steelStressCapMpa] before use. */
        val steelStressMpa: Double,
        /**
         * The code's limit on fs, MPa, when the caller holds it. Optional: the code points at
         * Table (1-م-1) in the Elastic Method appendix for the grade's allowable working stress, so a
         * caller that holds the grade's value passes it here; when none is passed the width is
         * computed from the service stress itself and the result carries [CapNote.LIMIT_PRINTED_NOT_APPLIED].
         */
        val steelStressCapMpa: Double? = null,
        /** fsr: steel stress at the cracking moment, MPa. */
        val steelStressAtCrackingMpa: Double,
        val section: Section,
        val coefficients: Coefficients,
        val steelModulusMpa: Double = 200_000.0,
    )

    data class Result(
        val widthMm: Double,
        val allowableMm: Double,
        val isSafe: Boolean,
        /** fs after the supplied cap, when one is supplied. */
        val steelStressUsedMpa: Double,
        val steelStressCapped: Boolean,
        val rhoR: Double,
        val tCefMm: Double,
        val sRmMm: Double,
        val epsSm: Double,
        /** Set when no cap was applied, naming why; null when a cap was applied. */
        val capNoteReason: CapNote? = null,
    )

    fun result(inputs: Inputs): Result {
        require(inputs.barDiameterMm > 0.0) { "bar diameter must be positive" }
        require(inputs.steelStressMpa > 0.0) { "steel stress must be positive" }
        require(inputs.steelStressAtCrackingMpa >= 0.0) { "cracking stress must not be negative" }
        require(inputs.steelModulusMpa > 0.0) { "steel modulus must be positive" }
        val cap = inputs.steelStressCapMpa
        require(cap == null || cap > 0.0) { "a stress cap, when given, must be positive" }

        val c = inputs.coefficients
        val fs = if (cap == null) inputs.steelStressMpa else min(inputs.steelStressMpa, cap)
        val rhoR = inputs.geometry.rhoR
        val sRm = 50.0 + 0.25 * c.k1.value * c.k2.value * inputs.barDiameterMm / rhoR

        // The printed bracket goes negative once fsr exceeds fs, which is the uncracked section: the
        // concrete never reaches its tensile strength, so there is no crack and no strain to report.
        // The clamp is here on purpose rather than left as a negative width that would read as a pass.
        val ratio = inputs.steelStressAtCrackingMpa / fs
        val epsSm = (fs / inputs.steelModulusMpa) *
            max(0.0, 1.0 - c.beta1.value * c.beta2.value * ratio * ratio)

        val width = c.beta.value * sRm * epsSm
        val allowable = inputs.section.allowableMm
        return Result(
            widthMm = width,
            allowableMm = allowable,
            isSafe = width <= allowable,
            steelStressUsedMpa = fs,
            steelStressCapped = fs < inputs.steelStressMpa,
            capNoteReason = if (cap == null) CapNote.LIMIT_PRINTED_NOT_APPLIED else null,
            rhoR = rhoR,
            tCefMm = inputs.geometry.tCefMm,
            sRmMm = sRm,
            epsSm = epsSm,
        )
    }

    /**
     * The expression as it is printed, for a screen to show. Generated here so the text cannot drift
     * from the arithmetic.
     */
    fun formulaText(): String =
        "wk = beta * s_rm * eps_sm\n" +
            "s_rm = 50 + 0.25 * k1 * k2 * phi / rho_r\n" +
            "eps_sm = (fs / Es) * (1 - beta1 * beta2 * (fsr / fs)^2)"
}
