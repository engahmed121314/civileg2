package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.ColumnPosition
import com.civileg.app.domain.calculations.base.FootingServiceLoads
import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.utils.CombinedTopBar
import kotlin.math.*

/**
 * Combined Footing Design per ECP 203
 *
 * Design of a rectangular combined footing supporting two columns.
 *
 * Steps:
 * 1. Determine footing area from soil bearing capacity
 * 2. Locate centroid to balance column loads
 * 3. Calculate bearing pressure distribution
 * 4. Design for longitudinal bending (cantilever and center span moments)
 * 5. Design for transverse bending
 * 6. One-way shear check
 * 7. Punching shear check at each column
 * 8. Calculate required reinforcement
 *
 * Reference:
 * - ECP 203 Clause 7-1 (Foundations)
 * - ECP 203 Clause 4-2-2-3 (Punching Shear)
 * - ECP 203 Clause 4-2-1-2 (Minimum Reinforcement)
 */
data class CombinedFootingResult(
    val footingLength: Double,       // m
    val footingWidth: Double,        // m
    val footingThickness: Double,    // mm
    val effectiveDepth: Double,      // mm
    val qMax: Double,                // kN/m^2 max soil pressure (ultimate)
    val qMin: Double,                // kN/m^2 min soil pressure (ultimate)
    /**
     * The same two pressures at service level, from the service loads the design recovers at the top of [design].
     *
     * [qMax] and [qMin] are ultimate: they are the pressures the concrete is designed against. A saved footing record
     * and the bearing check are stated at service level, so a caller carrying one of these numbers into a service
     * field must take these, not the ultimate pair divided by a factor. 0.0 on a record written before this field
     * existed, and a reader that sees 0.0 must treat the service pressure as not recorded rather than as zero.
     */
    val qMaxService: Double = 0.0,
    val qMinService: Double = 0.0,
    val centroidFromCol1: Double,    // m - distance from col1 center to resultant
    // Longitudinal reinforcement
    val longBottomAs: Double,        // cm^2 - bottom steel (positive moment)
    val longTopAs: Double,           // cm^2 - top steel (negative moment between columns)
    val longBottomBars: String,
    val longTopBars: String,
    // Transverse reinforcement
    val transBottomAs: Double,       // cm^2 - transverse bottom steel at each column
    val transBottomBars: String,
    // Shear checks
    val oneWayShearVu: Double,       // kN - max one-way shear
    val oneWayShearVc: Double,       // kN - one-way shear capacity
    val oneWayShearSafe: Boolean,
    val punchingCol1Safe: Boolean,
    val punchingCol2Safe: Boolean,
    val punchingCol1Applied: Double = 0.0,   // MPa - applied punching stress at column 1
    val punchingCol1Capacity: Double = 0.0,  // MPa - concrete punching capacity at column 1
    val punchingCol2Applied: Double = 0.0,
    val punchingCol2Capacity: Double = 0.0,
    val punchingCol1Perimeter: Double = 0.0, // mm - critical perimeter bo used at column 1 (truncated at the footing edge)
    val punchingCol2Perimeter: Double = 0.0,
    /**
     * Distance from the near end of the footing to column 1's face, mm - stated here because this is where the column is
     * placed, never derived by a reader. The top mat's anchorage is measured from this face to the bar end, and a second
     * expression for the position in the adapter is the shape this week has been removing.
     */
    val column1FaceOffsetMm: Double? = null,
    // General
    val concreteVolume: Double,      // m^3
    val steelWeight: Double,         // kg
    val isSafe: Boolean,
    val warnings: List<String>,
    /** Checks this model cannot make. Not a failure and not a pass: the verdict stays pending, a computed failure still wins. */
    val assessmentIncomplete: List<String> = emptyList(),
    /** Top (hogging) bar straight length, mm, cover to cover (L - 2 cover). 0 = no top mat. Source in [topLengthSource]. */
    val topBarLength: Double = 0.0,
    /** Tail of the single 90 deg hook per top bar, mm (12 phi). 0 = no hook included. */
    val topBarHookLength: Double = 0.0,
    val topLengthSource: String = "",
    /**
     * The bars the design selected, as count and diameter (mm). The designation strings above are generated from these
     * and nothing may read a bar back out of them: a wording change there must never change a quantity. 0 = the design
     * holds no bars for this group (a record saved before these fields existed also reads 0, and the schedule says so
     * rather than dropping the row).
     */
    val longBottomBarCount: Int = 0,
    val longBottomBarDia: Int = 0,
    val longTopBarCount: Int = 0,
    val longTopBarDia: Int = 0,
    val transBottomBarCount: Int = 0,
    val transBottomBarDia: Int = 0,
    /**
     * Centre-to-centre spacing of the transverse bottom bars along the footing length, mm: the layout the selector
     * placed them at. Carried for the same reason as [longBottomBarSpacing] - the sheet reads a layout, not a bar
     * re-derived from the geometry - and 0 has the same meaning: the design holds no bars for this group.
     */
    val transBottomBarSpacing: Double = 0.0,
    /**
     * Centre-to-centre spacing of the longitudinal top (hogging) bars across the footing width, mm, on the same terms.
     */
    val longTopBarSpacing: Double = 0.0,
    /**
     * Centre-to-centre spacing of the longitudinal bottom bars across the footing width, mm: the layout the selector
     * placed them at, (width - 2 x cover) / (count - 1). It is the design's own layout number, not a per-metre
     * count and not a clause value. 0 = the design holds no bars for this group, the convention of the counts above.
     */
    val longBottomBarSpacing: Double = 0.0
)

class ECPCombinedFooting {

    /**
     * The cover this design runs on, mm, set by the caller from the cover it resolved: Table 4-13 by the exposure
     * class of the tension surface and fcu, floored at the largest bar diameter, against the clause 2-4-3-2-7 floor
     * of Tables 2-21 to 2-23.
     *
     * It is not defaulted here. The 75 mm this engine carried was SBC 304-CR-18's cast-against-ground value, which is
     * not an ECP number, and every effective depth, spacing and bar length in this design is measured from it.
     */
    var coverMm: Double? = null

