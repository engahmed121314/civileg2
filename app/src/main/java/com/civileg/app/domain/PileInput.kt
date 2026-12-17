package com.civileg.app.domain

/**
 * Pile foundation design input parameters.
 * Supports driven, bored, CFA, and micropile types
 * with clay, sand, and rock soil types (PILE-02: the MIXED option was an
 * invented 40/60 capacity split with no printed source; removed).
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
    // PILE-NSF-5: the depth over which settling soil drags on the shaft, measured from the pile head.
    // Three states, and they are not the same thing:
    //   null  = not entered: no dragload is computed and a plain prompt asks for it;
    //   0.0   = no compressible layer above the shaft, a decision the page prints in words;
    //   > 0   = the depth the dragload acts over.
    // The page never assumes this depth, and an empty field is not a depth of zero.
    val settlingLayerDepth: Double? = null,  // m
    val safetyFactor: Double = 3.0,
    val pileGroupPattern: String = "2x2",
    val eccentricityX: Double = 0.0,        // m
    val eccentricityY: Double = 0.0,        // m
    val scourDepth: Double = 0.0,           // m
    // PILE-02: settlement inputs (the settlement method needs them; 0 = not entered, a plain input
    // prompt asks for them and the SAFE verdict stays out of reach until they are)
    val soilModulusEsMpa: Double = 0.0,     // MPa, soil modulus of compressibility Es
    val allowableSettlementMm: Double = 0.0, // mm
    // Pile cap inputs
    val capConcreteCover: Double = 75.0,    // mm
    // The cover to the SHAFT reinforcement, a different quantity from the cap's cover: a cap is cast against blinding
    // and a shaft against soil, so the two differ in the field. The pile page collects it, the shaft design reads it,
    // and no engine holds a copy of the number of its own. 75 mm is the app default the engines carried before this
    // field existed, kept so that no design changes when it is not entered.
    val cover: Double = 75.0,               // mm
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

    /**
     * Nq from the design reference printed table 4-5 (phi' 25/30/35/40 -> 15/30/75/150, linear between).
     * PILE-02: the old clamps (phi' <= 25 -> 15, phi' >= 40 -> 150) had no printed source and are removed:
     * outside the table range there is no sourced value, so this returns null and the page asks for a
     * friction angle inside the table range (a plain input prompt, the verdict stays out of SAFE).
     */
    fun nqTable45(phiPrime: Double): Double? {
        val ph = doubleArrayOf(25.0, 30.0, 35.0, 40.0)
        val nq = doubleArrayOf(15.0, 30.0, 75.0, 150.0)
        if (phiPrime < ph.first() || phiPrime > ph.last()) return null
        for (i in 1 until ph.size) {
            if (phiPrime <= ph[i]) return nq[i - 1] + (nq[i] - nq[i - 1]) * (phiPrime - ph[i - 1]) / (ph[i] - ph[i - 1])
        }
        return nq.last()
    }

    /** phi' used by the Nq table: (phi + 40)/2 driven, phi - 3 otherwise (the design reference). */
    fun phiPrime(pileType: PileType, phi: Double): Double =
        if (pileType == PileType.DRIVEN) (phi + 40.0) / 2.0 else phi - 3.0

    /** Returns (shaft kN, end bearing kN) for a pile of length L (m), diameter D (m) in clay. */
    fun clay(input: PileInput, D: Double, L: Double): Pair<Double, Double> {
        val perimeter = Math.PI * D
        val area = Math.PI * D * D / 4.0
        val shaft = clayUnitAdhesion(input.pileType, input.cu) * perimeter * L
        // PILE-02: the end-bearing embedment factor min(embedment/(5D), 1) had no printed source; removed.
        return Pair(shaft, NC * input.cu * area)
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
        // PILE-02: Nq null (phi' outside the printed table 4-5 range) -> end bearing 0 and a plain input
        // prompt asks for a phi inside the sourced range; the invented embedment factor is removed.
        val nq = nqTable45(phiPrime(input.pileType, input.phi))
        return Pair(fs * perimeter * L, if (nq != null) nq * sig(L) * area else 0.0)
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
 * PILE-02: spacing below the printed minimum keeps the page out of SAFE (it was a visible warning only).
 * the design reference printed: S_min = 3d friction pile, 2d on rock (see pileSpacingWarnings); above 6d stays a warning.
 */
fun pileSpacingBlocksSafety(input: PileInput): Boolean {
    if (input.numberOfPiles <= 1) return false
    val minFactor = if (input.soilType == SoilType.ROCK) 2.0 else 3.0
    return input.spacing < minFactor
}

/**
 * PILE-02: plain input prompts for the inputs the sourced methods need. An empty list means every
 * sourced check can run; a non-empty list keeps the verdict out of SAFE and is shown as-is (no label).
 */
fun pileInputPrompts(input: PileInput): List<String> {
    val out = mutableListOf<String>()
    if (input.soilType != SoilType.ROCK) {
        // PILE-NSF-5: no depth, no dragload - said in words, never a printed zero. A typed 0 is a decision
        // (no compressible layer above the shaft), not a missing answer, so it does not prompt.
        if (input.settlingLayerDepth == null) {
            out.add(
                "Enter the settling-layer depth (m) from the pile head, or 0 if there is no compressible " +
                    "layer above the shaft: without it the dragload is not computed, and the design load " +
                    "carries no negative skin friction"
            )
        }
        if (input.soilModulusEsMpa <= 0.0) {
            out.add("Enter the soil modulus Es (MPa) for the settlement check")
        }
        if (input.allowableSettlementMm <= 0.0) {
            out.add("Enter the allowable settlement (mm) for the settlement check")
        }
    }
    if (input.soilType == SoilType.SAND) {
        val phiPrime = BookPileGeotech.phiPrime(input.pileType, input.phi)
        if (phiPrime < 25.0 || phiPrime > 40.0) {
            out.add(
                "Enter a friction angle whose design value phi' stays inside the end-bearing table range " +
                    "25 to 40 degrees (current phi' = %.1f)".format(java.util.Locale.US, phiPrime)
            )
        }
    }
    // PILE-C2 (pile-02 form): there is no sourced lateral-capacity method for a rock socket, so an
    // entered lateral load on rock cannot be checked; it is a plain prompt and keeps SAFE out of reach.
    if (input.soilType == SoilType.ROCK && input.lateralLoad > 0.0) {
        out.add("A lateral load is entered but no lateral-capacity method is available for a rock socket; the lateral load is not checked")
    }
    return out
}

/**
 * PILE-C2 (pile-02 form): an app rule, not an ECP one. This page does not implement strut-and-tie, so at
 * pile-centre spacing of 3 pile diameters or less it treats the cap as a stocky element, leaves the cap
 * punching, one-way shear and flexure results out of the checks, and keeps the SAFE verdict out of reach;
 * the plain note says why.
 *
 * The 3D threshold is a house rule with no ECP cite. ECP 203-2025 6-7-2-4 permits a pile cap to be designed
 * by a strut-and-tie (space-truss) model (6-7-2-4-1, 6-7-2-4-3), and 6-7-2-4-2 requires the main tie steel to be
 * spread over 1.5 pile diameters about each pile axis where pile centres are more than 3 pile diameters
 * apart. Neither clause makes strut-and-tie a requirement at 3D or less, and neither limits a beam model to
 * spacings above 3D.
 */
fun pileCapNeedsStrutTie(input: PileInput): Boolean = input.spacing <= 3.0

const val PILE_CAP_STRUT_TIE_NOTE =
    "ECP 203-2025 6-7-2-4: a pile cap may be designed by a strut-and-tie (space-truss) model (6-7-2-4-1, 6-7-2-4-3). Where pile centres are more than 3 pile diameters apart, spread the main tie steel over 1.5 pile diameters about each pile axis (6-7-2-4-2)."

/**
 * The app rule that goes with [PILE_CAP_STRUT_TIE_NOTE]: the 3D threshold is this page's, not the code's.
 * Code-neutral on purpose - the ACI and SBC pile pages print this note and no ECP clause.
 */
const val PILE_CAP_APP_RULE_NOTE =
    "This page does not implement strut-and-tie, so at pile-centre spacing of 3 pile diameters or less it applies an app rule of its own, with no code cite: the cap shear and flexure results are not used for the verdict"

/**
 * What the settlement number is, and what it is not. The three engines compute settlement from one soil modulus over the
 * whole shaft, with the consolidation term left at zero and no soil profile: the page collects one Es, one gamma and one
 * cu, and nothing in the app holds layers. The page prints this beside the settlement row so an engineer can see that
 * the number does not account for a layered profile before relying on it. Removing this line means building the layer
 * model, not editing the sentence.
 */
const val PILE_SETTLEMENT_ASSUMPTION =
    "Settlement is computed for one soil modulus over the whole shaft, as entered on the page: the consolidation term is not computed, and a layered soil profile is not modelled. One number per pile is the whole method here"

/**
 * PILE-LAT-1: the conditions the FHWA GEC-9 section 6.5 lateral equations are written for, and the one
 * place this page goes past them. Every engine prints it in the warnings when a lateral row is computed,
 * so it reaches the page and the sheet's notes; a rock socket has no lateral row and does not print it.
 */
const val PILE_LATERAL_GEC9_METHOD_LIMITS =
    "Lateral capacity (FHWA GEC-9 section 6.5): the source's equations are for one short, stiff element with a free head, in one uniform soil and one element diameter, rotating about a point below the tip with the soil fully mobilised on opposite sides. The source gives no numeric slenderness limit, so no L/B is checked here and none is a limit met. The equations are written for the load that mobilises the soil, so evaluating them at the applied load is this app's extrapolation, not the method; the method is not calibrated to LRFD. The free head is this app's choice: the source says a pile cap usually restrains the head and it does not recommend the fixed-head solution for elements that bend. Ha is this app's own division of Hu by the axial load-case factor of safety (3.0 for D+L, 2.5 for wind, 2.0 for seismic), which the source does not give for lateral load"

/**
 * PILE-02: sourced geotechnical methods shared by the ECP, SBC and ACI engines. None of the three
 * concrete codes gives a geotechnical pile method, so these rows come from the references the page
 * cites: FHWA GEC-12 (NHI-16-009) for group efficiency and block failure, FHWA GEC-9 (HIF-18-031)
 * section 6.5 for lateral capacity, FHWA GEC-10 (NHI-18-024) section 10.3.5.3 for the rock socket,
 * and the open foundation-engineering textbook for pile settlement (Eq 6.92 with the Fig 6.66
 * influence factor, Eq 6.96 for the group factor).
 */
object PileGeotechSourced {

    /** Atmospheric pressure pa (kPa), the normalizing constant of GEC-10 Eq 10-21. */
    private const val PA_KPA = 101.325

    /** 2 ksf in kPa: the GEC-12 section 7.2.2.2 undrained-strength boundary for the group efficiency reduction. */
    private const val SU_2KSF_KPA = 95.76

    // ── Rock socket (FHWA GEC-10 section 10.3.5.3) ──────────────────────────
    /**
     * Rock socket side and base resistance (kN). Side: fSN = pa * C * sqrt(qu / pa) with C = 1.0 for a
     * "normal" socket (Eq 10-21); base: qBN = 2.5 * qu (Eq 10-23, Ncr* = 2.5 for competent rock).
     * qu (the rock uniaxial strength, entered in the cu field) is capped at the concrete compressive
     * strength as the section requires; socketLengthM is the entered embedment depth into rock.
     */
    fun rockSocket(D: Double, socketLengthM: Double, quKpa: Double, fcuMpa: Double): Pair<Double, Double> {
        val qu = minOf(quKpa, fcuMpa * 1000.0)
        val fsn = PA_KPA * kotlin.math.sqrt(qu / PA_KPA)          // kPa, Eq 10-21 with C = 1.0
        val qs = fsn * Math.PI * D * socketLengthM                 // kN
        val qb = 2.5 * qu * Math.PI * D * D / 4.0                  // kN, Eq 10-23 (Ncr* = 2.5)
        return Pair(qs, qb)
    }

    // ── Group efficiency and block failure (FHWA GEC-12 section 7.2.2) ──────
    /**
     * Group efficiency per GEC-12 section 7.2.2.2: 1.0 for sand and for rock, and for clay 1.0 unless
     * the piles are DRIVEN in clay weaker than 2 ksf (95.76 kPa) with the cap not in firm contact with
     * the ground (assumed not in contact, the conservative case, noted on the page): then 0.65 at 2.5D
     * centre-to-centre spacing, 1.0 at 6D and above, linear between.
     */
    fun groupEfficiency(soilType: SoilType, pileType: PileType, cuKpa: Double, spacingXD: Double): Double {
        if (soilType != SoilType.CLAY) return 1.0
        if (pileType != PileType.DRIVEN) return 1.0
        if (cuKpa >= SU_2KSF_KPA) return 1.0
        if (spacingXD <= 2.5) return 0.65
        if (spacingXD >= 6.0) return 1.0
        return 0.65 + (1.0 - 0.65) * (spacingXD - 2.5) / (6.0 - 2.5)
    }

    /**
     * Nominal (ultimate) block-failure resistance of a pile group in cohesive soil, GEC-12 Eq 7-36:
     * Rng = 2 L (B + Z) su1 + B Z su2 Nc, with Nc = 5 (1 + L/5B)(1 + B/5Z) capped at 9 (Eq 7-37).
     * B and Z are the plan dimensions of the group (centre-to-centre extent plus one diameter; B the
     * shorter side), L the pile embedded length, su1 the average undrained strength along the embedment
     * and su2 at the base (uniform profile: both are the entered cu).
     */
    fun blockFailureCapacityKn(
        rows: Int, cols: Int, D: Double, spacingM: Double, embeddedLengthM: Double, cuKpa: Double
    ): Double {
        if (rows <= 1 && cols <= 1) return Double.MAX_VALUE  // a single pile has no block
        val b1 = (cols - 1) * spacingM + D
        val z1 = (rows - 1) * spacingM + D
        val B = minOf(b1, z1)
        val Z = maxOf(b1, z1)
        val L = embeddedLengthM
        val nc = minOf(5.0 * (1.0 + L / (5.0 * B)) * (1.0 + B / (5.0 * Z)), 9.0)
        return 2.0 * L * (B + Z) * cuKpa + B * Z * cuKpa * nc
    }

    // ── Settlement (open foundation-engineering textbook, chapter 6.19/6.20) ─
    /**
     * Influence factor Is of Fig 6.66 (friction pile, uniform soil, Poisson ratio 0.5), digitized from
     * the printed chart: bilinear interpolation in log10(Kp = Ep/Es) and log10(L/D). Outside the
     * chart range the edge value is held (Kp 100..10000, L/D 3..100).
     */
    fun settlementInfluenceFactor(kp: Double, loverD: Double): Double {
        val xs = doubleArrayOf(3.0, 5.0, 8.0, 10.0, 15.0, 20.0, 30.0, 50.0, 100.0)   // L/D
        val ys = doubleArrayOf(100.0, 1000.0, 10000.0)                                // Kp = Ep/Es
        val t = arrayOf(
            doubleArrayOf(0.303, 0.246, 0.202, 0.187, 0.172, 0.165, 0.160, 0.157, 0.157),
            doubleArrayOf(0.300, 0.214, 0.162, 0.147, 0.118, 0.098, 0.079, 0.065, 0.057),
            doubleArrayOf(0.292, 0.210, 0.162, 0.140, 0.108, 0.086, 0.065, 0.046, 0.030)
        )
        val lx = kotlin.math.ln(loverD.coerceIn(xs.first(), xs.last()))
        val ly = kotlin.math.ln(kp.coerceIn(ys.first(), ys.last()))
        fun bracket(v: Double, arr: DoubleArray): Pair<Int, Double> {
            for (i in 1 until arr.size) {
                val a = kotlin.math.ln(arr[i - 1])
                val b = kotlin.math.ln(arr[i])
                if (v <= b) return Pair(i - 1, (v - a) / (b - a))
            }
            return Pair(arr.size - 2, 1.0)
        }
        val (ix, fx) = bracket(lx, xs)
        val (iy, fy) = bracket(ly, ys)
        val v00 = t[iy][ix];     val v01 = t[iy][ix + 1]
        val v10 = t[iy + 1][ix]; val v11 = t[iy + 1][ix + 1]
        return (v00 * (1 - fx) + v01 * fx) * (1 - fy) + (v10 * (1 - fx) + v11 * fx) * fy
    }

    /**
     * Immediate settlement of ONE pile (mm), Eq 6.92: rho = Qw Is / (Es D), with Qw the service load
     * on the pile (kN), Es the soil modulus (kPa) and D the pile diameter (m). Consolidation is not
     * computed separately (the same chapter notes it is small next to the immediate part for a single
     * pile). Ep is the pile concrete modulus from the engine's own code formula.
     */
    fun singlePileSettlementMm(qwKn: Double, esKpa: Double, epKpa: Double, D: Double, L: Double): Double {
        if (esKpa <= 0.0 || D <= 0.0) return 0.0
        val isFactor = settlementInfluenceFactor(epKpa / esKpa, L / D)
        return qwKn * isFactor / (esKpa * D) * 1000.0  // kN/(kPa m) = m -> mm
    }

    /** Group settlement factor Rs = n^0.5 (Eq 6.96, exponent Phi = 0.5); group settlement = Rs x single. */
    fun groupSettlementFactor(n: Int): Double = kotlin.math.sqrt(n.toDouble().coerceAtLeast(1.0))

    // ── Lateral capacity (FHWA GEC-9 section 6.5, short pile, free head) ────
    /**
     * Effective unit weight (kN/m3) averaged over the pile length for the homogeneous-soil lateral
     * method: gamma above the water table, submerged (gamma - 9.81) below it.
     */
    fun effectiveGamma(gamma: Double, waterTableDepth: Double, L: Double): Double {
        if (L <= 0.0) return gamma
        val above = minOf(waterTableDepth, L)
        return (gamma * above + (gamma - 9.81) * (L - above)) / L
    }

    /**
     * Ultimate lateral capacity of a short free-head pile in CLAY (kN) and its maximum moment (kN.m),
     * GEC-9 section 6.5.1: f = Pt / (9 su Bb) (Eq 6-8), Mmax = Mt + Pt (1.5 Bb + 0.5 f) (Eq 6-9),
     * g = sqrt(Mmax / (2.25 su Bb)) (Eq 6-11), L >= 1.5 Bb + f + g (Eq 6-12). The capacity is the Pt
     * whose required length equals the pile length, found by bisection (the required length grows with
     * Pt). Mt is the moment applied at the pile head (kN.m). Returns 0 when the length cannot carry
     * the head moment alone.
     */
    fun lateralClay(Bb: Double, L: Double, suKpa: Double, mtKnM: Double): Pair<Double, Double> {
        fun requiredLength(pt: Double): Double {
            val f = pt / (9.0 * suKpa * Bb)
            val mmax = mtKnM + pt * (1.5 * Bb + 0.5 * f)
            val g = kotlin.math.sqrt(mmax / (2.25 * suKpa * Bb))
            return 1.5 * Bb + f + g
        }
        if (requiredLength(0.0) > L) return Pair(0.0, mtKnM)
        var lo = 0.0
        var hi = 9.0 * suKpa * Bb * L  // generous start; doubled until it brackets
        while (requiredLength(hi) < L && hi < 1e9) hi *= 2.0
        repeat(60) {
            val mid = 0.5 * (lo + hi)
            if (requiredLength(mid) <= L) lo = mid else hi = mid
        }
        val f = lo / (9.0 * suKpa * Bb)
        val mmax = mtKnM + lo * (1.5 * Bb + 0.5 * f)
        return Pair(lo, mmax)
    }

    /**
     * Ultimate lateral capacity of a short free-head pile in SAND (kN) and its maximum moment (kN.m),
     * GEC-9 section 6.5.2: Pt = gamma' Bb L Kp / 2 - Mt / L (Eq 6-15 with Lmin = L), Kp = tan2(45 + phi'/2)
     * (Eq 6-14), f = sqrt(Pt / (1.5 Bb gamma' Kp)) (Eq 6-16), Mmax = Mt + Pt f - Bb gamma' f3 Kp / 2
     * (Eq 6-17). gamma' is the effective unit weight (see effectiveGamma). Returns 0 when the head
     * moment alone needs more than the length gives.
     */
    /**
     * Maximum bending moment in ONE pile at an APPLIED lateral load H (kN), free head, uniform soil.
     * The same limit-equilibrium expressions as lateralClay, evaluated with Pt = H instead of the
     * ultimate capacity: the soil reaction over the mobilised depth f is taken at its ultimate value,
     * so a working load is assumed to mobilise ultimate resistance over a shorter depth - the
     * conservative direction for a rigid short pile, and the same idealisation the capacity model
     * already makes. Not verified for slender piles. GEC-9 section 6.5, Eq 6-8 and 6-9.
     */
    fun lateralClayMomentAtLoad(Bb: Double, suKpa: Double, mtKnM: Double, hKn: Double): Double {
        if (hKn <= 0.0 || suKpa <= 0.0 || Bb <= 0.0) return mtKnM
        val f = hKn / (9.0 * suKpa * Bb)
        return mtKnM + hKn * (1.5 * Bb + 0.5 * f)
    }

    /**
     * Maximum bending moment in ONE pile at an APPLIED lateral load H (kN) in SAND, free head, uniform
     * soil: lateralSand's Eq 6-16 and 6-17 with Pt = H. Same idealisation and the same caveat as the
     * clay form above - conservative for a rigid short pile, not verified for slender piles.
     */
    fun lateralSandMomentAtLoad(Bb: Double, gammaEff: Double, phiDeg: Double, mtKnM: Double, hKn: Double): Double {
        if (hKn <= 0.0 || gammaEff <= 0.0 || Bb <= 0.0) return mtKnM
        val kp = kotlin.math.tan(Math.PI / 4.0 + phiDeg * Math.PI / 360.0).let { it * it }
        val f = kotlin.math.sqrt(hKn / (1.5 * Bb * gammaEff * kp))
        return mtKnM + hKn * f - Bb * gammaEff * f * f * f * kp / 2.0
    }

    fun lateralSand(Bb: Double, L: Double, gammaEff: Double, phiDeg: Double, mtKnM: Double): Pair<Double, Double> {
        val kp = kotlin.math.tan(Math.PI / 4.0 + phiDeg * Math.PI / 360.0).let { it * it }
        val pt = gammaEff * Bb * L * kp / 2.0 - mtKnM / L
        if (pt <= 0.0) return Pair(0.0, mtKnM)
        val f = kotlin.math.sqrt(pt / (1.5 * Bb * gammaEff * kp))
        val mmax = mtKnM + pt * f - Bb * gammaEff * f * f * f * kp / 2.0
        return Pair(pt, mmax)
    }
}
