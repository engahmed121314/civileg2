package com.civileg.app.domain.calculations.deepbeam

import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Deep beam design codes.
 *
 * ACI 318M-14 and SBC 304-CR-18 share the same provisions: SBC 304-CR-18 adopts
 * the ACI 318-14 text (verified against the printed SBC 304-CR-18 chapters 9 and
 * 23, which match ACI 318M-14 clause-for-clause). ECP 203-2025 designs deep beams
 * by the empirical method of clause 4-2-2-7-1 (printed pp. 4-40..4-42).
 */
enum class DeepBeamCode(
    val displayName: String,
    val version: String,
    val usesAciBaseProvisions: Boolean
) {
    ECP("Egyptian Code", "ECP 203-2025", false),
    ACI("American Code", "ACI 318M-14", true),
    SBC("Saudi Code (ACI base)", "SBC 304-CR-18", true)
}

/**
 * Deep beam design inputs.
 *
 * Units:
 * - span: clear span ln (m)
 * - width / depth / clearCover / bearingPlateWidth: mm
 * - fcu (concrete CUBE strength) / fy: MPa; for the ACI-base codes fc' = 0.8*fcu
 *   per the app-wide convention
 * - deadLoad / liveLoad: kN/m; pointLoad: kN (midspan)
 * - providedStirrupArea: total area of the vertical web (stirrup) legs crossing
 *   one section (mm²) at stirrupSpacing
 */
data class DeepBeamInput(
    val code: DeepBeamCode = DeepBeamCode.ECP,
    val span: Double,
    val width: Double,
    val depth: Double,
    val fcu: Double,
    val fy: Double,
    val deadLoad: Double = 0.0,
    val liveLoad: Double = 0.0,
    val pointLoad: Double = 0.0,
    val clearCover: Double = 40.0,
    val bearingPlateWidth: Double = 300.0,
    val providedTieArea: Double = 0.0,
    val providedStirrupArea: Double = 0.0,
    val stirrupSpacing: Double = 200.0,
    val isContinuous: Boolean = false
)

data class DeepBeamCheck(
    val name: String,
    val calculated: Double,
    val limit: Double,
    val unit: String,
    val passed: Boolean
)

data class DeepBeamResult(
    val isDeepBeam: Boolean,
    /** Ratio used for classification: ln/h for ACI/SBC (9.9.1.1), ln/d for ECP (4-2-2-7-1). */
    val spanToDepthRatio: Double,
    val spanToDepthLimit: Double,
    /** Label of the classification basis ("ln/h (9.9.1.1)" or "ln/d (4-2-2-7-1)"). */
    val classificationBasis: String,
    val selfWeight: Double,
    val factoredLoad: Double,
    val factoredMoment: Double,
    val factoredShear: Double,
    /** STM geometry (ACI/SBC only; NaN for ECP). */
    val strutAngleDeg: Double,
    val strutWidth: Double,
    val strutForce: Double,
    val strutCapacity: Double,
    val tieForce: Double,
    val tieAreaRequired: Double,
    val tieAreaProvided: Double,
    /** Minimum tie area (ACI/SBC per 9.9.3.2→9.6.1.2; NaN for ECP: no printed basis on hand). */
    val minimumReinforcement: Double,
    /** Provided shear resistance used by the shear check (kN). */
    val shearCapacity: Double,
    /** Maximum factored shear the section may carry (kN): 9.9.2.1 for ACI/SBC, Eq. 4-27 for ECP. */
    val maxShearCapacity: Double,
    /** Node bearing (ACI/SBC only; NaN for ECP). */
    val bearingStress: Double,
    val bearingCapacity: Double,
    val isSafe: Boolean,
    val checks: List<DeepBeamCheck>,
    val warnings: List<String>,
    val notes: List<String>
)

