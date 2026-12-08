package com.civileg.app.utils

import kotlin.math.*

// ============================================================
// Enumerations
// ============================================================

enum class TerrainCategory(val label: String, val powerExponent: Double, val description: String) {
    SEA_COAST("Sea Coast", 0.10, "Open sea coast with no obstructions"),
    OPEN_TERRAIN("Open Terrain", 0.14, "Open terrain with few obstructions"),
    SUBURBAN("Suburban", 0.22, "Suburban and industrial areas"),
    URBAN("Urban", 0.33, "Urban areas with closely spaced obstructions")
}

enum class BuildingShape(val label: String) {
    RECTANGULAR("Rectangular"),
    CIRCULAR("Circular"),
    L_SHAPED("L-Shaped")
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
    val buildingShape: BuildingShape = BuildingShape.RECTANGULAR,
    val roofType: RoofType = RoofType.FLAT,
    val roofSlope: Double = 0.0,             // degrees (for pitched roofs)
    val importanceFactor: Double = 1.0,      // k1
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
    val designWindSpeed: Double,             // Vz at top (m/s)
    val designWindPressure: Double,          // pz at top (kN/m²)
    val gustFactor: Double,                  // Gf
    val gustFactorBasis: String,             // which basis produced Gf: rigid G = 0.85 or flexible Eq 26-12..26-18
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
    val netPressure: Double                  // kN/m²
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
private const val REFERENCE_HEIGHT = 10.0       // m (for terrain multipliers)
private const val MIN_CALCULATION_HEIGHT = 1.0  // m (minimum z for k2)

// Terrain roughness parameters: (power exponent, gradient height in m)
private val TERRAIN_PARAMS = mapOf(
    TerrainCategory.SEA_COAST to Pair(0.10, 250.0),
    TerrainCategory.OPEN_TERRAIN to Pair(0.14, 300.0),
    TerrainCategory.SUBURBAN to Pair(0.22, 350.0),
    TerrainCategory.URBAN to Pair(0.33, 400.0)
)

// ============================================================
// WindLoadCalculator
// ============================================================

class WindLoadCalculator {

    // ----------------------------------------------------------
    // Public API
    // ----------------------------------------------------------

