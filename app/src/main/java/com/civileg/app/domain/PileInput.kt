package com.civileg.app.domain

/**
 * Pile foundation design input parameters.
 * Supports driven, bored, CFA, and micropile types
 * with clay, sand, rock, and mixed soil types.
 */
data class PileInput(
    val pileType: PileType = PileType.BORED,
    val pileDiameter: Double = 600.0,       // mm
    val pileLength: Double = 15.0,          // m
    val numberOfPiles: Int = 4,
    val spacing: Double = 3.0,              // x diameter
    val axialLoad: Double = 2000.0,         // kN
    val lateralLoad: Double = 100.0,        // kN
    val momentLoad: Double = 50.0,          // kN.m
    val fcu: Double = 30.0,                 // MPa
    val fy: Double = 400.0,                 // MPa
    val fyp: Double = 400.0,                // MPa (pile rebar)
    val soilType: SoilType = SoilType.CLAY,
    val cu: Double = 50.0,                  // kPa (undrained shear strength for clay)
    val phi: Double = 30.0,                 // degrees (friction angle for sand)
    val gammaSoil: Double = 18.0,           // kN/m3
    val waterTableDepth: Double = 5.0,      // m
    val embedmentDepth: Double = 1.5,       // m (into bearing layer)
    val safetyFactor: Double = 3.0,
    val pileGroupPattern: String = "2x2",
    val eccentricityX: Double = 0.0,        // m
    val eccentricityY: Double = 0.0,        // m
    val scourDepth: Double = 0.0,           // m
    // Pile cap inputs
    val capConcreteCover: Double = 75.0,    // mm
    val columnWidth: Double = 400.0,        // mm
    val columnLength: Double = 400.0,       // mm
    // PILE-FOS-1: load case that sets the factor of safety on the static capacity (the design reference)
    val loadCase: PileLoadCase = PileLoadCase.NORMAL
) {
    /**
     * Factor of safety used for Qall = Qult / FOS. NORMAL (D+L) uses the safetyFactor input (default 3.0, the design reference);
     * WIND (2.5) and SEISMIC (2.0) use the book values of their load case.
     */
    val effectiveSafetyFactor: Double
        get() = if (loadCase == PileLoadCase.NORMAL) safetyFactor else loadCase.fos
}

/** Load case for the pile factor of safety. the design reference printed: D+L 3.0, wind/secondary 2.5, seismic 2.0. */
enum class PileLoadCase(val fos: Double) {
    NORMAL(3.0), WIND(2.5), SEISMIC(2.0)
}

enum class PileType {
    DRIVEN {
        override val displayName: String = "Driven Pile"
        override val alpha: Double = 1.0
        override val betaFactor: Double = 0.7
        override val kHc: Double = 1.0
    },
    BORED {
        override val displayName: String = "Bored Pile"
        // PILE-ALPHA-1: the design reference: alpha = 0.35 for bored piles in clay (was 0.5, unsourced)
        override val alpha: Double = 0.35
        override val betaFactor: Double = 0.5
        override val kHc: Double = 0.7
    },
    CFA {
        override val displayName: String = "CFA Pile"
        override val alpha: Double = 0.7
        override val betaFactor: Double = 0.6
        override val kHc: Double = 0.8
    },
    MICROPILE {
        override val displayName: String = "Micropile"
        override val alpha: Double = 0.4
        override val betaFactor: Double = 0.4
        override val kHc: Double = 0.7
    };

    abstract val displayName: String
    abstract val alpha: Double      // adhesion factor for clay
    abstract val betaFactor: Double // displacement factor for sand
    /**
     * K_HC, earth-pressure coefficient on the shaft, compression loading. the design reference
     * printed table 4-6: displacement pile 1.0 to 1.5; bored (small-diameter boring) pile 0.7 to 1.5.
     * Lower bound of the book range is used (conservative for capacity, the book gives no selection rule).
     * CFA 0.8 is inside the bored range (app value, CFA is not a table row).
     */
    abstract val kHc: Double
}

enum class SoilType {
    CLAY {
        override val displayName: String = "Clay"
    },
    SAND {
        override val displayName: String = "Sand"
    },
    ROCK {
        override val displayName: String = "Rock"
    },
    MIXED {
        override val displayName: String = "Mixed Soil"
    };

    abstract val displayName: String
}

/**
 * Additional input parameters for pile cap design.
 */
data class PileCapInput(
    val axialLoad: Double,             // kN (total on pile cap)
    val momentX: Double = 0.0,         // kN.m
    val momentY: Double = 0.0,         // kN.m
    val lateralLoad: Double = 0.0,     // kN
    val numberOfPiles: Int = 4,
    val pileDiameter: Double = 600.0,  // mm
    val pileSpacing: Double = 1800.0,  // mm
    val columnWidth: Double = 400.0,   // mm
    val columnLength: Double = 400.0,  // mm
    val fcu: Double = 30.0,            // MPa
    val fy: Double = 400.0,            // MPa
    val cover: Double = 75.0,          // mm
    val pileGroupPattern: String = "2x2",
    val eccentricityX: Double = 0.0,   // m
    val eccentricityY: Double = 0.0    // m
)

