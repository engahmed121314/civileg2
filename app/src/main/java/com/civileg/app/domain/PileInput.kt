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
    val columnLength: Double = 400.0        // mm
)

enum class PileType {
    DRIVEN {
        override val displayName: String = "Driven Pile"
        override val alpha: Double = 1.0
        override val betaFactor: Double = 0.7
        override val kHc: Double = 1.0
    },
    BORED {
        override val displayName: String = "Bored Pile"
        // PILE-ALPHA-1: El-Leithy, Deep Foundations (2016) p.40: alpha = 0.35 for bored piles in clay (was 0.5, unsourced)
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
     * K_HC, earth-pressure coefficient on the shaft, compression loading. El-Leithy, Deep Foundations (2016)
     * printed p.45 table 4-6: displacement pile 1.0 to 1.5; bored (small-diameter boring) pile 0.7 to 1.5.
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
 * El-Leithy, Deep Foundations (2016) printed p.91: S_min = 3d friction pile, 2.5d end-bearing pile, 2d pile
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
            "Pile spacing %.1f d (%.0f mm) is below the minimum %.1f d (El-Leithy Deep Foundations p.91: 3d friction pile, 2d on rock)"
                .format(java.util.Locale.US, input.spacing, s, minFactor)
        )
    }
    if (input.spacing > 6.0) {
        out.add(
            "Pile spacing %.1f d (%.0f mm) is above the maximum 6 d (El-Leithy Deep Foundations p.91)"
                .format(java.util.Locale.US, input.spacing, s)
        )
    }
    return out
}