    /**
     * Full wind load calculation per standard provisions.
     * Uses power-law velocity profile, gust factors, and
     * pressure coefficients for rectangular buildings.
     */
    fun calculate(input: WindLoadInput): WindLoadResult {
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
        // Terrain mapping to the code exposure is the user's selection approximated: sea coast -> D, open -> C, suburban and urban -> B.
        // The importance factor k1 is not applied: SBC 301 takes the risk category into account through the ultimate wind speed V (26.5).
        val exposure = when (input.terrainCategory) {
            TerrainCategory.SEA_COAST -> SbcExposure.D
            TerrainCategory.OPEN_TERRAIN -> SbcExposure.C
            TerrainCategory.SUBURBAN, TerrainCategory.URBAN -> SbcExposure.B
        }
        val v = input.basicWindSpeed
        val kzt = input.topographyFactor
        val h = input.buildingHeight
        val bAcross = input.buildingWidth
        val lAlong = input.buildingDepth
        val floorHeight = h / input.numberOfFloors

        val zVsHeightProfile = (1..input.numberOfFloors).map { i ->
            val z = i * floorHeight
            z to v * sqrt(SbcWind301.kz(exposure, z) * kzt * SbcWind301.KD_BUILDING_MWFRS)
        }
        val gustFactor = if (input.isFlexibleStructure)
            SbcWind301.gustFlexible(exposure, v, h, bAcross, lAlong, input.naturalFrequency, input.dampingRatio)
        else SbcWind301.G_RIGID
        // The sheet states which basis produced the gust factor. G = 0.85 is the rigid value (26.9.1) and holds
        // only while the building is rigid; Gf (26.9.5) is the flexible value that depends on n1 and damping.
        val gustFactorBasis = if (input.isFlexibleStructure)
            java.lang.String.format(
                java.util.Locale.US,
                "Flexible: Gf = %.3f from SBC 301 Eq. 26-12 to 26-18 (n1 = %.2f Hz, damping = %.3f)",
                gustFactor, input.naturalFrequency, input.dampingRatio
            )
        else "Rigid: G = 0.85 (SBC 301 26.9.1)"

        val qh = SbcWind301.qz(exposure, h, v, kzt)
        val cpLee = SbcWind301.cpLeeward(lAlong / bAcross)
        val cpRoof = SbcWind301.cpRoofMostNegative(if (input.roofType == RoofType.FLAT) 0.0 else input.roofSlope, h / lAlong)
        val gcpi = if (input.openingsInWindward) SbcWind301.GCPI_PARTIALLY_ENCLOSED else SbcWind301.GCPI_ENCLOSED
        val internalPressure = qh * gcpi

        val extWindTop = SbcWind301.qz(exposure, h, v, kzt) * gustFactor * SbcWind301.CP_WINDWARD
        val extLee = qh * gustFactor * cpLee
        val extSide = qh * gustFactor * SbcWind301.CP_SIDE
        val extRoof = qh * gustFactor * cpRoof

        val pressureDistribution = zVsHeightProfile.map { (z, vz) ->
            val qzz = SbcWind301.qz(exposure, z, v, kzt)
            val ext = qzz * gustFactor * SbcWind301.CP_WINDWARD
            WindPressureAtHeight(z, vz, qzz, ext, internalPressure, ext - internalPressure)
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
            designWindSpeed = zVsHeightProfile.lastOrNull()?.second ?: 0.0,
            designWindPressure = qh,
            gustFactor = gustFactor,
            gustFactorBasis = gustFactorBasis,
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
    // Terrain height multiplier k2
    // ----------------------------------------------------------

    /**
     * Power-law terrain multiplier: k2 = (z / z_ref) ^ alpha
     * where alpha is the terrain roughness exponent.
     * For z < z_ref, linear interpolation from ground level.
     * For z <= 0, returns a small positive value.
     */
    fun getTerrainHeightMultiplier(terrain: TerrainCategory, height: Double): Double {
        val params = TERRAIN_PARAMS[terrain] ?: TERRAIN_PARAMS[TerrainCategory.SUBURBAN]!!
        val alpha = params.first
        val gradientHeight = params.second

        val z = height.coerceAtLeast(0.0)

        return when {
            z <= MIN_CALCULATION_HEIGHT -> {
                // Linear ramp from 0 at ground to k2 at MIN_CALCULATION_HEIGHT
                val k2AtMin = (MIN_CALCULATION_HEIGHT / REFERENCE_HEIGHT).pow(alpha)
                k2AtMin * (z / MIN_CALCULATION_HEIGHT)
            }
            z <= REFERENCE_HEIGHT -> {
                (z / REFERENCE_HEIGHT).pow(alpha)
            }
            z <= gradientHeight -> {
                (z / REFERENCE_HEIGHT).pow(alpha)
            }
            else -> {
                // Above gradient height → use gradient height value (constant)
                (gradientHeight / REFERENCE_HEIGHT).pow(alpha)
            }
        }
    }

    // ----------------------------------------------------------
    // External pressure coefficient Cp
    // ----------------------------------------------------------

    /**
     * Returns the external pressure coefficient Cp for the given surface.
     *
     * Surface options: "windward", "leeward", "side", "roof"
     *
     * Rectangular buildings (IS 875-3 / ASCE 7 style):
     *   Windward: +0.8 (h/w <= 1), +0.7 (h/w > 1)
     *   Leeward: -0.5 base, varies with h/d
     *   Side: -0.7
     *   Roof flat: -0.7 to -1.2 by zone
     *   Roof pitched < 10°: -0.7 (windward slope), -0.5 (leeward slope)
     *   Roof pitched 10-30°: varies
     *
     * Circular: reduced coefficients per codes
     * L-shaped: conservative rectangular values with shape factor
     */
    fun getExternalPressureCoefficient(
        surface: String,
        shape: BuildingShape,
        hwdRatio: Double,
        roofSlope: Double
    ): Double {
        val shapeFactor = when (shape) {
            BuildingShape.RECTANGULAR -> 1.0
            BuildingShape.CIRCULAR -> 0.8   // reduced drag
            BuildingShape.L_SHAPED -> 1.1   // increased turbulence
        }

        val cp = when (surface.lowercase()) {
            "windward" -> getWindwardCp(hwdRatio)
            "leeward" -> getLeewardBaseCp(hwdRatio)
            "side" -> getSideCp(hwdRatio)
            "roof" -> getRoofCp(roofSlope, hwdRatio)
            else -> 0.8
        }

        return cp * shapeFactor
    }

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
    // Gust factor Gf
    // ----------------------------------------------------------

    /**
     * Calculates the gust factor for the design.
     *
     * For rigid structures: Gf = 1 + g_f * r * sqrt(B(1 + β_f²))
     * Simplified approach based on IS 875-3 / ASCE 7:
     *   - Rigid: Gf = 1 + 0.25 * sqrt(B)   (simplified)
     *   - Flexible: accounts for dynamic amplification near natural frequency
     *
     * Where:
     *   B = background turbulence factor (depends on terrain and building size)
     *   g_f = peak factor ≈ 3.5
     *   r = roughness factor
     *   β_f = damping ratio
     */
    fun calculateGustFactor(input: WindLoadInput): Double {
        val terrain = input.terrainCategory
        val h = input.buildingHeight
        val b = input.buildingWidth

        // Background turbulence factor
        val backgroundFactor = calculateBackgroundFactor(terrain, h, b)

        return if (input.isFlexibleStructure) {
            // Dynamic gust factor for flexible structures
            val gf = 3.5   // peak factor
            val beta = input.dampingRatio
            val fn = input.naturalFrequency

            // Size reduction factor
            val Lz = calculateIntegralLengthScale(terrain, h)
            val bOverLz = b / Lz
            val sizeReduction = (1.0 / (1.0 + 18.0 * bOverLz)).coerceIn(0.2, 1.0)

            // Resonant response factor
            val resonanceFactor = if (fn > 0) {
                val n0Lz = fn * Lz / h
                val E = 1.0 / (1.0 + 0.833 * n0Lz.pow(2))
                val Rn = (7.47 * n0Lz * sqrt(E) / (1.0 + 10.0 * beta)).coerceAtLeast(0.0)
                sizeReduction + Rn * gf
            } else {
                sizeReduction + gf * sqrt(backgroundFactor)
            }

            1.0 + gf * sqrt(backgroundFactor) * sizeReduction
        } else {
            // Simplified gust factor for rigid structures
            // Gf ≈ 1 + g * r * sqrt(B)
            val peakFactor = 3.5
            val turbulenceIntensity = getTurbulenceIntensity(terrain, h)
            val gfRigid = 1.0 + peakFactor * turbulenceIntensity * sqrt(backgroundFactor)
            gfRigid.coerceIn(1.5, 3.0)
        }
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
    // Private helpers – External pressure coefficients
    // ============================================================

    private fun getWindwardCp(hOverW: Double): Double {
        // Windward wall Cp: +0.8 for h/w <= 1, +0.7 for h/w > 1
        // Linear interpolation for intermediate ratios
        return if (hOverW <= 1.0) {
            0.8
        } else if (hOverW <= 2.0) {
            // Linear interpolation from 0.8 to 0.7
            0.8 - 0.1 * (hOverW - 1.0)
        } else {
            0.7
        }
    }

    private fun getLeewardBaseCp(hOverW: Double): Double {
        // Leeward base Cp: -0.5 for typical h/w ratios
        return if (hOverW <= 0.5) {
            -0.3
        } else if (hOverW <= 1.0) {
            -0.3 - 0.4 * (hOverW - 0.5) // -0.3 to -0.5
        } else if (hOverW <= 2.0) {
            -0.5
        } else {
            -0.6
        }
    }

    /**
     * Interpolates leeward Cp based on h/d ratio.
     * h/d <= 0.5: -0.3
     * h/d = 1.0:  -0.5
     * h/d = 2.0:  -0.6
     * h/d >= 4.0: -0.75
     */
    private fun interpolateLeewardCp(hOverD: Double, baseCp: Double): Double {
        return when {
            hOverD <= 0.5 -> -0.3
            hOverD <= 1.0 -> -0.3 - 0.4 * (hOverD - 0.5)   // -0.3 to -0.5
            hOverD <= 2.0 -> -0.5 - 0.1 * (hOverD - 1.0)   // -0.5 to -0.6
            hOverD <= 4.0 -> -0.6 - 0.075 * (hOverD - 2.0) // -0.6 to -0.75
            else -> -0.75
        }
    }

    private fun getSideCp(hOverW: Double): Double {
        // Side wall: -0.7 uniformly for rectangular buildings
        // For tall slender buildings, slightly more suction at top
        return if (hOverW <= 2.0) {
            -0.7
        } else {
            -0.7 - 0.05 * (hOverW - 2.0).coerceAtMost(1.0) // up to -0.75
        }
    }

    /**
     * Roof Cp depends on roof type and slope:
     * - Flat: zone-dependent, here we use the most critical zone (-1.2 at corners, -0.7 mid)
     *   Average: -0.8 for general design
     * - Gabled/Hip < 10°: -0.7 windward slope, -0.5 leeward slope → average -0.6
     * - Gabled/Hip 10-30°: linearly varying from -0.5 to +0.2 windward, -0.5 leeward
     */
    private fun getRoofCp(roofSlope: Double, hOverW: Double): Double {
        // Normalize slope to 0-90 range
        val slope = roofSlope.coerceIn(0.0, 90.0)

        return if (slope < 10.0) {
            // Nearly flat to low slope: -0.7 to -0.8
            // More suction at very low slopes
            if (slope < 5.0) {
                -0.8 - 0.04 * (5.0 - slope)  // -0.8 to -1.0
            } else {
                -0.7 - 0.02 * (10.0 - slope)  // -0.7 to -0.8
            }
        } else if (slope <= 30.0) {
            // Medium slope: transition zone
            // Windward slope goes from -0.7 toward +0.2, leeward stays around -0.5
            // Net average effect
            val fraction = (slope - 10.0) / 20.0
            -0.7 + 0.9 * fraction  // -0.7 to +0.2
        } else {
            // Steep slope > 30°: pressure on windward, suction on leeward
            val fraction = ((slope - 30.0) / 60.0).coerceAtMost(1.0)
            0.2 + 0.3 * fraction  // +0.2 to +0.5
        }
    }

    // ============================================================
    // Private helpers – Gust factor components
    // ============================================================

    /**
     * Background turbulence factor B.
     * Depends on terrain category, building height, and width.
     * B ≈ 1 / (1 + 18 * (b + h) / (2 * Lz))
     */
    private fun calculateBackgroundFactor(
        terrain: TerrainCategory,
        height: Double,
        width: Double
    ): Double {
        val Lz = calculateIntegralLengthScale(terrain, height)
        val bPlusH = width + height
        val ratio = bPlusH / (2.0 * Lz)
        return (1.0 / (1.0 + 18.0 * ratio)).coerceIn(0.1, 1.0)
    }

    /**
     * Integral length scale of turbulence Lz.
     * Lz ≈ 100 * (z / 10)^0.25 for suburban terrain, varies by category.
     */
    private fun calculateIntegralLengthScale(terrain: TerrainCategory, height: Double): Double {
        val z = height.coerceAtLeast(10.0)
        val baseFactor = when (terrain) {
            TerrainCategory.SEA_COAST -> 180.0
            TerrainCategory.OPEN_TERRAIN -> 150.0
            TerrainCategory.SUBURBAN -> 100.0
            TerrainCategory.URBAN -> 70.0
        }
        return baseFactor * (z / 10.0).pow(0.25)
    }

    /**
     * Turbulence intensity I(z) at height z.
     * I(z) = k_rough / ln(z / z0)
     * Simplified per terrain category:
     */
    private fun getTurbulenceIntensity(terrain: TerrainCategory, height: Double): Double {
        val z = height.coerceAtLeast(MIN_CALCULATION_HEIGHT)
        val (z0, kRough) = when (terrain) {
            TerrainCategory.SEA_COAST -> 0.002 to 0.14
            TerrainCategory.OPEN_TERRAIN -> 0.03 to 0.17
            TerrainCategory.SUBURBAN -> 0.3 to 0.22
            TerrainCategory.URBAN -> 1.0 to 0.30
        }
        val lnZz0 = ln(z / z0).coerceAtLeast(0.5)
        return (kRough / lnZz0).coerceIn(0.05, 0.40)
    }

    // ============================================================
    // Utility: generate k2 table for a given terrain
    // ============================================================

    /**
     * Returns a list of (height, k2) pairs at standard heights.
     * Useful for displaying the terrain profile.
     */
    fun getK2Table(terrain: TerrainCategory, maxHeight: Double): List<Pair<Double, Double>> {
        val step = if (maxHeight <= 20) 2.0 else if (maxHeight <= 100) 5.0 else 10.0
        val table = mutableListOf<Pair<Double, Double>>()
        var z = step
        while (z <= maxHeight + 0.001) {
            table.add(Pair(z, getTerrainHeightMultiplier(terrain, z)))
            z += step
        }
        return table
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
