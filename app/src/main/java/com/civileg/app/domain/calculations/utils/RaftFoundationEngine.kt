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
 * Raft (mat) foundation by the conventional (rigid) strip method, for a rectangular raft under a list of columns.
 *
 * Units: mm, kN, kPa, MPa. Raft width B runs along x, length L along y; coordinates are from the bottom-left corner.
 *
 * Method (statics only, no soil model):
 *  1. Service pressure: linear distribution from the column resultant (R, eccentricities) on the raft area, checked against the
 *     allowable bearing net of the raft self-weight (25 kN/m3 x thickness). q_min < 0 means contact is lost: FAIL.
 *  2. Strength pressure: the same linear distribution from the factored column loads (ACI 318M-14 13.3.4.3: pressure consistent
 *     with the factored loads). The raft self-weight is not in it (it is carried by the soil directly).
 *  3. Strips: columns are grouped into lines per direction; band edges are the mid-lines between lines (raft edge at the ends).
 *     Each band is a free-free beam: upward pressure of the band centre-line scaled by alpha = sum(Pu)/(pressure resultant) so
 *     the band is in equilibrium, and the column loads of the band. M(x) and V(x) are exact for that loading.
 *     Moment tension at the bottom (under columns) designs the bottom mat, tension at the top (between columns) the top mat.
 *  4. Punching at every column, critical section d/2 from the column faces, clipped by the raft edges (edge: 3 sides, corner:
 *     2 sides). Net force = Pu - qu(column) x area inside the critical section.
 *  5. One-way shear in each strip at d from the column faces.
 *
 * Code-dependent parts: ECP 203-2025 Eq 4-46 (punching, through ECP2025ConcreteShear), Eq 4-29 (one-way), reinforcement from
 * the selected code's footing engine. ACI and SBC: SBC 304-CR-2018 22.6.5.2 (punching, phi 0.75, f'c used as entered),
 * 22.5.5.1 (one-way), moments at the column face (9.4.2.1; a mat is designed per 13.3.4.1 and Chapter 8).
 * ECP strip moments are taken at the column centre line: no ECP raft clause for the moment section is read, and the
 * centre line is the larger moment, so it is the safe side. ECP 203-2025 6-7-3 covers combined footings and rafts.
 */
object RaftFoundationEngine {
    private const val CONCRETE_UNIT_WEIGHT = 25.0 // kN/m3
    private const val ASSUMED_BAR_MM = 20.0       // d is taken with this bar; the result states it
    private const val LINE_TOLERANCE_MM = 500.0   // columns closer than this in one direction are one column line

    data class Column(
        val xMm: Double, val yMm: Double,
        val widthMm: Double, val depthMm: Double,
        val puKn: Double, val psKn: Double
    )

    data class Input(
        val raftWidthMm: Double, val raftLengthMm: Double, val thicknessMm: Double,
        val columns: List<Column>,
        val soilAllowableKpa: Double,
        val fcu: Double, val fy: Double,
        val code: DesignCode,
        val coverMm: Double? = null,
        /** Soil modulus of elasticity, MPa. Needed for the ECP 203-2025 6-7-3-2 rigidity check, condition (a). Null = not entered. */
        val esoilMpa: Double? = null,
        /** Subgrade modulus K, kN/m3. Needed for the 6-7-3-2 spacing condition (b). Null = not entered. */
        val subgradeKnM3: Double? = null
    )

    enum class RigidStatus { NOT_REQUIRED, RIGID, NOT_RIGID, NOT_ASSESSED }

    data class Rigidity(
        val status: RigidStatus,
        /** Kr per direction (x, then y), Eq 6-60a with the direction-mirrored strip reading; null when Esoil is blank. */
        val krX: Double?, val krY: Double?, val krOk: Boolean?,
        val beta: Double?, val meanSpacingMm: Double?, val spacingLimitMm: Double?, val spacingOk: Boolean?,
        /** True when a spacing condition can exist at all: at least two column lines in one direction, so K is an input to the check. */
        val needsK: Boolean,
        val note: String
    )

    enum class Axis { X, Y }

