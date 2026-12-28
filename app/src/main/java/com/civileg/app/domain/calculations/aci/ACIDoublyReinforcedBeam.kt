package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.beam.BeamBarLayout
import com.civileg.app.domain.calculations.beam.BeamRowFit
import kotlin.math.*

/**
 * Doubly Reinforced Beam Design per ACI 318
 *
 * When a singly reinforced section is insufficient (Mu > φMn_max for tension-controlled),
 * compression steel is added to increase the moment capacity.
 *
 * Key equations:
 * - φMn_max = φ * As_max * fy * (d - a/2)
 * - If Mu > φMn_max -> need compression steel
 * - As' = (Mu - φMn_max) / (fy * (d - d'))
 * - As = As1 (concrete balanced) + As' (compression steel couple)
 *
 * References:
 * - ACI 318 §9.3: Flexural design of beams
 * - ACI 318 §9.5: Minimum flexural reinforcement
 * - ACI 318 §9.6: Maximum reinforcement
 * - ACI 318 §22.4.2: Compression reinforcement
 */
data class DoublyReinforcedBeamResult(
    val mu: Double,                        // Applied ultimate moment (kN.m)
    val muMaxSingle: Double,               // Max moment for singly reinforced (kN.m)
    val needsCompressionSteel: Boolean,
    val k: Double,                         // Design factor K = Mu / (0.85*f'c*b*d^2)
    val kBal: Double,                      // Balanced K
    val r: Double,                         // R = Mu / (0.85*f'c*b*d^2)
    val rBal: Double,                      // Balanced R
    val asRequired: Double,                // Total tension steel area (cm^2)
    val asCompression: Double,             // Compression steel area (cm^2)
    val asTensionFromConcrete: Double,     // Tension steel balanced with concrete (cm^2)
    val asTensionFromCompression: Double,  // Additional tension steel for compression steel (cm^2)
    val asMin: Double,                     // Minimum steel area (cm^2)
    val asMax: Double,                     // Maximum steel area (cm^2)
    val tensionBars: String,               // e.g. "5Ø20"
    val compressionBars: String,           // e.g. "3Ø16"
    val tensionBarCount: Int,
    val tensionBarDia: Int,
    val compressionBarCount: Int,
    val compressionBarDia: Int,
    val d: Double,                         // effective depth (mm)
    val dPrime: Double,                    // depth to compression steel (mm)
    val na: Double,                        // Neutral axis depth (mm)
    val isSafe: Boolean,
    val utilizationRatio: Double,
    val warnings: List<String>
)