    /** The cover, or the refusal naming what it is read from. Nothing is invented here. */
    private fun cover(): Double = coverMm ?: throw IllegalArgumentException(
        "No cover to design this ECP combined footing on: the code reads it from Table 4-13 by the exposure class " +
            "of the tension surface and fcu, and from the floor of clause 2-4-3-2-7 in Tables 2-21 to 2-23. Enter " +
            "the exposure class and the environment row, or the cover itself; no constant stands in for them."
    )

    companion object {
        /** ECP 203-2025 printed: 6-7-3-1 forbids slab/beam-analysis of combined footings (the strip statics used here is a rigid-footing, linear-pressure model); 6-7-3-2 allows linear pressure only if Kr = Ec*Ib/(Esoil*b^3) >= 0.5 or the average column spacing < 1.75/beta (Eq 6-60a, 6-60b); otherwise 6-7-3-3 requires an elastic-foundation analysis. Both tests need the soil modulus, which is not an input. */
        const val RIGIDITY_NOT_ASSESSED = "Rigid-footing condition not verified (ECP 203 6-7-3-2: relative rigidity Kr >= 0.5 or column spacing < 1.75/beta needs the soil modulus, not entered). Moments and shears assume linear soil pressure; if the footing is flexible, 6-7-3-3 needs an elastic-foundation analysis."
        const val GAMMA_C = 1.5       // ECP 203 concrete safety factor
        const val GAMMA_S = 1.15      // ECP 203 steel safety factor
        const val GAMMA_CONCRETE = 25.0  // kN/m^3 - unit weight of concrete
        const val GAMMA_G = 1.4       // Dead load factor
        const val GAMMA_Q = 1.6       // Live load factor
        private const val MIN_THICKNESS = 300.0  // mm
        // Footing minimum steel: 6-7-1 item 2 (section-area ratio plus five 12 mm per metre) beside 4-2-1-2-ح item 1's
        // Eq 4-9 via ECPFooting.minFootingSteelRatio. Both reach a footing in bending and the greater governs.
        private const val STEEL_DENSITY = 7850.0  // kg/m^3
        /**
         * The bar diameters this design can choose from, mm, in the order it tries them. The cover is floored at the
         * largest of them, because Table 4-13's footnote makes the cover not less than the bar diameter, so the
         * selector below and the cover resolution in CalculatorEngine read one list and cannot drift apart.
         */
        val AVAILABLE_BARS_MM = listOf(12, 14, 16, 18, 20, 22, 25)
        /** The largest bar this design can choose, mm: the floor its cover is read against. */
        val LARGEST_BAR_MM: Double = AVAILABLE_BARS_MM.max().toDouble()
    }

