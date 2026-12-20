package com.civileg.app.utils

import com.civileg.app.domain.entities.DesignCode
import kotlin.math.*

// ============================================================
// Enumerations
// ============================================================

enum class TerrainCategory(val label: String, val description: String) {
    SEA_COAST("Sea Coast", "Open sea coast with no obstructions"),
    OPEN_TERRAIN("Open Terrain", "Open terrain with few obstructions"),
    SUBURBAN("Suburban", "Suburban and industrial areas"),
    URBAN("Urban", "Urban areas with closely spaced obstructions")
}

enum class RoofType(val label: String) {
    FLAT("Flat"),
    GABLED("Gabled"),
    HIP("Hip")
}

// ============================================================
// Data classes
// ============================================================

data class WindLoadInput(
    // V (m/s): read off the Figure 26-2 map for the building's risk category. Deliberately no default -
    // a prefilled speed is a map value the user never read, and this app does not carry the map.
    val basicWindSpeed: Double,
    // Exposure: no default. Suburban is exposure B, the lowest Kz of the three, so a prefilled value
    // designed every untouched coastal or open site on the weakest exposure.
    val terrainCategory: TerrainCategory,
    val buildingHeight: Double = 20.0,       // m (h)
    val buildingWidth: Double = 15.0,        // m (b) – along wind
    val buildingDepth: Double = 10.0,        // m (d) – across wind
    val roofType: RoofType = RoofType.FLAT,
    val roofSlope: Double = 0.0,             // degrees (for pitched roofs)
    // Kzt from the topographic map (SBC 301 Figure 26-8). No default: 1.0 is the flat-ground value, and
    // a site on a hill or escarpment carries 1.3 to 1.5. Assuming flat ground is the user's call, not ours.
    val topographyFactor: Double,
    val numberOfFloors: Int = 5,
    // true = partially enclosed (GCpi 0.55), false = enclosed (GCpi 0.18). No default: the two differ by
    // a factor of three in the internal pressure term.
    val openingsInWindward: Boolean,
    val isFlexibleStructure: Boolean = false,
    // First mode and damping only mean something for a flexible structure, but they are not defaulted: a
    // prefilled 1.0 Hz understates the gust factor of a tall building whose first mode is well below 1 Hz.
    val naturalFrequency: Double,            // Hz (for flexible)
    val dampingRatio: Double                 // for flexible
)

data class WindLoadResult(
    // The standard this run applied, in the words of the code setting it was handed: SBC 301-CR-2018 for SBC,
    // ASCE 7-16 for ACI (which has no wind chapter of its own; the US wind standard is ASCE 7). Printed with the
    // result so a pressure cannot be read under a code that did not produce it.
    val codeBasis: String,
    val designWindSpeed: Double,             // Vz at top (m/s)
    val designWindPressure: Double,          // pz at top (kN/m²)
    val exposureLabel: String,               // SBC 301 exposure the Kz values come from, e.g. "Exposure B"
    val kzAtTop: Double,                     // Kz used at the building height (Table 27-2 note 1)
    val kzBasis: String,                     // the Kz with its substitution filled in, so a reader can check it
    val gustFactor: Double,                  // Gf
    val gustFactorBasis: String,             // which basis produced Gf: rigid G = 0.85 or flexible Eq 26-12..26-18
    val cpBasis: String,                     // the shape basis the Cp values assume (rectangular enclosed building)
    val roofCpBasis: String,                 // the roof Cp with the angle and h/L row it was read at
    val externalPressureWindward: Double,    // kN/m²
    val externalPressureLeeward: Double,     // kN/m²
    val externalPressureSide: Double,        // kN/m²
    val externalPressureRoof: Double,        // kN/m²
    val internalPressure: Double,            // kN/m²
    val netPressureWindward: Double,         // kN/m²
    val netPressureLeeward: Double,          // kN/m²
    val totalBaseShear: Double,              // kN
    val overturningMoment: Double,           // kN·m
    val zVsHeightProfile: List<Pair<Double, Double>>, // (height, Vz)
    val pressureDistribution: List<WindPressureAtHeight> // per floor
)