class ACIDoublyReinforcedBeam(
    /** The code whose name the app-rule sentences state; SBC reuses this engine and passes its own. */
    private val codeName: String = "ACI 318"
) {

    companion object {
        const val PHI_FLEXURE = 0.9       // ACI 318 §21.2.2.1
        const val PHI_SHEAR = 0.75        // ACI 318 §22.5.5.1
        const val BETA_1_LIMIT = 0.85     // ACI 318 §22.2.2.4.1
        const val E_S = 200000.0          // Modulus of elasticity of steel (MPa)
        const val EPSILON_CU = 0.003      // Maximum concrete strain at failure
    }

    /**
     * Design a doubly reinforced beam section
     *
     * @param mu Ultimate applied moment (kN.m)
     * @param b Beam width (mm)
     * @param h Beam total depth (mm)
     * @param fcPrime Concrete strength f'c (MPa)
     * @param fy Steel yield strength (MPa)
     * @param cover Concrete cover to tension steel (mm)
     * @param tensionBarDia Assumed tension bar diameter (mm)
     * @param compBarDia Assumed compression bar diameter (mm)
     * @return DoublyReinforcedBeamResult
     */
    fun design(
        mu: Double,
        b: Double,
        h: Double,
        fcPrime: Double,
        fy: Double,
        cover: Double = 50.0,
        tensionBarDia: Int = 20,
        compBarDia: Int = 16
    ): DoublyReinforcedBeamResult {
        // Bars are laid out by the section width via BeamBarLayout (SBC 304-CR 2018 25.2.1 and 25.2.2 clear spacing
        // and layer gap; the design reference row limits are ECP only and are not applied here). When the bars need more than one
        // row the steel centroid moves: d and d' change and the whole design is repeated with them until the counts settle.
        val code = BeamBarLayout.Code.SBC_ACI
        var shiftT = 0.0
        var shiftC = 0.0
        var res = designAt(mu, b, h, fcPrime, fy, cover, tensionBarDia, compBarDia, shiftT, shiftC)
        var tl = BeamRowFit.layout(code, b, tensionBarDia, res.tensionBarCount, cover)
        var cl = if (res.compressionBarCount > 0) BeamRowFit.layout(code, b, compBarDia, res.compressionBarCount, cover) else null
        var converged = false
        for (i in 0 until 6) {
            val nt = BeamRowFit.shiftMm(tl)
            val nc = cl?.let { BeamRowFit.shiftMm(it) } ?: 0.0
            if (kotlin.math.abs(nt - shiftT) < 0.01 && kotlin.math.abs(nc - shiftC) < 0.01) { converged = true; break }
            shiftT = nt; shiftC = nc
            res = designAt(mu, b, h, fcPrime, fy, cover, tensionBarDia, compBarDia, shiftT, shiftC)
            tl = BeamRowFit.layout(code, b, tensionBarDia, res.tensionBarCount, cover)
            cl = if (res.compressionBarCount > 0) BeamRowFit.layout(code, b, compBarDia, res.compressionBarCount, cover) else null
        }
        val notes = res.warnings.toMutableList()
        notes.add("Tension bars: ${tl.sentence}")
        cl?.let { notes.add("Compression bars: ${it.sentence}") }
        if (shiftT > 0.5) notes.add("Tension steel needs ${tl.rows.size} rows: d reduced by ${"%.0f".format(shiftT)} mm to the steel centroid and the design repeated with it")
        if (shiftC > 0.5) notes.add("Compression steel needs ${cl?.rows?.size} rows: d' increased by ${"%.0f".format(shiftC)} mm and the design repeated with it")
        if (!converged) notes.add("The bar rows and the effective depth do not settle: more steel needs more rows, which lowers d and needs more steel. The section is too small for this moment. Enlarge it; the numbers shown are not a design.")
        val layoutOk = converged && tl.ok && (cl?.ok ?: true)
        val notADesign = res.warnings.any { it.startsWith("Section too small, not a design") }
        return if (notADesign) res.copy(isSafe = false, tensionBars = "Section too small, not a design", compressionBars = "Section too small, not a design", warnings = notes)
        else res.copy(isSafe = res.isSafe && layoutOk, warnings = notes)
    }

    private fun designAt(
        mu: Double,
        b: Double,
        h: Double,
        fcPrime: Double,
        fy: Double,
        cover: Double,
        tensionBarDia: Int,
        compBarDia: Int,
        shiftT: Double,
        shiftC: Double
    ): DoublyReinforcedBeamResult {
        // ── InputGuard: loud failures, no silent zeros (ADR-010) ──
        InputGuard.positive("mu", mu)
        InputGuard.positive("b", b)
        InputGuard.positive("h", h)
        InputGuard.positive("fcPrime", fcPrime)
        InputGuard.positive("fy", fy)
        InputGuard.positive("cover", cover)
        InputGuard.positive("tensionBarDia", tensionBarDia)
        InputGuard.positive("compBarDia", compBarDia)

        val warnings = mutableListOf<String>()

        // ==================== Section Geometry ====================
        val d = h - cover - tensionBarDia / 2.0 - shiftT     // Effective depth to tension steel (shiftT: centroid shift when >1 row)
        val dPrime = cover + compBarDia / 2.0 + shiftC       // Depth to compression steel centroid (compBarDia; was a literal 16, same at the default; shiftC: centroid shift when >1 row)

        // ==================== Material Properties ====================
        val phi = PHI_FLEXURE
        val fcPrime = fcPrime                        // MPa (cylinder strength)
        val fs = fy                                  // MPa (ACI uses fy directly, no γs)

        // ==================== Convert Moment ====================
        val Mu = mu * 1e6  // kN.m -> N.mm

        // Max moment for singly reinforced section per ACI 318
        val rMax = calculateRMax(fcPrime, fy)
        val muMaxSingle = rMax * b * d * d / 1e6  // kN.m

        // ==================== Check if Compression Steel Needed ====================
        val needsCompressionSteel = mu > muMaxSingle

        // Min/Max Steel
        val asMinValue = max(0.25 * sqrt(fcPrime) / fy, 1.4 / fy) * b * d
        val asMaxValue = 0.025 * b * h

        if (!needsCompressionSteel) {
            // ========== SINGLY REINFORCED IS SUFFICIENT ==========
            val k = Mu / (PHI_FLEXURE * 0.85 * fcPrime * b * d * d)
            val discriminant = 1.0 - 2.0 * k
            val z = if (discriminant >= 0) {
                d * (0.5 + 0.5 * sqrt(discriminant))
            } else {
                d * 0.85
            }.coerceIn(0.7 * d, 0.95 * d)

            var asReq = Mu / (PHI_FLEXURE * fy * z)
            if (asReq < asMinValue) asReq = asMinValue

            val (tensCount, tensBarStr) = selectBars(asReq, tensionBarDia)
            val utilizationRatio = if (muMaxSingle > 0) mu / muMaxSingle else 2.0

            return DoublyReinforcedBeamResult(
                mu = mu,
                muMaxSingle = muMaxSingle,
                needsCompressionSteel = false,
                k = k,
                kBal = calculateKBal(fcPrime, fy),
                r = Mu / (b * d * d),
                rBal = rMax,
                asRequired = asReq / 100.0,
                asCompression = 0.0,
                asTensionFromConcrete = asReq / 100.0,
                asTensionFromCompression = 0.0,
                asMin = asMinValue / 100.0,
                asMax = asMaxValue / 100.0,
                tensionBars = tensBarStr,
                compressionBars = "None",
                tensionBarCount = tensCount,
                tensionBarDia = tensionBarDia,
                compressionBarCount = 0,
                compressionBarDia = 0,
                d = d,
                dPrime = dPrime,
                na = 0.0,
                isSafe = utilizationRatio <= 1.0,
                utilizationRatio = utilizationRatio,
                warnings = mutableListOf()
            )
        }

        // ========== DOUBLY REINFORCED DESIGN ==========
        warnings.add("Mu > φMn_max: Compression steel required per ACI 318")

        val leverArmExcess = d - dPrime
        val beta1 = if (fcPrime <= 28.0) 0.85 else (0.85 - 0.05 * (fcPrime - 28.0) / 7.0).coerceAtLeast(0.65)
        val a1 = beta1 * (EPSILON_CU / (EPSILON_CU + 0.005)) * d  // stress block depth at tension-controlled limit
        val asTensionConcrete = 0.85 * fcPrime * b * a1 / fy
        val mn1 = asTensionConcrete * fy * (d - a1 / 2.0)  // N.mm
        val muExcess = Mu - PHI_FLEXURE * mn1  // N.mm

        // Compression steel stress by strain compatibility at the tension-controlled neutral axis c = a1 / beta1:
        // eps's = eps_cu (c - d')/c, fs' = min(fy, Es eps's) (ACI 318-19 22.2.1 strain compatibility; section number from recall, printed page not checked).
        // The old form assumed fs' = fy with no check.
        val cLimit = a1 / beta1
        val fsComp = (E_S * EPSILON_CU * (cLimit - dPrime) / cLimit).coerceIn(0.0, fy)
        if (fsComp < fy) warnings.add("Compression steel does not yield at the tension-controlled limit (d'/c too large): stress used ${"%.0f".format(fsComp)} MPa instead of ${"%.0f".format(fy)} MPa")
        // The compression bars displace concrete: net force As' (fs' - 0.85 f'c)
        val fsCompNet = (fsComp - 0.85 * fcPrime).coerceAtLeast(0.0)
        val compIneffective = fsComp < fy / 2.0
        if (compIneffective) warnings.add("Section too small, not a design: compression steel stress ${"%.0f".format(fsComp)} MPa is under half of ${"%.0f".format(fy)} MPa at c = ${"%.0f".format(cLimit)} mm (d' = ${"%.0f".format(dPrime)} mm). Make the section deeper or d' smaller.")
        val asCompressionFromMoment = if (leverArmExcess > 0 && fsCompNet > 0 && !compIneffective) muExcess / (PHI_FLEXURE * fsCompNet * leverArmExcess) else 0.0

        // App rule, not a clause of this code: compression-side steel of at least 1% of the tension steel. The reference set
        // holds no printed compression-steel floor for this code, so this says what the app requires and not what the code
        // requires. A's and the tension steel that balances it move together (As2 = A's fs'/fy), so the floor is solved:
        // A's >= 0.01 (As1 + A's fs'/fy), i.e. A's >= 0.01 As1 / (1 - 0.01 fs'/fy).
        val compressionFloorValue = if (fsCompNet > 0 && !compIneffective) {
            0.01 * asTensionConcrete / (1.0 - 0.01 * (fsCompNet / fy))
        } else {
            0.0
        }
        val compressionFloorGoverns = compressionFloorValue > 0.0 && asCompressionFromMoment < compressionFloorValue
        val asCompressionValue = if (compressionFloorGoverns) compressionFloorValue else asCompressionFromMoment
        if (compressionFloorGoverns) {
            warnings.add(
                "Compression steel raised from ${"%.2f".format(asCompressionFromMoment / 100.0)} cm2, the moment's requirement, " +
                    "to ${"%.2f".format(asCompressionValue / 100.0)} cm2: this app requires compression-side steel of at least 1% of " +
                    "the tension steel in a doubly reinforced beam. That is the app's rule and not a clause of $codeName; the minimum governs here."
            )
        }
        val asTensionFromCompValue = asCompressionValue * fsCompNet / fy
        var asTotal = asTensionConcrete + asTensionFromCompValue
        if (asTotal < asMinValue) asTotal = asMinValue

        val rVal = Mu / (b * d * d)
        val rBalVal = rMax

        // Apply minimum steel check
        if (asTotal < asMinValue) {
            asTotal = asMinValue
        }

        // Maximum steel check
        if (asTotal > asMaxValue) {
            warnings.add("Total steel ratio exceeds 2.5% per ACI 318 §9.6.1.2")
        }

        // ===== Select Bar Combinations =====
        val (tensCount, tensBarStr) = selectBars(asTotal, tensionBarDia)
        val (compCount, compBarStr) = if (asCompressionValue > 0) {
            selectBars(asCompressionValue, compBarDia)
        } else {
            0 to "None"
        }

        // Provided areas
        val tensBarArea = PI * (tensionBarDia.toDouble() / 2.0).pow(2)
        val asTensionProvided = tensCount * tensBarArea

        val compBarArea = if (compBarDia > 0) PI * (compBarDia.toDouble() / 2.0).pow(2) else 0.0
        val asCompProvided = compCount * compBarArea

        // Neutral Axis at Balanced Condition
        val na = EPSILON_CU / (EPSILON_CU + fy / E_S) * d

        // Capacity Check (provided steel): section equilibrium by strain compatibility, solved for c by bisection.
        // T = As fst, fst = min(fy, Es eps_t); C = 0.85 f'c b beta1 c + As' (fs' - 0.85 f'c), fs' = min(fy, Es eps's).
        // phi from net tensile strain eps_t: 0.9 at eps_t >= 0.005, 0.65 at eps_t <= fy/Es, linear between (ACI 318-19 Table 21.2.2; section from recall, page not checked).
        var cLo = 1e-3
        var cHi = d
        fun fsT(c: Double) = (E_S * EPSILON_CU * (d - c) / c).coerceIn(0.0, fy)
        fun fsC(c: Double) = (E_S * EPSILON_CU * (c - dPrime) / c).coerceIn(-fy, fy)
        fun force(c: Double) = 0.85 * fcPrime * b * beta1 * c + asCompProvided * (fsC(c) - 0.85 * fcPrime) - asTensionProvided * fsT(c)
        repeat(60) { val m = (cLo + cHi) / 2.0; if (force(m) > 0) cHi = m else cLo = m }
        val cSol = (cLo + cHi) / 2.0
        val epsT = EPSILON_CU * (d - cSol) / cSol
        val epsTy = fy / E_S
        val phiSection = when {
            epsT >= 0.005 -> PHI_FLEXURE
            epsT <= epsTy -> 0.65
            else -> 0.65 + 0.25 * (epsT - epsTy) / (0.005 - epsTy)
        }
        val mnSection = 0.85 * fcPrime * b * beta1 * cSol * (d - beta1 * cSol / 2.0) + asCompProvided * (fsC(cSol) - 0.85 * fcPrime) * (d - dPrime)
        if (epsT < 0.005) warnings.add("Net tensile strain ${"%.4f".format(epsT)} < 0.005: not tension-controlled, phi = ${"%.2f".format(phiSection)} (ACI 318 Table 21.2.2)")
        val capacityNmm = phiSection * mnSection
        val capacity = capacityNmm / 1e6  // kN.m
        val utilizationRatio = if (capacity > 0) mu / capacity else 2.0

        val isSafe = utilizationRatio <= 1.0 && asTotal <= asMaxValue && leverArmExcess >= 40.0

        return DoublyReinforcedBeamResult(
            mu = mu,
            muMaxSingle = muMaxSingle,
            needsCompressionSteel = true,
            k = 0.0,
            kBal = calculateKBal(fcPrime, fy),
            r = rVal,
            rBal = rBalVal,
            asRequired = asTotal / 100.0,
            asCompression = asCompressionValue / 100.0,
            asTensionFromConcrete = asTensionConcrete / 100.0,
            asTensionFromCompression = asTensionFromCompValue / 100.0,
            asMin = asMinValue / 100.0,
            asMax = asMaxValue / 100.0,
            tensionBars = tensBarStr,
            compressionBars = compBarStr,
            tensionBarCount = tensCount,
            tensionBarDia = tensionBarDia,
            compressionBarCount = compCount,
            compressionBarDia = compBarDia,
            d = d,
            dPrime = dPrime,
            na = na,
            isSafe = isSafe,
            utilizationRatio = utilizationRatio,
            warnings = warnings
        )
    }

    private fun selectBars(requiredArea: Double, barDia: Int): Pair<Int, String> {
        val barArea = PI * (barDia.toDouble() / 2.0).pow(2)
        val count = ceil(requiredArea / barArea).toInt().coerceAtLeast(2)
        return count to "${count}Ø$barDia"
    }

    fun calculateRMax(fcPrime: Double, fy: Double): Double {
        InputGuard.positive("fcPrime", fcPrime)
        InputGuard.positive("fy", fy)
        val beta1 = if (fcPrime <= 28.0) 0.85 else (0.85 - 0.05 * (fcPrime - 28.0) / 7.0).coerceAtLeast(0.65)
        val cOverDMax = EPSILON_CU / (EPSILON_CU + 0.005)
        val aOverD = beta1 * cOverDMax
        return PHI_FLEXURE * 0.85 * fcPrime * aOverD * (1.0 - 0.5 * aOverD)
    }

    fun calculateKBal(fcPrime: Double, fy: Double): Double {
        InputGuard.positive("fcPrime", fcPrime)
        InputGuard.positive("fy", fy)
        val beta1 = if (fcPrime <= 28.0) 0.85 else (0.85 - 0.05 * (fcPrime - 28.0) / 7.0).coerceAtLeast(0.65)
        val cOverDBal = EPSILON_CU / (EPSILON_CU + fy / E_S)
        return 0.85 * beta1 * (fcPrime / fy) * cOverDBal * (1.0 - 0.5 * 0.85 * cOverDBal)
    }
}