    /**
     * Design a combined footing for two columns.
     *
     * @param p1 Ultimate axial load on column 1 (kN)
     * @param p2 Ultimate axial load on column 2 (kN)
     * @param col1Width Column 1 width in the transverse direction (mm)
     * @param col1Depth Column 1 depth in the longitudinal direction (mm)
     * @param col2Width Column 2 width in the transverse direction (mm)
     * @param col2Depth Column 2 depth in the longitudinal direction (mm)
     * @param distanceBetweenColumns Center-to-center distance between columns (mm)
     * @param soilBearingCapacity Allowable net soil bearing capacity (kN/m^2) at service level
     * @param footingThickness Footing thickness (mm), default 500
     * @param fcu Concrete compressive strength (MPa)
     * @param fy Steel yield strength (MPa)
     *        service loads are recovered with this same factor (default ~1.5 average DL+LL).
     * @return CombinedFootingResult
     */
    fun design(
        p1: Double,
        p2: Double,
        col1Width: Double,
        col1Depth: Double,
        col2Width: Double,
        col2Depth: Double,
        distanceBetweenColumns: Double,
        soilBearingCapacity: Double,
        footingThickness: Double = 500.0,
        fcu: Double = 25.0,
        // 400, not 360: Table 4-1 is printed for 240, 350, 400, 420, 500, 600 and 700, and 360 is not one of them, so a
        // caller that omitted this argument designed at a grade the print does not carry. 400 is the row rowFor already
        // stepped 360 up to, so this changes no Table 4-1 coefficient; it only stops the default being a grade the code
        // does not print. Every caller in the tree passes fy, so no number moves today.
        fy: Double = 400.0,
        /**
         * The service load under each column, kN, as entered. They replace the recovery this engine used to make by
         * dividing the ultimate loads by the averaged factor, which assumes the live load equals the dead one and comes
         * out low on a dead-heavy footing.
         */
        p1Service: Double? = null,
        p2Service: Double? = null
    ): CombinedFootingResult {
        // ── InputGuard (ADR-010) — ECP 203 ──
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("soilBearingCapacity", soilBearingCapacity)
        InputGuard.positive("distanceBetweenColumns", distanceBetweenColumns)
        InputGuard.positive("footingThickness", footingThickness)
        InputGuard.nonNegative("p1", p1)
        InputGuard.nonNegative("p2", p2)
        val warnings = mutableListOf<String>()
        overReinforced = false

        // ==================== 1. Service Loads ====================
        // As entered, never recovered: dividing the ultimate loads by an averaged factor assumes the live load equals
        // the dead one, and on a dead-heavy footing that assumption sizes the plan under the load it carries.
        val (p1ServiceKn, p2ServiceKn) = FootingServiceLoads.required(p1Service, p2Service)
        val totalService = p1ServiceKn + p2ServiceKn
        val totalUltimate = p1 + p2

        // Column spacing in meters
        val Lcol = distanceBetweenColumns / 1000.0  // m

        // ==================== 2. Minimum Thickness Check ====================
        // ECP 203-2025 6-7-1 item 5: thickness >= 300 mm and not less than the smaller column dimension; sized, not just warned.
        val requestedThickness = footingThickness
        @Suppress("NAME_SHADOWING")
        val footingThickness = ECP2025FootingRules.sizedThickness(requestedThickness, min(min(col1Width, col1Depth), min(col2Width, col2Depth)))
        if (footingThickness > requestedThickness) {
            warnings.add("Thickness raised from ${String.format("%.0f", requestedThickness)} to ${String.format("%.0f", footingThickness)} mm: ECP 203 6-7-1 item 5")
        }

        // ==================== 3. Footing Area ====================
        // Net SBC accounting for footing self-weight
        val tMeters = footingThickness / 1000.0
        val netSBC = soilBearingCapacity - GAMMA_CONCRETE * tMeters
        // A footing weight that uses up the allowable bearing is a failed input; the former silent 0.8*SBC floor hid it.
        require(netSBC > 0.001) {
            "soilBearingCapacity: allowable bearing ${String.format("%.1f", soilBearingCapacity)} kPa is not larger than the footing weight pressure ${String.format("%.1f", GAMMA_CONCRETE * tMeters)} kPa at footingThickness ${String.format("%.0f", footingThickness)} mm"
        }
        val effectiveSBC = netSBC

        // Required area with 10% margin for eccentricity
        val areaRequired = totalService * 1.1 / effectiveSBC

        // ==================== 4. Locate Centroid of Loads ====================
        // Distance from column 1 to resultant of loads (service level)
        val centroidFromCol1 = p2ServiceKn * Lcol / totalService  // m

        // ==================== 5. Footing Dimensions ====================
        // Length: must accommodate centroid with projections on both sides
        // Minimum projection beyond columns: 150 mm (0.15 m)
        val minProjection = 0.15
        // Projection is measured from the column FACE, so the column half-depth is added to the centre distance.
        val minLengthFromCentroid = centroidFromCol1 + minProjection + col1Depth / 2000.0
        val minProjectionRight = (Lcol - centroidFromCol1) + minProjection + col2Depth / 2000.0
        val minLength = 2.0 * max(minLengthFromCentroid, minProjectionRight)
        val lengthM = max(sqrt(areaRequired * 2.5), minLength)  // L/B ~ 2.5
        val length = ceil(lengthM * 20.0) / 20.0  // Round up to 50 mm

        // Width from area requirement
        val widthM = areaRequired / length
        val width = ceil(widthM * 20.0) / 20.0  // Round up to 50 mm

        // Verify actual area
        val actualArea = length * width
        val actualNetSBC = totalService / actualArea

        // Projections from centroid
        // The footing is centred on the load resultant (resultant is centroidFromCol1 from column 1), so column 1
        // sits (length/2 - centroidFromCol1) from the left edge and column 2 sits Lcol further along.
        val col1X = length / 2.0 - centroidFromCol1   // m, left edge to col1 centre
        val col2X = col1X + Lcol                      // m, left edge to col2 centre

        // ==================== 7. Soil Pressure (Ultimate Level) ====================
        // For combined footing, soil pressure is approximately uniform when centroid
        // of loads coincides with centroid of footing
        val qUniform = totalUltimate / (length * width * 1e6) * 1e6  // kN/m^2
        // q = P_total / (L * B) in consistent units
        val qSoilUlt = totalUltimate / (length * width)  // kN/m^2

        // For eccentric loading, compute max/min pressure
        // Resultant location relative to footing centroid
        val footingCentroid = length / 2.0
        val eccentricity = abs(footingCentroid - (col1X + centroidFromCol1))
        val momentAboutBase = totalUltimate * eccentricity  // kN.m
        val sectionModulus = width * length * length / 6.0   // m^3
        val qMax = qSoilUlt + momentAboutBase / sectionModulus
        val qMin = max(qSoilUlt - momentAboutBase / sectionModulus, 0.0)

        // The same statics at service level, from the service loads recovered above rather than from the ultimate
        // pressures divided by a factor: one implementation of the pressure, run on the two load sets the design
        // already holds. A saved record needs this, because the bearing check and the footing record are stated at
        // service level and an ultimate number under a service name is wrong whatever the field is called.
        val qSoilService = totalService / (length * width)  // kN/m^2
        val momentService = totalService * eccentricity  // kN.m
        val qMaxService = qSoilService + momentService / sectionModulus
        val qMinService = max(qSoilService - momentService / sectionModulus, 0.0)

        // Check soil bearing capacity at ultimate (approximately SBC * avgFactor)
        val ultSBC = soilBearingCapacity * 1.5
        if (qMax > ultSBC) {
            warnings.add("Max soil pressure ${String.format("%.1f", qMax)} kN/m^2 may exceed capacity - verify SBC at ultimate level")
        }
        if (qMin < 0) {
            warnings.add("Negative soil pressure (separation) detected - increase footing length")
        }

        // ==================== 8. Longitudinal Bending Design ====================
        // Use uniform pressure for design (conservative when eccentricity is small)

        // --- Positive moment (bottom steel) ---
        // Critical sections at column faces (cantilever portions)
        // Cantilever left of col1
        val cantLeft = col1X - col1Depth / 2000.0  // m (from left edge to col1 face)
        // Cantilever right of col2
        val cantRight = (length - col2X) - col2Depth / 2000.0  // m (from col2 face to right edge)

        // Positive moment at cantilever tips (worst case)
        val muPosLeft = qSoilUlt * width * cantLeft * cantLeft / 2.0   // kN.m
        val muPosRight = qSoilUlt * width * cantRight * cantRight / 2.0 // kN.m
        val muPosMax = max(muPosLeft, muPosRight)

        // --- The moments, which do not depend on d ---
        // Beam analysis of the strip: upward line load w = q*B, point loads P1 at x=col1X and P2 at x=col2X.
        // Between the columns V(x) = w*x - P1; the hogging moment peaks where V = 0, at x0 = P1/w, if x0 lies
        // between the columns. M(x0) = w*x0^2/2 - P1*(x0 - col1X) (negative = top tension).
        val wLine = qSoilUlt * width  // kN/m
        val x0 = if (wLine > 0) p1 / wLine else col1X
        val muNeg = if (x0 > col1X && x0 < col2X) {
            max(0.0, -(wLine * x0 * x0 / 2.0 - p1 * (x0 - col1X)))
        } else {
            0.0
        }

        // Transverse moments per meter at each column: M = q * cant^2 / 2. Neither depends on d; the design WIDTH
        // does, and it is taken below at the depth the design ends on.
        val transCantCol1 = (width * 1000.0 - col1Width) / 2.0  // mm
        val muTransCol1 = qSoilUlt * (transCantCol1 / 1000.0).pow(2) / 2.0  // kN.m/m
        val transCantCol2 = (width * 1000.0 - col2Width) / 2.0
        val muTransCol2 = qSoilUlt * (transCantCol2 / 1000.0).pow(2) / 2.0
        val muTransMax = max(muTransCol1, muTransCol2)

        // ==================== 6. Effective Depth ====================
        // A footing has no ties, so d is the thickness less the cover and half a bar - and the bar is not known until
        // the steel is designed. The stand-in is half a Dia 20, taken before any bar is chosen, exactly as the SBC and
        // ACI footing engines did before their two-pass; here the steel it designs picks the bar, and the bar the
        // design places sets the depth. Everything downstream - both flexure rows, the transverse widths, the one-way
        // shear sections and capacity, both punching checks, and the depth on the result - belongs to that bar.
        val halfBarStandInMm = 10.0
        val standInDepthMm = footingThickness - cover() - halfBarStandInMm
        val placedHalfBarMm = placedBarHalfMm(
            standInDepthMm = standInDepthMm,
            muPosMax = muPosMax, muNeg = muNeg, muTransMax = muTransMax,
            widthMm = width * 1000.0, lengthM = length,
            footingThickness = footingThickness, fcu = fcu, fy = fy
        )
        val effectiveDepth = footingThickness - cover() - placedHalfBarMm
        val d = effectiveDepth

        // Design bottom reinforcement for max positive moment (per meter width of footing)
        val longBottomAsMm2 = designFlexuralSteel(
            mu = muPosMax,
            b = width * 1000.0,   // mm - full footing width
            d = d,
            fcu = fcu,
            fy = fy,
            sectionH = footingThickness
        )

        // --- Negative moment (top steel between columns) ---
        val longTopAsMm2 = if (muNeg > 0) {
            designFlexuralSteel(
                mu = muNeg,
                b = width * 1000.0,
                d = d,
                fcu = fcu,
                fy = fy,
                sectionH = footingThickness
            )
        } else {
            0.0
        }

        // ==================== 9. Transverse Bending Design ====================
        // Transverse bending at each column face
        // Critical width for transverse design = column width + 0.75*d each side (per ECP 203)
        val transWidthCol1 = col1Width + 1.5 * d  // mm
        val transWidthCol2 = col2Width + 1.5 * d  // mm

        val transBottomAsMm2 = designFlexuralSteel(
            mu = muTransMax,
            b = 1000.0,  // per meter width
            d = d,
            fcu = fcu,
            fy = fy,
            sectionH = footingThickness
        )

        // ==================== 10. One-Way Shear Check ====================
        // One-way shear at d/2 from each column face: ECP 203-2025 6-7-3-2 with Fig 6-3-26 and 4-2-4-1-1 (a).
        // The shear is the soil reaction outside the section, so d/2 carries more than d (an earlier edit moved it out to d and under-estimated it).
        // V(x) = w*x - P1*[x > col1X] - P2*[x > col2X], strip analysis with the same line load as above.
        val dM = d / 1000.0
        fun shearAt(x: Double): Double {
            var v = wLine * x
            if (x > col1X) v -= p1
            if (x > col2X) v -= p2
            return abs(v)
        }
        val xFace1L = col1X - col1Depth / 2000.0
        val xFace1R = col1X + col1Depth / 2000.0
        val xFace2L = col2X - col2Depth / 2000.0
        val xFace2R = col2X + col2Depth / 2000.0
        val dHalf = dM / 2.0
        val vuLeft = if (xFace1L - dHalf > 0) shearAt(xFace1L - dHalf) else 0.0
        val vuInnerL = shearAt(min(xFace1R + dHalf, (col1X + col2X) / 2.0))
        val vuInnerR = shearAt(max(xFace2L - dHalf, (col1X + col2X) / 2.0))
        val vuRight = if (xFace2R + dHalf < length) shearAt(xFace2R + dHalf) else 0.0
        val vuMax = max(max(vuLeft, vuRight), max(vuInnerL, vuInnerR))

        // One-way shear capacity: Vc = qcu * B * d
        // ECP 203-2025 Eq 4-29 (printed 4-19): qcu = 0.16 sqrt(fcu/gc)
        val qcu = ECP2025ConcreteShear.oneWayQcu(fcu, GAMMA_C)  // MPa, ECP 203 Eq 4-29 (PDF)
        val vc = qcu * (width * 1000.0) * d / 1000.0  // kN (B in mm, d in mm -> convert)

        val oneWayShearSafe = vuMax <= vc
        if (!oneWayShearSafe) {
            warnings.add("One-way shear V_u = ${String.format("%.1f", vuMax)} kN > V_c = ${String.format("%.1f", vc)} kN - increase thickness or concrete grade")
        }

        // ==================== 11. Punching Shear Check ====================
        // ECP 203-2025 Eq 4-44/4-46: critical perimeter at d/2 from the face, truncated at the footing edge
        // (edge / corner columns), net of the soil reaction inside the perimeter.
        val widthMm = width * 1000.0
        val punchingCol1 = checkPunchingShear(
            columnLabel = "Column 1",
            columnWidth = col1Width,
            columnDepth = col1Depth,
            d = d,
            load = p1,
            fcu = fcu,
            marginLeftMm = (col1X - col1Depth / 2000.0) * 1000.0,
            marginRightMm = Double.MAX_VALUE,
            marginSideMm = (widthMm - col1Width) / 2.0,
            qSoil = qSoilUlt
        )
        val punchingCol1Safe = punchingCol1.isSafe
        if (!punchingCol1Safe) {
            warnings.add("Punching shear at Column 1 not satisfied - increase thickness")
        }

        val punchingCol2 = checkPunchingShear(
            columnLabel = "Column 2",
            columnWidth = col2Width,
            columnDepth = col2Depth,
            d = d,
            load = p2,
            fcu = fcu,
            marginLeftMm = Double.MAX_VALUE,
            marginRightMm = (length - col2X - col2Depth / 2000.0) * 1000.0,
            marginSideMm = (widthMm - col2Width) / 2.0,
            qSoil = qSoilUlt
        )
        val punchingCol2Safe = punchingCol2.isSafe
        if (!punchingCol2Safe) {
            warnings.add("Punching shear at Column 2 not satisfied - increase thickness")
        }

        // A footing whose critical section does not close at one of its columns has no punching check to report, so the
        // design stops here instead of issuing a footing that reads as checked. The refusal carries the numbers and the
        // inputs that move them; a thicker section does not close a section the width cuts.
        InputGuard.require(punchingCol1.assessed, punchingCol1.refusal ?: "Punching shear at Column 1 is not checked")
        InputGuard.require(punchingCol2.assessed, punchingCol2.refusal ?: "Punching shear at Column 2 is not checked")

        // ==================== 12. Select Reinforcement ====================
        // Longitudinal bottom steel - bars distributed across footing width
        val longBottomBarResult = selectFootingBars(longBottomAsMm2, (width * 1000.0).toInt())  // longitudinal bars spread across the footing WIDTH
        // Typed on the val, not inferred: the else branch is a BarSelection too, so the compiler sees one type here and
        // cannot fall back to Any on a mixed if/else.
        val longTopBarResult: BarSelection = if (longTopAsMm2 > 0) {
            selectFootingBars(longTopAsMm2, (width * 1000.0).toInt())
        } else {
            BarSelection(0, "None", 0, 0.0)
        }

        // Transverse bottom steel - bars distributed along footing length
        // Place concentrated under each column (within transverse effective width)
        // transBottomAsMm2 is PER METER (b = 1000); total along the footing = perMeter * length.
        val transSpreadingWidthMm = (length * 1000.0).toInt()
        val transBottomBarResult = selectFootingBars(transBottomAsMm2 * length, transSpreadingWidthMm, minSpacing = 100.0, maxSpacing = 200.0)

        // ==================== 13. Quantities ====================
        val concreteVolume = length * width * tMeters  // m^3

        // Steel weight estimate
        val longBottomWeight = if (longBottomBarResult.count > 0) {
            longBottomBarResult.count * PI * (longBottomBarResult.dia / 2.0).pow(2) / 1e6 * CombinedTopBar.straightMm(length * 1000.0, cover()) / 1000.0 * STEEL_DENSITY  // bar as placed: L - 2 cover, straight (one length for weight, sheet and BBS)
        } else 0.0
        val transWeight = if (transBottomBarResult.count > 0) {
            transBottomBarResult.count * PI * (transBottomBarResult.dia / 2.0).pow(2) / 1e6 * CombinedTopBar.straightMm(width * 1000.0, cover()) / 1000.0 * STEEL_DENSITY  // bar as placed: B - 2 cover, straight
        } else 0.0
        // Top (hogging) bars: cover to cover plus one hook (CombinedTopBar: the design reference, ECP 203-2025 Table 4-7). No cut-off is computed.
        val topDia = longTopBarResult.dia.toDouble()
        val topStraightMm = if (longTopBarResult.count > 0) CombinedTopBar.straightMm(length * 1000.0, cover()) else 0.0
        val topHookMm = if (longTopBarResult.count > 0) CombinedTopBar.hookMm(topDia, footingThickness, cover()) else 0.0
        val longTopWeight = if (longTopBarResult.count > 0) {
            longTopBarResult.count * PI * (topDia / 2.0).pow(2) / 1e6 * (topStraightMm + topHookMm) / 1000.0 * STEEL_DENSITY
        } else 0.0
        val steelWeight = longBottomWeight + longTopWeight + transWeight

        // ==================== 14. Final Safety Assessment ====================
        if (overReinforced) warnings.add("Flexure: K exceeds Rmax/gamma_c (ECP 203 Eq 4-4, Table 4-1) in at least one section; increase the thickness")
        // Bearing at service level, against the net allowable SBC (allowable minus footing weight) that sized the plan
        // area. Ultimate pressure is never compared with the allowable. The service pressure is the one computed with
        // the service loads above, not the ultimate qMax divided by the factor: dividing back out would be a second
        // implementation of the load combination, and it would hide the factor inside the answer.
        val bearingSafe = qMaxService <= netSBC + 1e-9
        if (!bearingSafe) warnings.add("Service soil pressure ${String.format("%.1f", qMaxService)} kN/m^2 exceeds the net allowable ${String.format("%.1f", netSBC)} kN/m^2 - enlarge the footing")
        val isSafe = oneWayShearSafe && punchingCol1Safe && punchingCol2Safe
                && qMin >= 0 && longBottomAsMm2 > 0 && !overReinforced && bearingSafe

        return CombinedFootingResult(
            footingLength = length,
            footingWidth = width,
            footingThickness = footingThickness,
            effectiveDepth = d,
            qMax = qMax,
            qMin = qMin,
            qMaxService = qMaxService,
            qMinService = qMinService,
            centroidFromCol1 = centroidFromCol1,
            longBottomAs = longBottomAsMm2 / 100.0,      // mm^2 -> cm^2
            longTopAs = longTopAsMm2 / 100.0,
            longBottomBars = longBottomBarResult.label,
            longBottomBarCount = longBottomBarResult.count,
            longBottomBarDia = longBottomBarResult.dia,
            longBottomBarSpacing = longBottomBarResult.spacingMm,
            longTopBars = longTopBarResult.label,
            longTopBarCount = longTopBarResult.count,
            longTopBarDia = longTopBarResult.dia,
            longTopBarSpacing = longTopBarResult.spacingMm,
            transBottomAs = transBottomAsMm2 / 100.0,
            transBottomBars = transBottomBarResult.label,
            transBottomBarCount = transBottomBarResult.count,
            transBottomBarDia = transBottomBarResult.dia,
            transBottomBarSpacing = transBottomBarResult.spacingMm,
            oneWayShearVu = vuMax,
            oneWayShearVc = vc,
            oneWayShearSafe = oneWayShearSafe,
            punchingCol1Safe = punchingCol1Safe,
            punchingCol2Safe = punchingCol2Safe,
            punchingCol1Applied = punchingCol1.applied,
            punchingCol1Capacity = punchingCol1.capacity,
            punchingCol2Applied = punchingCol2.applied,
            punchingCol2Capacity = punchingCol2.capacity,
            punchingCol1Perimeter = punchingPerimeter(col1Width, col1Depth, d, (col1X - col1Depth / 2000.0) * 1000.0, Double.MAX_VALUE, (widthMm - col1Width) / 2.0),
            punchingCol2Perimeter = punchingPerimeter(col2Width, col2Depth, d, Double.MAX_VALUE, (length - col2X - col2Depth / 2000.0) * 1000.0, (widthMm - col2Width) / 2.0),
            // The face the top mat anchors from, stated where the column was placed: col1X is the centre from the near
            // end, so the face is half a column depth nearer.
            column1FaceOffsetMm = (col1X * 1000.0 - col1Depth / 2.0),
            concreteVolume = concreteVolume,
            steelWeight = steelWeight,
            isSafe = isSafe,
            warnings = warnings,
            assessmentIncomplete = listOf(RIGIDITY_NOT_ASSESSED),
            topBarLength = topStraightMm,
            topBarHookLength = topHookMm,
            topLengthSource = if (longTopBarResult.count > 0) CombinedTopBar.source(topDia, footingThickness, cover()) else ""
        )
    }