data class WindPressureAtHeight(
    val height: Double,                      // m
    val velocity: Double,                    // m/s
    val dynamicPressure: Double,             // kN/m²
    val externalPressure: Double,            // kN/m²
    val internalPressure: Double,            // kN/m²
    val netPressure: Double,                 // kN/m²
    val kzUsed: Double                       // the Kz that produced velocity and dynamicPressure here
)

// ============================================================
// Constants
// ============================================================

/**
 * Air density ρ = 1.2 kg/m³  →  0.6 * ρ = 0.6 * 1.2 = 0.72
 * Dynamic pressure: pz = 0.6 * Vz² (N/m²) = 0.0006 * Vz² (kN/m²)
 */
private const val AIR_DENSITY = 1.2            // kg/m³
private const val DYNAMIC_PRESSURE_COEFF = 0.5 // 0.5 * ρ

// ============================================================
// WindLoadCalculator
// ============================================================

class WindLoadCalculator {

    companion object {
        /**
         * The one line the page shows when the code setting has no wind lane here. It names the procedure the page
         * does apply and carries no number, because a number is the thing the page must not produce under ECP.
         */
        const val ECP_NOT_IMPLEMENTED =
            "Wind loads under ECP 201 are not computed on this page: it applies the SBC 301 / " +
                "ASCE 7 wind procedure. Select SBC or ACI, or read the ECP 201 pressures from the code."
    }

    // ----------------------------------------------------------
    // Public API
    // ----------------------------------------------------------

    /**
     * Terrain selection -> SBC 301 exposure. The mapping is the user's selection approximated: sea coast -> D,
     * open -> C, suburban and urban -> B (two selections share one exposure). This is the only place the
     * mapping lives, so the Kz a result reports is the Kz the result was computed from.
     */
    fun exposureFor(terrain: TerrainCategory): SbcExposure = when (terrain) {
        TerrainCategory.SEA_COAST -> SbcExposure.D
        TerrainCategory.OPEN_TERRAIN -> SbcExposure.C
        TerrainCategory.SUBURBAN, TerrainCategory.URBAN -> SbcExposure.B
    }

