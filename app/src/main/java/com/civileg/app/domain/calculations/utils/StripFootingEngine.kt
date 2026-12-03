package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.CalculationFactory
import com.civileg.app.domain.calculations.base.FootingDirection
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
 *  5. One-way shear of the longitudinal beam at d/2 (ECP 203-2025 6-7-2-3-2, Fig 6-33-a) or d (ACI/SBC) from each column face.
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

    data class Input(
        val lengthMm: Double, val widthMm: Double, val thicknessMm: Double,
        val columns: List<Column>, val wall: Wall?,
        val soilAllowableKpa: Double,
        val fcu: Double, val fy: Double,
        val code: DesignCode,
        val coverMm: Double? = null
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
        val isSafe: Boolean,
        val notes: List<String>
    )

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
        notes += "Method: conventional (rigid) strip method, statics only; loads on the strip axis; d uses bar D${ASSUMED_BAR_MM.toInt()} (" +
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
        // One-way shear section measured from the support face: ECP 203-2025 6-7-2-3-2 with Fig 6-33-a and 4-2-2-1-1 item c puts it at d/2;
        // ACI 318-14 / SBC 304-CR-18 (22.5) put it at d.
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
                    when (missing) { 0 -> ECP2025ConcreteShear.ColumnPosition.INTERIOR; 1 -> ECP2025ConcreteShear.ColumnPosition.EDGE; else -> ECP2025ConcreteShear.ColumnPosition.CORNER }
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
        val bottom = engine.calculateFootingReinforcement(input.fcu, input.fy, 1000.0, 1000.0, dLong, mBot / bM, FootingDirection.LONG)
        val top = engine.calculateFootingReinforcement(input.fcu, input.fy, 1000.0, 1000.0, dLong, mTop / bM, FootingDirection.LONG)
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
        val transBars = engine.calculateFootingReinforcement(input.fcu, input.fy, 1000.0, 1000.0, dTrans, mT, FootingDirection.SHORT)
        val transverse = Transverse(cant, qT, mT, vT, capT, vT <= capT, transBars, dTrans)

        // Quantities
        fun barArea(r: ReinforcementResult) = Math.PI * r.barDiameter * r.barDiameter / 4.0 / 1e6
        val longLenM = (len - 2.0 * cover) / 1000.0
        val transLenM = (b - 2.0 * cover) / 1000.0
        val steelKg = ((RaftFoundationEngine.barCount(bottom, b) * barArea(bottom) + RaftFoundationEngine.barCount(top, b) * barArea(top)) * longLenM +
            RaftFoundationEngine.barCount(transBars, len) * barArea(transBars) * transLenM) * 7850.0

        notes += "Rigid method: valid only when the strip is stiff compared with the soil; no soil spring or settlement is computed. Transverse bending uses the largest factored pressure of the strip. No punching steel, no eccentric (boundary) strip."
        notes += if (input.code == DesignCode.ECP) "Moments are taken at the face of the column or reinforced-concrete wall (ECP 203-2025 6-7-2-2, Fig 6-31-a); one-way shear is taken at d/2 from the face (6-7-2-3-2, Fig 6-33-a)."
            else "Moments are taken at the column or wall face (ACI 318M-14 Table 13.2.7.1); one-way shear is taken at d from the face (22.5)."
        when (input.code) {
            DesignCode.ECP -> notes += "Not computed: the ECP 203-2025 strip-footing method and minimum thickness (no verified clause text in the app references); the minimum thickness used is the footing minimum of the ECP footing engine."
            DesignCode.SBC -> notes += "Not computed: SBC 304 strip-footing clauses and the SBC minimum-steel formula are not verified against the SBC text; the numbers follow the app's SBC footing engine and ACI-form shear equations."
            else -> {}
        }
        val minT = engine.getMinFootingThickness()
        val thicknessOk = h >= minT
        val volume = b * len * h / 1e9
        val safe = bearingOk && contactOk && thicknessOk && punching.all { it.ok } &&
            longitudinal.oneWayOk && transverse.oneWayOk && bottom.isSafe && top.isSafe && transBars.isSafe
        return Result(
            input.code, h, cover, listOf(sEnds[0], sEnds[1]), uEnds, netAllow, bearingOk, contactOk, requiredWidth,
            longitudinal, transverse, punching, thicknessOk, minT, volume, steelKg, safe, notes
        )
    }
}
