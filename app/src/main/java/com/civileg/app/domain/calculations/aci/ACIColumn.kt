package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.calculations.column.ColumnSectionArea
import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.base.ColumnDesign
import com.civileg.app.domain.entities.CodeReference
import com.civileg.app.domain.entities.ColumnShearDesignResult
import com.civileg.app.domain.entities.LoadCombination
import com.civileg.app.domain.entities.ReinforcementResult
import kotlin.math.*

/**
 * Tied-column steel design by strain compatibility. SBC 304-CR-18 follows ACI 318-14 for the clauses used
 * here (Table 21.2.2, 22.4.2.1, 25.2.3, 25.7.2), so SBCColumn runs this same path with its own cover and notes.
 */
class ACIColumn(private val coverMm: Double = 40.0, private val sbc: Boolean = false) : ColumnDesign {

    
    companion object {
        private const val BETA_1 = 0.85  // Concrete stress block factor
        private const val PHI_TIED = 0.65     // معامل الاختزال للأعمدة المربوطة (ACI 318-21.2.1)
        private const val PHI_SPIRAL = 0.75   // معامل الاختزال للأعمدة الحلزونية (ACI 318-21.2.1)
    }

    /**
     * Result of a strain-compatibility interaction check at the demand axial load.
     * ACI 318 §22.2 (general principles), §20.2.2 (steel), Table 21.2.2 (φ).
     */
    data class InteractionCheckResult(
        val neutralAxis: Double,  // c, mm from compression face
        val epsT: Double,         // net tensile strain in extreme tension steel (22.2.1.2 sense)
        val phi: Double,          // strength reduction factor actually used (Table 21.2.2)
        val phiPn: Double,        // N
        val phiMn: Double         // N.mm about the centroidal axis
    )

    /** β1 stress-block factor per ACI 318 Table 22.2.2.4.3. */
    private fun beta1(fc: Double): Double = when {
        fc <= 28.0 -> 0.85
        fc >= 55.0 -> 0.65
        else -> 0.85 - 0.05 * (fc - 28.0) / 7.0
    }

    /** φ for a tied column per ACI 318 Table 21.2.2 (εty = fy/Es per 21.2.2.1). */
    private fun phiTied(epsT: Double, epsTy: Double): Double = when {
        epsT <= epsTy -> 0.65
        epsT >= 0.005 -> 0.90
        else -> 0.65 + 0.25 * (epsT - epsTy) / (0.005 - epsTy)
    }

    /**
     * Deterministic perimeter bar layout: 4 corner bars plus face bars evenly spaced;
     * the indivisible pair (when (nBars-4) % 4 == 2) goes to the top and bottom faces.
     * Coordinates in mm from the top-left corner; y runs along [depth].
     */
    fun layoutPerimeterBars(nBars: Int, width: Double, depth: Double, dPrime: Double): List<Pair<Double, Double>> {
        require(nBars >= 4 && nBars % 2 == 0) { "nBars must be even and >= 4" }
        val bars = mutableListOf(
            dPrime to dPrime, width - dPrime to dPrime,
            dPrime to depth - dPrime, width - dPrime to depth - dPrime
        )
        val extra = nBars - 4
        if (extra == 0) return bars
        val perFace = extra / 4
        val rem = (extra % 4) / 2          // 0 or 1 extra bar on each of top/bottom faces
        val nTop = perFace + rem
        val nSide = perFace
        val nBottom = nTop
        fun facePositions(n: Int, lo: Double, hi: Double): List<Double> =
            (1..n).map { lo + (hi - lo) * it / (n + 1.0) }
        for (x in facePositions(nTop, dPrime, width - dPrime)) bars += x to dPrime
        for (x in facePositions(nBottom, dPrime, width - dPrime)) bars += x to depth - dPrime
        for (y in facePositions(nSide, dPrime, depth - dPrime)) {
            bars += dPrime to y
            bars += width - dPrime to y
        }
        return bars
    }

    /** Groups bar ordinates into layers: (ordinate from compression face, summed area). */
    private fun groupLayers(ordinates: List<Double>, barArea: Double): List<Pair<Double, Double>> {
        val layers = mutableListOf<Pair<Double, Double>>()
        for (y in ordinates.sorted()) {
            val last = layers.lastOrNull()
            if (last != null && abs(last.first - y) < 1e-6) {
                layers[layers.lastIndex] = last.first to last.second + barArea
            } else {
                layers += y to barArea
            }
        }
        return layers
    }

    /**
     * Strain-compatibility uniaxial interaction check per ACI 318:
     * §22.2.1.1 equilibrium, §22.2.1.2 plane sections, §22.2.2.1 εcu = 0.003,
     * §22.2.2.2 tension in concrete neglected, §22.2.2.4.1 0.85fc' block with a = β1c
     * (β1 per Table 22.2.2.4.3), §20.2.2.1 elastic-plastic steel, §20.2.2.2 Es = 200000 MPa,
     * φ per Table 21.2.2 tied-column transition (εty = fy/Es per 21.2.2.1).
     *
     * Solves φPn(c) = Pu by bisection (φPn is continuous and non-decreasing in c) and
     * returns the section strength at that neutral axis, or null when the section cannot
     * carry Pu even at full compression (φPn,max reached).
     *
     * @param width  section dimension parallel to the neutral axis (b), mm
     * @param depth  section dimension in the bending direction (h), mm
     * @param barOrds (ordinate from the compression face mm, area mm²) per bar layer
     * @param Pu factored axial load, N (compression positive)
     * @param Mu unused in the solve; the caller compares [InteractionCheckResult.phiMn] against it
     */
    fun checkInteraction(
        fcu: Double,
        fy: Double,
        width: Double,
        depth: Double,
        barOrds: List<Pair<Double, Double>>,
        Pu: Double
    ): InteractionCheckResult? {
        val fc = 0.8 * fcu
        val Es = 200000.0
        val epsTy = fy / Es
        val b1 = beta1(fc)
        val dt = barOrds.maxOf { it.first }
        fun pnMn(c: Double): Triple<Double, Double, Double> {
            val a = min(b1 * c, depth)
            var Pn = 0.85 * fc * a * width
            var Mn = Pn * (depth / 2.0 - a / 2.0)
            for ((y, As) in barOrds) {
                val es = 0.003 * (c - y) / c
                var fs = (Es * es).coerceIn(-fy, fy)
                if (y < a) fs -= 0.85 * fc  // displace concrete under the bar (22.2.1.2/R22.2)
                Pn += fs * As
                Mn += fs * As * (depth / 2.0 - y)
            }
            val epsT = 0.003 * (dt - c) / c
            return Triple(Pn, Mn, phiTied(epsT, epsTy))
        }
        var lo = 1e-3
        var hi = 1e9
        val hiRes = pnMn(hi)
        if (hiRes.third * hiRes.first < Pu) return null
        repeat(200) {
            val mid = (lo + hi) / 2.0
            val r = pnMn(mid)
            if (r.third * r.first < Pu) lo = mid else hi = mid
        }
        val c = (lo + hi) / 2.0
        val (Pn, Mn, phi) = pnMn(c)
        return InteractionCheckResult(c, 0.003 * (dt - c) / c, phi, phi * Pn, phi * Mn)
    }