    /**
     * Full wind load calculation per standard provisions.
     * Uses power-law velocity profile, gust factors, and
     * pressure coefficients for rectangular buildings.
     */
    // The code is the page's code setting and the page passes it. It has a default only so the existing test
    // fixtures that pin SBC 301 values keep their call shape; a new caller must pass the user's code.
    fun calculate(input: WindLoadInput, code: DesignCode = DesignCode.SBC): WindLoadResult {
        // Which code's wind lane this run is. SBC 301-CR-2018 and ASCE 7-16 carry the same MWFRS procedure and
        // the same table and figure numbers, so the ACI setting runs the ASCE 7-16 lane and says ASCE in its
        // labels. ECP 201-2012 is a different procedure - basic speed by zone, a height-dependent design speed and
        // Egyptian pressure and shape coefficients - and this page does not implement it. Under ECP the page
        // therefore refuses here, before any number exists, instead of printing an American pressure under an ECP
        // badge. This is the same refusal the seismic page makes when its own lane does not cover the setting.
        if (code == DesignCode.ECP) throw IllegalArgumentException(ECP_NOT_IMPLEMENTED)
        val standard = if (code == DesignCode.ACI) "ASCE 7" else "SBC 301"
        // The table and figure names inside the basis lines, in the code's own words: SBC 301 prints them as its
        // own tables, ASCE 7-16 prints the same numbers under its name.
        val tableStandard = if (code == DesignCode.ACI) "ASCE 7" else "SBC 301"

        // Input guards (ADR-010). The matrix run accepted zero floors, zero wind speed and zero height; the zero-floor
        // case divided the height by a zero storey count, the profile came out empty and the minimum-shear rescale
        // divided 0 by 0, so the screen showed a base shear with a NaN overturning moment.
        com.civileg.app.domain.calculations.InputGuard.positive("basicWindSpeed", input.basicWindSpeed)
        com.civileg.app.domain.calculations.InputGuard.positive("buildingHeight", input.buildingHeight)
        com.civileg.app.domain.calculations.InputGuard.positive("buildingWidth", input.buildingWidth)
        com.civileg.app.domain.calculations.InputGuard.positive("buildingDepth", input.buildingDepth)
        com.civileg.app.domain.calculations.InputGuard.positive("topographyFactor", input.topographyFactor)
        require(input.numberOfFloors >= 1) { "A wind pressure profile needs at least one storey; numberOfFloors was ${input.numberOfFloors}" }
        // A flexible structure with no first mode used to fall through to the rigid G = 0.85 below, which
        // understates the gust factor. Refuse instead of returning a rigid number for a flexible building.
        if (input.isFlexibleStructure) {
            com.civileg.app.domain.calculations.InputGuard.positive("naturalFrequency", input.naturalFrequency)
            com.civileg.app.domain.calculations.InputGuard.inRange("dampingRatio", input.dampingRatio, 0.001, 0.1)
        }
        // SBC 301-CR-2018, MWFRS Directional Procedure, enclosed / partially enclosed rigid or flexible building (see SbcWind301 for page cites).
        // Interpretation (labelled): building width = dimension normal to the wind (B), building depth = dimension parallel to the wind (L).
        // Terrain mapping to the code exposure is in exposureFor().
        // SBC 301 takes the risk category through the ultimate wind speed V, which the page takes as a site fact, so no
        // separate importance factor is applied here.
        val exposure = exposureFor(input.terrainCategory)
        val v = input.basicWindSpeed
        val kzt = input.topographyFactor
        val h = input.buildingHeight
        val bAcross = input.buildingWidth
        val lAlong = input.buildingDepth
        val floorHeight = h / input.numberOfFloors

        // One terrain model: Kz is computed once per level from the SBC 301 exposure and drives both Vz and qz,
        // so the factor printed beside a pressure is the factor that produced it.
        val kzPerFloor = (1..input.numberOfFloors).map { i -> SbcWind301.kz(exposure, i * floorHeight) }
        val zVsHeightProfile = kzPerFloor.mapIndexed { idx, kz ->
            val z = (idx + 1) * floorHeight
            z to v * sqrt(kz * kzt * SbcWind301.KD_BUILDING_MWFRS)
        }
        val gustFactor = if (input.isFlexibleStructure)
            SbcWind301.gustFlexible(exposure, v, h, bAcross, lAlong, input.naturalFrequency, input.dampingRatio)
        else SbcWind301.G_RIGID
        // The sheet states which basis produced the gust factor. G = 0.85 is the rigid value (26.9.1) and holds
        // only while the building is rigid; Gf (26.9.5) is the flexible value that depends on n1 and damping.
        val gustFactorBasis = if (input.isFlexibleStructure)
            java.lang.String.format(
                java.util.Locale.US,
                "Flexible: Gf = %.3f from %s Eq. 26-12 to 26-18 (n1 = %.2f Hz, damping = %.3f)",
                gustFactor, tableStandard, input.naturalFrequency, input.dampingRatio
            )
        else "Rigid: G = 0.85 ($tableStandard 26.9.1)"

        val kzAtTop = SbcWind301.kz(exposure, h)
        // Printed with the substitution filled in: a stated number with nothing beside it cannot be checked,
        // and the numbers come from the exposure constants the enum already carries (Table 26-2). The line ends
        // at the precision the Kz column and the PDF row print, so the sheet never shows two unexplained values
        // for the same Kz.
        val kzBasis = java.lang.String.format(
            java.util.Locale.US,
            "Kz = 2.01 (%.1f/%.0f)^(2/%.1f) = %.4f, %.2f to two places, exposure %s (%s Table 26-2; Table 27-2 note 1)",
            SbcWind301.kzHeight(exposure, h), exposure.zg, exposure.alpha, kzAtTop, kzAtTop, exposure.label, tableStandard
        )
        val qh = SbcWind301.qzFromKz(kzAtTop, v, kzt)
        val cpLee = SbcWind301.cpLeeward(lAlong / bAcross)
        val roofTheta = if (input.roofType == RoofType.FLAT) 0.0 else input.roofSlope
        val roofCp = SbcWind301.cpRoofMostNegative(roofTheta, h / lAlong)
        val cpRoof = roofCp.value
        // Printed with the angle and the h/L row the figure was read at, because the figure's rows stop at 0.25 and
        // 1.0 and a building outside them is read at the end row. Stating it lets a reader see that the number sits
        // at the limit of what the figure covers instead of having to work it out from a row that is not there.
        val roofCpLine = java.lang.String.format(
            java.util.Locale.US,
            "Roof Cp = %.4f, %s Figure 27-2 most negative at theta = %.1f deg, h/L = %.2f",
            cpRoof, tableStandard, roofTheta, roofCp.hOverLUsed
        )
        val roofCpBasis = if (roofCp.hOverLAtLimit)
            java.lang.String.format(
                java.util.Locale.US,
                "%s (%.2f as entered: h/L is at the limit of the figure's 0.25 to 1.0 rows). Area reduction not applied",
                roofCpLine, roofCp.hOverLEntered
            )
        else "$roofCpLine. Area reduction not applied"
        val gcpi = if (input.openingsInWindward) SbcWind301.GCPI_PARTIALLY_ENCLOSED else SbcWind301.GCPI_ENCLOSED
        val internalPressure = qh * gcpi

        val extWindTop = SbcWind301.qz(exposure, h, v, kzt) * gustFactor * SbcWind301.CP_WINDWARD
        val extLee = qh * gustFactor * cpLee
        val extSide = qh * gustFactor * SbcWind301.CP_SIDE
        val extRoof = qh * gustFactor * cpRoof

        val pressureDistribution = zVsHeightProfile.mapIndexed { idx, (z, vz) ->
            val kz = kzPerFloor[idx]
            val qzz = SbcWind301.qzFromKz(kz, v, kzt)
            val ext = qzz * gustFactor * SbcWind301.CP_WINDWARD
            WindPressureAtHeight(z, vz, qzz, ext, internalPressure, ext - internalPressure, kz)
        }
        // Whole-building force: windward (qz G Cp) minus leeward (qh G Cp), internal pressure cancels. Tributary height = floor height, z = top of floor.
        var baseShear = 0.0
        var moment = 0.0
        for (pd in pressureDistribution) {
            val f = (pd.externalPressure - extLee) * bAcross * floorHeight
            baseShear += f
            moment += f * (pd.height - floorHeight / 2.0)
        }
        // 27.1.5.1: not less than 0.8 kN/m2 on the wall area (roof area term not included: no roof area basis here).
        val minShear = SbcWind301.MIN_WALL_KN_M2 * bAcross * h
        if (baseShear < minShear) {
            moment *= minShear / baseShear
            baseShear = minShear
        }
        return WindLoadResult(
            codeBasis = standard,
            designWindSpeed = zVsHeightProfile.lastOrNull()?.second ?: 0.0,
            designWindPressure = qh,
            exposureLabel = "Exposure ${exposure.label} ($tableStandard Table 26-2)",
            kzAtTop = kzAtTop,
            kzBasis = kzBasis,
            gustFactor = gustFactor,
            gustFactorBasis = gustFactorBasis,
            // The constant carries SBC's name because SBC 301 is the print it was read from; the ACI setting runs
            // the same figure in ASCE 7-16 and says so.
            cpBasis = if (code == DesignCode.SBC) SbcWind301.CP_BASIS
            else SbcWind301.CP_BASIS.replace("SBC 301", "ASCE 7"),
            roofCpBasis = roofCpBasis,
            externalPressureWindward = extWindTop,
            externalPressureLeeward = extLee,
            externalPressureSide = extSide,
            externalPressureRoof = extRoof,
            internalPressure = internalPressure,
            netPressureWindward = extWindTop - internalPressure,
            netPressureLeeward = extLee + internalPressure,
            totalBaseShear = baseShear,
            overturningMoment = moment,
            zVsHeightProfile = zVsHeightProfile,
            pressureDistribution = pressureDistribution
        )
    }