/**
 * Deep beam design.
 *
 * ACI 318M-14 / SBC 304-CR-18 path: strut-and-tie model per chapter 23
 * (23.2.7 strut-tie angle ≥ 25°, Table 23.4.3(b) βs = 0.75 bottle-shaped strut,
 * Table 23.9.2(b) βn = 0.8 CCT node, φ = 0.75 per 21.2.1(b)), with the chapter 9
 * dimensional/reinforcement limits required by 23.2.8 (9.9.2.1 max shear,
 * 9.9.3.1(a) distributed vertical reinforcement, 9.9.3.2 tie minimum via 9.6.1.2,
 * 9.9.4.3 spacing ≤ min(d/5, 300)).
 *
 * ECP 203-2025 path: empirical method of 4-2-2-7-1 (printed pp. 4-40..4-42):
 * qu = Qu/(b·g) with g = min(d, ln) (Eq. 4-56-a), concrete resistance
 * qcu = δdc·0.16·√(fcu/γc) capped at 0.30·√(fcu/γc) with
 * δdc = 3.5 − 2.5·Mu/(Qu·d) in [1, 2.5] (4-29, Eq. 4-56-c/d); when the section
 * is cracked the web reinforcement must supply qsu = qu − qcu(cracked), with
 * qcu(cracked) = 0.12·√(fcu/γc) capped at 0.23·√(fcu/γc) (4-30, Eq. 4-56-e) and
 * the vertical web steel contributing δv·(Av/sv)·(fy/γs)/b with
 * δv = (1 + ln/d)/10 (Eq. 4-56-h/j). Maximum qu = 0.70·√(fcu/γc) (Eq. 4-27).
 * Minimum side-face web ratios per 4-2-2-7-1-ك (printed p. 4-42):
 * Av/(b·sv) ≥ 0.0025 for high-grade steel (0.0030 for mild ≤ 240 MPa), sv ≤ 200.
 * The ECP 203-2025 copy on hand prints no strut/node-bearing strengths for deep
 * beams, so the STM strut and node-bearing rows are not produced for ECP.
 */
class DeepBeamDesign {

    companion object {
        /**
         * Classification limit: ln/h for the ACI-base codes (9.9.1.1(a): clear
         * span ≤ 4h; the clause has no separate continuous limit) and ln/d for
         * ECP 203-2025 4-2-2-7-1-أ (≤ 1.25 simple, ≤ 2.5 continuous).
         */
        fun spanToDepthLimit(code: DeepBeamCode, isContinuous: Boolean): Double = when (code) {
            DeepBeamCode.ECP -> if (isContinuous) 2.5 else 1.25
            DeepBeamCode.ACI, DeepBeamCode.SBC -> 4.0
        }

        /** Quick deep-beam classification. */
        fun isDeepBeam(
            span: Double,
            depth: Double,
            code: DeepBeamCode = DeepBeamCode.ECP,
            isContinuous: Boolean = false,
            clearCover: Double = 40.0
        ): Boolean {
            if (span <= 0.0 || depth <= 0.0) return false
            val lnMm = span * 1000.0
            return when (code) {
                DeepBeamCode.ECP -> {
                    val d = (depth - clearCover - 10.0).coerceAtLeast(1.0)
                    lnMm / d <= spanToDepthLimit(code, isContinuous)
                }
                DeepBeamCode.ACI, DeepBeamCode.SBC ->
                    lnMm / depth <= spanToDepthLimit(code, isContinuous)
            }
        }
    }

