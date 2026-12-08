package com.civileg.app.domain.calculations.cover

/**
 * Concrete cover, per code, asked in the code's own terms.
 *
 * One resolver, one case set per code. The prints do not share a partition of this subject: ECP 203
 * keys cover on the environment the concrete sits in and prints five rows for carbonation plus three
 * each for chlorides and for seawater, while SBC 304 keys it on the casting surface and on exposure,
 * with sub-rows by bar size. A single shared list of "foundation cases" would have to be mapped onto
 * both, and the mapping is exactly where a number stops being traceable to a printed row. So each
 * code gets its own entry point and its own enumeration, and every value carries the clause, the
 * table, the row and the printed page it was read from.
 *
 * The printed page is evidence. A screen prints the clause and the row; it prints no page number and
 * no edition year.
 *
 * Reading the ECP page numbers: in the scan of that edition the hyphenated groups print with the last
 * group first, so the clause headed "minimum concrete cover" on printed page 2-30 appears there as
 * 7-2-4-3-2. The numbers below are the resolved ones, anchored on page footers and on the table
 * captions, which print in the same reversed form.
 *
 * One thing left unresolved on purpose. The footnotes under Tables 2-21 and 2-22 send the reader to a
 * further clause for the minimum cover thickness. Resolved through the same reversal that clause is
 * 2-4-3-2-4, and printed 2-30 heads 2-4-3-2-4 "maximum cement content". Either the book's
 * cross-reference is wrong, or the reversal does not hold on that line. Both readings stand; neither
 * is chosen here, and no value below depends on the answer, because the tables set the minimum.
 */
data class CoverRequirement(
    val millimetres: Int,
    val clause: String,
    val table: String,
    val row: String,
    val printedPage: String
)

// ---------------------------------------------------------------------------------------------
// ECP 203: durability of concrete, minimum cover clause on printed 2-30
// ---------------------------------------------------------------------------------------------

/**
 * The environments ECP prints. The first five are the carbonation rows of Table 2-21; the next three
 * are the chloride rows of Table 2-22; the last three are the seawater and combined-attack rows of
 * Table 2-23. No row keys on the surface the concrete was cast against, and there is no row for
 * concrete cast against other concrete.
 */
enum class EcpEnvironment {
    VERY_DRY,
    DRY_OR_PERMANENTLY_WET,
    NEAR_CONTINUOUS_WETTING,
    MODERATE_HUMIDITY,
    WET_DRY_CYCLES,
    CHLORIDES_MODERATE_HUMIDITY,
    CHLORIDES_NEAR_CONTINUOUS_WETTING,
    CHLORIDES_WET_DRY_CYCLES,
    SEAWATER_SALT_LADEN_AIR,
    SEAWATER_CONTINUOUSLY_SUBMERGED,
    SEAWATER_TIDAL_AND_SPLASH
}

object EcpCover {

    private const val CLAUSE = "2-4-3-2-7"

