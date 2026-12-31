package com.civileg.app.domain.entities

/**
 * What each market sells, and every bar-diameter subset this app declares, each tied to the market set it must be a
 * subset of.
 *
 * Two different questions, kept apart on purpose:
 *
 *  - what a market sells is a producer's table. [RebarMarketSets] carries those, with the source of each number.
 *  - what a code permits in a design is the code's. A size a code prints that nobody sells here is substituted
 *    upwards, never down, and the substitution is named where the number is used ([RebarTieSubstitutions]).
 *
 * A subset carries its market as data, so the tie is a test and not a comment: [RebarSubsetContainmentTest] walks
 * [RebarSubsets.all] and asserts every diameter of every entry is inside its market's set. A subset that cannot name
 * a market cannot be constructed, so it cannot pass by being left out.
 */
enum class RebarMarket { EGYPT, SAUDI_ARABIA }

object RebarMarketSets {

    /**
     * Egypt, from two producers' published ranges:
     *  - Ezz Steel, Long Products technical specifications, Dec 2024, s1.1 (8,10,12,14,16,18,20,22,25,28,30,32,40)
     *  - Suez Steel, solbmisr.com/en/Product/Rebars (R8,10,12,14,16,18,20,22,25,28,32,36,40)
     * Union. 30 comes from Ezz alone and 36 from Suez alone; neither mill sells 19 or 29.
     */
    val EGYPT: List<Int> = listOf(8, 10, 12, 14, 16, 18, 20, 22, 25, 28, 30, 32, 36, 40)

    /**
     * Saudi Arabia, from two producers' published ranges:
     *  - Rajhi Steel, "Available Sizes" (rajhisteel.com/products): 8,10,12,14,16,18,20,22,25,28,32,40
     *  - Hadeed (SABIC), long-products catalogue, diameter/linear-mass table: 12,14,16,18,20,22,25,28,32,36,40,
     *    plus 6/8/10 in coil (its deformed-coil row)
     * Union. 36 is in Hadeed's table, so it stays; neither mill publishes 30, 19 or 29.
     */
    val SAUDI_ARABIA: List<Int> = listOf(8, 10, 12, 14, 16, 18, 20, 22, 25, 28, 32, 36, 40)

    fun of(market: RebarMarket): List<Int> = when (market) {
        RebarMarket.EGYPT -> EGYPT
        RebarMarket.SAUDI_ARABIA -> SAUDI_ARABIA
    }
}

/**
 * One declared set of bar diameters, with the market whose set it must be inside.
 *
 * [diameters] is the same list as [diametersMm] in the type the engines already compute in, so a call site reads
 * `RebarSubsets.ACI_BEAM_BARS.diameters` where it used to hold its own `listOf(12.0, 16.0, ...)`.
 */
data class RebarSubset(
    val name: String,
    val market: RebarMarket,
    val diametersMm: List<Int>
) {
    val diameters: List<Double> get() = diametersMm.map { it.toDouble() }
    val diametersIn: List<Int> get() = diametersMm
}

/**
 * A size a code prints that the market does not sell, and the size that stands in for it.
 *
 * [soldMm] is the smallest size the market sells that is at least [codeMm]. Rounding up is the rule: a tie one size
 * larger than the code asks is conservative, a tie one size smaller is 11 per cent less steel and reads as if the
 * code had been met.
 */
data class RebarTieSubstitution(val code: String, val codeMm: Double, val soldMm: Int)

object RebarTieSubstitutions {
    /** ACI 318M-14 Table 25.7.2.1's tie sizes in soft metric, mapped onto what Egypt sells. */
    val ACI: List<RebarTieSubstitution> = listOf(
        RebarTieSubstitution("No.10", 9.5, 10),
        RebarTieSubstitution("No.13", 12.7, 14),
        RebarTieSubstitution("No.16", 15.9, 16)
    )

    /** The size that stands in for a printed one: the smallest sold size at or above it, or null if the market has none. */
    fun substitute(market: RebarMarket, codeMm: Double): Int? =
        RebarMarketSets.of(market).filter { it >= codeMm }.minOrNull()
}

object RebarSubsets {

    private fun eg(name: String, vararg diametersMm: Int) =
        RebarSubset(name, RebarMarket.EGYPT, diametersMm.toList())

    private fun ksa(name: String, vararg diametersMm: Int) =
        RebarSubset(name, RebarMarket.SAUDI_ARABIA, diametersMm.toList())

    // ---- Egypt: ECP, ACI (project market) and the shared/display sets -------------------------------

