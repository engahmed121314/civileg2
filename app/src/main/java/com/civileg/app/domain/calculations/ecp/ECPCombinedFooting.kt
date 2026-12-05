package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.base.FootingRigidity
import com.civileg.app.domain.calculations.base.FootingRigidityStatus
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
 * - ECP 203 Clause 4-3-2 (Punching Shear)
 * - ECP 203 Clause 4-2-1-2 (Minimum Reinforcement)
 */
data class CombinedFootingResult(
    val footingLength: Double,       // m
    val footingWidth: Double,        // m
    val footingThickness: Double,    // mm
    val effectiveDepth: Double,      // mm
    val qMax: Double,                // kN/m^2 max soil pressure (ultimate)
    val qMin: Double,                // kN/m^2 min soil pressure (ultimate)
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
    // General
    val concreteVolume: Double,      // m^3
    val steelWeight: Double,         // kg
    val isSafe: Boolean,
    val warnings: List<String>,
    /** Checks this model cannot make. Not a failure and not a pass: the verdict stays pending, a computed failure still wins. */
    val assessmentIncomplete: List<String> = emptyList(),
    /** ECP 203-2025 6-7-3-2 rigid-method check. Null only for a result built before the check existed. */
    val rigidity: FootingRigidity? = null,
    /** Top (hogging) bar straight length, mm, cover to cover (L - 2 cover). 0 = no top mat. Source in [topLengthSource]. */
    val topBarLength: Double = 0.0,
    /** Tail of the single 90 deg hook per top bar, mm (12 phi). 0 = no hook included. */
    val topBarHookLength: Double = 0.0,
    val topLengthSource: String = ""
)

class ECPCombinedFooting {