    /**
     * Cover for one environment, for reinforced concrete, or for prestressed when [prestressed] is set.
     * The tables print the prestressed value in brackets beside the reinforced one; both are returned
     * as printed, never interpolated.
     */
    fun cover(environment: EcpEnvironment, prestressed: Boolean = false): CoverRequirement =
        when (environment) {
            EcpEnvironment.VERY_DRY -> row(
                20, 20, "2-21", "very dry, relative humidity below 20%", "2-32", prestressed
            )
            EcpEnvironment.DRY_OR_PERMANENTLY_WET -> row(
                25, 25, "2-21", "dry, relative humidity 20% to 50%, or permanently wet", "2-32", prestressed
            )
            EcpEnvironment.NEAR_CONTINUOUS_WETTING -> row(
                35, 45, "2-21",
                "near-continuous wetting, rarely dry: elements in contact with water such as foundations, " +
                    "provided the water holds no high chloride or sulfate concentrations",
                "2-32", prestressed
            )
            EcpEnvironment.MODERATE_HUMIDITY -> row(
                35, 45, "2-21",
                "moderate humidity, relative humidity 50% to 70%, and external elements sheltered from rain",
                "2-32", prestressed
            )
            EcpEnvironment.WET_DRY_CYCLES -> row(
                40, 50, "2-21", "wetting and drying cycles", "2-32", prestressed
            )
            EcpEnvironment.CHLORIDES_MODERATE_HUMIDITY -> row(
                45, 55, "2-22", "moderate-humidity atmospheres carrying chlorides", "2-33", prestressed
            )
            EcpEnvironment.CHLORIDES_NEAR_CONTINUOUS_WETTING -> row(
                50, 60, "2-22",
                "near-continuous wetting or rare drying with chloride salts, such as swimming pool " +
                    "structures and industrial cladding carrying chloride salts",
                "2-33", prestressed
            )
            EcpEnvironment.CHLORIDES_WET_DRY_CYCLES -> row(
                60, 70, "2-22",
                "wetting and drying cycles with chloride salts, such as marine elements exposed to spray, " +
                    "reinforced pavement and parking slabs",
                "2-33", prestressed
            )
            EcpEnvironment.SEAWATER_SALT_LADEN_AIR -> row(
                45, 55, "2-23", "salt-laden air", "2-34", prestressed
            )
            EcpEnvironment.SEAWATER_CONTINUOUSLY_SUBMERGED -> row(
                50, 60, "2-23", "continuously submerged in seawater, precast or cast in place", "2-34", prestressed
            )
            EcpEnvironment.SEAWATER_TIDAL_AND_SPLASH -> row(
                60, 70, "2-23", "tidal zones and zones exposed to wave splash", "2-34", prestressed
            )
        }

    private fun row(
        reinforced: Int,
        prestressedValue: Int,
        table: String,
        rowName: String,
        page: String,
        prestressed: Boolean
    ) = CoverRequirement(
        millimetres = if (prestressed) prestressedValue else reinforced,
        clause = CLAUSE,
        table = "Table $table",
        row = rowName,
        printedPage = page
    )
}

// ---------------------------------------------------------------------------------------------
// SBC 304 and ACI 318: specified cover by casting surface and exposure
// ---------------------------------------------------------------------------------------------

/**
 * The exposure column as SBC 304-CR-18 prints it, and as ACI 318M-19 prints the same table. There is
 * no fourth row: the table distinguishes cast against ground, exposed to weather or in contact with
 * ground, and not exposed. Concrete cast against other concrete is not a case this table states.
 */
enum class CoverExposure {
    CAST_AGAINST_GROUND,
    EXPOSED_TO_WEATHER_OR_IN_CONTACT_WITH_GROUND,
    NOT_EXPOSED
}

/** The member column. The first two exposure rows apply to all members; only the last row splits. */
enum class CoverMember {
    ALL,
    SLABS_JOISTS_WALLS,
    BEAMS_COLUMNS_PEDESTALS_AND_TENSION_TIES
}

/** Where the table splits beams between primary reinforcement and the ties around it. */
enum class CoverReinforcement {
    PRIMARY,
    TIES_STIRRUPS_SPIRALS_AND_HOOPS
}

object SbcCover {

    private const val PRINTED_PAGE = "165"