    /**
     * The slenderness effect of a column, or the reason it was not formed.
     *
     * [assessed] false means nothing was computed: [slendernessRatio] and [criticalLoadKn] are 0 and [notAssessedReason]
     * says which input was missing, so a caller prints the absence instead of a number. The check has an input the page
     * may not supply, and a ratio computed on a value the engineer did not enter would be a number with no owner.
     */
    data class SlendernessEffect(
        val assessed: Boolean,
        /** K Lu / r on the weak axis. */
        val slendernessRatio: Double,
        val isSlender: Boolean,
        /** pi^2 (EI)eff / (K Lu)^2 in kN, 6.6.4.4.2 with (EI)eff from 6.6.4.4.4(a). */
        val criticalLoadKn: Double,
        val clause: String,
        val notAssessedReason: String = ""
    )

    /**
     * حساب نسبة النحافة ونسبة التحميل المسموحة
     * ACI 318-22.4: λ = KL/r, Pn = Fcr × Ag
     */
    fun calculateSlendernessEffect(
        unsupportedLength: Double, // m
        effectiveLengthFactor: Double, // K
        width: Double, // mm, the dimension perpendicular to the bending axis
        depth: Double, // mm, the dimension in the direction of bending (6.2.5.1(b))
        fcu: Double,
        /**
         * beta_dns, ACI 318 6.6.4.4.4: the ratio of the maximum factored sustained axial load to the maximum
         * factored axial load for the same combination. There is no numeric default: null means the engineer did not
         * enter it, and then the check does not run - a number he did not enter must not reach a check, and the
         * commentary's simplification of 0.6 is not a value this app can assume on his behalf.
         */
        betaDns: Double? = null
    ): SlendernessEffect {
        InputGuard.positive("unsupportedLength", unsupportedLength)
        InputGuard.positive("effectiveLengthFactor", effectiveLengthFactor)
        InputGuard.positive("width", width)
        InputGuard.positive("depth", depth)
        InputGuard.positive("fcu", fcu)
        val beta = betaDns ?: return SlendernessEffect(
            assessed = false, slendernessRatio = 0.0, isSlender = false, criticalLoadKn = 0.0,
            clause = "ACI 318 6.6.4.4.4",
            notAssessedReason = "The slenderness check did not run: beta_dns was not entered. ACI 318 6.6.4.4.4 " +
                "divides the short-term stiffness by (1 + beta_dns), and beta_dns is the ratio of the maximum factored " +
                "sustained axial load to the maximum factored axial load for the same combination. The 0.6 in the " +
                "commentary is a simplification a designer may choose, not a value this app can assume on his behalf: " +
                "enter beta_dns and the check runs."
        )
        require(beta >= 0.0) { "beta_dns cannot be negative." }
        // 6.2.5.1(b): "0.30 times the dimension in the direction stability is being considered for rectangular columns".
        // [depth] is that dimension, so r = 0.30 depth - the clause's own value, not depth/sqrt(12) = 0.2887 depth. The
        // app's job is to print the number the selected code produces, not to be more exact than it; a designer checking
        // the page against the clause has to find the clause's number. This used to be min(width, depth)/sqrt(12): the
        // smaller side always, whatever axis the caller was magnifying, which made the function symmetric in its two
        // arguments and unable to express the strong axis at all. The weak axis is now the call with depth = the smaller
        // side, the strong axis the call with depth = the larger one.
        val r = 0.30 * depth
        val L_mm = unsupportedLength * 1000.0
        val slendernessRatio = effectiveLengthFactor * L_mm / r
        
        // ACI 318-22.4.2.1: العمود قصير إذا λ ≤ 22 (مربوط) أو λ ≤ 28 (حلزوني)
        val isShort = slendernessRatio <= 22.0
        
        // حساب إجهاد الانبعاج الحرج Fcr
        // ACI 318 6.6.4.4.4(a): (EI)eff = 0.4 Ec Ig / (1 + beta_dns), the concrete term alone. The clause gives
        // three expressions and this function takes (a), the one it prints first and the one that needs no steel
        // layout: the steel term this used to add was 6.6.4.4.4(b)'s, carrying (a)'s 0.4 coefficient, which is no
        // expression the clause gives. Leaving the steel out errs low on (EI)eff, and a low (EI)eff errs high on the
        // moment magnifier, which is the safe direction.
        val fc_prime = 0.8 * fcu
        // Ig about the same axis r is taken about: width is the dimension perpendicular to the bending axis and depth is
        // the one along it, so b x h^3/12 with the h that produced r above.
        val Ig = width * depth.pow(3) / 12.0  // mm^4
        val Ec = 4700.0 * sqrt(fc_prime)      // MPa
        val EI = 0.4 * Ec * Ig / (1.0 + beta)  // N.mm^2
        // EI is in N.mm2 and K Lu is in mm, so pi^2 EI / (K Lu)^2 is in N; dividing by 1000 gives kN. The expression
        // used to divide EI by 1e6 and then by the length in metres, which is the same quotient one factor of 1000
        // high: the function returned newtons under a kN label, and every value it printed was a thousand times the
        // critical load the clause gives.
        val kLuMm = effectiveLengthFactor * L_mm
        val Pc = PI * PI * EI / (kLuMm * kLuMm) / 1000.0  // kN
        
        return SlendernessEffect(
            assessed = true,
            slendernessRatio = slendernessRatio,
            isSlender = !isShort,
            criticalLoadKn = Pc,
            clause = "ACI 318 6.6.4.4.4(a) with 6.6.4.4.2"
        )
    }

    /**
     * The longitudinal steel ceiling this design is held to. ACI 318M-14 10.6.1.1 gives 0.08 Ag; 18.7.4.1 gives 0.06 Ag
     * for a special moment frame column - "Area of longitudinal reinforcement, Ast, shall be at least 0.01Ag and shall not
     * exceed 0.06Ag". The 0.06 lived only in a comment on this class's own parameter list, and the coercion below applied
     * 0.08 to every column, so a special moment frame column at 7 per cent passed a check against the wrong ceiling.
     */
    private fun maxSteelRatioFor(specialMomentFrame: Boolean): Double = if (specialMomentFrame) 0.06 else 0.08