    // ----------------------------------------------------------
    // External pressure coefficient Cp
    // ----------------------------------------------------------
    // The MWFRS Cp values are the rectangular enclosed-building values of SBC 301 Figure 27-2, applied in
    // calculate(): windward +0.8 (CP_WINDWARD), side -0.7 (CP_SIDE), leeward by L/B (cpLeeward) and the most
    // negative roof value (cpRoofMostNegative). There is no circular or L-shaped coefficient path. The page used
    // to offer a building-shape selector that reached no arithmetic; it was removed rather than left inert, and
    // the result sheet now states the rectangular basis (SbcWind301.CP_BASIS).

    // ----------------------------------------------------------
    // Internal pressure coefficient Cpi
    // ----------------------------------------------------------

    /**
     * Internal pressure coefficient:
     *   ±0.5 when there are dominant openings on the windward face
     *   ±0.2 when the building is generally enclosed
     */
    fun getInternalPressureCoefficient(openings: Boolean): Double {
        return if (openings) 0.5 else 0.2
    }

    // ----------------------------------------------------------
    // Base shear calculation
    // ----------------------------------------------------------

    /**
     * Total base shear: sum of (|p_windward| + |p_leeward|) × width × floorHeight
     * per AISC/ASCE: F = (Cp_w - Cp_l)*pz*Area حيث Cp_l سالب
     */
    fun calculateBaseShear(
        pressures: List<WindPressureAtHeight>,
        leewardPressures: List<Double>? = null,
        width: Double,
        floorHeight: Double
    ): Double {
        var totalShear = 0.0
        for (i in pressures.indices) {
            val tribHeight = floorHeight
            val pw = abs(pressures[i].netPressure)
            val pl = leewardPressures?.getOrNull(i)?.let { abs(it) } ?: 0.0
            // إذا توفر leeward نجمعه، وإلا نستخدم تقدير 1.3× windward كحد أدنى محافظ
            val totalP = if (leewardPressures != null) pw + pl else pw * 1.3
            totalShear += totalP * width * tribHeight
        }
        return totalShear
    }