    fun design(input: DeepBeamInput): DeepBeamResult {
        validate(input)

        val ecp = !input.code.usesAciBaseProvisions
        val selfWeight = input.width * input.depth * 25.0 / 1e6 // kN/m
        val deadFactor = if (ecp) 1.4 else 1.2
        val liveFactor = 1.6
        val factoredLoad = deadFactor * (input.deadLoad + selfWeight) + liveFactor * input.liveLoad
        val factoredPoint = liveFactor * input.pointLoad

        val momentCoeff = if (input.isContinuous) 1.0 / 10.0 else 1.0 / 8.0
        val shearCoeff = if (input.isContinuous) 0.55 else 0.50
        val factoredMoment = factoredLoad * input.span * input.span * momentCoeff +
            factoredPoint * input.span / 4.0
        val factoredShear = factoredLoad * input.span * shearCoeff + factoredPoint / 2.0

        val lnMm = input.span * 1000.0
        val d = (input.depth - input.clearCover - 10.0).coerceAtLeast(1.0)
        val fcPrime = 0.80 * input.fcu

        // ── Classification ────────────────────────────────────────────────
        val spanToDepthRatio = if (ecp) lnMm / d else lnMm / input.depth
        val limit = spanToDepthLimit(input.code, input.isContinuous)
        val deep = spanToDepthRatio <= limit
        val classificationBasis = if (ecp) "ln/d (4-2-2-7-1)" else "ln/h (9.9.1.1)"

        val checks = mutableListOf<DeepBeamCheck>()
        val warnings = mutableListOf<String>()
        val notes = mutableListOf<String>()
        checks.add(
            DeepBeamCheck("Deep beam classification ($classificationBasis)", spanToDepthRatio, limit, "-", deep)
        )
        if (!deep) {
            warnings.add(
                "Section is not classified as a deep beam ($classificationBasis = " +
                    "${"%.2f".format(spanToDepthRatio)} > ${"%.2f".format(limit)}); use ordinary beam design"
            )
        }
        notes.add("Design basis: ${input.code.version}")

        if (ecp) {
            return designEcp(
                input, factoredMoment, factoredShear, lnMm, d, spanToDepthRatio, limit, deep,
                classificationBasis, selfWeight, factoredLoad, checks, warnings, notes
            )
        }
        return designAci(
            input, fcPrime, factoredMoment, factoredShear, lnMm, d, spanToDepthRatio, limit, deep,
            classificationBasis, selfWeight, factoredLoad, checks, warnings, notes
        )
    }