    data class StripResult(
        val axis: Axis, val index: Int,
        val bandStartMm: Double, val bandWidthMm: Double,
        val pressureScale: Double,
        /** Largest tension-at-bottom moment, kN.m (whole band), after the column-face reduction where the code allows it. */
        val mBottomKnM: Double,
        /** Largest tension-at-top moment magnitude between columns, kN.m (whole band). */
        val mTopKnM: Double,
        val vMaxKn: Double,
        val oneWayCapacityKn: Double,
        val oneWayOk: Boolean,
        val bottom: ReinforcementResult,
        val top: ReinforcementResult,
        val effectiveDepthMm: Double
    )

    data class PunchingResult(
        val columnIndex: Int, val sidesCritical: Int,
        val perimeterMm: Double, val netForceKn: Double,
        val appliedMpa: Double, val capacityMpa: Double, val ok: Boolean
    )

    /**
     * What set the thickness this raft was designed at.
     *
     * The clause read for a raft sets no minimum thickness for it: ECP 203 6-7-3 has three sub-clauses and none of
     * them is a thickness rule, and 6-7-1 item 5 writes its 300 mm and its column-dimension bound for isolated and
     * connected footings and for pile caps, not for a raft. So the thickness is the one entered, and what governs
     * it is its own punching and one-way shear at that thickness.
     */
    enum class ThicknessBasis {
        /** The entered thickness, with punching and one-way shear both passing at it. */
        ENTERED_CHECKS_PASS,
        /** The entered thickness, with punching failing at it. */
        PUNCHING_FAILS,
        /** The entered thickness, with one-way shear failing at it. */
        ONE_WAY_SHEAR_FAILS,
        /** The entered thickness, with punching and one-way shear both failing at it. */
        BOTH_FAIL
    }

    data class Result(
        val code: DesignCode,
        val thicknessMm: Double, val coverMm: Double, val effectiveDepthMm: Double,
        val serviceCornerPressuresKpa: List<Double>, // (0,0), (B,0), (B,L), (0,L)
        val factoredCornerPressuresKpa: List<Double>,
        val allowableNetKpa: Double,
        val bearingOk: Boolean, val contactOk: Boolean,
        val strips: List<StripResult>,
        val punching: List<PunchingResult>,
        val thicknessBasis: ThicknessBasis,
        val concreteVolumeM3: Double, val steelWeightKg: Double,
        /** SAFE needs every check and a met rigidity status; otherwise the checks pass but the rigid method is not shown to apply. */
        val isSafe: Boolean,
        val notes: List<String>,
        val rigidity: Rigidity,
        val checksOk: Boolean
    )

    private class Plane(loads: List<Triple<Double, Double, Double>>, val b: Double, val l: Double) {
        val r = loads.sumOf { it.first }
        private val ex = (loads.sumOf { it.first * it.second } / r - b / 2.0) / 1000.0 // m
        private val ey = (loads.sumOf { it.first * it.third } / r - l / 2.0) / 1000.0
        private val area = b * l / 1e6
        private val ix = b * l * l * l / 12.0 / 1e12
        private val iy = l * b * b * b / 12.0 / 1e12
        fun q(xMm: Double, yMm: Double): Double =
            r / area + r * ey * (yMm - l / 2.0) / 1000.0 / ix + r * ex * (xMm - b / 2.0) / 1000.0 / iy
    }