    override fun calculateAxialCapacity(
        fcu: Double,
        fy: Double,
        width: Double,
        depth: Double,
        reinforcementArea: Double,
        loadCombination: LoadCombination,
        /**
         * ACI 318 and SBC 304 have no per-position table for the maximum longitudinal steel: 10.6.1.1 and 10.6.1.1 give a
         * flat 0.08 Ag (0.06 Ag in a special moment frame column). The argument is on the interface so that every caller
         * has to say where the column sits; on this path it changes nothing, and that is the record of why it is here.
         */
        position: com.civileg.app.domain.calculations.ColumnPosition
    ): Double = calculateAxialCapacity(
        fcu, fy, width, depth, reinforcementArea, loadCombination, position, specialMomentFrame = false
    )

    /**
     * The same capacity, at the ceiling the member's frame gives it. A special moment frame column is capped at 0.06 Ag by
     * 18.7.4.1, and the capacity is formed on the steel the clause allows - not on a set above it.
     */
    fun calculateAxialCapacity(
        fcu: Double,
        fy: Double,
        width: Double,
        depth: Double,
        reinforcementArea: Double,
        loadCombination: LoadCombination,
        position: com.civileg.app.domain.calculations.ColumnPosition,
        specialMomentFrame: Boolean
    ): Double {
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("width", width)
        InputGuard.positive("depth", depth)
        val Ag = ColumnSectionArea.grossAreaMm2(width, depth, circular = false)
        val Ast = reinforcementArea.coerceAtMost(Ag * maxSteelRatioFor(specialMomentFrame))
        
        // ACI 318-22.4.2: Pn = 0.85*fc'*(Ag-Ast) + fy*Ast
        // fc' = 0.8 × fcu (cube to cylinder conversion)
        val fc_prime = 0.8 * fcu
        val concreteCapacity = 0.85 * fc_prime * (Ag - Ast)
        val steelCapacity = fy * Ast
        val nominalCapacity = concreteCapacity + steelCapacity
        
        // ACI 318 §22.4.2.1 and Table 22.4.2.1: Pn,max = 0.80*Po for tied, 0.85*Po for spiral (حد اللامركزية الدنيا)
        // ثم φPn,max = φ * Pn,max
        val alpha = 0.80 // tied column limit
        val phi = PHI_TIED
        return phi * alpha * nominalCapacity / 1000.0 // kN
    }
    
    /**
     * حساب القدرة المحورية مع اختيار نوع العمود (مربوط/حلزوني)
     * ACI 318-21.2.1: φ=0.65 (tied) أو φ=0.75 (spiral)
     */
    fun calculateAxialCapacityWithPhi(
        fcu: Double, fy: Double, width: Double, depth: Double,
        reinforcementArea: Double, isSpiral: Boolean, specialMomentFrame: Boolean = false
    ): Double {
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("width", width)
        InputGuard.positive("depth", depth)
        val Ag = ColumnSectionArea.grossAreaMm2(width, depth, circular = false)
        val Ast = reinforcementArea.coerceAtMost(Ag * maxSteelRatioFor(specialMomentFrame))
        val fc_prime = 0.8 * fcu
        val concreteCapacity = 0.85 * fc_prime * (Ag - Ast)
        val steelCapacity = fy * Ast
        val nominalCapacity = concreteCapacity + steelCapacity
        val phi = if (isSpiral) PHI_SPIRAL else PHI_TIED
        val alpha = if (isSpiral) 0.85 else 0.80 // ACI 22.4.2.1 and Table 22.4.2.1
        return phi * alpha * nominalCapacity / 1000.0
    }
    

    /** Clips the centered rectangle by the compression-zone half-plane (a from the extreme fiber, normal n). Returns the polygon and the extreme-fiber distance tmax. */
    private fun clipRectHalfPlane(
        width: Double, depth: Double, nx: Double, ny: Double, a: Double
    ): Pair<List<Pair<Double, Double>>, Double> {
        val pts = listOf(
            -width / 2 to -depth / 2, width / 2 to -depth / 2,
            width / 2 to depth / 2, -width / 2 to depth / 2
        )
        val tmax = pts.maxOf { it.first * nx + it.second * ny }
        val lim = tmax - a
        fun f(p: Pair<Double, Double>) = p.first * nx + p.second * ny - lim
        val out = mutableListOf<Pair<Double, Double>>()
        for (i in 0 until 4) {
            val cur = pts[i]
            val prv = pts[(i + 3) % 4]
            val fCur = f(cur)
            val fPrv = f(prv)
            if (fCur >= 0) {
                if (fPrv < 0) {
                    val t = fPrv / (fPrv - fCur)
                    out += (prv.first + t * (cur.first - prv.first)) to (prv.second + t * (cur.second - prv.second))
                }
                out += cur
            } else if (fPrv >= 0) {
                val t = fPrv / (fPrv - fCur)
                out += (prv.first + t * (cur.first - prv.first)) to (prv.second + t * (cur.second - prv.second))
            }
        }
        return out to tmax
    }

    private fun polyAreaCentroid(poly: List<Pair<Double, Double>>): Pair<Double, Pair<Double, Double>> {
        var A = 0.0
        var cx = 0.0
        var cy = 0.0
        for (i in poly.indices) {
            val (x0, y0) = poly[i]
            val (x1, y1) = poly[(i + 1) % poly.size]
            val cr = x0 * y1 - x1 * y0
            A += cr
            cx += (x0 + x1) * cr
            cy += (y0 + y1) * cr
        }
        A *= 0.5
        if (abs(A) < 1e-12) return 0.0 to (0.0 to 0.0)
        return abs(A) to (cx / (6 * A) to cy / (6 * A))
    }

    /**
     * φPn, φMnx, φMny at neutral-axis orientation [theta] (normal from the centroid toward
     * the maximum-compression fiber) and neutral-axis depth [c], per ACI 318
     * §22.2.1/§22.2.2/§22.2.4.1-2 and Table 21.2.2. Public for golden-vector verification
     * against closed-form benchmarks.
     */
    fun contourPointAt(
        fcu: Double, fy: Double, width: Double, depth: Double,
        bars: List<Triple<Double, Double, Double>>, theta: Double, c: Double
    ): Triple<Double, Double, Double> {
        val fc = 0.8 * fcu
        val nx = cos(theta)
        val ny = sin(theta)
        val a = beta1(fc) * c
        val (poly, tmax) = clipRectHalfPlane(width, depth, nx, ny, min(a, 2.0 * max(width, depth)))
        val (Ac, centroid) = if (poly.isEmpty()) 0.0 to (0.0 to 0.0) else polyAreaCentroid(poly)
        val Cc = 0.85 * fc * Ac
        var Pn = Cc
        var Mnx = Cc * centroid.second
        var Mny = Cc * centroid.first
        var dt = 0.0
        for ((x, y, As) in bars) {
            val sBar = tmax - (x * nx + y * ny)
            dt = max(dt, sBar)
            val es = 0.003 * (c - sBar) / c
            var fs = (200000.0 * es).coerceIn(-fy, fy)
            if (sBar < a) fs -= 0.85 * fc
            val F = fs * As
            Pn += F
            Mnx += F * y
            Mny += F * x
        }
        val epsT = 0.003 * (dt - c) / c
        val phi = phiTied(epsT, fy / 200000.0)
        return Triple(phi * Pn, phi * Mnx, phi * Mny)
    }