    /**
     * ECP 203-2025 empirical method, clause 4-2-2-7-1 (printed pp. 4-40..4-42).
     */
    private fun designEcp(
        input: DeepBeamInput,
        factoredMoment: Double,
        factoredShear: Double,
        lnMm: Double,
        d: Double,
        spanToDepthRatio: Double,
        limit: Double,
        deep: Boolean,
        classificationBasis: String,
        selfWeight: Double,
        factoredLoad: Double,
        checks: MutableList<DeepBeamCheck>,
        warnings: MutableList<String>,
        notes: MutableList<String>
    ): DeepBeamResult {
        val gammaC = 1.5
        val gammaS = 1.15
        val rootFcu = sqrt(input.fcu / gammaC)

        // Eq. 4-56-a: g = min(d, ln); demand stress qu = Qu/(b*g) (MPa)
        val g = min(d, lnMm)
        val qu = factoredShear * 1000.0 / (input.width * g)

        // Eq. 4-27: maximum qu
        val quMax = 0.70 * rootFcu
        val maxShearCapacity = quMax * input.width * g / 1000.0
        checks.add(DeepBeamCheck("Maximum shear (Eq. 4-27)", qu, quMax, "MPa", qu <= quMax))
        if (qu > quMax) warnings.add("Maximum shear stress 0.70*sqrt(fcu/gc) (Eq. 4-27) is exceeded")

        // 4-29 + Eq. 4-56-c/d: uncracked concrete shear resistance
        val dM = d / 1000.0
        val deltaDc = if (factoredShear > 0.0) {
            (3.5 - 2.5 * factoredMoment / (factoredShear * dM)).coerceIn(1.0, 2.5)
        } else 2.5
        val qcuUncracked = min(deltaDc * 0.16 * rootFcu, 0.30 * rootFcu)

        // 4-30 + Eq. 4-56-e: cracked concrete shear resistance
        val qcuCracked = min(0.12 * rootFcu, 0.23 * rootFcu)

        // Eq. 4-56-h/j: vertical web steel contribution (horizontal term omitted:
        // no horizontal web reinforcement input exists; see note below).
        val deltaV = (1.0 + lnMm / d) / 10.0
        val qsuProvided = deltaV * (input.providedStirrupArea / input.stirrupSpacing) *
            (input.fy / gammaS) / input.width

        val uncrackedOk = qu <= qcuUncracked
        val crackedOk = qu <= qcuCracked + qsuProvided
        val shearOk = uncrackedOk || crackedOk
        val shearCapacityKPa = if (uncrackedOk) qcuUncracked else qcuCracked + qsuProvided
        checks.add(
            DeepBeamCheck(
                "Shear strength (4-29/4-56-c,d; cracked 4-30/4-56-e,j)",
                qu, shearCapacityKPa, "MPa", shearOk
            )
        )
        if (!shearOk) warnings.add("Shear demand qu exceeds concrete + web reinforcement resistance")

        // Tie reinforcement: As = Mu/(z*fy/gs); lever arm z = 0.85*d (STM model
        // assumption, disclosed; the empirical method prints no lever-arm formula).
        val z = 0.85 * dM
        val tieForce = factoredMoment / z
        val tieAreaRequired = tieForce * 1000.0 / (input.fy / gammaS)
        checks.add(
            DeepBeamCheck(
                "Tie reinforcement (z = 0.85d)",
                tieAreaRequired, input.providedTieArea, "mm²",
                input.providedTieArea >= tieAreaRequired
            )
        )
        if (input.providedTieArea < tieAreaRequired) warnings.add("Tie reinforcement is insufficient")

        // 4-2-2-7-1-ك (printed p. 4-42): minimum vertical web (side-face) ratio
        // and spacing. High-grade steel (> 240 MPa): 0.0025; mild (<= 240): 0.0030.
        val minRatio = if (input.fy > 240.0) 0.0025 else 0.0030
        val providedRatio = input.providedStirrupArea / (input.width * input.stirrupSpacing)
        val spacingOk = input.stirrupSpacing <= 200.0
        val minWebOk = providedRatio >= minRatio && spacingOk
        checks.add(
            DeepBeamCheck(
                "Minimum vertical web reinforcement (4-2-2-7-1-ك)",
                providedRatio, minRatio, "-", minWebOk
            )
        )
        if (!minWebOk) {
            warnings.add(
                "Minimum vertical web reinforcement ratio ${"%.4f".format(minRatio)} and/or " +
                    "spacing limit 200 mm (4-2-2-7-1-ك) is not satisfied"
            )
        }

        notes.add("ECP 203-2025 empirical method 4-2-2-7-1 (printed pp. 4-40..4-42)")
        notes.add(
            "g = min(d, ln) = ${"%.0f".format(g)} mm; qu = Qu/(b*g) = ${"%.2f".format(qu)} MPa " +
                "at the support face (conservative: the printed critical sections 0.15*ln / 0.5a are not used)"
        )
        notes.add(
            "ddc = ${"%.2f".format(deltaDc)}; qcu(uncracked) = ${"%.2f".format(qcuUncracked)} MPa; " +
                "qcu(cracked) = ${"%.2f".format(qcuCracked)} MPa; dv = ${"%.3f".format(deltaV)}; " +
                "qsu provided = ${"%.2f".format(qsuProvided)} MPa (vertical web steel only)"
        )
        notes.add("gs = 1.15; tie lever arm z = 0.85d (STM assumption; no lever-arm formula printed in 4-2-2-7-1)")
        notes.add(
            "Horizontal web reinforcement (Eq. 4-56-g, dh = (9 - ln/d)/10) is not modeled: " +
                "no horizontal web input exists; provide it per 4-2-2-7-1-ك (ratio >= ${"%.4f".format(minRatio)}, sh <= 200 mm)"
        )
        notes.add("Strut-and-tie and node-bearing strengths are not printed for deep beams in the ECP 203-2025 copy on hand; those rows are omitted.")

        val isSafe = checks.all { it.passed }

        return DeepBeamResult(
            isDeepBeam = deep,
            spanToDepthRatio = spanToDepthRatio,
            spanToDepthLimit = limit,
            classificationBasis = classificationBasis,
            selfWeight = selfWeight,
            factoredLoad = factoredLoad,
            factoredMoment = factoredMoment,
            factoredShear = factoredShear,
            strutAngleDeg = Double.NaN,
            strutWidth = Double.NaN,
            strutForce = Double.NaN,
            strutCapacity = Double.NaN,
            tieForce = tieForce,
            tieAreaRequired = tieAreaRequired,
            tieAreaProvided = input.providedTieArea,
            minimumReinforcement = Double.NaN,
            shearCapacity = shearCapacityKPa * input.width * g / 1000.0,
            maxShearCapacity = maxShearCapacity,
            bearingStress = Double.NaN,
            bearingCapacity = Double.NaN,
            isSafe = isSafe,
            checks = checks,
            warnings = warnings,
            notes = notes
        )
    }

