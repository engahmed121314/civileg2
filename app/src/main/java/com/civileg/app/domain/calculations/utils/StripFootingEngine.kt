package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.ColumnPosition
import com.civileg.app.domain.calculations.CalculationFactory
import com.civileg.app.domain.calculations.base.FootingDirection
import com.civileg.app.domain.calculations.base.PlacedBarCount
import com.civileg.app.domain.calculations.ecp.ECP2025ConcreteShear
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.ReinforcementResult
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Continuous strip footing under a wall, a line of columns, or both, by the conventional (rigid) method.
 *
 * Units: mm, kN, kPa, MPa. The strip has length L along x and width B across it; x runs from the left end. Columns and
 * the wall lie on the strip axis (eccentric boundary strips are not handled).
 *
 *  1. Service pressure: linear along the strip from the load resultant (R, eccentricity along x), checked against the allowable
 *     bearing net of the footing self-weight (25 kN/m3 x thickness). q_min < 0 means contact is lost: FAIL. The width that
 *     would just satisfy bearing is reported.
 *  2. Longitudinal beam (when there are columns, and for the wall too): the strip carries the upward factored pressure scaled so
 *     the strip is in equilibrium (alpha = sum of factored loads / pressure resultant) against the column loads and the wall
 *     line load. M(x) and V(x) are exact for that loading. Tension at the bottom (under columns) designs the bottom steel, tension at
 *     the top (between columns) the top steel, each over the strip width B. Moments are taken at the face of the column or
 *     reinforced-concrete wall (ECP 203-2025 6-7-2-2 with Fig 6-31-a; ACI 318M-14 Table 13.2.7.1 for ACI and SBC).
 *  3. Transverse cantilever: the projection beyond the column or wall face, loaded by the largest factored pressure of the strip
 *     (conservative), per metre of strip. Moment and one-way shear per metre (section at d/2 from the face for ECP 203-2025, at d for ACI/SBC).
 *  4. Punching at each column (not for the wall), critical section d/2 from the column faces clipped by the strip outline.
 *  5. One-way shear of the longitudinal beam at d/2 (ECP 203-2025 6-7-3-2, Fig 6-3-26) or d (ACI/SBC) from each column face.
 *
 * Code-dependent parts are the same as RaftFoundationEngine: ECP 203-2025 Eq 4-46 and Eq 4-29 through ECP2025ConcreteShear,
 * ACI 318M-14 Table 22.6.5.2 (phi 0.75, f'c as entered, no conversion factor) and 22.5.5.1 for ACI and SBC, reinforcement from
 * the selected code's footing engine. No ECP 203-2025 strip-footing clause is cited (no verified text in the app references).
 */
object StripFootingEngine {
    private const val CONCRETE_UNIT_WEIGHT = 25.0 // kN/m3
    private const val ASSUMED_BAR_MM = 20.0

    /** A column on the strip axis: [xMm] from the left end, [widthMm] along the strip, [depthMm] across it. */
    data class Column(val xMm: Double, val widthMm: Double, val depthMm: Double, val puKn: Double, val psKn: Double)

    /** A wall on the whole strip length with factored/service line loads in kN per metre. */
    data class Wall(val thicknessMm: Double, val puKnPerM: Double, val psKnPerM: Double)

    /** ECP 6-7-1 item 2's two floors for a strip footing: five 12 mm bars per metre, or the eight 10 mm bars per metre the
     *  item permits as an alternative arrangement. The alternative is the heavier floor - 628.3 against 565.5 mm2 per
     *  metre - so choosing it can only raise the steel the section needs. It is the user's arrangement, and it is never
     *  chosen by the engine: nothing in a design may pick the floor that makes a number pass. */
    enum class MinSteelArrangement(val floorBarDiameterMm: Double, val statedInTheNote: String) {
        FIVE_12(12.0, "five 12 mm bars per metre"),
        EIGHT_10(10.0, "eight 10 mm bars per metre, the arrangement selected for this design")
    }

    data class Input(
        val lengthMm: Double, val widthMm: Double, val thicknessMm: Double,
        val columns: List<Column>, val wall: Wall?,
        val soilAllowableKpa: Double,
        val fcu: Double, val fy: Double,
        val code: DesignCode,
        val coverMm: Double? = null,
        /** Soil modulus of elasticity, MPa. Needed for the ECP 203-2025 6-7-3-2 rigidity check. Null = not entered. */
        val esoilMpa: Double? = null,
        /** Modulus of subgrade reaction K, kN/m3. Needed for the column-spacing limit of 6-7-3-2 (b). Null = not entered. */
        val subgradeKnM3: Double? = null,
        /** ECP 6-7-1 item 2: which of the two floors this design uses. Default the five 12 mm per metre row. */
        val minSteelArrangement: MinSteelArrangement = MinSteelArrangement.FIVE_12
    )

    /** ECP 203-2025 6-7-3-2 rigid-foundation test. [status] decides whether the linear-pressure (rigid) method may be used. */
    enum class RigidStatus { RIGID, NOT_RIGID, NOT_ASSESSED, NOT_REQUIRED }

    data class Rigidity(
        val status: RigidStatus,
        val kr: Double?, val krOk: Boolean?,
        val beta: Double?, val meanSpacingMm: Double?, val spacingLimitMm: Double?, val spacingOk: Boolean?,
        /** True when the spacing condition (Eq 6-60b) applies: two or more columns, so K is an input to the check. */
        val needsK: Boolean,
        val note: String
    )

    data class Longitudinal(
        val pressureScale: Double,
        val mBottomKnM: Double, val mTopKnM: Double,
        val vMaxKn: Double, val oneWayCapacityKn: Double, val oneWayOk: Boolean,
        val bottom: ReinforcementResult, val top: ReinforcementResult,
        val effectiveDepthMm: Double
    )

    data class Transverse(
        val cantileverMm: Double, val pressureKpa: Double,
        val mKnMPerM: Double, val vKnPerM: Double, val oneWayCapacityKnPerM: Double, val oneWayOk: Boolean,
        val bars: ReinforcementResult, val effectiveDepthMm: Double
    )

    data class PunchingResult(
        val columnIndex: Int, val sidesCritical: Int,
        val perimeterMm: Double, val netForceKn: Double,
        val appliedMpa: Double, val capacityMpa: Double, val ok: Boolean
    )

    data class Result(
        val code: DesignCode,
        val thicknessMm: Double, val coverMm: Double,
        val serviceEndPressuresKpa: List<Double>,  // x = 0, x = L
        val factoredEndPressuresKpa: List<Double>,
        val allowableNetKpa: Double,
        val bearingOk: Boolean, val contactOk: Boolean,
        val requiredWidthMm: Double,
        val longitudinal: Longitudinal,
        val transverse: Transverse,
        val punching: List<PunchingResult>,
        val thicknessOk: Boolean, val minThicknessMm: Double,
        val concreteVolumeM3: Double, val steelWeightKg: Double,
        /**
         * The counts the design places, by row: the bottom and top longitudinal rows are spaced across the width and the
         * transverse row along the length. Stated here because the schedule, the drawing and the page all print them and
         * each used to count for itself - the page printed the flexure row's per-metre rate (8 bars), the schedule scaled
         * that rate by the band width (16), and the bars actually placed between the covers are 15. One number, one owner.
         */
        val bottomCount: Int, val topCount: Int, val transverseCount: Int,
        val isSafe: Boolean,
        val notes: List<String>,
        val rigidity: Rigidity,
        /** Every numeric check passes (bearing, contact, thickness, punching, shear, steel). False = a known failure, which outranks INCOMPLETE. */
        val checksOk: Boolean
    ) {
        /** SAFE needs every check and a met rigidity status; otherwise the checks pass but the rigid method is not shown to apply. */
        val verdictIncomplete: Boolean get() = checksOk && !isSafe
    }

    fun design(input: Input): Result {
        val len = input.lengthMm
        val b = input.widthMm
        val h = input.thicknessMm
        require(len > 0 && b > 0) { "Strip length and width must be greater than zero." }
        require(h > 0) { "Strip thickness must be greater than zero." }
        require(input.columns.isNotEmpty() || input.wall != null) { "Add a wall load or at least one column." }
        require(input.fcu > 0 && input.fy > 0) { "fcu and fy must be greater than zero." }
        require(input.soilAllowableKpa > 0) { "Allowable soil bearing must be greater than zero." }
        input.wall?.let {
            require(it.thicknessMm > 0 && it.thicknessMm <= b) { "Wall thickness must be greater than zero and not larger than the strip width." }
            require(it.puKnPerM > 0 && it.psKnPerM > 0) { "Wall: factored and service line loads must both be greater than zero." }
        }
        input.columns.forEachIndexed { i, c ->
            require(c.widthMm > 0 && c.depthMm > 0) { "Column ${i + 1}: size must be greater than zero." }
            require(c.depthMm <= b) { "Column ${i + 1}: the column is wider than the strip." }
            require(c.puKn > 0 && c.psKn > 0) { "Column ${i + 1}: factored load Pu and service load Ps must both be greater than zero." }
            require(c.xMm - c.widthMm / 2.0 >= 0 && c.xMm + c.widthMm / 2.0 <= len) { "Column ${i + 1} is not inside the strip length." }
        }
        val engine = CalculationFactory.getFootingDesign(input.code)
        val cover = input.coverMm ?: engine.getMinCover()
        val wallOnly = input.columns.isEmpty()
        // Outer layer: transverse bars for a wall, longitudinal bars when there are columns.
        val dOuter = h - cover - ASSUMED_BAR_MM / 2.0
        val dInner = h - cover - ASSUMED_BAR_MM * 1.5
        val dLong = if (wallOnly) dInner else dOuter
        val dTrans = if (wallOnly) dOuter else dInner
        val dPunch = h - cover - ASSUMED_BAR_MM
        require(dInner > 0) { "Strip thickness is not larger than cover plus bar allowance; increase the thickness." }
        val notes = ArrayList<String>()
        notes += "Method: conventional (rigid) strip method, statics only; loads on the strip axis; d uses a ${ASSUMED_BAR_MM.toInt()} mm bar (" +
            (if (wallOnly) "transverse bars outer layer" else "longitudinal bars outer layer, transverse bars inner layer") + ")."

        val lenM = len / 1000.0
        val bM = b / 1000.0
        val wall = input.wall

        // 1. Service pressure along the strip
        val netAllow = input.soilAllowableKpa - CONCRETE_UNIT_WEIGHT * h / 1000.0
        require(netAllow > 0) { "Allowable bearing is not larger than the footing self-weight pressure; enter a larger allowable bearing or a smaller thickness." }
        fun linear(wallLine: Double, colLoads: List<Pair<Double, Double>>): (Double) -> Double {
            val wallTotal = wallLine * lenM
            val r = wallTotal + colLoads.sumOf { it.first }
            val xbar = (wallTotal * len / 2.0 + colLoads.sumOf { it.first * it.second }) / r
            val e = (xbar - len / 2.0) / 1000.0
            val area = bM * lenM
            val inertia = bM * lenM * lenM * lenM / 12.0
            return { x -> r / area + r * e * (x - len / 2.0) / 1000.0 / inertia }
        }
        val qs = linear(wall?.psKnPerM ?: 0.0, input.columns.map { it.psKn to it.xMm })
        val qu = linear(wall?.puKnPerM ?: 0.0, input.columns.map { it.puKn to it.xMm })
        val sEnds = listOf(qs(0.0), qs(len))
        val uEnds = listOf(qu(0.0), qu(len))
        val bearingOk = sEnds.max() <= netAllow
        val contactOk = sEnds.min() >= 0.0 && uEnds.min() >= 0.0
        val serviceTotal = (wall?.psKnPerM ?: 0.0) * lenM + input.columns.sumOf { it.psKn }
        val requiredWidth = serviceTotal / (lenM * netAllow) * 1000.0
        if (!contactOk) notes += "Contact lost: the load resultant is outside the middle third of the strip, part of it would lift off. The design below assumes full contact and is not valid until the layout is changed."

        // ACI 318-14 / SBC 304-CR-18 expressions use f'c as entered (the value typed in the f'c field); no cube-to-cylinder factor is applied.
        val fcPrime = input.fcu
        // One-way shear section measured from the support face: ECP 203-2025 6-7-3-2 with Fig 6-3-26 and 4-2-4-1-1 item c puts it at d/2;
        // ACI 318-14 / SBC 304-CR-18 (22.5) put it at d, and ACI reaches that distance through the foundation chapter,
        // not through 9.4.3: 13.2.7.1 puts the moment section at the face of the supported member (Table 13.2.7.1),
        // 13.2.7.2 says the shear section is measured from that location and defers to 7.4.3 and 8.4.3 for one-way
        // shear, and 8.4.3.1 allows Vu at the face while 8.4.3.2 allows Vu at d from the face when three conditions
        // hold - the support reaction in the direction of the applied shear compresses the end regions, the loads are
        // applied at or near the top surface, and no concentrated load falls between the face and the section.
        // Conditions (a) and (b) are written for a slab loaded on its top surface with its support beneath it; a
        // footing is that member inverted, so read in its own frame the soil reaction is the load on the face it is
        // applied to and the column is the support, and both hold. That is a reading of the clause and not a sentence
        // in it, which is why the note cites 13.2.7.2 for where the section is measured from and states the distance
        // as the app's, rather than claiming 8.4.3.2's permission in so many words. If the reading is refused, the
        // demand moves to the face and every strip footing's shear number with it: a design change, not a note.
        fun shearOffsetMm(d: Double): Double = if (input.code == DesignCode.ECP) d / 2.0 else d
        val faceCut = true
        // 4. Punching
        val punching = input.columns.mapIndexed { i, c ->
            val x0 = c.xMm - c.widthMm / 2.0 - dPunch / 2.0
            val x1 = c.xMm + c.widthMm / 2.0 + dPunch / 2.0
            val y0 = b / 2.0 - c.depthMm / 2.0 - dPunch / 2.0
            val y1 = b / 2.0 + c.depthMm / 2.0 + dPunch / 2.0
            val cx0 = max(x0, 0.0); val cx1 = min(x1, len); val cy0 = max(y0, 0.0); val cy1 = min(y1, b)
            val missing = listOf(x0 < 0, x1 > len, y0 < 0, y1 > b).count { it }
            val w = cx1 - cx0
            val hh = cy1 - cy0
            var bo = 0.0
            if (x0 >= 0) bo += hh
            if (x1 <= len) bo += hh
            if (y0 >= 0) bo += w
            if (y1 <= b) bo += w
            val net = c.puKn - qu(c.xMm) * (w * hh / 1e6)
            if (missing > 2 || bo <= 0.0) {
                return@mapIndexed PunchingResult(i + 1, missing, bo, net, Double.POSITIVE_INFINITY, 0.0, false)
            }
            val applied = max(net, 0.0) * 1000.0 / (bo * dPunch)
            val cap = when (input.code) {
                DesignCode.ECP -> ECP2025ConcreteShear.punchingQcup(
                    input.fcu, dPunch, bo, c.widthMm, c.depthMm,
                    when (missing) { 0 -> ColumnPosition.INTERIOR; 1 -> ColumnPosition.EDGE; else -> ColumnPosition.CORNER }
                )
                else -> {
                    val beta = max(c.widthMm, c.depthMm) / min(c.widthMm, c.depthMm)
                    val alphaS = when (missing) { 0 -> 40.0; 1 -> 30.0; else -> 20.0 }
                    0.75 * minOf(
                        0.33 * sqrt(fcPrime),
                        0.17 * (1.0 + 2.0 / beta) * sqrt(fcPrime),
                        0.083 * (2.0 + alphaS * dPunch / bo) * sqrt(fcPrime)
                    )
                }
            }
            PunchingResult(i + 1, missing, bo, net, applied, cap, applied <= cap)
        }
        if (punching.any { it.sidesCritical >= 2 }) {
            notes += "A punching section is cut at two or more strip edges (a narrow strip or a column at the strip end); it is checked with the corner coefficient, which is conservative, and fails when three or more sides are cut."
        }

        // 2 and 5. Longitudinal beam
        val q0 = qu(0.0)
        val q1 = qu(len)
        val wuLine = wall?.puKnPerM ?: 0.0
        val resultant = (q0 + q1) / 2.0 * lenM * bM
        val pSum = input.columns.sumOf { it.puKn } + wuLine * lenM
        val alpha = if (resultant > 0) pSum / resultant else 1.0
        val wa = alpha * q0 * bM
        val wb = alpha * (q1 - q0) / lenM * bM
        val pts = input.columns.map { Triple(it.xMm / 1000.0, it.puKn, it.widthMm) }
        fun moment(xm: Double): Double {
            var m = wa * xm * xm / 2.0 + wb * xm * xm * xm / 6.0 - wuLine * xm * xm / 2.0
            pts.forEach { if (xm > it.first) m -= it.second * (xm - it.first) }
            return m
        }
        fun shear(xm: Double): Double {
            var v = wa * xm + wb * xm * xm / 2.0 - wuLine * xm
            pts.forEach { if (xm >= it.first) v -= it.second }
            return v
        }
        var mBot = 0.0
        var mTop = 0.0
        val steps = 2000
        for (i in 0..steps) {
            val xm = lenM * i / steps
            val m = moment(xm)
            if (-m > mTop) mTop = -m
            val insideColumn = faceCut && pts.any { abs(xm - it.first) < it.third / 2000.0 }
            if (!insideColumn && m > mBot) mBot = m
        }
        pts.forEach { p ->
            val half = if (faceCut) p.third / 2000.0 else 0.0
            mBot = max(mBot, max(moment(p.first - half), moment(p.first + half)))
        }
        var vMax = 0.0
        pts.forEach { p ->
            val off = p.third / 2000.0 + shearOffsetMm(dLong) / 1000.0
            for (xs in listOf(p.first - off, p.first + off)) {
                if (xs > 0 && xs < lenM) vMax = max(vMax, abs(shear(xs)))
            }
        }
        val capLong = when (input.code) {
            DesignCode.ECP -> ECP2025ConcreteShear.oneWayQcu(input.fcu) * b * dLong / 1000.0
            else -> 0.75 * 0.17 * sqrt(fcPrime) * b * dLong / 1000.0
        }
        // The member's own thickness goes in: ECP 6-7-1 item 2 states its section-area ratio on Ac = b x t, and this
        // page is a strip footing, the member that item's eight-10 mm alternative is written for.
        // The floor's own bar goes in, which is what selects between 6-7-1 item 2's two rows: the arrangement the user
        // chose, never one the engine picks.
        val floorBar = input.minSteelArrangement.floorBarDiameterMm
        val bottom = FootingFlexureAtFc.reinforcement(
            engine, input.fcu, input.fy, dLong, mBot / bM, FootingDirection.LONG, input.thicknessMm, stripFooting = true,
            placedBarDiameterMm = floorBar
        )
        val top = FootingFlexureAtFc.reinforcement(
            engine, input.fcu, input.fy, dLong, mTop / bM, FootingDirection.LONG, input.thicknessMm, stripFooting = true,
            placedBarDiameterMm = floorBar
        )
        val longitudinal = Longitudinal(alpha, mBot, mTop, vMax, capLong, vMax <= capLong, bottom, top, dLong)

        // 3. Transverse cantilever, per metre of strip, loaded by the largest factored pressure
        val across = min(wall?.thicknessMm ?: Double.MAX_VALUE, input.columns.minOfOrNull { it.depthMm } ?: Double.MAX_VALUE)
        val cant = (b - across) / 2.0
        val qT = max(q0, q1)
        val mT = qT * (cant / 1000.0) * (cant / 1000.0) / 2.0
        val vT = qT * max(cant - shearOffsetMm(dTrans), 0.0) / 1000.0
        val capT = when (input.code) {
            DesignCode.ECP -> ECP2025ConcreteShear.oneWayQcu(input.fcu) * 1000.0 * dTrans / 1000.0
            else -> 0.75 * 0.17 * sqrt(fcPrime) * 1000.0 * dTrans / 1000.0
        }
        val transBars = FootingFlexureAtFc.reinforcement(
            engine, input.fcu, input.fy, dTrans, mT, FootingDirection.SHORT, input.thicknessMm, stripFooting = true
        )
        val transverse = Transverse(cant, qT, mT, vT, capT, vT <= capT, transBars, dTrans)

        // Quantities
        fun barArea(r: ReinforcementResult) = Math.PI * r.barDiameter * r.barDiameter / 4.0 / 1e6
        val longLenM = (len - 2.0 * cover) / 1000.0
        val transLenM = (b - 2.0 * cover) / 1000.0
        // The counts the rows place, from the geometry each is spread over: floor(clear / s) + 1, the spacings that fit
        // between the covers plus the bar at the far cover. The weight is drawn from the same three, so the priced steel
        // and the scheduled steel cannot disagree.
        val bottomCount = PlacedBarCount.across(b, bottom.spacing, cover)
        val topCount = PlacedBarCount.across(b, top.spacing, cover)
        val transverseCount = PlacedBarCount.across(len, transBars.spacing, cover)
        val steelKg = ((bottomCount * barArea(bottom) + topCount * barArea(top)) * longLenM +
            transverseCount * barArea(transBars) * transLenM) * 7850.0

        notes += "Rigid method: the strip is taken as stiff compared with the soil, so the contact pressure under it is linear; a flexible strip needs an elastic-foundation analysis. Transverse bending uses the largest factored pressure of the strip. Punching is checked without shear reinforcement."
        when (input.code) {
            DesignCode.ECP -> {
                notes += "Moments are taken at the face of the column or reinforced-concrete wall (ECP 203 6-7-2-2, Fig 6-31-a); one-way shear is taken at d/2 from the face (6-7-3-2, Fig 6-3-26)."
                notes += "Minimum thickness (ECP 203 6-7-1-5): not less than 300 mm and not less than the smaller column dimension."
                notes += "Minimum steel (ECP 203 6-7-1 item 2): the section-area ratio on the actual concrete section " +
                    "b x t (0.25% mild, 0.15% at fcu 30 or below, 0.18% at fcu 40 or above) and at least " +
                    input.minSteelArrangement.statedInTheNote + "."
            }
            DesignCode.SBC -> notes += "SBC 304: a one-way shallow foundation (13.3.2.1); moments at the column or wall face (9.4.2.1); one-way shear at d from the face (9.4.3.2); one-way shear capacity Vc = 0.17 lambda sqrt(f'c) bw d (22.5.5.1); reinforcement distributed uniformly across the whole width (13.3.2.2)."
            else -> notes += "ACI 318: moments at the column or wall face (13.2.7.1, Table 13.2.7.1); one-way shear measured " +
                "from that face (13.2.7.2) and taken at d from it, with capacity Vc = 0.17 lambda sqrt(f'c) bw d (22.5.5.1)."
        }
        val rigidity = rigidityCheck(input)
        if (rigidity.note.isNotBlank()) notes += rigidity.note
        // ECP 203-2025 6-7-1-5: strip thickness not under 300 mm and not under the smaller column dimension.
        val minT = if (input.code == DesignCode.ECP)
            maxOf(engine.getMinFootingThickness(), 300.0, input.columns.minOfOrNull { minOf(it.widthMm, it.depthMm) } ?: 0.0)
        else engine.getMinFootingThickness()
        val thicknessOk = h >= minT
        val volume = b * len * h / 1e9
        // A known numeric failure is a failure whatever the rigidity status says; the rigid method only gives SAFE when 6-7-3-2 is met (ECP).
        val checksOk = bearingOk && contactOk && thicknessOk && punching.all { it.ok } &&
            longitudinal.oneWayOk && transverse.oneWayOk && bottom.isSafe && top.isSafe && transBars.isSafe
        val safe = checksOk &&
            (rigidity.status == RigidStatus.RIGID || rigidity.status == RigidStatus.NOT_REQUIRED)
        return Result(
            input.code, h, cover, listOf(sEnds[0], sEnds[1]), uEnds, netAllow, bearingOk, contactOk, requiredWidth,
            longitudinal, transverse, punching, thicknessOk, minT, volume, steelKg,
            bottomCount, topCount, transverseCount, safe, notes, rigidity, checksOk
        )
    }

    /**
     * ECP 203-2025 6-7-3-2 (Eq 6-60a, 6-60b): the rigid method (linear soil pressure) is allowed only when
     *  (a) Kr = Ec I_B / (Esoil b^3) >= 0.5, I_B the strip inertia per unit length of the strip (B h^3 / 12 divided by L), b the strip width, and
     *  (b) the average spacing of adjacent columns is below 1.75 / beta, beta = (K b / (4 Ec I))^(1/4) (N and m), Ec I the strip bending stiffness.
     * Ec = 4400 sqrt(fcu) (4-1-1-1). Without two columns there is no column spacing, so (b) does not apply.
     * Other codes: no rigidity criterion is read for them here (status NOT_REQUIRED, stated in the note).
     */
    internal fun rigidityCheck(input: Input): Rigidity {
        if (input.code != DesignCode.ECP) {
            // No rigidity criterion exists in the ACI/SBC text to cite, so nothing is written: empty note, no gate.
            return Rigidity(RigidStatus.NOT_REQUIRED, null, null, null, null, null, null, false, "")
        }
        val esoil = input.esoilMpa
        val cols = input.columns.sortedBy { it.xMm }
        val needK = cols.size >= 2
        // 6-7-3-2 makes the strip rigid when EITHER condition is met: (a) Kr >= 0.5 (needs Esoil),
        // (b) mean column spacing < 1.75 / beta (needs K and at least two columns).
        // Each condition is checked only when its own input exists; Kr is left uncomputed when Esoil is blank.
        var kr: Double? = null; var krOk: Boolean? = null
        if (esoil != null) {
            val ec = 4400.0 * sqrt(input.fcu)                                        // MPa
            val iTotal = input.widthMm * input.thicknessMm * input.thicknessMm * input.thicknessMm / 12.0   // mm4
            val iB = iTotal / input.lengthMm                                         // mm3 per unit length
            kr = ec * iB / (esoil * input.widthMm * input.widthMm * input.widthMm)
            krOk = kr >= 0.5
        }
        var beta: Double? = null; var mean: Double? = null; var limit: Double? = null; var spOk: Boolean? = null
        if (needK && input.subgradeKnM3 != null) {
            val ec = 4400.0 * sqrt(input.fcu)
            val iTotal = input.widthMm * input.thicknessMm * input.thicknessMm * input.thicknessMm / 12.0
            val kSoil = input.subgradeKnM3 * 1000.0                              // N/m3
            val bM = input.widthMm / 1000.0
            val ecI = ec * 1e6 * (iTotal / 1e12)                                 // N.m2
            val bt = Math.pow(kSoil * bM / (4.0 * ecI), 0.25)                    // 1/m
            beta = bt
            mean = (cols.last().xMm - cols.first().xMm) / (cols.size - 1)
            limit = 1.75 / bt * 1000.0
            spOk = mean < limit
        }
        val rigid = krOk == true || spOk == true
        val notRigidProven = (!needK && krOk == false) || (krOk == false && spOk == false)
        val status = when {
            rigid -> RigidStatus.RIGID
            notRigidProven -> RigidStatus.NOT_RIGID
            else -> RigidStatus.NOT_ASSESSED          // what could be computed failed; the other condition needs its input
        }
        val krPart = if (kr != null) String.format(java.util.Locale.US, "Kr = %.3f (Eq 6-60a, need >= 0.5; I_B = B h^3 / 12 per unit length, as read from the clause text)", kr)
            else "Kr needs the soil modulus Esoil"
        val spPart = if (needK && beta != null) String.format(java.util.Locale.US, "; beta = %.4f 1/m, mean column spacing %.0f mm vs 1.75/beta = %.0f mm (Eq 6-60b)", beta, mean, limit)
            else if (needK) "; the spacing check needs the subgrade modulus K" else "; no column spacing to check (fewer than two columns)"
        val concl = when (status) {
            RigidStatus.RIGID -> ": a 6-7-3-2 condition is met, the rigid method applies."
            RigidStatus.NOT_RIGID -> ": NEITHER 6-7-3-2 condition is met; the strip is flexible and 6-7-3-3 requires an elastic-foundation analysis; the verdict cannot be SAFE."
            else -> ": the met condition is not enough yet; enter the missing soil value to complete the check (the rigid method applies when EITHER 6-7-3-2 condition is met)."
        }
        val msg = String.format(java.util.Locale.US, "Rigidity (ECP 203 6-7-3-2): %s%s%s", krPart, spPart, concl)
        return Rigidity(status, kr, krOk, beta, mean, limit, spOk, needK, msg)
    }
}
