package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.beam.BeamBarLayout
import com.civileg.app.domain.calculations.beam.BeamRowFit
import com.civileg.app.domain.calculations.beam.RcDevelopmentLength
import kotlin.math.*

/**
 * Doubly Reinforced Beam Design per ECP 203
 *
 * When a singly reinforced section is insufficient (Mu > Mu_max for tension-controlled),
 * compression steel is added to increase the moment capacity.
 *
 * Key equations:
 * - K_bal uses strain compatibility per ECP 203-2025 §4-2-1-2-أ
 * - R = Mu / (fcu/γc × b × d²)
 * - If R > R_bal -> need compression steel
 * - As' = (Mu - Mu_bal) / (fy/γs × (d - d'))
 * - As = As1 (concrete balanced) + As' (compression steel couple)
 *
 * Where:
 * - fcu = concrete compressive strength (MPa)
 * - fy = steel yield strength (MPa)
 * - gamma_c = 1.5 (concrete safety factor per ECP)
 * - gamma_s = 1.15 (steel safety factor per ECP)
 * - d = effective depth
 * - d' = depth to compression steel
 *
 * Reference: ECP 203-2025 4-2-1-2-د (compression steel, Eqs 4-6 and 4-7)
 */
data class DoublyReinforcedBeamResult(
    val mu: Double,                        // Applied ultimate moment (kN.m)
    val muMaxSingle: Double,               // Max moment for singly reinforced (kN.m)
    val needsCompressionSteel: Boolean,
    val k: Double,                         // Design factor K = Mu / (fcu * b * d^2)
    val kBal: Double,                      // Balanced K
    val r: Double,                         // R = Mu / (fcu/gamma_c * b * d^2)
    val rBal: Double,                      // Balanced R
    val asRequired: Double,                // Total tension steel area (cm^2)
    val asCompression: Double,             // Compression steel area (cm^2)
    val asTensionFromConcrete: Double,     // Tension steel balanced with concrete (cm^2)
    val asTensionFromCompression: Double,  // Additional tension steel for compression steel (cm^2)
    val asMin: Double,                     // Minimum steel area (cm^2)
    val asMax: Double,                     // Maximum steel area (cm^2)
    val tensionBars: String,               // e.g. "5\u03A620"
    val compressionBars: String,           // e.g. "3\u03A616"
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

class ECPDoublyReinforcedBeam {

    companion object {
        const val GAMMA_C = 1.5   // ECP 203 concrete safety factor
        const val GAMMA_S = 1.15  // ECP 203 steel safety factor
        private const val E_S = 200000.0  // Modulus of elasticity of steel (MPa)
        private const val EPSILON_CU = 0.003  // Maximum concrete strain at failure
    }

    /**
     * K_bal (maximum K of a singly reinforced section), ECP 203-2025 (read by the team from the scan; the app owner holds the PDF):
     * stress block a = 0.8c with stress 0.67 fcu/gamma_c and eps_cu = 0.003, Eq 4-1 and 4-2, c_max/d from Table 4-1 (at fy 420),
     * Eq 4-4 Mu,max = Rmax fcu b d^2 / gamma_c. Same value as ECPBeam.kMax. The old form used a = 0.9c from a strain balance,
     * which is not what the code prints.
     */
    fun calculateKBal(fcu: Double, fy: Double): Double {
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        return ECPBeam.kMax(fy)
    }

    /** Same as [calculateKBal] (kept for callers; the strain-balance variant it replaced used a = 0.9c, not the code's 0.8c and Table 4-1). */
    fun calculateKBalStrainCompatibility(fcu: Double, fy: Double): Double = calculateKBal(fcu, fy)

    /**
     * Calculate R_balanced = K_bal * (1 - 0.5 * K_bal)
     * This represents the normalized balanced moment coefficient.
     */
    fun calculateRBal(kBal: Double): Double {
        return kBal * (1.0 - 0.5 * kBal)
    }

    /**
     * Design a doubly reinforced beam section
     *
     * @param mu Ultimate applied moment (kN.m)
     * @param b Beam width (mm)
     * @param h Beam total depth (mm)
     * @param fcu Concrete strength (MPa)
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
        fcu: Double,
        fy: Double,
        cover: Double = 50.0,
        tensionBarDia: Int = 20,
        compBarDia: Int = 16
    ): DoublyReinforcedBeamResult {
        // Bars are laid out by the section width (the design reference, via BeamBarLayout).
        // When they need more than one row the steel centroid moves: d (tension) and d' (compression) change, and the whole
        // design is run again with them until the bar counts stop changing. Single row: shifts are 0 and nothing changes.
        val code = BeamBarLayout.Code.ECP
        var shiftT = 0.0
        var shiftC = 0.0
        var res = designAt(mu, b, h, fcu, fy, cover, tensionBarDia, compBarDia, shiftT, shiftC)
        var tl = BeamRowFit.layout(code, b, tensionBarDia, res.tensionBarCount, cover)
        var cl = if (res.compressionBarCount > 0) BeamRowFit.layout(code, b, compBarDia, res.compressionBarCount, cover) else null
        var converged = false
        for (i in 0 until 6) {
            val nt = BeamRowFit.shiftMm(tl)
            val nc = cl?.let { BeamRowFit.shiftMm(it) } ?: 0.0
            if (kotlin.math.abs(nt - shiftT) < 0.01 && kotlin.math.abs(nc - shiftC) < 0.01) { converged = true; break }
            shiftT = nt; shiftC = nc
            res = designAt(mu, b, h, fcu, fy, cover, tensionBarDia, compBarDia, shiftT, shiftC)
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
        fcu: Double,
        fy: Double,
        cover: Double,
        tensionBarDia: Int,
        compBarDia: Int,
        shiftT: Double,
        shiftC: Double
    ): DoublyReinforcedBeamResult {
        // ── InputGuard (ADR-010) — ECP 203 ──
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("b", b)
        InputGuard.positive("h", h)
        InputGuard.nonNegative("mu", mu)
        val warnings = mutableListOf<String>()

        // ==================== Section Geometry ====================
        val d = h - cover - tensionBarDia / 2.0 - shiftT     // Effective depth to tension steel (shiftT: centroid shift when >1 row, BeamRowFit)
        val dPrime = cover + compBarDia / 2.0 + shiftC        // Depth to compression steel centroid (shiftC: centroid shift when >1 row)

        // ==================== Material Properties ====================
        val fs = fy / GAMMA_S                          // Design yield stress (MPa)
        val fc = 0.67 * fcu / GAMMA_C                  // Design concrete strength (MPa)

        // ==================== Convert Moment ====================
        val Mu = mu * 1e6  // kN.m -> N.mm

        // ==================== K and R Factors ====================
        // K = Mu / (fcu * b * d^2) - standard K-factor per ECP 203
        val k = Mu / (fcu * b * d * d)

        // R = Mu / (fcu/gamma_c * b * d^2) - normalized moment coefficient
        val fcReduced = fcu / GAMMA_C
        val r = Mu / (fcReduced * b * d * d)

        // Balanced factors (dynamically calculated)
        val kBal = calculateKBal(fcu, fy)
        val rBal = calculateRBal(kBal)

        // ==================== Check if Compression Steel Needed ====================
        val needsCompressionSteel = k > kBal

        // Max moment for singly reinforced section
        val muMaxSingle = kBal * fcu * b * d * d / 1e6  // N.mm -> kN.m

        // ==================== Min/Max Steel ====================
        // As_min per ECP 203-2025 Eq 4-9: max(0.225 sqrt(fcu)/fy, 1.1/fy) with the clause's
        // percentage floors, on b x d, through the shared [EcpMinSteel] rule. The former expression here,
        // max(0.26 sqrt(fcu)/fy, 0.0013) b d, is the ACI-style form and is not in the 2025 text; it was always
        // the larger of the two, so this change lowers the minimum to the code value and no other term moves.
        // 4-2-1-2-ح item 1 through [EcpMinSteel.minimumArea]: Eq 4-9 on b x d is a threshold, the minimum is 1.3 x
        // the CALCULATED steel and not above Eq 4-9, and the percentage floor on Ac = b x h sits under both. The
        // minimum therefore depends on the calculated steel, so it is a function here rather than one value.
        fun asMinFor(calculated: Double): Double = EcpMinSteel.minimumArea(calculated, b, d, h, fcu, fy)
        // App cap: As_max = 0.04 * b * h. The 2025 text limits the section through c_max/d in Table 4-1, not a 4% cap on beams.
        val asMaxValue = 0.04 * b * h

        // ==================== Neutral Axis Depth ====================
        // c_max/d from ECP 203-2025 Table 4-1, the neutral axis limit of the singly reinforced section
        val naBalanced = ECPBeam.cMaxOverD(fy) * d

        if (!needsCompressionSteel) {
            // ========== SINGLY REINFORCED IS SUFFICIENT ==========
            // Lever arm: z = d * (0.5 + sqrt(0.25 - K/0.893)) per ECP 203 K-method
            // 0.893 = γc/(2×0.67) = 1.5/1.34
            val discriminant = 0.25 - k / 0.893
            val z = if (discriminant >= 0) {
                d * (0.5 + sqrt(discriminant))
            } else {
                d * 0.7  // Fallback for numerical edge cases
            }

            // Required tension steel
            var asReq = Mu / (fs * z)

            // Apply minimum steel
            if (asReq < asMinFor(asReq)) {
                asReq = asMinFor(asReq)
                warnings.add("Minimum reinforcement applied per ECP 203 Eq 4-9")
            }

            // Neutral axis depth for current reinforcement
            val aSingly = (asReq * fs) / (0.67 * fcReduced * b)
            val na = aSingly / 0.8  // c = a / beta_1

            // Select bars
            val (tensCount, tensBarStr) = selectBars(asReq, tensionBarDia)

            // Utilization ratio
            val utilizationRatio = if (muMaxSingle > 0) mu / muMaxSingle else 2.0

            return DoublyReinforcedBeamResult(
                mu = mu,
                muMaxSingle = muMaxSingle,
                needsCompressionSteel = false,
                k = k,
                kBal = kBal,
                r = r,
                rBal = rBal,
                asRequired = asReq / 100.0,               // mm^2 -> cm^2
                asCompression = 0.0,
                asTensionFromConcrete = asReq / 100.0,
                asTensionFromCompression = 0.0,
                asMin = asMinFor(asReq) / 100.0,
                asMax = asMaxValue / 100.0,
                tensionBars = tensBarStr,
                compressionBars = "None",
                tensionBarCount = tensCount,
                tensionBarDia = tensionBarDia,
                compressionBarCount = 0,
                compressionBarDia = 0,
                d = d,
                dPrime = dPrime,
                na = na,
                isSafe = utilizationRatio <= 1.0 && asReq <= asMaxValue,
                utilizationRatio = utilizationRatio,
                warnings = warnings
            )
        }

        // ========== DOUBLY REINFORCED DESIGN ==========
        warnings.add("K > K_bal: Compression steel required per ECP 203 4-2-1-2-d")

        // ECP 203 4-2-1-2-4-د conditions 2 and 3 restrain the compression bars: "وضع كانت على مسافات لا تزيد على 15 مرة قطر
        // السيخ المضغوط وذلك لضمان عدم انبعاج الأسياخ المضغوطة" - stirrups at spacings not more than 15 times the compression bar
        // diameter, so the bars do not buckle - and the buckling and bracing conditions. Neither is a property of the section:
        // the stirrup spacing and the bracing are in the drawing, and this result holds neither, so the page states the limit
        // and says it is not evaluated. A numeric check here would compare the wrong distance; silence would read as compliance.
        // The print itself reads «كانت» at that point, which is not a noun; the noun the sentence needs is كانتات, stirrups -
        // that is why the statement below says stirrups and not the spacing of the bars, and it is not a typo in either place.
        warnings.add(
            "ECP 203 4-2-1-2-4-د conditions 2 and 3 require the compression bars to be restrained: stirrups at spacings not " +
                "more than 15 times the compression bar diameter (15 x $compBarDia = ${15 * compBarDia} mm here), and the " +
                "buckling and bracing conditions satisfied. This app does not evaluate either: the stirrup spacing and the " +
                "bracing are in the drawing, not in this result. Verify them there; this design does not check them."
        )

        // Check d - d' for effective compression steel action
        val leverArmExcess = d - dPrime
        if (leverArmExcess < 40.0) {
            warnings.add("d - d' = ${String.format("%.0f", leverArmExcess)} mm is small; increase section depth or reduce cover")
        }

        // Balanced moment capacity (moment resisted by concrete alone at balance)
        val MuBalanced = kBal * fcu * b * d * d  // N.mm

        // Lever arm at balanced condition (0.893 = γc/(2×0.67))
        val zBalanced = d * (0.5 + sqrt(max(0.0, 0.25 - kBal / 0.893)))

        // ===== Tension steel from concrete (balanced portion) =====
        // As1 = Mu_balanced / (fs * z_balanced)
        val asTensionConcrete = MuBalanced / (fs * zBalanced)

        // ===== Excess moment to be resisted by steel couple =====
        val MuExcess = Mu - MuBalanced

        // ===== Compression steel area =====
        // As' = Mu_excess / (fs * (d - d'))
        // Compression steel stress by strain compatibility at the balanced neutral axis (c = naBalanced):
        // eps's = eps_cu (c - d')/c; fs' = min(fs, Es * eps's). The old form assumed fs' = fs (yield) with no check,
        // which overstates the capacity when d' is large (false SAFE). Not an ECP page citation: standard plane-section statics.
        // ECP 203 4-2-1-2-4-د condition 1: the strain at the compression steel must show fs' >= fy/gamma_s. The clause waives
        // that demonstration where d'/d is under the printed threshold for the grade - 0.20 for 240 steel, 0.15 for 350, 0.10 for
        // 400 and 420 - and outside those conditions the strain route fixes the section's maximum resistance. So the strain is
        // the default and the waiver is the exception, as printed, and the waiver is only available for a grade the clause prints.
        val dPrimeOverD = dPrime / d
        val waiverThreshold: Double? = when (fy) {
            240.0 -> 0.20
            350.0 -> 0.15
            400.0, 420.0 -> 0.10
            else -> null   // no printed threshold for this grade, so there is no waiver to take
        }
        val waiverApplies = waiverThreshold != null && dPrimeOverD < waiverThreshold
        val fsComp = if (waiverApplies) {
            warnings.add(
                "Compression steel stress taken as fy/gamma_s = ${String.format("%.0f", fs)} MPa: ECP 203 4-2-1-2-4-د condition 1 " +
                    "waives the strain demonstration where d'/d < ${waiverThreshold}, the printed threshold for fy = " +
                    "${String.format("%.0f", fy)} MPa. Here d'/d = ${String.format("%.3f", dPrimeOverD)}."
            )
            fs
        } else {
            val epsCompSteel = EPSILON_CU * (naBalanced - dPrime) / naBalanced
            val fsFromStrain = (E_S * epsCompSteel).coerceIn(0.0, fs)
            if (fsFromStrain < fs) {
                val thresholdText = if (waiverThreshold != null) {
                    "d'/d = ${String.format("%.3f", dPrimeOverD)} is at or above the printed threshold $waiverThreshold for this grade"
                } else {
                    "d'/d = ${String.format("%.3f", dPrimeOverD)} and the clause prints no threshold for fy = ${String.format("%.0f", fy)} MPa"
                }
                warnings.add(
                    "Compression steel does not satisfy ECP 203 4-2-1-2-4-د condition 1: the strain at its level gives fs' = " +
                        "${String.format("%.0f", fsFromStrain)} MPa against fy/gamma_s = ${String.format("%.0f", fs)} MPa, and " +
                        "$thresholdText, so the demonstration is not waived."
                )
            }
            fsFromStrain
        }
        // Condition 1 as printed decides whether the section may be designed with Eqs [4-6] and [4-7] at all: where the
        // demonstration is required and fs' falls short, the clause is not satisfied. There is no half-of-fs threshold here:
        // that number was never the clause's, and a number the code does not print must not decide whether a section exists.
        val compIneffective = !waiverApplies && fsComp < fs
        if (compIneffective) warnings.add("Section too small, not a design: compression steel stress ${String.format("%.0f", fsComp)} MPa is below fy/gamma_s = ${String.format("%.0f", fs)} MPa at c = ${String.format("%.0f", naBalanced)} mm (d' = ${String.format("%.0f", dPrime)} mm), so ECP 203 4-2-1-2-4-د condition 1 is not satisfied and the demonstration is not waived at this d'/d. Make the section deeper or d' smaller.")
        val asCompressionFromMoment = if (leverArmExcess > 0 && fsComp > 0 && !compIneffective) {
            MuExcess / (fsComp * leverArmExcess)
        } else {
            0.0
        }

        // ECP 203 4-2-1-2-4-د, the conditions printed under Eqs [4-6] and [4-7]: in beams the compression-side steel is
        // not less than 1% of the tension steel. A's and the tension steel that balances it move together
        // (As2 = A's fs'/fs), so the floor is solved and not tested: A's >= 0.01 (As1 + A's fs'/fs), i.e.
        // A's >= 0.01 As1 / (1 - 0.01 fs'/fs). Only where compression steel is used and the section is a design.
        val compressionFloorValue = if (fsComp > 0 && !compIneffective) {
            0.01 * asTensionConcrete / (1.0 - 0.01 * (fsComp / fs))
        } else {
            0.0
        }
        val compressionFloorGoverns = compressionFloorValue > 0.0 && asCompressionFromMoment < compressionFloorValue
        val asCompressionValue = if (compressionFloorGoverns) compressionFloorValue else asCompressionFromMoment
        if (compressionFloorGoverns) {
            warnings.add(
                "Compression steel raised from ${String.format("%.2f", asCompressionFromMoment / 100.0)} cm2, the moment's requirement, " +
                    "to ${String.format("%.2f", asCompressionValue / 100.0)} cm2: ECP 203 4-2-1-2-4-د requires compression-side steel of " +
                    "at least 1% of the tension steel, so the minimum governs here and not the moment."
            )
        }

        // Additional tension steel to balance the compression force: As2 * fs = As' * fs'
        val asTensionFromCompValue = asCompressionValue * fsComp / fs

        // Total tension steel
        var asTotal = asTensionConcrete + asTensionFromCompValue

        // Apply minimum steel check
        if (asTotal < asMinFor(asTotal)) {
            asTotal = asMinFor(asTotal)
            warnings.add("Minimum reinforcement applied per ECP 203 Clause 4-2-1-2")
        }

        // Maximum steel check
        if (asTotal > asMaxValue) {
            warnings.add("Total steel ratio exceeds 4% per ECP 203 - consider increasing section")
        }

        // ECP 203 4-2-1-2-4-د, condition 4: it is PREFERRED that A's for moment not exceed 4% of As. A preference, so this is a
        // warning and not a refusal: the clause discourages the section, it does not forbid it, and a refusal would claim it does.
        if (asCompressionValue > 0.0 && asCompressionValue > 0.04 * asTotal) {
            warnings.add(
                "Compression steel A's = ${String.format("%.2f", asCompressionValue / 100.0)} cm2 is more than 4% of the tension steel " +
                    "As = ${String.format("%.2f", asTotal / 100.0)} cm2. ECP 203 4-2-1-2-4-د prefers that A's not exceed 4% of As; " +
                    "the clause states it as a preference, not a limit."
            )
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

        // ===== Neutral Axis at Balanced Condition =====
        // The neutral axis is maintained at the balanced depth (since K_bal is enforced)
        val na = naBalanced

        // ===== Capacity Check =====
        // phi*Mn = As1 * fs * z_bal + As' * fs * (d - d')
        // Provided areas govern: the couple is limited by the smaller of the compression force and the tension steel left after As1.
        val as1 = minOf(asTensionConcrete, asTensionProvided)
        val as2 = minOf(asCompProvided * fsComp / fs, (asTensionProvided - as1).coerceAtLeast(0.0))
        val capacityNmm = as1 * fs * zBalanced + as2 * fs * leverArmExcess
        val capacity = capacityNmm / 1e6  // kN.m
        val utilizationRatio = if (capacity > 0) mu / capacity else 2.0

        // ===== Development Length Check =====
        // ECP 4-2-5-1 is one rule and the app already implements it: RcDevelopmentLength.ecpTension gives Eq 4-66 with
        // Eq 4-67's fbu, Table 4-7 alpha, Table 4-8 beta, eta and the item (c) minimum. The private transcription that
        // stood here (fbd = 0.6 sqrt(fcu), La = 0.5 (fy/gammaS) phi / fbd) was the pre-4-2-5-1 bond stress with no
        // gamma_c, no alpha, beta or eta and no minimum, under a 5-2-2 cite.
        if (tensionBarDia > 0) {
            val laTension = RcDevelopmentLength.ecpTension(fcu, fy, tensionBarDia.toDouble()).length
            if (laTension > d * 0.8) {
                // What the engineer must do, not what the app has verified: this is the straight-end length (Table 4-7
                // alpha 1.00), and whether a hook is permissible at this end is not something this page checks.
                warnings.add(
                    "Tension development length L_a = ${String.format("%.0f", laTension)} mm exceeds 0.8 d " +
                        "(${String.format("%.0f", d * 0.8)} mm): provide a hook or a longer embedment, or verify the " +
                        "anchorage. The app has not checked that a hook is permissible at this end"
                )
            }
        }
        if (compBarDia > 0 && asCompressionValue > 0) {
            // Compression steel is anchored by the compression length of 4-2-5-1 and 4-2-5-2: Eq 4-66 with the
            // compression coefficient of Table 4-8 (0.45 ribbed, 0.70 plain) and the item (ج) minimum.
            // Measuring it with the tension length over-stated it by the ratio of the two coefficients, 67 per cent
            // at fy 500 where the 40 phi minimum governs at 640 mm against the tension formula's 1065 mm.
            val laComp = RcDevelopmentLength.ecpCompression(fcu, fy, compBarDia.toDouble()).length
            if (laComp > d * 0.6) {
                warnings.add("Compression development length L_a = ${String.format("%.0f", laComp)} mm - verify anchorage")
            }
        }

        // Bar spacing is checked by BeamBarLayout in design() (rows by width); the old one-row spacing estimate is removed.

        val isSafe = utilizationRatio <= 1.0 && asTotal <= asMaxValue && leverArmExcess >= 40.0

        return DoublyReinforcedBeamResult(
            mu = mu,
            muMaxSingle = muMaxSingle,
            needsCompressionSteel = true,
            k = k,
            kBal = kBal,
            r = r,
            rBal = rBal,
            asRequired = asTotal / 100.0,                        // mm^2 -> cm^2
            asCompression = asCompressionValue / 100.0,           // mm^2 -> cm^2
            asTensionFromConcrete = asTensionConcrete / 100.0,    // mm^2 -> cm^2
            asTensionFromCompression = asTensionFromCompValue / 100.0, // mm^2 -> cm^2
            asMin = asMinFor(asTotal) / 100.0,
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

    /**
     * Check whether a given section and moment requires compression steel.
     * Useful for quick preliminary checks.
     *
     * @param mu Applied ultimate moment (kN.m)
     * @param b Section width (mm)
     * @param d Effective depth (mm)
     * @param fcu Concrete strength (MPa)
     * @param fy Steel yield strength (MPa)
     * @return true if compression steel is required
     */
    fun needsCompressionSteel(
        mu: Double,
        b: Double,
        d: Double,
        fcu: Double,
        fy: Double
    ): Boolean {
        val Mu = mu * 1e6
        val fcReduced = fcu / GAMMA_C
        val r = Mu / (fcReduced * b * d * d)
        val kBal = calculateKBal(fcu, fy)
        val rBal = calculateRBal(kBal)
        return r > rBal
    }

    /**
     * Bar alternatives for a required area, each one laid out by the section width (BeamBarLayout, the design reference).
     * Only diameters in the design reference's table (12, 16, 18, 20, 22, 25) that fit within 3 rows are listed.
     * The old list (10 to 32 mm, count capped at 12) had no source and could list bars that do not fit.
     *
     * @param requiredArea Required steel area (mm^2)
     * @param widthMm Section width (mm)
     * @param coverToBarMm Concrete face to bar surface (mm), as in [design]
     */
    fun getBarAlternatives(
        requiredArea: Double,
        widthMm: Double,
        coverToBarMm: Double = 50.0
    ): List<String> {
        val alternatives = mutableListOf<String>()
        for (dia in BeamBarLayout.DIAMETERS) {
            val barArea = PI * (dia.toDouble() / 2.0).pow(2)
            val count = ceil(requiredArea / barArea - 1e-9).toInt().coerceAtLeast(2)
            val l = BeamRowFit.layout(BeamBarLayout.Code.ECP, widthMm, dia, count, coverToBarMm)
            if (!l.ok) continue
            val ratio = requiredArea / (count * barArea)
            if (ratio in 0.5..1.0) {
                alternatives.add("${count}\u03A6${dia} (${(ratio * 100).toInt()}% used)")
            }
        }
        return alternatives.take(5)
    }

    // ==================== Private Helpers ====================

    /**
     * Select bar combination for required area.
     * Returns (count, barString).
     */
    private fun selectBars(requiredArea: Double, barDia: Int): Pair<Int, String> {
        val barArea = PI * (barDia.toDouble() / 2.0).pow(2)  // mm^2
        val count = ceil(requiredArea / barArea).toInt().coerceAtLeast(2)
        return count to "${count}\u03A6${barDia}"
    }

}