    companion object {
        /** ECP 203-2025 6-7-3-1 forbids slab/beam-analysis of combined footings (the strip statics used here is a rigid-footing, linear-pressure model); 6-7-3-2 allows linear pressure only if Kr = Ec*Ib/(Esoil*b^3) >= 0.5 or the average column spacing < 1.75/beta (Eq 6-60a, 6-60b); otherwise 6-7-3-3 requires an elastic-foundation analysis. The clause is read from this app's own raft and strip rigidity check (RaftFoundationEngine.rigidityCheck, StripFootingEngine.rigidityCheck), not from a printed page. */
        /** Basis of the analysis, printed with the result: the pressure distribution the moments and shears rest on. */
        const val RIGIDITY_BASIS = "Basis: moments and shears are computed from linear soil pressure along the footing, which is the distribution a rigid footing gives, and that model is used only when a condition of ECP 203-2025 6-7-3-2 is met (relative rigidity Kr >= 0.5, or average column spacing below 1.75/beta); a footing that meets neither needs the elastic-foundation analysis of 6-7-3-3."
        const val GAMMA_C = 1.5       // ECP 203 concrete safety factor
        const val GAMMA_S = 1.15      // ECP 203 steel safety factor
        const val GAMMA_CONCRETE = 25.0  // kN/m^3 - unit weight of concrete
        const val GAMMA_G = 1.4       // Dead load factor
        const val GAMMA_Q = 1.6       // Live load factor
        private const val MIN_THICKNESS = 300.0  // mm
        const val MIN_COVER = 75.0       // mm - app value: SBC 304-CR-18 Table 20.6.1.3.1 cast against ground; ECP 203-2025 footing-cover clause not located
        // Footing min steel: ECP 203-2025 §4-2-1-2-ج Eq 4-9 (printed 4-10) via ECPFooting.minFootingSteelRatio
        private const val STEEL_DENSITY = 7850.0  // kg/m^3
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
     * @param serviceLoadFactor Factor the caller used to turn service loads into the ultimate p1/p2;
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
        fy: Double = 360.0,
        serviceLoadFactor: Double = (GAMMA_G + GAMMA_Q) / 2.0,
        /** Soil modulus of elasticity, MPa. Condition (a) of ECP 203-2025 6-7-3-2. Null = not entered. */
        esoilMpa: Double? = null,
        /** Modulus of subgrade reaction, kN/m3. Condition (b) of ECP 203-2025 6-7-3-2. Null = not entered. */
        subgradeKnM3: Double? = null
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
        // Recover service loads with the same factor the caller used to ultimate them (~1.5 average DL+LL by default).
        val avgFactor = serviceLoadFactor
        val p1Service = p1 / avgFactor
        val p2Service = p2 / avgFactor
        val totalService = p1Service + p2Service
        val totalUltimate = p1 + p2

        // Column spacing in meters
        val Lcol = distanceBetweenColumns / 1000.0  // m

        // ==================== 2. Minimum Thickness Check ====================
        // ECP 203-2025 6-7-1 item 5: thickness >= 300 mm and not less than the smaller column dimension; sized, not just warned.
        val requestedThickness = footingThickness
        @Suppress("NAME_SHADOWING")
        val footingThickness = ECP2025FootingRules.sizedThickness(requestedThickness, min(min(col1Width, col1Depth), min(col2Width, col2Depth)))
        if (footingThickness > requestedThickness) {
            warnings.add("Thickness raised from ${String.format("%.0f", requestedThickness)} to ${String.format("%.0f", footingThickness)} mm: ECP 203-2025 6-7-1 item 5")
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
        val centroidFromCol1 = p2Service * Lcol / totalService  // m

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

        // ==================== 6. Effective Depth ====================
        val effectiveDepth = footingThickness - MIN_COVER - 10.0  // mm (cover + half bar)
        val d = effectiveDepth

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

        // Design bottom reinforcement for max positive moment (per meter width of footing)
        val longBottomAsMm2 = designFlexuralSteel(
            mu = muPosMax,
            b = width * 1000.0,   // mm - full footing width
            d = d,
            fcu = fcu,
            fy = fy,
            isFooting = true,
            sectionH = footingThickness
        )

        // --- Negative moment (top steel between columns) ---
        // Approximate negative moment at mid-span between columns as:
        // M_neg ~ q * B * (cantilever)^2 / 2 (cantilever of the longer side)
        // Or more accurately, the moment between columns using cantilever analogy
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

        val longTopAsMm2 = if (muNeg > 0) {
            designFlexuralSteel(
                mu = muNeg,
                b = width * 1000.0,
                d = d,
                fcu = fcu,
                fy = fy,
                isFooting = true,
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

        // Transverse cantilever at column 1
        val transCantCol1 = (width * 1000.0 - col1Width) / 2.0  // mm
        // Transverse moment per meter at col1: M = q * cant^2 / 2 (per meter length along footing)
        val muTransCol1 = qSoilUlt * (transCantCol1 / 1000.0).pow(2) / 2.0  // kN.m/m

        // Transverse cantilever at column 2
        val transCantCol2 = (width * 1000.0 - col2Width) / 2.0
        val muTransCol2 = qSoilUlt * (transCantCol2 / 1000.0).pow(2) / 2.0

        val muTransMax = max(muTransCol1, muTransCol2)

        val transBottomAsMm2 = designFlexuralSteel(
            mu = muTransMax,
            b = 1000.0,  // per meter width
            d = d,
            fcu = fcu,
            fy = fy,
            isFooting = true,
            sectionH = footingThickness
        )

        // ==================== 10. One-Way Shear Check ====================
        // One-way shear at d/2 from each column face: ECP 203-2025 6-7-2-3-2 with Fig 6-33(a) and 4-2-2-1-1 (a).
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
        val qcu = ECP2025ConcreteShear.oneWayQcu(fcu, GAMMA_C)  // MPa, ECP 203-2025 Eq 4-29 (PDF)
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
        val punchingCol1Safe = punchingCol1.first
        if (!punchingCol1Safe) {
            warnings.add("Punching shear at Column 1 not satisfied - increase thickness")
        }

        val punchingCol2 = checkPunchingShear(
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
        val punchingCol2Safe = punchingCol2.first
        if (!punchingCol2Safe) {
            warnings.add("Punching shear at Column 2 not satisfied - increase thickness")
        }

        // ==================== 12. Select Reinforcement ====================
        // Longitudinal bottom steel - bars distributed across footing width
        val longBottomBarResult = selectFootingBars(longBottomAsMm2, (width * 1000.0).toInt())  // longitudinal bars spread across the footing WIDTH
        val longTopBarResult = if (longTopAsMm2 > 0) {
            selectFootingBars(longTopAsMm2, (width * 1000.0).toInt())
        } else {
            Triple(0, "None", 0)
        }

        // Transverse bottom steel - bars distributed along footing length
        // Place concentrated under each column (within transverse effective width)
        // transBottomAsMm2 is PER METER (b = 1000); total along the footing = perMeter * length.
        val transSpreadingWidthMm = (length * 1000.0).toInt()
        val transBottomBarResult = selectFootingBars(transBottomAsMm2 * length, transSpreadingWidthMm, minSpacing = 100.0, maxSpacing = 200.0)

        // ==================== 13. Quantities ====================
        val concreteVolume = length * width * tMeters  // m^3

        // Steel weight estimate
        val longBottomWeight = if (longBottomBarResult.first > 0) {
            longBottomBarResult.first * PI * (longBottomBarResult.third / 2.0).pow(2) / 1e6 * CombinedTopBar.straightMm(length * 1000.0, MIN_COVER) / 1000.0 * STEEL_DENSITY  // bar as placed: L - 2 cover, straight (one length for weight, sheet and BBS)
        } else 0.0
        val transWeight = if (transBottomBarResult.first > 0) {
            transBottomBarResult.first * PI * (transBottomBarResult.third / 2.0).pow(2) / 1e6 * CombinedTopBar.straightMm(width * 1000.0, MIN_COVER) / 1000.0 * STEEL_DENSITY  // bar as placed: B - 2 cover, straight
        } else 0.0
        // Top (hogging) bars: cover to cover plus one hook (CombinedTopBar: the design reference, ECP 203-2025 Table 4-7). No cut-off is computed.
        val topDia = longTopBarResult.third.toDouble()
        val topStraightMm = if (longTopBarResult.first > 0) CombinedTopBar.straightMm(length * 1000.0, MIN_COVER) else 0.0
        val topHookMm = if (longTopBarResult.first > 0) CombinedTopBar.hookMm(topDia, footingThickness, MIN_COVER) else 0.0
        val longTopWeight = if (longTopBarResult.first > 0) {
            longTopBarResult.first * PI * (topDia / 2.0).pow(2) / 1e6 * (topStraightMm + topHookMm) / 1000.0 * STEEL_DENSITY
        } else 0.0
        val steelWeight = longBottomWeight + longTopWeight + transWeight

        // ==================== 14. Final Safety Assessment ====================
        if (overReinforced) warnings.add("Flexure: K exceeds Rmax/gamma_c (ECP 203-2025 Eq 4-4, Table 4-1) in at least one section; increase the thickness")
        // Bearing at service level: the ultimate qMax divided by the same factor that made the ultimate loads, against the net
        // allowable SBC (allowable minus footing weight) that sized the plan area. Ultimate pressure is never compared with the allowable.
        val qMaxService = qMax / avgFactor
        val bearingSafe = qMaxService <= netSBC + 1e-9
        if (!bearingSafe) warnings.add("Service soil pressure ${String.format("%.1f", qMaxService)} kN/m^2 exceeds the net allowable ${String.format("%.1f", netSBC)} kN/m^2 - enlarge the footing")
        // ECP 203-2025 6-7-3-2: is the linear-pressure (rigid) model allowed here? The clause is read from this app's own raft and
        // strip rigidity check; Esoil and K are separate entered values and neither is derived from the bearing capacity.
        val rigidity = rigidityCheck(widthMm, length * 1000.0, footingThickness, distanceBetweenColumns, fcu, esoilMpa, subgradeKnM3)
        if (rigidity.status != FootingRigidityStatus.MET) warnings.add(rigidity.note)
        val isSafe = oneWayShearSafe && punchingCol1Safe && punchingCol2Safe
                && qMin >= 0 && longBottomAsMm2 > 0 && !overReinforced && bearingSafe
                // ECP 203-2025 6-7-3-2: the linear-pressure model is used only when one of its conditions is shown to hold.
                && rigidity.status == FootingRigidityStatus.MET

        return CombinedFootingResult(
            footingLength = length,
            footingWidth = width,
            footingThickness = footingThickness,
            effectiveDepth = d,
            qMax = qMax,
            qMin = qMin,
            centroidFromCol1 = centroidFromCol1,
            longBottomAs = longBottomAsMm2 / 100.0,      // mm^2 -> cm^2
            longTopAs = longTopAsMm2 / 100.0,
            longBottomBars = longBottomBarResult.second,
            longTopBars = longTopBarResult.second,
            transBottomAs = transBottomAsMm2 / 100.0,
            transBottomBars = transBottomBarResult.second,
            oneWayShearVu = vuMax,
            oneWayShearVc = vc,
            oneWayShearSafe = oneWayShearSafe,
            punchingCol1Safe = punchingCol1Safe,
            punchingCol2Safe = punchingCol2Safe,
            punchingCol1Applied = punchingCol1.second,
            punchingCol1Capacity = punchingCol1.third,
            punchingCol2Applied = punchingCol2.second,
            punchingCol2Capacity = punchingCol2.third,
            punchingCol1Perimeter = punchingPerimeter(col1Width, col1Depth, d, (col1X - col1Depth / 2000.0) * 1000.0, Double.MAX_VALUE, (widthMm - col1Width) / 2.0),
            punchingCol2Perimeter = punchingPerimeter(col2Width, col2Depth, d, Double.MAX_VALUE, (length - col2X - col2Depth / 2000.0) * 1000.0, (widthMm - col2Width) / 2.0),
            concreteVolume = concreteVolume,
            steelWeight = steelWeight,
            isSafe = isSafe,
            warnings = warnings,
            rigidity = rigidity,
            topBarLength = topStraightMm,
            topBarHookLength = topHookMm,
            topLengthSource = if (longTopBarResult.first > 0) CombinedTopBar.source(topDia, footingThickness, MIN_COVER) else ""
        )
    }


    /**
     * ECP 203-2025 6-7-3-2 rigid-method check for a combined footing, the same reading the raft and strip pages carry
     * (RaftFoundationEngine.rigidityCheck, StripFootingEngine.rigidityCheck): the clause is taken from this app's own
     * implementation of it, not from a printed page.
     *  (a) Kr = Ec I_B / (Esoil b^3) >= 0.5 (Eq 6-60a), I_B the footing inertia per unit length of the strip (B h^3/12 over L),
     *      b the footing width, Ec = 4400 sqrt(fcu) MPa;
     *  (b) the mean column spacing below 1.75 / beta (Eq 6-60b), beta = (K b / (4 Ec I))^(1/4), K the modulus of subgrade
     *      reaction, b in m, I in m^4.
     * Either condition makes the footing rigid, and each runs only when its own soil value is entered. A footing that meets
     * neither needs the elastic-foundation analysis of 6-7-3-3. [columnSpacingMm] is the distance between the two columns.
     */
    internal fun rigidityCheck(
        widthMm: Double, lengthMm: Double, thicknessMm: Double, columnSpacingMm: Double,
        fcu: Double, esoilMpa: Double?, subgradeKnM3: Double?
    ): FootingRigidity {
        val ec = 4400.0 * sqrt(fcu)                                                  // MPa, ECP 203-2025 4-1-1-1
        val iTotal = widthMm * thicknessMm * thicknessMm * thicknessMm / 12.0         // mm4
        var kr: Double? = null; var krOk: Boolean? = null
        if (esoilMpa != null && esoilMpa > 0 && lengthMm > 0) {
            val iB = iTotal / lengthMm                                                // mm3 per unit length
            val krValue = ec * iB / (esoilMpa * widthMm * widthMm * widthMm)
            kr = krValue
            krOk = krValue >= 0.5
        }
        var beta: Double? = null; var mean: Double? = null; var limit: Double? = null; var spOk: Boolean? = null
        if (subgradeKnM3 != null && subgradeKnM3 > 0 && columnSpacingMm > 0) {
            val kSoil = subgradeKnM3 * 1000.0                                          // N/m3
            val ecI = ec * 1e6 * (iTotal / 1e12)                                       // N.m2
            val bt = (kSoil * (widthMm / 1000.0) / (4.0 * ecI)).pow(0.25)              // 1/m
            val lim = 1.75 / bt * 1000.0                                               // mm
            beta = bt
            mean = columnSpacingMm
            limit = lim
            spOk = columnSpacingMm < lim
        }
        val status = when {
            krOk == true || spOk == true -> FootingRigidityStatus.MET
            krOk == false && spOk == false -> FootingRigidityStatus.FAILED
            else -> FootingRigidityStatus.PENDING
        }
        val krPart = if (kr != null) String.format(java.util.Locale.US, "Kr = %.3f (Eq 6-60a, need >= 0.5; I_B = B h^3 / 12 per unit length)", kr)
            else "Kr needs the soil modulus Esoil"
        val spPart = if (beta != null) String.format(java.util.Locale.US, "; beta = %.4f 1/m, column spacing %.0f mm vs 1.75/beta = %.0f mm (Eq 6-60b)", beta, mean ?: 0.0, limit ?: 0.0)
            else "; the spacing check needs the subgrade modulus K"
        val concl = when (status) {
            FootingRigidityStatus.MET -> ": a 6-7-3-2 condition is met, so the rigid-footing model applies."
            FootingRigidityStatus.FAILED -> ". NEITHER condition is met: the footing is flexible, ECP 203-2025 6-7-3-3 requires an elastic-foundation analysis, and the verdict cannot be SAFE."
            else -> ". Not settled yet: the model applies when EITHER condition is met, so enter the missing soil value to complete the check."
        }
        // The note states the model the numbers come from before it states any status: with no soil value entered there is no
        // status to print, only the model and the two conditions that would allow it.
        val note = if (kr == null && beta == null) {
            "Rigid-footing model: this footing is checked with linear soil pressure, and that model applies when Kr >= 0.5 or the mean column spacing is below 1.75/beta; neither has been shown here because no soil stiffness is entered. Enter Esoil (MPa) for Kr or K (kN/m3) for the spacing test to complete the check (ECP 203-2025 6-7-3-2, read from this app's raft and strip rigidity check)."
        } else {
            String.format(
                java.util.Locale.US,
                "Rigid-footing model (linear soil pressure), which applies when Kr >= 0.5 or the mean column spacing is below 1.75/beta: %s%s%s (ECP 203-2025 6-7-3-2, read from this app's raft and strip rigidity check)",
                krPart, spPart, concl
            )
        }
        return FootingRigidity(status, kr, krOk, beta, mean, limit, spOk, note)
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
     * @param isFooting If true, uses footing-specific min steel ratio (0.15%)
     * @return Required steel area (mm^2)
     */
    // Set by designFlexuralSteel when K exceeds Rmax/gamma_c (ECP 203-2025 Eq 4-4); read once per design() call.
    private var overReinforced = false

    private fun designFlexuralSteel(
        mu: Double,
        b: Double,
        d: Double,
        fcu: Double,
        fy: Double,
        isFooting: Boolean = false,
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

        // Footing minimum steel: ECP 203-2025 Eq 4-9 with the clause floors, via ECPFooting.minFootingSteelRatio.
        // Footing-specific minimum, ECP 203-2025 6-7-1 item 2: section-area ratio on b*t and 5 phi 12 per metre, in addition to the rule above.
        val asMin = if (isFooting) {
            val eqMin = ECPFooting.minFootingSteelRatio(fcu, fy) * b * d
            if (sectionH > 0.0) max(eqMin, ECP2025FootingRules.minSteelMm2(fcu, fy, b, sectionH)) else eqMin
        } else {
            max(0.26 * sqrt(fcu) / fy, 0.0013) * b * d  // ECP 203 §4-2-1-2 (fixed: added missing sqrt)
        }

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
     * Check punching shear at a column per ECP 203 Clause 4-3-2.
     *
     * Critical perimeter at d/2 from column face.
     * Perimeter bo = 2 * (col_w + col_d) + 4 * d (for rectangular column)
     * Applied stress: qp_applied = (P - q * area inside perimeter) / (bo * d), perimeter cut at the footing edge
     * Capacity: ECP 203-2025 Eq 4-46 a/b/c via ECP2025ConcreteShear (alpha 4/3/2 interior/edge/corner)
     *
     * @return Triple(safe, applied stress MPa, capacity MPa)
     */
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

    private fun checkPunchingShear(
        columnWidth: Double,   // mm, across the footing width
        columnDepth: Double,   // mm, along the footing length
        d: Double,
        load: Double,          // kN - ultimate column load
        fcu: Double,           // MPa
        marginLeftMm: Double,  // column face to footing edge, along length, left
        marginRightMm: Double, // same, right
        marginSideMm: Double,  // column face to footing edge, across the width (each side)
        qSoil: Double          // kPa factored soil reaction
    ): Triple<Boolean, Double, Double> {
        val half = d / 2.0
        val eL = min(marginLeftMm.coerceAtLeast(0.0), half)
        val eR = min(marginRightMm.coerceAtLeast(0.0), half)
        val eS = min(marginSideMm.coerceAtLeast(0.0), half)
        val along = columnDepth + eL + eR
        val across = columnWidth + 2.0 * eS
        val bo = punchingPerimeter(columnWidth, columnDepth, d, marginLeftMm, marginRightMm, marginSideMm)
        var cut = 0
        if (marginLeftMm < half) cut++
        if (marginRightMm < half) cut++
        if (marginSideMm < half) cut += 2
        val position = when {
            cut <= 0 -> ECP2025ConcreteShear.ColumnPosition.INTERIOR
            cut == 1 -> ECP2025ConcreteShear.ColumnPosition.EDGE
            else -> ECP2025ConcreteShear.ColumnPosition.CORNER
        }
        // Net force: column load minus the factored soil reaction inside the critical perimeter (statics; replaces the flat 0.9).
        val areaM2 = along * across / 1e6
        val net = (load - qSoil * areaM2).coerceAtLeast(0.0)
        if (bo <= 0.0) return Triple(false, 0.0, 0.0)
        val qpApplied = net * 1000.0 / (bo * d)  // MPa
        val qpCapacity = ECP2025ConcreteShear.punchingQcup(fcu, d, bo, columnWidth, columnDepth, position)
        return Triple(qpApplied <= qpCapacity, qpApplied, qpCapacity)
    }

    /**
     * Select footing bar arrangement (bars spread across a given width).
     *
     * @param requiredArea Required total steel area (mm^2)
     * @param spreadingWidth Width over which bars are distributed (mm)
     * @param minSpacing Minimum bar spacing (mm)
     * @param maxSpacing Maximum bar spacing (mm)
     * @return Pair of (number of bars, bar string description)
     */
    private fun selectFootingBars(
        requiredArea: Double,
        spreadingWidth: Int,
        minSpacing: Double = 100.0,
        maxSpacing: Double = 200.0
    )  : Triple<Int, String, Int> {
        if (requiredArea <= 0) return Triple(0, "None", 0)

        // Choose bar diameter based on required area
        val availableBars = listOf(12, 14, 16, 18, 20, 22, 25)
        val barDia = availableBars.firstOrNull { dia ->
            val barArea = PI * (dia.toDouble() / 2.0).pow(2)
            val spacing = spreadingWidth / ceil(requiredArea / barArea).toInt()
            spacing >= minSpacing && spacing <= maxSpacing
        } ?: 16

        val barArea = PI * (barDia.toDouble() / 2.0).pow(2)
        var numBars = ceil(requiredArea / barArea).toInt().coerceAtLeast(3)

        // Verify spacing
        val spacing = (spreadingWidth - 2 * MIN_COVER) / (numBars - 1).coerceAtLeast(1)
        if (spacing > maxSpacing) {
            numBars = ceil((spreadingWidth - 2 * MIN_COVER) / maxSpacing + 1).toInt()
        }
        if (spacing < minSpacing && numBars > 1) {
            numBars = floor((spreadingWidth - 2 * MIN_COVER) / minSpacing + 1).toInt().coerceAtLeast(2)
        }

        return Triple(numBars, "${numBars}\u03A6${barDia}", barDia)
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
        return ECP2025ConcreteShear.oneWayQcu(fcu, GAMMA_C)  // ECP 203-2025 Eq 4-29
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
     * For footings: As_min = max(0.225√fcu/fy, 1.1/fy, 0.15%/0.18% floor) * b * d (§4-2-1-2-ج Eq 4-9, printed 4-10)
     * For beams: As_min = max(0.26 * fcu/fy, 0.0013) * b * d
     *
     * @param b Width (mm)
     * @param d Effective depth (mm)
     * @param fcu Concrete strength (MPa)
     * @param fy Steel yield strength (MPa)
     * @param isFooting True for footing elements
     * @return Minimum steel area (mm^2)
     */
    fun calculateMinSteel(
        b: Double,
        d: Double,
        fcu: Double,
        fy: Double,
        isFooting: Boolean = true
    ): Double {
        return if (isFooting) {
            ECPFooting.minFootingSteelRatio(fcu, fy) * b * d
        } else {
            max(0.26 * (fcu / fy), 0.0013) * b * d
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