    /**
     * Biaxial axial-moment interaction check per ACI 318 §22.2.1.1 (equilibrium at
     * each section), §22.2.4.1 (0.85fc' over the compression zone bounded by the section
     * edges and a line parallel to the neutral axis at a = β1c) and §22.2.4.2 (c measured
     * perpendicular to the neutral axis). Finds the neutral-axis orientation whose moment
     * vector direction matches the demand direction ([steps]-direction scan at 1 degree,
     * each bracketing interval bisected), solves φPn(c) = Pu
     * there by bisection, and passes when the contour magnitude at the demand direction
     * covers |Mu|. No polygon interpolation is used, so no convexity assumption is made;
     * when several orientations match the demand direction the LOWEST capacity governs
     * (conservative), and a demand exactly on the boundary counts as pass only if
     * |Mu| <= capacity exactly (ties fail closed on floating-point error).
     *
     * Convergence: c-bisection over [1e-3, 1e12] mm with 60 iterations (|Δc| < 1e-6 mm);
     * direction scan 1 degree + 60 bisection iterations (direction error < 1e-15 rad).
     * Verified against a closed-form benchmark in ACIColumnInteractionTest.
     *
     * @param bars bars in CENTROID coordinates: (x mm, y mm, area mm²)
     */
    fun checkBiaxial(
        fcu: Double, fy: Double, width: Double, depth: Double,
        bars: List<Triple<Double, Double, Double>>,
        Pu: Double, Mux: Double, Muy: Double,
        steps: Int = 360
    ): Boolean {
        val capacity = biaxialCapacityAtDemand(fcu, fy, width, depth, bars, Pu, Mux, Muy, steps) ?: return false
        return hypot(Mux, Muy) <= capacity
    }

    /**
     * The one biaxial method this engine has: the capacity magnitude (N.mm) of the section in the demand direction,
     * evaluated by section equilibrium. This is the method the column is sized by ([calculateReinforcement] grows the
     * bar count until this capacity covers the demand) and the method its verdict is reported from
     * ([biaxialUtilization]), so the two cannot disagree.
     *
     * Basis, stated rather than cited: equilibrium at the section; 0.85 f'c over the compression zone bounded by the
     * section edges and a line parallel to the neutral axis at a = beta1 c; c measured perpendicular to that axis.
     * The neutral-axis orientation is solved so the capacity moment direction matches the demand direction (a
     * [steps]-direction scan at 1 degree, each bracketing interval bisected), and where several orientations match the
     * LOWEST capacity governs. The ACI 318 body carries no biaxial method - it requires interaction between load
     * effects to be considered and leaves the method to the commentary - so this is a stated method, not a clause, and
     * no clause number is claimed for it here.
     *
     * @param bars bars in CENTROID coordinates: (x mm, y mm, area mm²)
     * @param Pu factored axial load, N (compression positive)
     * @return the capacity magnitude in the demand direction, or null when no orientation can carry Pu
     */
    fun biaxialCapacityAtDemand(
        fcu: Double, fy: Double, width: Double, depth: Double,
        bars: List<Triple<Double, Double, Double>>,
        Pu: Double, Mux: Double, Muy: Double,
        steps: Int = 360
    ): Double? {
        require(Mux > 0.0 || Muy > 0.0) { "checkBiaxial needs a nonzero moment demand" }
        val alpha = atan2(Muy, Mux)
        fun solveC(theta: Double): Double? {
            var lo = 1e-3
            var hi = 1e12
            if (contourPointAt(fcu, fy, width, depth, bars, theta, hi).first < Pu) return null
            repeat(60) {
                val mid = (lo + hi) / 2.0
                if (contourPointAt(fcu, fy, width, depth, bars, theta, mid).first < Pu) lo = mid else hi = mid
            }
            return (lo + hi) / 2.0
        }
        fun delta(theta: Double): Double? {
            val c = solveC(theta) ?: return null
            val p = contourPointAt(fcu, fy, width, depth, bars, theta, c)
            var d = atan2(p.third, p.second) - alpha
            while (d > PI) d -= 2 * PI
            while (d <= -PI) d += 2 * PI
            return d
        }
        var minCap = Double.POSITIVE_INFINITY
        var prevTheta = 0.0
        var prev = delta(0.0) ?: return null
        for (k in 1..steps) {
            val theta = 2 * PI * k / steps
            val cur = delta(theta) ?: return null
            if (prev * cur < 0.0) {
                var lo = prevTheta
                var hi = theta
                repeat(60) {
                    val mid = (lo + hi) / 2.0
                    val d = delta(mid) ?: return null
                    if (prev * d < 0.0) hi = mid else lo = mid
                }
                val th = (lo + hi) / 2.0
                val c = solveC(th) ?: return null
                val p = contourPointAt(fcu, fy, width, depth, bars, th, c)
                minCap = min(minCap, hypot(p.second, p.third))
            }
            prev = cur
            prevTheta = theta
        }
        return if (minCap == Double.POSITIVE_INFINITY) null else minCap
    }

    /**
     * Demand over capacity in the demand direction for a section that has already been sized: |Mu| divided by
     * [biaxialCapacityAtDemand], on the bar layout [calculateReinforcement] accepted for the same section. This is the
     * number the advanced column reports, and it comes from the same section evaluation the steel was chosen with, so
     * the reported verdict and the sizing cannot disagree in either direction.
     *
     * @param Pu factored axial load, kN (compression positive) - the unit the column pages hold it in
     * @param Mux,Muy factored moment demands, kN.m
     * @return the ratio, or null when no orientation carries Pu, or POSITIVE_INFINITY when the demand is zero-moment
     *         in both axes (no biaxial verdict to report)
     */
    fun biaxialUtilization(
        fcu: Double, fy: Double, width: Double, depth: Double,
        astProvided: Double, numberOfBars: Int, barDiameter: Double,
        Pu: Double, Mux: Double, Muy: Double,
        steps: Int = 360
    ): Double? {
        if (Mux <= 0.0 && Muy <= 0.0) return null
        if (numberOfBars <= 0 || barDiameter <= 0.0) return null
        val tiesD = if (barDiameter <= 32.0) 10.0 else 12.0
        val dPrime = coverMm + tiesD + barDiameter / 2.0
        val barArea = astProvided / numberOfBars
        val bars = layoutPerimeterBars(numberOfBars, width, depth, dPrime)
            .map { Triple(it.first - width / 2.0, it.second - depth / 2.0, barArea) }
        // One conversion, at the one boundary where page units meet the contour's units: the pages hold Pu in kN and
        // the moments in kN.m, and everything inside the contour works in N and N.mm.
        val muxNmm = Mux * 1.0e6
        val muyNmm = Muy * 1.0e6
        val capacity = biaxialCapacityAtDemand(fcu, fy, width, depth, bars, Pu * 1000.0, muxNmm, muyNmm, steps)
            ?: return null
        return hypot(muxNmm, muyNmm) / capacity
    }