    // ==================== Private Helper Methods ====================

    /**
     * Design flexural reinforcement for a given moment using the K-method.
     * ECP 203 Clause 4-2-2-1.
     *
     * @param mu Design moment (kN.m)
     * @param b Section width (mm)
     * @param d Effective depth (mm)
     * @param fcu Concrete strength (MPa)
     * @param fy Steel yield strength (MPa)
     * @return Required steel area (mm^2)
     */
    // Set by designFlexuralSteel when K exceeds Rmax/gamma_c (ECP 203-2025 Eq 4-4); read once per design() call.
    private var overReinforced = false

    /**
     * Half the bar the design places, found by designing the steel at a stand-in depth.
     *
     * The three rows a combined footing places - longitudinal bottom, longitudinal top, transverse - are designed at
     * [standInDepthMm] and the bars they select are the answer: the deepest of the three is the one that takes the
     * cover and half its own diameter off the thickness. Nothing here is reported; the caller recomputes every row at
     * the depth this returns, which is why the second pass's steel is the steel the result carries.
     */
    private fun placedBarHalfMm(
        standInDepthMm: Double,
        muPosMax: Double,
        muNeg: Double,
        muTransMax: Double,
        widthMm: Double,
        lengthM: Double,
        footingThickness: Double,
        fcu: Double,
        fy: Double
    ): Double {
        val bottom = designFlexuralSteel(muPosMax, widthMm, standInDepthMm, fcu, fy, footingThickness)
        val top = if (muNeg > 0) designFlexuralSteel(muNeg, widthMm, standInDepthMm, fcu, fy, footingThickness) else 0.0
        val trans = designFlexuralSteel(muTransMax, 1000.0, standInDepthMm, fcu, fy, footingThickness)
        val bottomBars = selectFootingBars(bottom, widthMm.toInt())
        val topBars = if (top > 0) selectFootingBars(top, widthMm.toInt()) else BarSelection(0, "None", 0, 0.0)
        val transBars = selectFootingBars(trans * lengthM, (lengthM * 1000.0).toInt())
        return maxOf(bottomBars.dia, topBars.dia, transBars.dia) / 2.0
    }