/**
 * Additional input parameters for pile group analysis.
 */
data class PileGroupInput(
    val numberOfPiles: Int = 4,
    val pileDiameter: Double = 600.0,  // mm
    val spacing: Double = 3.0,         // x diameter
    val pattern: String = "2x2",
    val soilType: SoilType = SoilType.CLAY,
    val pileLength: Double = 15.0,     // m
    val pileType: PileType = PileType.BORED,
    // PILE-GROUP-EFF-1: the single-pile capacity used for the group was built from hardcoded
    // soil parameters (cu 50, phi 30, gamma 18, SF 3), so the group capacity ignored the user's
    // soil inputs entirely. These carry the real inputs through to the single-pile calculation.
    val cu: Double = 50.0,             // kPa
    val phi: Double = 30.0,            // degrees
    val gammaSoil: Double = 18.0,      // kN/m3
    val safetyFactor: Double = 3.0
)

/**
 * Pile spacing check, a visible warning (not a block).
 * the design reference printed: S_min = 3d friction pile, 2.5d end-bearing pile, 2d pile
 * resting on rock, 3d when the pile type is unknown; S_max = 6d. Here: rock 2d; every other soil 3d (the friction
 * pile value, the book's choice when the type is unknown; the 2.5d end-bearing case needs the user to say the
 * pile is end bearing, which the input does not carry); S_max 6d.
 * Returns one warning per violated limit, or an empty list.
 */
fun pileSpacingWarnings(input: PileInput): List<String> {
    if (input.numberOfPiles <= 1) return emptyList()
    val d = input.pileDiameter
    val s = input.spacing * d  // mm centre to centre
    val minFactor = if (input.soilType == SoilType.ROCK) 2.0 else 3.0
    val out = mutableListOf<String>()
    if (input.spacing < minFactor) {
        out.add(
            "Pile spacing %.1f d (%.0f mm) is below the minimum %.1f d (the design reference: 3d friction pile, 2d on rock)"
                .format(java.util.Locale.US, input.spacing, s, minFactor)
        )
    }
    if (input.spacing > 6.0) {
        out.add(
            "Pile spacing %.1f d (%.0f mm) is above the maximum 6 d (the design reference)"
                .format(java.util.Locale.US, input.spacing, s)
        )
    }
    return out
}

/**
 * Single-pile geotechnical capacity in clay and sand per the design reference.
 * Shared by the ECP, SBC and ACI engines: none of the three concrete codes gives a geotechnical capacity method
 * (SBC 304-CR-18 and ACI 318-14 are structural concrete codes), so the book applies to all of them.
 *  - clay: Fs = alpha * c, max 100 kN/m2, alpha 0.35 bored; driven: Ca from table 4-4; qb = 9 c
 *  - sand: Fs = K_HC sigma' tan(3/4 phi), sigma' at mid length, K_HC table 4-6;
 *          qb = q Nq, Nq table 4-5, phi' = (phi+40)/2 driven, phi-3 bored
 * App values (not in the book): CFA 0.7 and micropile 0.4 clay alpha, CFA K_HC 0.8, CFA/micropile phi' rule,
 * Nq clamps 15 (phi' <= 25) and 150 (phi' >= 40), end-bearing embedment factor min(embedment/5D, 1) for clay and sand.
 */
object BookPileGeotech {
    const val MAX_UNIT_SHAFT = 100.0  // kN/m2
    const val NC = 9.0                //

    fun clayUnitAdhesion(pileType: PileType, cu: Double): Double {
        if (pileType == PileType.DRIVEN) {
            val c = doubleArrayOf(0.0, 12.5, 25.0, 50.0, 100.0, 200.0)
            val ca = doubleArrayOf(0.0, 12.5, 24.0, 37.5, 47.5, 65.0)
            if (cu >= c.last()) return ca.last()
            for (i in 1 until c.size) {
                if (cu <= c[i]) return ca[i - 1] + (ca[i] - ca[i - 1]) * (cu - c[i - 1]) / (c[i] - c[i - 1])
            }
        }
        return kotlin.math.min(pileType.alpha * cu, MAX_UNIT_SHAFT)
    }

    fun nqTable45(phiPrime: Double): Double {
        val ph = doubleArrayOf(25.0, 30.0, 35.0, 40.0)
        val nq = doubleArrayOf(15.0, 30.0, 75.0, 150.0)
        if (phiPrime <= ph.first()) return nq.first()
        if (phiPrime >= ph.last()) return nq.last()
        for (i in 1 until ph.size) {
            if (phiPrime <= ph[i]) return nq[i - 1] + (nq[i] - nq[i - 1]) * (phiPrime - ph[i - 1]) / (ph[i] - ph[i - 1])
        }
        return nq.last()
    }