    // ----------------------------------------------------------
    // Overturning moment calculation
    // ----------------------------------------------------------

    /**
     * Overturning moment about the base: sum of (shear_i × height_i)
     * where shear_i is the force at each floor level and height_i is
     * the height of that floor above the base.
     */
    fun calculateOverturningMoment(shearPerFloor: List<Pair<Double, Double>>): Double {
        var moment = 0.0
        for ((height, shear) in shearPerFloor) {
            moment += abs(shear) * height
        }
        return moment
    }

    // ============================================================
    // Utility: along-wind displacement for flexible structures
    // ============================================================

    /**
     * Approximate tip displacement x_H for a cantilever building
     * under wind load:
     *   x_H = Gf * ρ * Vz² * Cd * A * H³ / (3 * E * I_eff)
     * Simplified: returns in mm given assumed stiffness.
     */
    fun estimateTipDisplacement(
        input: WindLoadInput,
        result: WindLoadResult,
        stiffnessEI: Double // kN·m²
    ): Double {
        if (!input.isFlexibleStructure || stiffnessEI <= 0) return 0.0
        // Simplified: F = total base shear, x = F*H³/(3*EI) for cantilever
        val force = result.totalBaseShear
        val h = input.buildingHeight
        return (force * h.pow(3) / (3.0 * stiffnessEI)) * 1000.0 // mm
    }
}