    /** The catalog's own legacy list; the catalog itself now reads [RebarMarketSets.EGYPT]. */
    val BARS_8_TO_32 = eg("bars.8to32", 8, 10, 12, 14, 16, 18, 20, 22, 25, 28, 32)
    val BARS_10_TO_32 = eg("bars.10to32", 10, 12, 14, 16, 18, 20, 22, 25, 28, 32)
    val BARS_12_TO_32 = eg("bars.12to32", 12, 14, 16, 18, 20, 22, 25, 28, 32)
    val BARS_10_TO_25 = eg("bars.10to25", 10, 12, 14, 16, 18, 20, 22, 25)
    val BARS_12_TO_25 = eg("bars.12to25", 12, 14, 16, 18, 20, 22, 25)
    val BARS_16_TO_32 = eg("bars.16to32", 16, 18, 20, 22, 25, 28, 32)
    val BARS_10_TO_20 = eg("bars.10to20", 10, 12, 14, 16, 18, 20)
    val BARS_8_TO_20 = eg("bars.8to20", 8, 10, 12, 14, 16, 18, 20)
    val BARS_8_TO_16 = eg("bars.8to16", 8, 10, 12, 14, 16)
    val BARS_10_TO_16 = eg("bars.10to16", 10, 12, 14, 16)
    val BARS_8_TO_14 = eg("bars.8to14", 8, 10, 12, 14)
    val BARS_8_TO_12 = eg("bars.8to12", 8, 10, 12)
    val BARS_10_12_16 = eg("bars.10.12.16", 10, 12, 16)
    val FRAME_BARS = eg("bars.frame", 12, 16, 18, 20, 22, 25)
    val ECP_COLUMN_BARS = eg("ecp.column", 12, 16, 20, 22, 25)

    /** ACI's No.4 to No.10 in soft metric with 19 and 29 off, plus the 36 and 40 the market sells. */
    val ACI_BEAM_BARS = eg("aci.beam", 12, 16, 22, 25, 32, 36, 40)
    val ACI_COLUMN_BARS = eg("aci.column", 14, 16, 22, 25, 32, 36, 40)
    val ACI_ADVANCED_BEAM_BARS = eg("aci.advanced.beam", 10, 12, 16, 22, 25, 32, 36, 40)
    val ACI_FLAT_SLAB_STRIP_BARS = eg("aci.flatslab.strip", 10, 12, 14, 16, 22, 36, 40)

    /** ACI 25.7.2.1's tie sizes, substituted upwards - see [RebarTieSubstitutions.ACI]. */
    val ACI_TIES = eg("aci.ties", 10, 12, 14, 16)

    // ---- Saudi Arabia: SBC --------------------------------------------------------------------------

    val SBC_SHEAR_WALL_BARS = ksa("sbc.shearwall", 10, 12, 14, 16, 18, 20, 22, 25, 28, 32)
    val SBC_PILE_BARS = ksa("sbc.pile", 12, 14, 16, 18, 20, 22, 25, 28, 32)
    val SBC_FOOTING_BARS = ksa("sbc.footing", 12, 14, 16, 18, 20, 22, 25)
    val SBC_BEAM_BARS = ksa("sbc.beam", 12, 16, 20, 22, 25, 28, 32)
    val SBC_BEAM_SOFT_METRIC_BARS = ksa("sbc.beam.softmetric", 12, 16, 22, 25, 32)
    val SBC_ADVANCED_BEAM_BARS = ksa("sbc.advanced.beam", 10, 12, 16, 20, 25, 28, 32, 36, 40)
    val SBC_ADVANCED_COLUMN_BARS = ksa("sbc.advanced.column", 12, 16, 20, 25, 32, 36, 40)
    val SBC_ADVANCED_SLAB_BARS = ksa("sbc.advanced.slab", 14, 16, 20, 25, 32)
    val SBC_SLAB_BARS = ksa("sbc.slab", 10, 12, 14, 16, 18, 20)
    val SBC_TANK_BARS = ksa("sbc.tank", 12, 14, 16, 20, 25, 32)
    val SBC_HORDI_BARS = ksa("sbc.hordi", 12, 14, 16, 20, 25, 32)
    val SBC_SMALL_BARS = ksa("sbc.small", 8, 10, 12, 14, 16)
    val SBC_TIES = ksa("sbc.ties", 10, 12, 14, 16)
    val SBC_STAIR_SMALL_BARS = ksa("sbc.stair.small", 10, 12, 16)

    /** Every declared subset, for the containment test to walk. */
    val all: List<RebarSubset> = listOf(
        BARS_8_TO_32, BARS_10_TO_32, BARS_12_TO_32, BARS_10_TO_25, BARS_12_TO_25, BARS_16_TO_32,
        BARS_10_TO_20, BARS_8_TO_20, BARS_8_TO_16, BARS_10_TO_16, BARS_8_TO_14, BARS_8_TO_12, BARS_10_12_16,
        FRAME_BARS, ECP_COLUMN_BARS,
        ACI_BEAM_BARS, ACI_COLUMN_BARS, ACI_ADVANCED_BEAM_BARS, ACI_FLAT_SLAB_STRIP_BARS, ACI_TIES,
        SBC_SHEAR_WALL_BARS, SBC_PILE_BARS, SBC_FOOTING_BARS, SBC_BEAM_BARS, SBC_BEAM_SOFT_METRIC_BARS,
        SBC_ADVANCED_BEAM_BARS, SBC_ADVANCED_COLUMN_BARS, SBC_ADVANCED_SLAB_BARS, SBC_SLAB_BARS,
        SBC_TANK_BARS, SBC_HORDI_BARS, SBC_SMALL_BARS, SBC_TIES, SBC_STAIR_SMALL_BARS
    )
}