    private fun designFlexuralSteel(
        mu: Double,
        b: Double,
        d: Double,
        fcu: Double,
        fy: Double,
        sectionH: Double = 0.0
    ): Double {
        if (mu <= 0 || b <= 0 || d <= 0) return 0.0

        val Mu = mu * 1e6  // N.mm
        val fs = fy / GAMMA_S

        // K = Mu / (fcu * b * d^2)
        val K = Mu / (fcu * b * d * d)

        // K_bal (dynamically calculated per ECP 203)
        val kBal = calculateKBalForFooting(fcu, fy)

        // Lever arm: z = d * (0.5 + sqrt(0.25 - K/0.893)) — 0.893 = γc/(2×0.67) per ECP 203
        val z = ECP2025Flexure.leverArm(min(K, kBal), d)
        if (K > kBal) overReinforced = true

        // Required steel
        var asRequired = Mu / (fs * z)

        // Minimum steel: 4-2-1-2-ح item 1's Eq 4-9 with that clause's floors on b x d, via
        // ECPFooting.minFootingSteelRatio, beside 6-7-1 item 2's minimum on the section area. Neither clause displaces
        // the other - 6-7-1 says nothing about 4-2-1-2-ح - so a footing in bending takes the greater of the two. This
        // function has one kind of caller, a footing, so there is no second minimum to fall back to; the branch that
        // used to sit here could never be taken.
        val eqMin = ECPFooting.minFootingSteelRatio(fcu, fy) * b * d
        val asMin = if (sectionH > 0.0) max(eqMin, ECP2025FootingRules.minSteelMm2(fcu, fy, b, sectionH)) else eqMin

        asRequired = max(asRequired, asMin)

        return asRequired
    }