    /**
     * ACI 318M-14 / SBC 304-CR-18 strut-and-tie path (chapters 9.9 and 23).
     */
    private fun designAci(
        input: DeepBeamInput,
        fcPrime: Double,
        factoredMoment: Double,
        factoredShear: Double,
        lnMm: Double,
        d: Double,
        spanToDepthRatio: Double,
        limit: Double,
        deep: Boolean,
        classificationBasis: String,
        selfWeight: Double,
        factoredLoad: Double,
        checks: MutableList<DeepBeamCheck>,
        warnings: MutableList<String>,
        notes: MutableList<String>
    ): DeepBeamResult {
        val phi = 0.75 // 21.2.1(b): struts, ties, nodal zones and bearing areas in STM

        // ── STM geometry ────────────────────────────────────────────────
        // Two inclined struts from the supports to midspan; tie between supports.
        // Vertical tie-to-strut distance z = 0.85*d (model assumption, disclosed).
        val z = 0.85 * d
        val halfSpan = lnMm / 2.0
        val theta = atan(z / halfSpan)
        val sinTheta = sin(theta)
        val cosTheta = cos(theta)
        val tanTheta = tan(theta)
        val thetaDeg = Math.toDegrees(theta)

        val strutForce = if (sinTheta > 0.0) factoredShear / sinTheta else 0.0
        val tieForce = if (tanTheta > 0.0) factoredShear / tanTheta else 0.0

        // ── 23.2.7: strut-tie angle >= 25 degrees ─────────────────────────
        val angleOk = thetaDeg >= 25.0
        checks.add(DeepBeamCheck("Strut-tie angle (23.2.7)", thetaDeg, 25.0, "°", angleOk))
        if (!angleOk) warnings.add("Strut-tie angle ${"%.1f".format(thetaDeg)}° is below the 25° minimum (23.2.7)")

        // ── Strut strength: 23.4.1 + Table 23.4.3(b): fce = 0.85*βs*fc' ────
        // βs = 0.75 bottle-shaped strut with reinforcement satisfying 23.5; the
        // 9.9.3.1(a) distributed-reinforcement check below satisfies that intent.
        val betaS = 0.75
        val tieWidth = (2.0 * (input.clearCover + 10.0)).coerceAtLeast(100.0)
        val strutWidth = tieWidth * cosTheta + input.bearingPlateWidth * sinTheta
        val strutArea = input.width * strutWidth // mm²
        val strutCapacity = phi * 0.85 * betaS * fcPrime * strutArea / 1000.0 // kN
        checks.add(DeepBeamCheck("Strut strength (23.4.1, T.23.4.3(b))", strutForce, strutCapacity, "kN", strutForce <= strutCapacity))
        if (strutForce > strutCapacity) warnings.add("Strut capacity exceeded — increase section or concrete strength")

        // ── Shear resistance: vertical component of the support strut ─────
        val stmShear = phi * 0.85 * betaS * fcPrime * strutArea * sinTheta / 1000.0

        // ── 9.9.2.1 dimensional limit: Vu <= φ*0.83*sqrt(fc')*bw*d ─────────
        val maxShearCapacity = phi * 0.83 * sqrt(fcPrime) * input.width * d / 1000.0
        val shearCapacity = min(stmShear, maxShearCapacity)
        checks.add(DeepBeamCheck("Maximum shear (9.9.2.1)", factoredShear, maxShearCapacity, "kN", factoredShear <= maxShearCapacity))
        checks.add(DeepBeamCheck("Shear resistance (STM strut)", factoredShear, stmShear, "kN", factoredShear <= stmShear))
        if (factoredShear > maxShearCapacity) warnings.add("Maximum shear of 9.9.2.1 is exceeded; enlarge the section")
        if (factoredShear > stmShear) warnings.add("Shear resistance is insufficient")

        // ── Tie: 23.7.3 φ*fy with model tie force; minimum per 9.9.3.2 ────
        val tieAreaRequired = tieForce * 1000.0 / (phi * input.fy)
        checks.add(
            DeepBeamCheck(
                "Tie reinforcement (23.7.3)",
                tieAreaRequired, input.providedTieArea, "mm²",
                input.providedTieArea >= tieAreaRequired
            )
        )
        if (input.providedTieArea < tieAreaRequired) warnings.add("Tie reinforcement is insufficient")

        // 9.9.3.2 -> 9.6.1.2: As,min = max(0.25*sqrt(fc')/fy, 1.4/fy)*bw*d
        val minimumReinforcement = max(0.25 * sqrt(fcPrime) / input.fy, 1.4 / input.fy) * input.width * d
        checks.add(
            DeepBeamCheck(
                "Minimum tie reinforcement (9.9.3.2→9.6.1.2)",
                minimumReinforcement, input.providedTieArea, "mm²",
                input.providedTieArea >= minimumReinforcement
            )
        )
        if (input.providedTieArea < minimumReinforcement) warnings.add("Minimum tie reinforcement (9.6.1.2) is not satisfied")

        // ── 9.9.3.1(a) distributed vertical reinforcement + 9.9.4.3 spacing ──
        val avRequired = 0.0025 * input.width * input.stirrupSpacing
        val avRatioProvided = input.providedStirrupArea / (input.width * input.stirrupSpacing)
        val spacingLimit = min(d / 5.0, 300.0)
        val distributedOk = input.providedStirrupArea >= avRequired && input.stirrupSpacing <= spacingLimit
        checks.add(
            DeepBeamCheck(
                "Distributed vertical reinforcement (9.9.3.1(a))",
                avRatioProvided, 0.0025, "-", distributedOk
            )
        )
        if (!distributedOk) {
            warnings.add(
                "Distributed vertical reinforcement Av >= 0.0025*bw*s (9.9.3.1(a)) and/or " +
                    "spacing <= min(d/5, 300) (9.9.4.3) is not satisfied"
            )
        }

        // ── Node bearing: 23.9.1/23.9.2 Table 23.9.2(b) CCT node βn = 0.8 ──
        val bearingStress = if (input.bearingPlateWidth * input.width > 0.0) {
            factoredShear * 1000.0 / (input.bearingPlateWidth * input.width)
        } else 0.0
        val betaN = 0.8 // CCT node anchoring one tie
        val bearingCapacity = phi * 0.85 * betaN * fcPrime
        checks.add(
            DeepBeamCheck(
                "Node bearing (23.9.2, T.23.9.2(b) CCT)",
                bearingStress, bearingCapacity, "MPa", bearingStress <= bearingCapacity
            )
        )
        if (bearingStress > bearingCapacity) warnings.add("Node bearing stress exceeds φ*0.85*βn*fc' (βn = 0.8, CCT)")

        notes.add("Strut-and-tie per chapter 23 with chapter 9.9 limits (23.2.8)")
        notes.add(
            "Model: two inclined struts, tie-to-strut depth z = 0.85d (disclosed assumption); " +
                "θ = ${"%.1f".format(thetaDeg)}°; strut width = ${"%.1f".format(strutWidth)} mm, " +
                "area = ${"%.0f".format(strutArea)} mm²"
        )
        notes.add(
            "φ = 0.75 (21.2.1(b)); fce = 0.85*βs*fc' with βs = 0.75 bottle-shaped strut " +
                "(Table 23.4.3(b)); fc' = 0.8*fcu = ${"%.1f".format(fcPrime)} MPa"
        )
        notes.add(
            "Distributed horizontal reinforcement (9.9.3.1(b), spacing ≤ min(d/5, 300) per 9.9.4.3) " +
                "is not modeled: no horizontal web input exists"
        )
        notes.add("Concentrated loads within 2h of a support also classify the beam as deep (9.9.1.1(b)); not modeled here")
        if (input.code == DeepBeamCode.SBC) {
            notes.add("SBC 304-CR-18 chapters 9/23 adopt the ACI 318-14 text; provisions above are the shared text.")
        }

        val isSafe = checks.all { it.passed }

        return DeepBeamResult(
            isDeepBeam = deep,
            spanToDepthRatio = spanToDepthRatio,
            spanToDepthLimit = limit,
            classificationBasis = classificationBasis,
            selfWeight = selfWeight,
            factoredLoad = factoredLoad,
            factoredMoment = factoredMoment,
            factoredShear = factoredShear,
            strutAngleDeg = thetaDeg,
            strutWidth = strutWidth,
            strutForce = strutForce,
            strutCapacity = strutCapacity,
            tieForce = tieForce,
            tieAreaRequired = tieAreaRequired,
            tieAreaProvided = input.providedTieArea,
            minimumReinforcement = minimumReinforcement,
            shearCapacity = shearCapacity,
            maxShearCapacity = maxShearCapacity,
            bearingStress = bearingStress,
            bearingCapacity = bearingCapacity,
            isSafe = isSafe,
            checks = checks,
            warnings = warnings,
            notes = notes
        )
    }