    override fun calculateReinforcement(
        fcu: Double,
        fy: Double,
        width: Double,
        depth: Double,
        axialLoad: Double,
        momentX: Double,
        momentY: Double,
        loadCombination: LoadCombination
    ): ReinforcementResult = calculateReinforcement(
        fcu, fy, width, depth, axialLoad, momentX, momentY, loadCombination, specialMomentFrame = false
    )

    /**
     * The same design at the ceiling the member's frame gives it: 0.06 Ag for a special moment frame column (ACI 318M-14
     * 18.7.4.1) instead of 10.6.1.1's 0.08. The caller that knows the frame is the one that passes it; every caller that
     * does not keeps the flat 0.08 it always had.
     */
    fun calculateReinforcement(
        fcu: Double,
        fy: Double,
        width: Double,
        depth: Double,
        axialLoad: Double,
        momentX: Double,
        momentY: Double,
        loadCombination: LoadCombination,
        specialMomentFrame: Boolean
    ): ReinforcementResult {
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("width", width)
        InputGuard.positive("depth", depth)
        val Ag = ColumnSectionArea.grossAreaMm2(width, depth, circular = false)
        val Pu = axialLoad * 1000.0  // N - الحمل المحوري التصميمي (مضروب في معامل التحميل بالفعل)
        
        val warnings = mutableListOf<String>()
        // The English twin of every sentence added below. `warnings` is the Arabic card's list, so an English sentence
        // in it prints first on an Arabic card and reads as the wrong language; the English card reads this one.
        val warningsEn = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()

        // ACI 318: Simplified reinforcement calculation
        // fc' = 0.8 × fcu (cube to cylinder)
        val fc_prime = 0.8 * fcu
        val phi = 0.65
        val alpha = 0.80
        var requiredSteelArea = (Pu / (phi * alpha) - 0.85 * fc_prime * Ag) / (fy - 0.85 * fc_prime)
        
        
        // Reinforcement limits per ACI
        val minSteel = getMinReinforcementRatio() * Ag
        val maxSteel = maxSteelRatioFor(specialMomentFrame) * Ag
        
        var astRequired = requiredSteelArea.coerceIn(minSteel, maxSteel)
        
        if (requiredSteelArea < minSteel) {
            warnings.add(if (sbc) "Minimum reinforcement (1%) applied per SBC 304 10.6.1.1" else "Minimum reinforcement (1%) applied per ACI 318-10.6.1")
        }
        
        // Selection of bar diameters مع بدائل اقتصادية وآمنة
        val availableBars = listOf(14.0, 16.0, 19.0, 22.0, 25.0, 29.0, 32.0) // No.4 to No.10
        var selectedBarDia = availableBars.firstOrNull { 
            val area = PI * it * it / 4
            ceil(astRequired / area) <= 12
        } ?: 19.0
        
        // حساب البدائل
        val alternatives = mutableListOf<String>()
        for (dia in availableBars) {
            val area = PI * dia * dia / 4
            val numBars = ceil(astRequired / area).toInt().coerceIn(4, 16)
            val asProv = numBars * area
            // ACI has no per-position steel table: the position is on the call because the interface requires it.
            val cap = calculateAxialCapacity(fcu, fy, width, depth, asProv, loadCombination, com.civileg.app.domain.calculations.ColumnPosition.INTERIOR, specialMomentFrame)
            val util = if (cap > 0) axialLoad / cap else 2.0
            if (util in 0.5..1.0 && dia != selectedBarDia) {
                alternatives.add("${numBars}Ø${dia.toInt()} (${(util*100).toInt()}%)")
            }
        }
        if (alternatives.size >= 2) {
            codeNotes.add("Economical: ${alternatives.first()}")
            codeNotes.add("Safest: ${alternatives.last()}")
        }
        
        // F-08: strain-compatibility interaction per ACI 318 §22.2 + Table 21.2.2
        // replaces the removed invented 1+2e/h moment-amplification heuristic.
        // Axial cap per Table 22.4.2.1 (0.80φPo for tied); φ from the actual strain state.
        // Biaxial demands checked on the full φM contour (§22.2.1.1/§22.2.4.1/§22.2.4.2),
        // bar clear spacing per §25.2.3 (max(40, 1.5db); the (4/3)dagg term needs the
        // aggregate size, which the inputs do not carry). If the selected diameter cannot
        // satisfy both, escalate to larger diameters before declaring the section inadequate.
        val Mux = abs(momentX) * 1e6  // N.mm, bending in the depth direction
        val Muy = abs(momentY) * 1e6  // N.mm, bending in the width direction
        val diameters = availableBars.dropWhile { it < selectedBarDia }
        var barDiameter = selectedBarDia
        var numberOfBars = 4
        var interactionOk = false
        var dPrime = 0.0
        var barArea = 0.0
        // The largest set that respects the cap and the clear-spacing rule but did not carry the demand. When nothing
        // passes, this is what the result reports - a set the page could actually build, with the refusal beside it -
        // and never the last trial the search rejected. A rejected trial on the card is a design the engineer can
        // neither build nor justify, printed in the same row as the ones that were accepted.
        var bestLegalDia = 0.0
        var bestLegalBars = 0
        outer@ for (dia in diameters) {
            barArea = PI * dia * dia / 4
            val tiesD = if (dia <= 32.0) 10.0 else 12.0
            dPrime = coverMm + tiesD + dia / 2.0
            var n = ceil(astRequired / barArea).toInt().coerceIn(4, 24)
            if (n % 2 == 1) n += 1
            while (n <= 24) {
                val astTrial = n * barArea
                // The steel ceiling is a limit on the design, not a number to report past. A count whose steel is over
                // it is not a candidate at this diameter or any larger one, because a larger count only moves further
                // over it; the next diameter is tried instead, since it needs fewer bars for the same area.
                if (astTrial > maxSteel + 1e-9) break
                val po = 0.85 * fc_prime * (Ag - astTrial) + fy * astTrial
                if (Pu > 0.80 * PHI_TIED * po) { n += 2; continue }
                val layout = layoutPerimeterBars(n, width, depth, dPrime)
                val extra = n - 4
                val perFace = extra / 4
                val rem = (extra % 4) / 2
                val spacingX = (width - 2 * dPrime) / (perFace + rem + 1)
                val spacingY = (depth - 2 * dPrime) / (perFace + 1)
                val spacingOk = min(spacingX, spacingY) - dia >= max(40.0, 1.5 * dia)
                // Clear spacing is decided BEFORE the contour, not after. The accepted layout is identical either way -
                // the condition is the same conjunction - but a count whose bars do not clear the minimum spacing is not
                // a candidate whatever its contour says, and the contour is by far the most expensive thing here: a
                // 360-direction scan with a 60-step bisection inside it, about 2e4 section evaluations per call. Screening
                // first stops a section that cannot be satisfied from paying for every count it will reject.
                if (!spacingOk) { n += 2; continue }
                // Ascending diameters and ascending counts inside each, so the last assignment is the largest set
                // inside both limits. It is only a fallback: an accepted set overwrites it below and stops the search.
                bestLegalDia = dia
                bestLegalBars = n
                val barsCentered = layout.map { Triple(it.first - width / 2.0, it.second - depth / 2.0, barArea) }
                val contourOk = (Mux <= 0.0 && Muy <= 0.0) ||
                    checkBiaxial(fcu, fy, width, depth, barsCentered, Pu, Mux, Muy)
                if (contourOk) {
                    barDiameter = dia
                    numberOfBars = n
                    interactionOk = true
                    break@outer
                }
                n += 2
            }
            // The count is NOT carried out of the loop here. It used to be, and that is how a count of 26 bars - the
            // last increment of a while whose limit is 24 - reached the result and the card.
        }
        if (!interactionOk) {
            val capPercent = 100 * getMaxReinforcementRatio()
            val capText = String.format(java.util.Locale.ROOT, "%.1f", capPercent)
            val demandEn = if (abs(momentY) > 0.0)
                String.format(java.util.Locale.ROOT, "Pu = %.0f kN with Mx = %.1f and My = %.1f kN.m", axialLoad, momentX, momentY)
            else String.format(java.util.Locale.ROOT, "Pu = %.0f kN with M = %.1f kN.m", axialLoad, momentX)
            val demandAr = if (abs(momentY) > 0.0)
                String.format(java.util.Locale.ROOT, "قوة محورية %.0f ك.نيوتن مع عزم %.1f ك.نيوتن.م في X و%.1f في Y", axialLoad, momentX, momentY)
            else String.format(java.util.Locale.ROOT, "قوة محورية %.0f ك.نيوتن مع عزم %.1f ك.نيوتن.م", axialLoad, momentX)
            warnings.add(
                "المقطع غير كافٍ للقوة المحورية مع العزم (توافق الانفعال والتباعد الصافي بين الأسياخ) - يجب تكبير أبعاد المقطع"
            )
            warningsEn.add(
                "Section inadequate for the axial-moment combination (strain-compatibility interaction and bar clear " +
                    "spacing) - increase section dimensions"
            )
            if (bestLegalBars > 0) {
                // The largest set that clears both limits. It is a real arrangement the section can hold, and it is
                // still not enough, which is what the two sentences say.
                barDiameter = bestLegalDia
                barArea = PI * barDiameter * barDiameter / 4
                numberOfBars = bestLegalBars
                warnings.add(
                    ("لا يوجد ترتيب أسياخ داخل حد التسليح %s%% (%.0f مم2 من مقطع %.0f مم2) يحمل %s؛ وأكبر ترتيب داخل " +
                        "هذا الحد هو %d أسياخ قطر %.0f مم (%.0f مم2)، وهو أكبر ما يحمله المقطع وليس تصميماً كافياً. " +
                        "يجب تكبير المقطع.")
                        .let { String.format(java.util.Locale.ROOT, it, capText, maxSteel, Ag, demandAr, numberOfBars, barDiameter, numberOfBars * barArea) }
                )
                warningsEn.add(
                    ("No bar arrangement inside the %s per cent steel ceiling (%.0f mm2 of a %.0f mm2 section) carries " +
                        "%s. The largest set inside that ceiling is %d x %.0f mm bars (%.0f mm2): it is the most the " +
                        "section holds and it is not a sufficient design. Increase the section.")
                        .let { String.format(java.util.Locale.ROOT, it, capText, maxSteel, Ag, demandEn, numberOfBars, barDiameter, numberOfBars * barArea) }
                )
            } else {
                // Nothing cleared both limits. Four bars of the smallest diameter are a placeholder so the card has a
                // row to print, and the sentences say so rather than presenting them as a choice.
                barDiameter = availableBars.first()
                barArea = PI * barDiameter * barDiameter / 4
                numberOfBars = 4
                warnings.add(
                    ("لا يوجد أي ترتيب أسياخ على هذا المقطع يحقق حد التسليح %s%% وشرط التباعد الصافي معاً، ولا يحمل %s. " +
                        "الأسياخ الأربعة المعروضة (قطر %.0f مم) هي أصغر ترتيب ممكن وليست تصميماً: المقطع لا يمكن تسليحه " +
                        "كما هو مدخل ويجب تكبيره.")
                        .let { String.format(java.util.Locale.ROOT, it, capText, demandAr, barDiameter) }
                )
                warningsEn.add(
                    ("No arrangement of bars on this section clears both the %s per cent steel ceiling and the " +
                        "clear-spacing rule, and none carries %s. Four bars of the smallest diameter (%.0f mm) are " +
                        "shown only so the card has a row to print; they are not a design, and the section cannot be " +
                        "reinforced as entered.")
                        .let { String.format(java.util.Locale.ROOT, it, capText, demandEn, barDiameter) }
                )
            }
        } else if (Mux > 0.0 || Muy > 0.0) {
            // The bars are chosen by a strain-compatibility contour, and that is what this note says. It does not claim
            // a clause: the previous note cited Table 21.2.2, which is the strength-reduction-factor table, and
            // 22.4.2.1, which is the maximum axial compressive strength. Neither is a biaxial method, and neither
            // code body contains one.
            codeNotes.add(
                if (sbc)
                    "Axial-moment interaction checked by strain compatibility. The biaxial contour used to choose these bars is not a method in SBC 304-CR: 10.5.1.1 requires interaction between load effects to be considered and 10.5.2.1 sends Pn and Mn to 22.4, which has no provision for two axes. No biaxial verdict is reported from this section." +
                        " / تم فحص التفاعل بين القوة المحورية والعزم بالتوافق مع الانفعال. الكنتور ثنائي الاتجاه المستخدم لاختيار هذا التسليح ليس طريقة في الكود السعودي 304: البند 10.5.1.1 يشترط اعتبار التفاعل بين تأثيرات الأحمال، والبند 10.5.2.1 يحيل Pn و Mn إلى 22.4 الذي لا يتضمن حكماً لمحورين. لا يُصدر هذا القسم حكماً للعزم ثنائي الاتجاه."
                else
                    "Axial-moment interaction checked by strain compatibility. The biaxial contour used to choose these bars is not a method in the ACI 318 body: it requires interaction between load effects to be considered and leaves the method to the commentary, which this app does not hold. No biaxial verdict is reported from this section." +
                        " / تم فحص التفاعل بين القوة المحورية والعزم بالتوافق مع الانفعال. الكنتور ثنائي الاتجاه المستخدم لاختيار هذا التسليح ليس طريقة في متن ACI 318: المتن يشترط اعتبار التفاعل بين تأثيرات الأحمال ويترك الطريقة للشرح الذي لا يتوفر لدينا. لا يُصدر هذا القسم حكماً للعزم ثنائي الاتجاه."
            )
        }
        val astProvided = numberOfBars * barArea
        codeNotes.add((if (sbc) "Bar clear spacing checked vs max(40 mm, 1.5db) per SBC 304 25.2.3" else "Bar clear spacing checked vs max(40mm, 1.5db) per ACI 318 25.2.3") + "; the (4/3)dagg term is not applied because the app has no aggregate-size input")

        // Ties per ACI 318 §25.7.2.2 (Ø10 for longitudinal bars ≤ Ø32)
        val tiesDiameter = if (barDiameter <= 32.0) 10.0 else 12.0
        val tiesSpacing = minOf(
            16 * barDiameter,           // 16 x longitudinal bar diameter
            48 * tiesDiameter,          // 48 x tie bar diameter
            width, depth,               // smallest dimension of member
            300.0                        // the app's own cap, stricter than the clause; not a code value
        ).coerceIn(getMinSpacing(), getMaxSpacing())
        // The 300 mm cap above is the app's, and it is the only term here that is not the clause's. It is kept because
        // it is stricter than the clause and can only shorten the spacing, and it is now printed as the app's, because
        // a limit applied without its basis reads as a code value. The maximum-spacing table that gives 600 mm belongs
        // to the beam stirrup provisions in chapter 9, whose heading is beams and whose rows are headed nonprestressed
        // beam; no column clause refers to it. A column's ties are governed by the ties clause alone, which caps the
        // spacing at the least of three section and bar terms and sets no 300 or 600 mm limit.
        codeNotes.add(
            (if (sbc) "SBC 304" else "ACI 318") + " 25.7.2.1: tie spacing ${tiesSpacing.toInt()} mm is the least of 16 db of the " +
                "longitudinal bar (${(16 * barDiameter).toInt()}), 48 db of the tie bar (${(48 * tiesDiameter).toInt()}) and the " +
                "smallest section dimension (${minOf(width, depth).toInt()}), with the app's own 300 mm cap, which is stricter " +
                "than the clause. The 300 is not a code value: the table that allows 600 mm is the beam stirrup table, and a " +
                "column's ties are governed by the ties clause alone."
        )
        
        // Safety check
        val capacity = calculateAxialCapacity(fcu, fy, width, depth, astProvided, loadCombination, com.civileg.app.domain.calculations.ColumnPosition.INTERIOR, specialMomentFrame)
        val utilizationRatio = axialLoad / capacity
        
        if (sbc) {
            codeNotes.add(CodeReference.SBC.COLUMN_AXIAL)
            codeNotes.add(CodeReference.SBC.COLUMN_REINFORCEMENT_MIN)
            codeNotes.add(CodeReference.SBC.COLUMN_REINFORCEMENT_MAX)
            codeNotes.add(CodeReference.SBC.COLUMN_COVER)
        } else {
            codeNotes.add(CodeReference.ACI.COLUMN_AXIAL)
            codeNotes.add(CodeReference.ACI.COLUMN_REINFORCEMENT_MIN)
            codeNotes.add(CodeReference.ACI.COLUMN_REINFORCEMENT_MAX)
            codeNotes.add(CodeReference.ACI.COLUMN_COVER)
        }
        codeNotes.add("phi = 0.65 for tied columns")
        codeNotes.add(if (sbc) "Cover to ties ${getMinCover().toInt()} mm assumed for the bar position (weather-exposed, Dia 18 to 50 bars)" else "Min cover: ${getMinCover()}mm for cast-in-place")
        
        return ReinforcementResult(
            astRequired = astRequired,
            astProvided = astProvided,
            barDiameter = barDiameter,
            numberOfBars = numberOfBars,
            tiesDiameter = tiesDiameter,
            tiesSpacing = tiesSpacing,
            isSafe = utilizationRatio <= 1.0 && interactionOk,
            utilizationRatio = utilizationRatio,
            warnings = warnings,
            warningsEn = warningsEn,
            codeNotes = codeNotes
        )
    }