    fun design(input: Input): Result {
        val b = input.raftWidthMm
        val l = input.raftLengthMm
        val h = input.thicknessMm
        require(b > 0 && l > 0) { "Raft width and length must be greater than zero." }
        require(h > 0) { "Raft thickness must be greater than zero." }
        require(input.columns.isNotEmpty()) { "Add at least one column." }
        require(input.fcu > 0 && input.fy > 0) { "fcu and fy must be greater than zero." }
        require(input.soilAllowableKpa > 0) { "Allowable soil bearing must be greater than zero." }
        input.columns.forEachIndexed { i, c ->
            require(c.widthMm > 0 && c.depthMm > 0) { "Column ${i + 1}: size must be greater than zero." }
            require(c.puKn > 0 && c.psKn > 0) { "Column ${i + 1}: factored load Pu and service load Ps must both be greater than zero." }
            require(c.xMm - c.widthMm / 2.0 >= 0 && c.xMm + c.widthMm / 2.0 <= b && c.yMm - c.depthMm / 2.0 >= 0 && c.yMm + c.depthMm / 2.0 <= l) {
                "Column ${i + 1} is not inside the raft outline."
            }
        }
        val engine = CalculationFactory.getFootingDesign(input.code)
        val cover = input.coverMm ?: engine.getMinCover()
        val dPunch = h - cover - ASSUMED_BAR_MM
        require(dPunch > 0) { "Raft thickness is not larger than cover plus bar allowance; increase the thickness." }
        val notes = ArrayList<String>()
        notes += "Method: conventional (rigid) strip method, statics only; d uses bar D${ASSUMED_BAR_MM.toInt()} (X bars outer layer, Y bars inner layer)."

        // 1. Service pressure
        val netAllow = input.soilAllowableKpa - CONCRETE_UNIT_WEIGHT * h / 1000.0
        require(netAllow > 0) { "Allowable bearing is not larger than the raft self-weight pressure; enter a larger allowable bearing or a smaller thickness." }
        val service = Plane(input.columns.map { Triple(it.psKn, it.xMm, it.yMm) }, b, l)
        val factored = Plane(input.columns.map { Triple(it.puKn, it.xMm, it.yMm) }, b, l)
        fun corners(p: Plane) = listOf(p.q(0.0, 0.0), p.q(b, 0.0), p.q(b, l), p.q(0.0, l))
        val sc = corners(service)
        val fc = corners(factored)
        val bearingOk = sc.max() <= netAllow
        val contactOk = sc.min() >= 0.0 && fc.min() >= 0.0
        if (!contactOk) notes += "Contact lost: the load resultant is outside the middle third of the raft, part of the raft would lift off. The strip design below assumes full contact and is not valid until the layout is changed."

        val fcPrime = input.fcu   // f'c used as entered
        val punching = input.columns.mapIndexed { i, c ->
            val x0 = c.xMm - c.widthMm / 2.0 - dPunch / 2.0
            val x1 = c.xMm + c.widthMm / 2.0 + dPunch / 2.0
            val y0 = c.yMm - c.depthMm / 2.0 - dPunch / 2.0
            val y1 = c.yMm + c.depthMm / 2.0 + dPunch / 2.0
            val cx0 = max(x0, 0.0); val cx1 = min(x1, b); val cy0 = max(y0, 0.0); val cy1 = min(y1, l)
            val missing = listOf(x0 < 0, x1 > b, y0 < 0, y1 > l).count { it }
            require(missing <= 2) { "Column ${i + 1}: the punching section is cut by more than two raft edges; the raft is too small around this column." }
            val w = cx1 - cx0
            val hh = cy1 - cy0
            var bo = 0.0
            if (x0 >= 0) bo += hh
            if (x1 <= b) bo += hh
            if (y0 >= 0) bo += w
            if (y1 <= l) bo += w
            val net = c.puKn - factored.q(c.xMm, c.yMm) * (w * hh / 1e6)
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

        // 3 and 5. Strips in both directions
        val strips = ArrayList<StripResult>()
        var steelKg = 0.0
        for (axis in Axis.entries) {
            val coord = { c: Column -> if (axis == Axis.X) c.yMm else c.xMm }       // position across the band
            val along = { c: Column -> if (axis == Axis.X) c.xMm else c.yMm }       // position along the band
            val alongSize = { c: Column -> if (axis == Axis.X) c.widthMm else c.depthMm }
            val total = if (axis == Axis.X) b else l      // strip length
            val cross = if (axis == Axis.X) l else b      // raft extent across the bands
            val lines = groupLines(input.columns.map { coord(it) })
            val edges = ArrayList<Double>()
            edges += 0.0
            for (k in 0 until lines.size - 1) edges += (lines[k] + lines[k + 1]) / 2.0
            edges += cross
            val d = if (axis == Axis.X) h - cover - ASSUMED_BAR_MM / 2.0 else h - cover - ASSUMED_BAR_MM * 1.5
            for (k in 0 until edges.size - 1) {
                val s0 = edges[k]; val s1 = edges[k + 1]
                val bw = s1 - s0
                val inBand = input.columns.filter { coord(it) >= s0 && (coord(it) < s1 || (k == edges.size - 2 && coord(it) <= s1)) }
                if (inBand.isEmpty()) continue
                val yc = (s0 + s1) / 2.0
                fun qAt(s: Double) = if (axis == Axis.X) factored.q(s, yc) else factored.q(yc, s)
                val q0 = qAt(0.0)
                val q1 = qAt(total)
                val bwM = bw / 1000.0
                val totalM = total / 1000.0
                val resultant = (q0 + q1) / 2.0 * totalM * bwM
                val pSum = inBand.sumOf { it.puKn }
                val alpha = if (resultant > 0) pSum / resultant else 1.0
                val wa = alpha * q0 * bwM                       // kN/m at s = 0
                val wb = alpha * (q1 - q0) / totalM * bwM       // kN/m per m
                val pts = inBand.map { Triple(along(it) / 1000.0, it.puKn, alongSize(it)) }
                fun moment(xm: Double): Double {
                    var m = wa * xm * xm / 2.0 + wb * xm * xm * xm / 6.0
                    pts.forEach { if (xm > it.first) m -= it.second * (xm - it.first) }
                    return m
                }
                fun shear(xm: Double): Double {
                    var v = wa * xm + wb * xm * xm / 2.0
                    pts.forEach { if (xm >= it.first) v -= it.second }
                    return v
                }
                val faceCut = input.code != DesignCode.ECP
                var mBot = 0.0
                var mTop = 0.0
                val n = 2000
                for (i in 0..n) {
                    val m = moment(totalM * i / n)
                    if (-m > mTop) mTop = -m
                }
                pts.forEach { p ->
                    val half = if (faceCut) p.third / 2000.0 else 0.0
                    mBot = max(mBot, max(moment(p.first - half), moment(p.first + half)))
                }
                var vMax = 0.0
                pts.forEach { p ->
                    val off = p.third / 2000.0 + d / 1000.0
                    for (xs in listOf(p.first - off, p.first + off)) {
                        if (xs > 0 && xs < totalM) vMax = max(vMax, abs(shear(xs)))
                    }
                }
                val capKn = when (input.code) {
                    DesignCode.ECP -> ECP2025ConcreteShear.oneWayQcu(input.fcu) * bw * d / 1000.0
                    else -> 0.75 * 0.17 * sqrt(fcPrime) * bw * d / 1000.0
                }
                val dir = if (axis == Axis.X) FootingDirection.SHORT else FootingDirection.LONG
                val bottom = FootingFlexureAtFc.reinforcement(engine, input.fcu, input.fy, d, mBot / bwM, dir)
                val top = FootingFlexureAtFc.reinforcement(engine, input.fcu, input.fy, d, mTop / bwM, dir)
                strips += StripResult(axis, k + 1, s0, bw, alpha, mBot, mTop, vMax, capKn, vMax <= capKn, bottom, top, d)
                val barLenM = (total - 2.0 * cover) / 1000.0
                steelKg += (barCount(bottom, bw) * barAreaM2(bottom) + barCount(top, bw) * barAreaM2(top)) * barLenM * 7850.0
            }
        }

        notes += "Conventional (rigid) method, statics only; the raft is taken as stiff compared with the soil, so the contact pressure under it is linear. Punching is checked without shear reinforcement; edge strips and cantilevers are not part of this model."
        when (input.code) {
            DesignCode.ECP -> notes += "ECP 203-2025 6-7-3: combined footings and rafts follow the relative stiffness of the foundation and the soil (6-7-3-1); the rigid method applies when a 6-7-3-2 condition is met (Kr >= 0.5, Eq 6-60a, or mean column spacing below 1.75/beta, Eq 6-60b), otherwise the raft is flexible and 6-7-3-3 requires an elastic-foundation analysis."
            DesignCode.SBC -> notes += "SBC 304-CR-2018: a mat foundation is designed per 13.3.4 and Chapter 8 (13.3.4.1); the direct design method is not used (13.3.4.2); the bearing-pressure distribution is consistent with the soil and the structure (13.3.4.3, linear here); minimum reinforcement per 8.6.1.1 (13.3.4.4)."
            else -> {}
        }
        // The footing engine's minimum is not the raft's: the clause read for a raft sets no minimum thickness, so
        // the thickness here is the one entered and what governs it is its own punching and one-way shear.
        val punchingFails = punching.any { !it.ok }
        val oneWayFails = strips.any { !it.oneWayOk }
        val thicknessBasis = when {
            punchingFails && oneWayFails -> ThicknessBasis.BOTH_FAIL
            punchingFails -> ThicknessBasis.PUNCHING_FAILS
            oneWayFails -> ThicknessBasis.ONE_WAY_SHEAR_FAILS
            else -> ThicknessBasis.ENTERED_CHECKS_PASS
        }
        notes += "Thickness: the clause read sets no minimum for a raft, so the thickness is the one entered, " + when (thicknessBasis) {
            ThicknessBasis.ENTERED_CHECKS_PASS -> "and punching and one-way shear both pass at it."
            ThicknessBasis.PUNCHING_FAILS -> "and punching is what governs it: punching fails at this thickness."
            ThicknessBasis.ONE_WAY_SHEAR_FAILS -> "and one-way shear is what governs it: one-way shear fails at this thickness."
            ThicknessBasis.BOTH_FAIL -> "and punching and one-way shear both fail at this thickness."
        }
        val volume = b * l * h / 1e9
        val checksOk = bearingOk && contactOk && punching.all { it.ok } && strips.all { it.oneWayOk && it.bottom.isSafe && it.top.isSafe }
        val rigidity = rigidityCheck(input)
        if (rigidity.note.isNotBlank()) notes += rigidity.note
        // A known numeric failure is a failure whatever the rigidity status says; the rigid method only gives SAFE when 6-7-3-2 is met (ECP).
        val safe = checksOk && (rigidity.status == RigidStatus.RIGID || rigidity.status == RigidStatus.NOT_REQUIRED)
        return Result(
            input.code, h, cover, dPunch, sc, fc, netAllow, bearingOk, contactOk,
            strips, punching, thicknessBasis, volume, steelKg, safe, notes, rigidity, checksOk
        )
    }

    /**
     * ECP 203-2025 6-7-3-2 applied to the raft per direction, mirroring the strip reading: condition (a) Kr >= 0.5 in BOTH
     * directions (Eq 6-60a; along x the strip length is B and the width is L, so I_B(x) = (L h^3/12) / B and Kr(x) uses b = L;
     * along y mirrored), condition (b) mean column spacing over the directions that have at least two lines below the smaller
     * directional 1.75/beta (Eq 6-60b). The raft is rigid when EITHER condition is met; each condition runs only when its own
     * input exists (Kr needs Esoil, the spacing needs K). Other codes: no rigidity criterion is read for them here.
     */
    internal fun rigidityCheck(input: Input): Rigidity {
        if (input.code != DesignCode.ECP) {
            return Rigidity(RigidStatus.NOT_REQUIRED, null, null, null, null, null, null, null, false, "")
        }
        val b = input.raftWidthMm; val l = input.raftLengthMm; val h = input.thicknessMm
        val linesX = groupLines(input.columns.map { it.xMm })
        val linesY = groupLines(input.columns.map { it.yMm })
        val needK = linesX.size >= 2 || linesY.size >= 2
        val ec = 4400.0 * sqrt(input.fcu)                                        // MPa
        var krX: Double? = null; var krY: Double? = null; var krOk: Boolean? = null
        if (input.esoilMpa != null) {
            val iBx = (l * h * h * h / 12.0) / b                                   // mm3 per unit length, x direction
            val iBy = (b * h * h * h / 12.0) / l                                   // y direction
            krX = ec * iBx / (input.esoilMpa * l * l * l)
            krY = ec * iBy / (input.esoilMpa * b * b * b)
            krOk = krX >= 0.5 && krY >= 0.5
        }
        var beta: Double? = null; var mean: Double? = null; var limit: Double? = null; var spOk: Boolean? = null
        if (needK && input.subgradeKnM3 != null) {
            val kSoil = input.subgradeKnM3 * 1000.0                                // N/m3
            // beta per direction (Eq 6-60b), b in m and I in m4; the limit is the smaller of the two directions
            val ecI = { iMm4: Double -> ec * 1e6 * (iMm4 / 1e12) }                 // N.m2
            val betaX = Math.pow(kSoil * (l / 1000.0) / (4.0 * ecI(l * h * h * h / 12.0)), 0.25)
            val betaY = Math.pow(kSoil * (b / 1000.0) / (4.0 * ecI(b * h * h * h / 12.0)), 0.25)
            beta = max(betaX, betaY)
            limit = 1.75 / beta * 1000.0
            val spacings = ArrayList<Double>()
            if (linesX.size >= 2) spacings += (linesX.last() - linesX.first()) / (linesX.size - 1)
            if (linesY.size >= 2) spacings += (linesY.last() - linesY.first()) / (linesY.size - 1)
            mean = spacings.average()
            spOk = mean < limit
        }
        val rigid = krOk == true || spOk == true
        val notRigidProven = (krOk == false && spOk == false) || (krOk == false && !needK)
        val status = when {
            rigid -> RigidStatus.RIGID
            notRigidProven -> RigidStatus.NOT_RIGID
            else -> RigidStatus.NOT_ASSESSED          // what could be computed failed; the other condition needs its input
        }
        val krPart = if (krX != null) String.format(java.util.Locale.US, "Kr = %.3f along x / %.3f along y (Eq 6-60a, need >= 0.5 in both)", krX, krY)
            else "Kr needs the soil modulus Esoil"
        val spPart = if (needK && beta != null) String.format(java.util.Locale.US, "; beta = %.4f 1/m, mean column spacing %.0f mm vs 1.75/beta = %.0f mm (Eq 6-60b)", beta, mean, limit)
            else if (needK) "; the spacing check needs the subgrade modulus K" else "; no column spacing to check (fewer than two column lines)"
        val concl = when (status) {
            RigidStatus.RIGID -> ": a 6-7-3-2 condition is met, the rigid method applies."
            RigidStatus.NOT_RIGID -> ": NEITHER 6-7-3-2 condition is met; the raft is flexible and 6-7-3-3 requires an elastic-foundation analysis; the verdict cannot be SAFE."
            else -> ": the met condition is not enough yet; enter the missing soil value to complete the check (the rigid method applies when EITHER 6-7-3-2 condition is met)."
        }
        val msg = String.format(java.util.Locale.US, "Rigidity (ECP 203-2025 6-7-3-2): %s%s%s", krPart, spPart, concl)
        return Rigidity(status, krX, krY, krOk, beta, mean, limit, spOk, needK, msg)
    }

    /** Number of bars of one layer across a band of [bandWidthMm]: the per-metre bar count scaled to the band, or from the spacing. */
    fun barCount(r: ReinforcementResult, bandWidthMm: Double): Int = when {
        r.numberOfBars > 0 -> kotlin.math.ceil(r.numberOfBars * bandWidthMm / 1000.0).toInt().coerceAtLeast(2)
        r.spacing > 0.0 -> (kotlin.math.floor(bandWidthMm / r.spacing).toInt() + 1).coerceAtLeast(2)
        else -> 0
    }

    private fun barAreaM2(r: ReinforcementResult): Double = Math.PI * r.barDiameter * r.barDiameter / 4.0 / 1e6

    /** Groups coordinates closer than [LINE_TOLERANCE_MM] into lines (mean of each group), sorted ascending. */
    internal fun groupLines(values: List<Double>): List<Double> {
        val sorted = values.sorted()
        val groups = ArrayList<MutableList<Double>>()
        sorted.forEach { v ->
            val last = groups.lastOrNull()
            if (last != null && v - last.last() < LINE_TOLERANCE_MM) last += v else groups += mutableListOf(v)
        }
        return groups.map { it.average() }
    }
}