    private fun validate(input: DeepBeamInput) {
        require(input.span > 0.0) { "span must be positive / البحر يجب أن يكون موجباً" }
        require(input.width > 0.0) { "width must be positive / العرض يجب أن يكون موجباً" }
        require(input.depth > 0.0) { "depth must be positive / العمق يجب أن يكون موجباً" }
        require(input.fcu > 0.0) { "fcu must be positive / مقاومة الخرسانة يجب أن تكون موجبة" }
        require(input.fy > 0.0) { "fy must be positive / مقاومة الحديد يجب أن تكون موجبة" }
        require(input.clearCover >= 0.0 && input.clearCover < input.depth) {
            "clearCover must be non-negative and less than depth / الغطاء غير صالح"
        }
        require(input.bearingPlateWidth > 0.0) { "bearingPlateWidth must be positive / عرض لوح الاستناد موجب" }
        require(input.deadLoad >= 0.0 && input.liveLoad >= 0.0 && input.pointLoad >= 0.0) {
            "loads must be non-negative / الأحمال يجب أن تكون غير سالبة"
        }
        require(input.providedTieArea >= 0.0 && input.providedStirrupArea >= 0.0) {
            "reinforcement areas must be non-negative / مساحات التسليح غير سالبة"
        }
        require(input.stirrupSpacing > 0.0) { "stirrupSpacing must be positive / تباعد الكانات موجب" }
        listOf(
            input.span, input.width, input.depth, input.fcu, input.fy,
            input.deadLoad, input.liveLoad, input.pointLoad, input.clearCover,
            input.bearingPlateWidth, input.providedTieArea, input.providedStirrupArea,
            input.stirrupSpacing
        ).forEach {
            require(it.isFinite()) { "inputs must be finite / المدخلات يجب أن تكون منتهية" }
        }
    }
}