    /**
     * Calculate K_bal for footing design.
     * Uses strain compatibility per ECP 203 Clause 4-2-2-1.
     * For fcu=25, fy=360: K_bal ~ 0.186
     */
    private fun calculateKBalForFooting(fcu: Double, fy: Double): Double = ECP2025Flexure.kLimit(fy)

    /**
     * One column's punching result.
     *
     * [assessed] false means the footing leaves no closed critical section at that column, so the check carries no
     * verdict at all: it is neither a pass nor a failure.
     */
    private data class PunchingCheck(
        val assessed: Boolean,
        val isSafe: Boolean,
        val applied: Double,
        val capacity: Double,
        val perimeter: Double,
        val refusal: String?
    )

    /** Critical perimeter bo (mm) at d/2 from the column faces, truncated at the footing edge; the same value checkPunchingShear uses. */
    private fun punchingPerimeter(
        columnWidth: Double, columnDepth: Double, d: Double,
        marginLeftMm: Double, marginRightMm: Double, marginSideMm: Double
    ): Double {
        val half = d / 2.0
        val eL = min(marginLeftMm.coerceAtLeast(0.0), half)
        val eR = min(marginRightMm.coerceAtLeast(0.0), half)
        val eS = min(marginSideMm.coerceAtLeast(0.0), half)
        val along = columnDepth + eL + eR
        val across = columnWidth + 2.0 * eS
        var bo = 2.0 * (along + across)
        if (marginLeftMm < half) bo -= across
        if (marginRightMm < half) bo -= across
        if (marginSideMm < half) bo -= 2.0 * along
        return bo
    }