    /** Returns (shaft kN, end bearing kN) for a pile of length L (m), diameter D (m) in clay. */
    fun clay(input: PileInput, D: Double, L: Double): Pair<Double, Double> {
        val perimeter = Math.PI * D
        val area = Math.PI * D * D / 4.0
        val shaft = clayUnitAdhesion(input.pileType, input.cu) * perimeter * L
        val embedmentFactor = kotlin.math.min(input.embedmentDepth / (5.0 * D), 1.0)
        return Pair(shaft, NC * input.cu * area * embedmentFactor)
    }

    /** Returns (shaft kN, end bearing kN) for a pile of length L (m), diameter D (m) in sand. */
    fun sand(input: PileInput, D: Double, L: Double): Pair<Double, Double> {
        val perimeter = Math.PI * D
        val area = Math.PI * D * D / 4.0
        val gamma = input.gammaSoil
        val gammaSub = gamma - 9.81
        val wt = input.waterTableDepth
        fun sig(z: Double) = if (z <= wt) gamma * z else gamma * wt + gammaSub * (z - wt)
        val delta = 0.75 * input.phi * Math.PI / 180.0
        val fs = input.pileType.kHc * sig(L / 2.0) * kotlin.math.tan(delta)
        val phiPrime = if (input.pileType == PileType.DRIVEN) (input.phi + 40.0) / 2.0 else input.phi - 3.0
        val embedmentFactor = kotlin.math.min(input.embedmentDepth / (5.0 * D), 1.0)
        return Pair(fs * perimeter * L, nqTable45(phiPrime) * sig(L) * area * embedmentFactor)
    }
}

/**
 * Pile concrete working-stress check. the design reference printed: Qall(pile) = A_pile x F_co,
 * F_co = axial compressive strength of concrete = 4.0 to 5.0 N/mm2 (the book's worked examples use 4.5, and 5.0).
 * The lower bound 4.0 N/mm2 is used (conservative; the book gives no rule to choose inside the range).
 * Demand is the service load on one pile including dragload (kN). Returns demand / (A_pile x 4.0 N/mm2).
 */
fun pileConcreteWorkingUtil(pileDiameterMm: Double, demandPerPileKn: Double): Double {
    val areaMm2 = Math.PI * pileDiameterMm * pileDiameterMm / 4.0
    val capacityKn = areaMm2 * PILE_CONCRETE_FCO_N_MM2 / 1000.0
    return if (capacityKn > 0.0) demandPerPileKn / capacityKn else 0.0
}

const val PILE_CONCRETE_FCO_N_MM2 = 4.0  // the design reference lower bound of 4.0 to 5.0


/**
 * PILE-NA-1: ROCK and MIXED single-pile capacity use app formulas with no printed source (rock socket 0.2 cu / 5 cu,
 * MIXED 40/60 split with beta and Nq terms). The numbers stay on the page as information, but the axial capacity check
 * is NOT ASSESSED: it never passes, never fails the design and is left out of the utilisation. Failed checks that have a
 * source (cap shear, settlement, lateral, steel, concrete working stress) still decide the verdict.
 */
val PileInput.capacityNotAssessed: Boolean
    get() = soilType == SoilType.ROCK || soilType == SoilType.MIXED

const val PILE_CAPACITY_NOT_ASSESSED_NOTE =
    "NOT ASSESSED: axial capacity for rock and mixed soil has no sourced method in the app (informational value only, not a pass and not in the utilisation)"


/**
 * PILE-LF-1: the pile cap and the pile shaft steel are checked on factored loads. The printed load combinations that
 * apply to dead plus live service load are ECP 203-2025 Eq [3-1] and SBC 304-CR-18 Table 5.3.1.
 * Wind and earthquake combinations need W or E, which PileInput does not carry, so for the WIND and SEISMIC load cases
 * the cap checks and the shaft steel check have no cited combination: they are NOT ASSESSED (shown, never a pass, never a failure, not in the
 * utilisation).
 */
val PileInput.capLoadCombinationAssessed: Boolean
    get() = loadCase == PileLoadCase.NORMAL

/**
 * PILE-C2: pile-centre spacing of 3 diameters or less puts the cap in the deep-beam (strut-and-tie)
 * regime (ECP 203-2025 6-7-2-7-4, beam model allowed only above 3D by 6-7-2-7-2-4). Strut-and-tie is
 * not implemented on this page, so in that regime the cap checks are NOT ASSESSED.
 */
const val PILE_CAP_STRUT_TIE_NOTE =
    "NOT ASSESSED: at pile-centre spacing of 3 pile diameters or less the cap works as a deep beam and needs a strut-and-tie model, which is not implemented on this page; the cap checks are never a pass, never a failure, and stay out of the utilisation"

const val PILE_CAP_NOT_ASSESSED_NOTE =
    "NOT ASSESSED: pile cap and pile shaft steel checks for the wind and seismic load cases need W or E in the load combination, which the app has no input for (informational values only, not a pass and not in the utilisation)"