    /**
     * Cover as SBC 304-CR-18 Table 20.6.1.3.1 prints it for cast-in-place nonprestressed members, or
     * Table 20.6.1.3.2 for prestressed members. [barSizeMm] is the largest bar at that cover, which is
     * what the exposed and not-exposed rows turn on.
     */
    fun cover(
        exposure: CoverExposure,
        member: CoverMember,
        barSizeMm: Double,
        prestressed: Boolean = false,
        reinforcement: CoverReinforcement = CoverReinforcement.PRIMARY
    ): CoverRequirement {
        val table = if (prestressed) "Table 20.6.1.3.2" else "Table 20.6.1.3.1"

        if (exposure == CoverExposure.CAST_AGAINST_GROUND) {
            return CoverRequirement(
                75, "20.6.1.3.1", table, "cast against and permanently in contact with ground", PRINTED_PAGE
            )
        }

        if (!prestressed) {
            return when (exposure) {
                CoverExposure.EXPOSED_TO_WEATHER_OR_IN_CONTACT_WITH_GROUND -> {
                    val largeBar = barSizeMm >= 18.0
                    CoverRequirement(
                        if (largeBar) 50 else 40,
                        "20.6.1.3.1", table,
                        if (largeBar) "exposed to weather or in contact with ground, Dia 18 through Dia 50"
                        else "exposed to weather or in contact with ground, Dia 16, MW200 or MD200 wire, and smaller",
                        PRINTED_PAGE
                    )
                }
                CoverExposure.NOT_EXPOSED -> when (member) {
                    CoverMember.SLABS_JOISTS_WALLS -> CoverRequirement(
                        if (barSizeMm >= 40.0) 40 else 20,
                        "20.6.1.3.1", table,
                        if (barSizeMm >= 40.0) "not exposed, slabs, joists and walls, Dia 40 and Dia 50 bars"
                        else "not exposed, slabs, joists and walls, Dia 36 and smaller",
                        PRINTED_PAGE
                    )
                    CoverMember.BEAMS_COLUMNS_PEDESTALS_AND_TENSION_TIES -> CoverRequirement(
                        40, "20.6.1.3.1", table,
                        "not exposed, beams, columns, pedestals and tension ties", PRINTED_PAGE
                    )
                    // The table prints no all-members row for this exposure; it splits by member here.
                    CoverMember.ALL -> throw IllegalArgumentException(
                        "SBC 304 Table 20.6.1.3.1 splits the not-exposed row by member; name the member"
                    )
                }
                CoverExposure.CAST_AGAINST_GROUND -> error("handled above")
            }
        }

        return when (exposure) {
            CoverExposure.EXPOSED_TO_WEATHER_OR_IN_CONTACT_WITH_GROUND -> CoverRequirement(
                if (member == CoverMember.SLABS_JOISTS_WALLS) 25 else 40,
                "20.6.1.3.2", table,
                if (member == CoverMember.SLABS_JOISTS_WALLS) "exposed, slabs, joists and walls"
                else "exposed, all other members",
                PRINTED_PAGE
            )
            CoverExposure.NOT_EXPOSED -> when (member) {
                CoverMember.SLABS_JOISTS_WALLS -> CoverRequirement(
                    20, "20.6.1.3.2", table, "not exposed, slabs, joists and walls", PRINTED_PAGE
                )
                CoverMember.BEAMS_COLUMNS_PEDESTALS_AND_TENSION_TIES -> CoverRequirement(
                    if (reinforcement == CoverReinforcement.PRIMARY) 40 else 25,
                    "20.6.1.3.2", table,
                    if (reinforcement == CoverReinforcement.PRIMARY) "not exposed, primary reinforcement"
                    else "not exposed, stirrups, ties, spirals and hoops",
                    PRINTED_PAGE
                )
                CoverMember.ALL -> throw IllegalArgumentException(
                    "SBC 304 Table 20.6.1.3.2 splits the not-exposed row by member; name the member"
                )
            }
            CoverExposure.CAST_AGAINST_GROUND -> error("handled above")
        }
    }
}

object AciCover {

    /**
     * The same two tables under the ACI 318M-19 numbers the app's ACI classes cite. The values and the
     * page are the ones read in SBC 304-CR-18, which prints these ACI-numbered tables; no standalone
     * ACI 318 print was available, and this entry point names that rather than implying a page nobody
     * here has opened.
     */
    fun cover(
        exposure: CoverExposure,
        member: CoverMember,
        barSizeMm: Double,
        prestressed: Boolean = false,
        reinforcement: CoverReinforcement = CoverReinforcement.PRIMARY
    ): CoverRequirement =
        SbcCover.cover(exposure, member, barSizeMm, prestressed, reinforcement)
}