    override fun getMinReinforcementRatio(): Double = 0.01   // 1% ACI 10.6.1
    override fun getMaxReinforcementRatio(): Double = 0.08   // 8% ACI 10.6.1
    override fun getMinSpacing(): Double = 40.0
    override fun getMaxSpacing(): Double = 300.0
    override fun getMinCover(): Double = coverMm

    // ── Shear Design per ACI 318 §22.5 ─────────────────────────────────────

    /**
     * Column shear reinforcement design — ACI 318 §22.5
     * @param Vu     factored shear force (kN)
     * @param width  column width b (mm)
     * @param depth  column depth h (mm)
     * @param fcu    concrete cube strength (MPa);  f'c = 0.8 × fcu
     * @param fy     steel yield strength (MPa)
     * @param cover  concrete cover (mm), default 40
     *
     * Ties are designed with fyt = min(fy, 420) MPa, and the entered fy stays visible in the notes when the cap binds.
     */
    fun calculateShearDesign(
        Vu: Double,
        width: Double,
        depth: Double,
        fcu: Double,
        fy: Double,
        cover: Double = 40.0,
        longitudinalBarDia: Double = 20.0,
        /**
         * The axial force on the section, kN, compression positive. Null means the caller did not supply one, and the
         * no-axial equation (22.5.5.1) stands; it is never read as zero compression. ACI 318 22.5.6.1 applies in
         * compression and 22.5.7.1 in tension, where Nu is negative and Vc is not taken below zero.
         */
        axialKn: Double? = null,
        /**
         * The tie diameter, mm. d is the distance from the extreme compression fibre to the centroid of the
         * longitudinal tension steel (ACI 318, notation), so it is h less the cover, the tie and half the bar.
         * Null means the caller did not supply one: d then keeps half the bar and says in the note that the tie
         * diameter is missing, which overstates d by that diameter - the note names it rather than assuming a value.
         */
        tieDiaMm: Double? = null
    ): ColumnShearDesignResult {
        InputGuard.positive("width", width)
        InputGuard.positive("depth", depth)
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("cover", cover)
        val b = width
        val d = depth - cover - (tieDiaMm ?: 0.0) - longitudinalBarDia / 2.0
        val fc = 0.8 * fcu  // cylinder strength
        val phi = 0.75
        val codeNotes = mutableListOf<String>()

        // ACI 318 22.5.6.1 and 22.5.7.1: the axial force enters Vc as a factor on the no-axial value,
        // 1 + Nu/(14 Ag) in compression and 1 + Nu/(3.5 Ag) in tension with Nu negative there, Vc not below zero.
        // Nu is kN and Ag mm2, so the ratio is Nu*1000/Ag; with no axial supplied 22.5.5.1 stands.
        val grossArea = ColumnSectionArea.grossAreaMm2(width, depth, circular = false)
        val axialFactor = when {
            axialKn == null -> 1.0
            axialKn < 0.0 -> maxOf(0.0, 1.0 + axialKn * 1000.0 / (3.5 * grossArea))
            else -> 1.0 + axialKn * 1000.0 / (14.0 * grossArea)
        }
        // Vc = 0.17 x (1 + Nu/(14 Ag) or Nu/(3.5 Ag)) x √(f'c) x b x d
        val Vc = 0.17 * axialFactor * sqrt(fc) * b * d / 1000.0  // kN
        val phiVc = phi * Vc

        if (tieDiaMm == null) {
            codeNotes.add(
                "tie diameter not supplied: d = h - cover - bar/2 = ${String.format("%.1f", d)} mm, which is larger " +
                    "than the clause's d by the tie diameter; supply the tie to get the centroid of the bar"
            )
        } else {
            codeNotes.add("d = h - cover - tie - bar/2 = ${String.format("%.1f", d)} mm (ACI 318M, definition of effective depth)")
        }
        val needsStirrups = Vu > phiVc

        // The yield strength used for shear reinforcement is capped at 420 MPa. ACI 318 22.5.3.3 sends the values
        // of fy and fyt used to calculate Vs to the limits of 20.2.2.4, where Table 20.2.2.4a permits 420 MPa for
        // stirrups, ties and hoops in deformed bars; SBC 304-CR-18 carries the same two clauses. No ECP 203 clause is
        // cited for this cap: the ECP shear clause does not limit stirrup yield, so there is nothing there to cite,
        // and a citation was removed rather than replaced. The ACI side is recorded as the basis and not as a verified
        // citation - no ACI 318 print is held here, so nobody can open that clause and check it. The cap can only
        // reduce the capacity credited, never increase it.
        val fyt = minOf(fy, 420.0)
        if (fy > 420.0) {
            codeNotes.add("Ties designed with fyt = 420 MPa: the entered fy = ${fy.toInt()} MPa is above the 420 MPa limit for shear reinforcement")
        }

        // Asv/s = (Vu - φVc) / (φ × fyt × d), with fyt capped at 420 MPa
        val requiredAsvPerS = if (needsStirrups) {
            (Vu - phiVc) * 1000.0 / (phi * fyt * d)  // mm²/mm
        } else 0.0

        // Max spacing per ACI 318 §25.7.2.2: min(b/4, 6×db, 150mm)
        val maxSpacing = minOf(min(width, depth) / 4.0, 6.0 * longitudinalBarDia, 150.0)

        // Min Asv per ACI 22.5.10.1: Av,min = 0.062√f'c × b×s / fyt  (but not less than 0.35×b×s/fyt),
        // with fyt capped at 420 MPa:  minAvPerS = max(0.062√f'c × b / fyt,  0.35 × b / fyt)
        val minAsvPerS = max(0.062 * sqrt(fc) * b / fyt, 0.35 * b / fyt)

        val designAsvPerS = max(requiredAsvPerS, if (needsStirrups) minAsvPerS else 0.0)

        // Select stirrup diameter and spacing
        val availableTies = listOf(9.5, 12.7, 15.9, 19.1)  // #3, #4, #5, #6
        var selectedDia = 9.5
        var selectedSpacing = maxSpacing

        if (designAsvPerS > 0) {
            for (dia in availableTies) {
                val asv = 2.0 * PI * dia * dia / 4.0
                val spacing = asv / designAsvPerS
                if (spacing <= maxSpacing && spacing >= getMinSpacing()) {
                    selectedDia = dia
                    selectedSpacing = min(spacing, maxSpacing)
                    break
                }
                if (spacing < getMinSpacing()) {
                    selectedDia = dia
                    selectedSpacing = getMinSpacing()
                }
            }
        }

        val providedAsvPerS = if (designAsvPerS > 0) {
            2.0 * PI * selectedDia * selectedDia / 4.0 / selectedSpacing
        } else 0.0

        val totalCapacity = phiVc + if (needsStirrups) phi * fyt * providedAsvPerS * d / 1000.0 else 0.0
        val utilizationRatio = if (totalCapacity > 0) Vu / totalCapacity else 2.0

        codeNotes.add("ACI 318 §22.5: Column Shear Design")
        codeNotes.add("f'c = 0.8×fcu = ${String.format("%.0f", fc)} MPa")
        codeNotes.add("ACI 318: Vc = 0.17√f'c·b·d = ${String.format("%.1f", Vc)} kN")
        codeNotes.add(CodeReference.ACI.COLUMN_TIES)
        codeNotes.add("φVc = ${String.format("%.1f", phiVc)} kN  (φ=$phi)")
        if (needsStirrups) {
            codeNotes.add("Vu (${String.format("%.1f", Vu)} kN) > φVc → Stirrups required")
            codeNotes.add("Asv/s = ${String.format("%.3f", designAsvPerS)} mm²/mm")
            codeNotes.add(String.format("%.0fmm ties @ %.0fmm c/c", selectedDia, selectedSpacing))
        } else {
            codeNotes.add("Vu (${String.format("%.1f", Vu)} kN) ≤ φVc → Concrete alone sufficient")
        }

        return ColumnShearDesignResult(
            Vu = Vu,
            Vc = Vc,
            phiVc = phiVc,
            asvPerS = requiredAsvPerS,
            minAsvPerS = minAsvPerS,
            designAsvPerS = designAsvPerS,
            stirrupDiameter = selectedDia,
            stirrupSpacing = selectedSpacing,
            providedAsvPerS = providedAsvPerS,
            maxSpacing = maxSpacing,
            needsStirrups = needsStirrups,
            isSafe = Vu <= totalCapacity,
            utilizationRatio = utilizationRatio,
            codeNotes = codeNotes
        )
    }
}