    /**
     * Check punching shear at a column per ECP 203-2025 4-2-2-3.
     *
     * The critical section is taken at d/2 from the column faces and b0 is its length (Eq 4-44, qup = Qup / (b0 d)).
     * The capacity is the smallest of Eq 4-46-a/b/c through ECP2025ConcreteShear.
     *
     * 4-2-2-3 draws a critical section, and gives an alpha, for an interior, an edge and a corner column, and for
     * nothing else. A section that runs off two opposite free edges is not one of those three: what is left of it
     * inside the concrete is two disconnected lines, so there is no b0 and no capacity to compare against. That
     * geometry is refused here rather than labelled a corner, because the corner figure is a section cut on two
     * adjacent sides and its alpha of 2 would be applied to a shape the print never drew.
     */
    private fun checkPunchingShear(
        columnLabel: String,   // "Column 1" / "Column 2" - the refusal names the column it is about
        columnWidth: Double,   // mm, across the footing width
        columnDepth: Double,   // mm, along the footing length
        d: Double,
        load: Double,          // kN - ultimate column load
        fcu: Double,           // MPa
        marginLeftMm: Double,  // column face to footing edge, along length, left
        marginRightMm: Double, // same, right
        marginSideMm: Double,  // column face to footing edge, across the width (each side)
        qSoil: Double          // kPa factored soil reaction
    ): PunchingCheck {
        val half = d / 2.0
        // The section closes only where the concrete reaches d/2 past the column face on every side it crosses. Two
        // opposite edges cut by the same section leave nothing to measure, and 4-2-2-3 has no figure for that shape.
        val sidesCut = marginSideMm < half
        val endsCut = marginLeftMm < half && marginRightMm < half
        if (sidesCut || endsCut) {
            // The width the footing has, read back from the side margin: columnWidth + 2 x margin, which goes negative
            // when the footing is narrower than the column and must still be reported as the width it has.
            val widthMm = columnWidth + 2.0 * marginSideMm
            val neededWidthMm = columnWidth + d
            val endText = if (endsCut) String.format(
                " and the column faces are %.0f mm and %.0f mm from the footing ends, where the section needs %.0f mm each side",
                marginLeftMm, marginRightMm, half
            ) else ""
            return PunchingCheck(
                assessed = false,
                isSafe = false,
                applied = 0.0,
                capacity = 0.0,
                perimeter = 0.0,
                refusal = String.format(
                    "Punching shear at %s has no critical section: the footing is %.0f mm wide and the section closes only at %.0f mm (column %.0f mm + d %.0f mm), so it runs off two opposite free edges%s. ECP 203 4-2-2-3 draws a section for an interior, an edge and a corner column only, so no verified section covers this column. The design stops rather than issuing a footing whose punching was not checked: widen the footing, reduce the column, or raise the bearing capacity so the plan can be wider. Widening the footing is what closes it: the width the section needs is the column plus d, so increasing the thickness needs more width, not less.",
                    columnLabel, widthMm, neededWidthMm, columnWidth, d, endText
                )
            )
        }
        val eL = min(marginLeftMm.coerceAtLeast(0.0), half)
        val eR = min(marginRightMm.coerceAtLeast(0.0), half)
        val eS = min(marginSideMm.coerceAtLeast(0.0), half)
        val along = columnDepth + eL + eR
        val across = columnWidth + 2.0 * eS
        val bo = punchingPerimeter(columnWidth, columnDepth, d, marginLeftMm, marginRightMm, marginSideMm)
        // One end cut is the print's edge figure: the legs run d/2 past the far face and stop at the free edge. A column
        // set back by less than d/2 is not drawn in the print, and stopping the legs at the edge is the app's reading
        // of the d/2 rule for it. The corner figure is not reachable from these margins - the side margin is symmetric
        // and the inner end margin is never cut - so no branch here claims it.
        val position = if (marginLeftMm < half || marginRightMm < half) ColumnPosition.EDGE else ColumnPosition.INTERIOR
        // Net force: column load minus the factored soil reaction inside the critical perimeter (statics; replaces the flat 0.9).
        val areaM2 = along * across / 1e6
        val net = (load - qSoil * areaM2).coerceAtLeast(0.0)
        if (bo <= 0.0) return PunchingCheck(
            assessed = false,
            isSafe = false,
            applied = 0.0,
            capacity = 0.0,
            perimeter = 0.0,
            refusal = String.format(
                "Punching shear at %s has no critical section: the perimeter came out as %.0f mm. Check the column and footing dimensions.",
                columnLabel, bo
            )
        )
        val qpApplied = net * 1000.0 / (bo * d)  // MPa
        val qpCapacity = ECP2025ConcreteShear.punchingQcup(fcu, d, bo, columnWidth, columnDepth, position)
        return PunchingCheck(true, qpApplied <= qpCapacity, qpApplied, qpCapacity, bo, null)
    }

    /** What the selector placed: the count, the designation string, the diameter, and the spacing that count implies. */
    private data class BarSelection(val count: Int, val label: String, val dia: Int, val spacingMm: Double)

    /**
     * Select footing bar arrangement (bars spread across a given width).
     *
     * @param requiredArea Required total steel area (mm^2)
     * @param spreadingWidth Width over which bars are distributed (mm)
     * @param minSpacing Minimum bar spacing (mm)
     * @param maxSpacing Maximum bar spacing (mm)
     * @return the count, the designation string, the diameter, and the centre-to-centre spacing that count implies
     */
    private fun selectFootingBars(
        requiredArea: Double,
        spreadingWidth: Int,
        minSpacing: Double = 100.0,
        maxSpacing: Double = 200.0
    ): BarSelection {
        if (requiredArea <= 0) return BarSelection(0, "None", 0, 0.0)

        // Choose bar diameter based on required area
        val availableBars = AVAILABLE_BARS_MM
        val barDia = availableBars.firstOrNull { dia ->
            val barArea = PI * (dia.toDouble() / 2.0).pow(2)
            val spacing = spreadingWidth / ceil(requiredArea / barArea).toInt()
            spacing >= minSpacing && spacing <= maxSpacing
        } ?: 16

        val barArea = PI * (barDia.toDouble() / 2.0).pow(2)
        var numBars = ceil(requiredArea / barArea).toInt().coerceAtLeast(3)

        // Verify spacing
        val trialSpacing = (spreadingWidth - 2 * cover()) / (numBars - 1).coerceAtLeast(1)
        if (trialSpacing > maxSpacing) {
            numBars = ceil((spreadingWidth - 2 * cover()) / maxSpacing + 1).toInt()
        }
        if (trialSpacing < minSpacing && numBars > 1) {
            numBars = floor((spreadingWidth - 2 * cover()) / minSpacing + 1).toInt().coerceAtLeast(2)
        }

        // The spacing the final count implies, at the cover the engine assumes: n bars over the clear width leave
        // (width - 2 cover) / (n - 1) between centres. That is the layout number, and it is the one the schedule and
        // the weight are drawn from. 1000 / n is not it: that is a per-metre count, and a per-metre count read as a
        // spacing across a fixed width is the shape of error this file has produced before.
        val spacing = (spreadingWidth - 2 * cover()) / (numBars - 1).coerceAtLeast(1)

        return BarSelection(numBars, "${numBars}\u03A6${barDia}", barDia, spacing)
    }

    /**
     * Calculate one-way shear capacity of concrete per ECP 203.
     * qcu = 0.16 * sqrt(fcu / gamma_c)  (ECP 203-2025 Eq 4-29)
     *
     * @param fcu Concrete strength (MPa)
     * @return Shear stress capacity (MPa)
     */
    fun calculateOneWayShearCapacity(fcu: Double): Double {
        // ── InputGuard (ADR-010) — ECP 203 ──
        InputGuard.positive("fcu", fcu)
        return ECP2025ConcreteShear.oneWayQcu(fcu, GAMMA_C)  // ECP 203 Eq 4-29
    }

    /**
     * Calculate punching shear capacity of concrete per ECP 203.
     * qp = 0.316 * sqrt(fcu / gamma_c): ECP 203-2025 Eq 4-46-c upper bound only (PDF), WITHOUT ls,
     * Eq 4-46-a and the 1.70 cap. Not used by the design path; use ECP2025ConcreteShear.punchingQcup.
     *
     * @param fcu Concrete strength (MPa)
     * @return Punching shear stress capacity (MPa)
     */
    fun calculatePunchingShearCapacity(fcu: Double): Double {
        // ── InputGuard (ADR-010) — ECP 203 ──
        InputGuard.positive("fcu", fcu)
        return 0.316 * sqrt(fcu / GAMMA_C)
    }

    /**
     * Calculate minimum reinforcement area per ECP 203.
     * Both branches read [EcpMinSteel.ratioEq49]: ECP 203-2025 4-2-1-2-ح item 1, Eq 4-9 with the
     * clause's percentage floors. The former beam branch, 0.26 * (fcu / fy), carried no square root
     * and was not the same number as the footing branch at any fcu.
     *
     * @param b Width (mm)
     * @param d Effective depth (mm)
     * @param fcu Concrete strength (MPa)
     * @param fy Steel yield strength (MPa)
     * @param isFooting True for footing elements
     * @return Minimum steel area (mm^2)
     */
    fun calculateMinSteel(
        calculated: Double,
        b: Double,
        d: Double,
        fcu: Double,
        fy: Double,
        isFooting: Boolean = true
    ): Double {
        return if (isFooting) {
            // A footing takes both clauses: 6-7-1 item 2's section-area minimum and 4-2-1-2-ح item 1's flexural one,
            // the greater governing, exactly as ECPFooting.designSection applies them.
            max(
                ECPFooting.minFootingSteelRatio(fcu, fy) * b * d,
                EcpMinSteel.minimumArea(calculated, b, d, d, fcu, fy)
            )
        } else {
            EcpMinSteel.minimumArea(calculated, b, d, d, fcu, fy)
        }
    }

    /**
     * Calculate development (anchorage) length per ECP 203.
     * La = 0.5 * fy * dia / fbd
     * fbd = 0.6 * sqrt(fcu) for deformed bars
     * fbd = 0.3 * sqrt(fcu) for plain bars
     *
     * @param fy Steel yield strength (MPa)
     * @param dia Bar diameter (mm)
     * @param fcu Concrete strength (MPa)
     * @param isDeformed True for deformed bars (default)
     * @return Development length (mm)
     */
    fun calculateDevelopmentLength(
        fy: Double,
        dia: Double,
        fcu: Double,
        isDeformed: Boolean = true
    ): Double {
        // ── InputGuard (ADR-010) — ECP 203 ──
        InputGuard.positive("fy", fy)
        InputGuard.positive("dia", dia)
        InputGuard.positive("fcu", fcu)
        val fbd = if (isDeformed) 0.6 * sqrt(fcu) else 0.3 * sqrt(fcu)
        // ECP 203 §5-2-2: Ld = (fy/γs) × φ / (4 × fbd)
        return 0.5 * (fy / GAMMA_S) * dia / fbd.coerceAtLeast(0.1)
    }

    /**
     * Quick check: estimate required footing thickness for given loads.
     * Iterates to find minimum thickness satisfying one-way and punching shear.
     *
     * @param p1 Ultimate load column 1 (kN)
     * @param p2 Ultimate load column 2 (kN)
     * @param col1Width Column 1 width (mm)
     * @param col1Depth Column 1 depth (mm)
     * @param col2Width Column 2 width (mm)
     * @param col2Depth Column 2 depth (mm)
     * @param distanceBetweenColumns Distance between columns (mm)
     * @param soilBearingCapacity SBC (kN/m^2)
     * @param fcu Concrete strength (MPa)
     * @return Recommended minimum thickness (mm)
     */
    fun estimateMinimumThickness(
        p1: Double,
        p2: Double,
        col1Width: Double,
        col1Depth: Double,
        col2Width: Double,
        col2Depth: Double,
        distanceBetweenColumns: Double,
        soilBearingCapacity: Double,
        fcu: Double
    ): Double {
        // ── InputGuard (ADR-010) — ECP 203 ──
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("soilBearingCapacity", soilBearingCapacity)
        InputGuard.positive("distanceBetweenColumns", distanceBetweenColumns)
        // Start from minimum thickness and increment by 50mm
        var thickness = MIN_THICKNESS
        for (i in 0..20) {
            val result = design(
                p1 = p1, p2 = p2,
                col1Width = col1Width, col1Depth = col1Depth,
                col2Width = col2Width, col2Depth = col2Depth,
                distanceBetweenColumns = distanceBetweenColumns,
                soilBearingCapacity = soilBearingCapacity,
                footingThickness = thickness,
                fcu = fcu
            )
            if (result.oneWayShearSafe && result.punchingCol1Safe && result.punchingCol2Safe) {
                return thickness
            }
            thickness += 50.0
        }
        return thickness  // Return last tried value if no solution found
    }
}