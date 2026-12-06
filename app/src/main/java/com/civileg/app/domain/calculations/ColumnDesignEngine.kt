package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.entities.*
import com.civileg.app.domain.calculations.ecp.EcpColumnRules
import kotlin.math.*

/**
 * Comprehensive Column Design Engine - ECP 203 / ACI 318 / SBC 304
 * Based on the standard Column Design Notes
 * 
 * Covers:
 * 1. K-factor (effective length) from braced/unbraced tables
 * 2. Slenderness classification (Short/Long/Unsafe)
 * 3. Additional moment (M_add) for long columns
 * 4. Biaxial bending with eccentricity
 * 5. Axial capacity with moment interaction
 * 6. Minimum/maximum reinforcement
 * 7. Tie/stirrup design at one sourced spacing (no end-zone densification)
 * 8. Step-by-step calculation logging
 */
object ColumnDesignEngine {

    private const val GAMMA_C_ECP = 1.5
    private const val GAMMA_S_ECP = 1.15
    private const val PI = 3.141592653589793

    // K-factor tables
    private data class KFactorTable(
        val braced: Map<Pair<Int, Int>, Double>,
        val unbraced: Map<Pair<Int, Int>, Double>
    )

    private data class SlenderDesign(
        val deflIn: Double, val deflOut: Double,
        val MaddIn: Double, val MaddOut: Double,
        val MdesIn: Double, val MdesOut: Double
    )

    private data class ReinforcementReq(
        val asReq: Double, val phi: Double, val alpha: Double,
        val capacity: Double, val asMin: Double, val asMax: Double,
        val rhoMin: Double, val rhoMax: Double, val pu0: Double,
        val asProv: Pair<String, Double>
    )

    private val kTables = KFactorTable(
        braced = mapOf(
            // Normalized keys: (min, max) to ensure lookup consistency
            Pair(1,1) to 0.75, Pair(1,2) to 0.80, Pair(1,3) to 0.90, Pair(1,4) to 2.20,
            Pair(2,2) to 0.85, Pair(2,3) to 0.95, Pair(2,4) to 2.20,
            Pair(3,3) to 1.00, Pair(3,4) to 2.20,
            Pair(4,4) to 2.20
        ),
        unbraced = mapOf(
            Pair(1,1) to 1.20, Pair(1,2) to 1.30, Pair(1,3) to 1.60, Pair(1,4) to 2.20,
            Pair(2,2) to 1.50, Pair(2,3) to 1.80, Pair(2,4) to 2.20,
            Pair(3,3) to 2.00, Pair(3,4) to 2.20,
            Pair(4,4) to 2.20
        )
    )

    fun getKFactor(isBraced: Boolean, topCond: Int, botCond: Int): Double {
        // ── InputGuard (ADR-010) ──
        InputGuard.inRange("topCond", topCond, 1, 4)
        InputGuard.inRange("botCond", botCond, 1, 4)
        val table = if (isBraced) kTables.braced else kTables.unbraced
        val key = Pair(min(topCond, botCond), max(topCond, botCond))
        return table[key] ?: 1.0
    }

    fun designColumn(
        b: Double, t: Double, H: Double,
        beamDepthIn: Double, beamDepthOut: Double,
        cover: Double,
        Pu: Double, MextIn: Double, MextOut: Double,
        fcu: Double, fy: Double,
        isBraced: Boolean,
        topCond: Int, botCond: Int,
        preferredDia: Int,
        code: DesignCode
    ): ColumnDesignResult {
        // ── InputGuard (ADR-010) ──
        InputGuard.positive("b", b)
        InputGuard.positive("t", t)
        InputGuard.positive("H", H)
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.nonNegative("cover", cover)
        InputGuard.nonNegative("Pu", Pu)
        InputGuard.positive("preferredDia", preferredDia)

        val steps = mutableListOf<CalculationStep>()
        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()
        val ag = b * t
        val steps_s = mutableListOf<CalculationStep>()
        var stepNum = 0

        // ===== STEP 1: Effective Length =====
        stepNum++
        val K_in = getKFactor(isBraced, topCond, botCond)
        val K_out = getKFactor(isBraced, topCond, botCond)
        val Ho_in = max(0.0, H - beamDepthIn)
        val Ho_out = max(0.0, H - beamDepthOut)
        steps_s.add(CalculationStep(
            stepNum, "Effective Length Factors (K)",
            codeReference = when(code) { DesignCode.ECP -> "ECP 203 §9-6"; DesignCode.ACI -> "ACI 318 Table 6.2.5"; else -> "SBC 304" },
            formula = "K from code tables based on end conditions",
            formulaWithValues = "K_in = $K_in, K_out = $K_out\nHo_in = H - beam_depth_in = $H - $beamDepthIn = ${String.format("%.0f", Ho_in)} mm\nHo_out = H - beam_depth_out = $H - $beamDepthOut = ${String.format("%.0f", Ho_out)} mm",
            result = "K_in = $K_in, K_out = $K_out", unit = "-"
        ))

        // ===== STEP 2: Slenderness Ratios =====
        stepNum++
        // ECP 203: λ = K·Ho / t (or b)  —  uses least dimension directly
        // ACI 318/SBC 304: λ = K·Lu / r  where r = dimension/√12 (radius of gyration)
        val sqrt12 = sqrt(12.0)
        val (lambdaIn, lambdaOut) = when (code) {
            DesignCode.ECP -> {
                // ECP 203 §9-4: slenderness = effective length / least dimension
                Pair((K_in * Ho_in) / t, (K_out * Ho_out) / b)
            }
            else -> {
                // ACI 318 §6.2.5 / SBC 304: slenderness = K·Lu / r, r = dim/√12
                val rIn = t / sqrt12
                val rOut = b / sqrt12
                Pair((K_in * Ho_in) / rIn, (K_out * Ho_out) / rOut)
            }
        }
        val lambdaMax = max(lambdaIn, lambdaOut)
        // ECP limits: Table 6-7 for a short column, Table 6-8 as the ceiling: Braced 15 / 30, Unbraced 10 / 23.
        // ACI/SBC: 6.2.5, which has no ceiling at all. A column not braced against sidesway may neglect slenderness at
        // kl/r not more than 22 (6.2.5a); a braced one at kl/r not more than 34 + 12(M1/M2) and not more than 40
        // (6.2.5b and 6.2.5c). This page carries no sign for its two end moments, so M1/M2 cannot be formed, and the
        // limit is taken at M1/M2 = -1, single curvature, the end of the rule that permits least: 34 + 12(-1) = 22.
        // That 22 is the clause's own number, not one adjusted from another code, and the row says which reading it
        // took and what input would lift it.
        //
        // Above 22 the code does not refuse the column: 6.2.6 requires second-order effects, and this page's
        // second-order effect is ECP 203's additional-moment formula, not 6.6.4. Until the page performs the code's
        // own second-order check, a column above the limit is refused with that reason rather than designed with a
        // magnifier nobody has established is conservative. The refusal is the page's limit, not the code's ceiling,
        // and the warning says so in those words.
        val sbcSlenderLimit = 22.0
        val (limitShort, limitLong) = when (code) {
            DesignCode.ECP -> if (isBraced) Pair(15.0, 30.0) else Pair(10.0, 23.0)
            // Nonsway (declared braced): above 22 the column is designed with the 6.6.4.5 magnifier, so there is no
            // refusal. Sway: the second-order effect is a story magnifier under 6.6.4.6.2, this page has no story, so
            // above 22 the member is refused with that reason.
            else -> if (isBraced) Pair(sbcSlenderLimit, Double.MAX_VALUE) else Pair(sbcSlenderLimit, sbcSlenderLimit)
        }
        val classification = when {
            lambdaMax > limitLong -> "Unsafe_Slender"
            lambdaMax > limitShort -> "Long"
            else -> "Short"
        }
        // The limit that decided the row, and the sentence that names where it comes from. One place, so the step text
        // and the result line cannot disagree.
        val governingLimit = if (code == DesignCode.ECP) limitLong else limitShort
        val limitBasis = when (code) {
            DesignCode.ECP ->
                "Short<=${String.format("%.0f", limitShort)}, Long<=${String.format("%.0f", limitLong)} (Table 6-7, Table 6-8)"
            DesignCode.SBC -> if (isBraced)
                "limit 22 = 34 + 12(M1/M2) at M1/M2 = -1 (SBC 304-CR-18 6.2.5b, single curvature: the page carries no " +
                    "end-moment sign, so it takes the end of the rule that permits least; a signed M1/M2 input lifts it " +
                    "towards 46 where the geometry earns it; above 22 the column is designed with the 6.6.4.5 magnifier)"
            else "limit 22 (SBC 304-CR-18 6.2.5a, not braced against sidesway)"
            DesignCode.ACI -> if (isBraced)
                "limit 22 = 34 + 12(M1/M2) at M1/M2 = -1 (ACI 318 6.2.5b, single curvature: the page carries no " +
                    "end-moment sign, so it takes the end of the rule that permits least; a signed M1/M2 input lifts it " +
                    "towards 46 where the geometry earns it; above 22 the column is designed with the 6.6.4.5 magnifier)"
            else "limit 22 (ACI 318 6.2.5a, not braced against sidesway)"
        }
        steps_s.add(CalculationStep(
            stepNum, "Slenderness Classification",
            codeReference = when(code) {
                DesignCode.ECP -> "ECP 203 §9-4"
                DesignCode.SBC -> "SBC 304-CR-18 6.2.5"
                DesignCode.ACI -> "ACI 318 6.2.5"
            },
            formula = when(code) {
                DesignCode.ECP -> if (isBraced) "ECP: λ = K·Ho/t, Braced: Short≤15, Long≤30" else "ECP: λ = K·Ho/t, Unbraced: Short≤10, Long≤23"
                else -> if (isBraced) "λ = K·Lu/r (r=t/√12); 6.2.5b taken at M1/M2 = -1: 34 + 12(-1) = 22"
                        else "λ = K·Lu/r (r=t/√12); 6.2.5a: 22"
            },
            formulaWithValues = when(code) {
                DesignCode.ECP -> "λ_in = $K_in × ${String.format("%.0f", Ho_in)} / $t = ${String.format("%.2f", lambdaIn)}\n" +
                    "λ_out = $K_out × ${String.format("%.0f", Ho_out)} / $b = ${String.format("%.2f", lambdaOut)}\n"
                else -> "r_in = $t / √12 = ${String.format("%.1f", t/sqrt12)} mm,  r_out = $b / √12 = ${String.format("%.1f", b/sqrt12)} mm\n" +
                    "λ_in = $K_in × ${String.format("%.0f", Ho_in)} / ${String.format("%.1f", t/sqrt12)} = ${String.format("%.2f", lambdaIn)}\n" +
                    "λ_out = $K_out × ${String.format("%.0f", Ho_out)} / ${String.format("%.1f", b/sqrt12)} = ${String.format("%.2f", lambdaOut)}\n"
            } + "λ_max = ${String.format("%.2f", lambdaMax)} ${if (isBraced) "(Braced)" else "(Unbraced)"}  $limitBasis",
            result = "Classification: $classification (λ_max = ${String.format("%.2f", lambdaMax)}, " +
                "limit = ${String.format("%.0f", governingLimit)})",
            unit = "-",
            isPass = classification != "Unsafe_Slender",
            status = if (classification == "Unsafe_Slender") StepStatus.CHECK_FAIL
                     else if (classification == "Long") StepStatus.WARNING else StepStatus.CALCULATION
        ))

        if (classification == "Unsafe_Slender") {
            warnings.add(
                if (code == DesignCode.ECP) "Slenderness exceeds the ECP 203-2025 Table 6-8 limit. Increase section dimensions."
                else "kl/r = ${String.format("%.2f", lambdaMax)} is above 22, the limit of " +
                    "${if (code == DesignCode.SBC) "SBC 304-CR-18" else "ACI 318"} 6.2.5a for a column not braced " +
                    "against sidesway. The code does not refuse the column: a sway column's second-order effect is a " +
                    "story magnifier under 6.6.4.6.2, and this page has no story, so it cannot form one and the member " +
                    "is not designed here. A column within the 6.2.5 limit is designed on this page; to bring this one " +
                    "inside it, increase the section or shorten the effective length, or design the frame on the " +
                    "frames page, which models the story and performs the second-order check."
            )
            return ColumnDesignResult(
                columnWidth = b, columnDepth = t, totalHeight = H,
                clearHeightIn = Ho_in, clearHeightOut = Ho_out,
                fcu = fcu, fy = fy, Pu = Pu, MextIn = MextIn, MextOut = MextOut,
                isBraced = isBraced, topCond = topCond, botCond = botCond,
                beamDepthIn = beamDepthIn, beamDepthOut = beamDepthOut, cover = cover,
                designCode = code, KfactorIn = K_in, KfactorOut = K_out,
                lambdaIn = lambdaIn, lambdaOut = lambdaOut, lambdaMax = lambdaMax,
                lambdaLimitShort = limitShort, lambdaLimitLong = limitLong,
                columnClassification = classification,
                deflectionIn = 0.0, deflectionOut = 0.0, MaddIn = 0.0, MaddOut = 0.0,
                MdesIn = 0.0, MdesOut = 0.0, eccentricityIn = 0.0, eccentricityOut = 0.0,
                Phi = 0.0, alphaFactor = 0.0, Pu0 = 0.0, axialCapacity = 0.0,
                utilizationRatio = 0.0, AsRequired = 0.0, AsMin = 0.0, AsMax = 0.0,
                AsProvided = 0.0, rhoActual = 0.0, rhoMin = 0.0, rhoMax = 0.0,
                finalBars = "", finalBarCount = 0, finalBarDia = 0,
                tieSpacingMax = 0.0, tieSpacingDense = 0.0, tieSpacingNormal = 0.0,
                condensationZoneLength = 0.0,
                isSafe = false, calculationSteps = steps_s, warnings = warnings, codeNotes = codeNotes
            )
        }

        // ===== STEP 3: Additional Moment (Long Columns) =====
        stepNum++
        val slenderResults = when {
            classification == "Short" -> {
                steps_s.add(CalculationStep(
                    stepNum, "Additional Moment (Short Column)",
                    codeReference = when (code) {
                        DesignCode.ECP -> "ECP 203 6-4-5"
                        DesignCode.SBC -> "SBC 304-CR-18 6.2.5, 6.2.6"
                        DesignCode.ACI -> "ACI 318 6.2.5, 6.2.6"
                    },
                    formula = if (code == DesignCode.ECP) "Short column: M_add = 0 (no P-Delta effect)"
                              else "kl/r within the 6.2.5 limit: no second-order check is required (6.2.6)",
                    formulaWithValues = "M_des_in = M_ext_in = ${String.format("%.2f", MextIn)} kN.m\nM_des_out = M_ext_out = ${String.format("%.2f", MextOut)} kN.m",
                    result = if (code == DesignCode.ECP) "No additional moment needed for short column."
                             else "No magnifier applied: kl/r is within the 6.2.5 limit, so 6.2.6 does not require a second-order check.",
                    unit = "kN.m",
                    status = StepStatus.CALCULATION
                ))
                SlenderDesign(0.0, 0.0, 0.0, 0.0, MextIn, MextOut)
            }
            code != DesignCode.ECP -> {
                // SBC 304-CR-18 / ACI 318 6.6.4.5, the nonsway moment magnifier, taken from FrameColumnDesigner so the
                // two pages cannot hold different versions of it: delta = Cm/(1 - Pu/(0.75 Pc)) >= 1 (6.6.4.5.2),
                // Mc = delta M2 (6.6.4.5.1), M2 not less than Pu(15 + 0.03h) (6.6.4.5.4), Pc = pi^2 (EI)eff / (k lu)^2
                // (6.6.4.4.2), (EI)eff per 6.6.4.4.4b.
                // Two inputs the page does not carry are taken at the clause's own conservative bounds, not at a
                // convenient value: Cm = 1.0 (6.6.4.5.3b) is the largest factor the clause permits, and beta_dns = 1.0
                // gives the smallest (EI)eff. Both errors therefore point at more moment, never less. Cm would tighten
                // with a transverse-load flag or a signed M1/M2, and beta_dns with the sustained share of the axial load.
                // Ise is formed from 1 percent of Ag, the least steel the code requires, so (EI)eff is the smallest it
                // can be for this section and delta the largest.
                val asAssumed = 0.01 * b * t
                val deltaIn = FrameColumnDesigner.aciMagnifier(Pu, K_in * Ho_in, fcu, b, t, asAssumed)
                val deltaOut = FrameColumnDesigner.aciMagnifier(Pu, K_out * Ho_out, fcu, t, b, asAssumed)
                val m2minIn = Pu * (15.0 + 0.03 * t) / 1000.0
                val m2minOut = Pu * (15.0 + 0.03 * b) / 1000.0
                val m2In = max(MextIn, m2minIn)
                val m2Out = max(MextOut, m2minOut)
                if (!deltaIn.isFinite() || !deltaOut.isFinite()) {
                    warnings.add(
                        "Pu = $Pu kN is not below 0.75 Pc for this section and effective length: 6.6.4.5.2 gives no " +
                            "finite magnifier, so no second-order moment can be formed and the member is not designed here."
                    )
                    return ColumnDesignResult(
                        columnWidth = b, columnDepth = t, totalHeight = H,
                        clearHeightIn = Ho_in, clearHeightOut = Ho_out,
                        fcu = fcu, fy = fy, Pu = Pu, MextIn = MextIn, MextOut = MextOut,
                        isBraced = isBraced, topCond = topCond, botCond = botCond,
                        beamDepthIn = beamDepthIn, beamDepthOut = beamDepthOut, cover = cover,
                        designCode = code, KfactorIn = K_in, KfactorOut = K_out,
                        lambdaIn = lambdaIn, lambdaOut = lambdaOut, lambdaMax = lambdaMax,
                        lambdaLimitShort = limitShort, lambdaLimitLong = limitLong,
                        columnClassification = classification,
                        deflectionIn = 0.0, deflectionOut = 0.0, MaddIn = 0.0, MaddOut = 0.0,
                        MdesIn = 0.0, MdesOut = 0.0, eccentricityIn = 0.0, eccentricityOut = 0.0,
                        Phi = 0.0, alphaFactor = 0.0, Pu0 = 0.0, axialCapacity = 0.0,
                        utilizationRatio = 0.0, AsRequired = 0.0, AsMin = 0.0, AsMax = 0.0,
                        AsProvided = 0.0, rhoActual = 0.0, rhoMin = 0.0, rhoMax = 0.0,
                        finalBars = "", finalBarCount = 0, finalBarDia = 0,
                        tieSpacingMax = 0.0, tieSpacingDense = 0.0, tieSpacingNormal = 0.0,
                        condensationZoneLength = 0.0,
                        isSafe = false, calculationSteps = steps_s, warnings = warnings, codeNotes = codeNotes
                    )
                }
                val mDesIn = m2In * deltaIn
                val mDesOut = m2Out * deltaOut
                steps_s.add(CalculationStep(
                    stepNum, "Second-Order Moment (Nonsway Magnifier, 6.6.4.5)",
                    codeReference = if (code == DesignCode.SBC) "SBC 304-CR-18 6.6.4.5" else "ACI 318 6.6.4.5",
                    formula = "Mc = delta M2 (6.6.4.5.1); delta = Cm/(1 - Pu/(0.75 Pc)) >= 1 (6.6.4.5.2); " +
                        "M2 not less than Pu(15 + 0.03h) (6.6.4.5.4); Pc = pi^2 (EI)eff/(k lu)^2 (6.6.4.4.2)",
                    formulaWithValues = "Cm = 1.0 (6.6.4.5.3b: the largest factor the clause permits), " +
                        "beta_dns = 1.0 (smallest (EI)eff): both taken at the conservative bound, so the error is towards " +
                        "more moment. Cm would tighten with a transverse-load flag or a signed M1/M2, beta_dns with the " +
                        "sustained share of the axial load.\n" +
                        "M2,min_in = $Pu x (15 + 0.03 x ${String.format("%.0f", t)}) = ${String.format("%.2f", m2minIn)} kN.m, " +
                        "M2_in = ${String.format("%.2f", m2In)} kN.m; M2,min_out = ${String.format("%.2f", m2minOut)} kN.m, " +
                        "M2_out = ${String.format("%.2f", m2Out)} kN.m\n" +
                        "delta_in = ${String.format("%.3f", deltaIn)}, delta_out = ${String.format("%.3f", deltaOut)}\n" +
                        "M_des_in = ${String.format("%.2f", m2In)} x ${String.format("%.3f", deltaIn)} = ${String.format("%.2f", mDesIn)} kN.m\n" +
                        "M_des_out = ${String.format("%.2f", m2Out)} x ${String.format("%.3f", deltaOut)} = ${String.format("%.2f", mDesOut)} kN.m",
                    result = "Second-order moments: M_des_in = ${String.format("%.2f", mDesIn)} kN.m, " +
                        "M_des_out = ${String.format("%.2f", mDesOut)} kN.m (magnified by 6.6.4.5)",
                    unit = "kN.m"
                ))
                SlenderDesign(0.0, 0.0, mDesIn - MextIn, mDesOut - MextOut, mDesIn, mDesOut)
            }
            else -> {
                // δ = (λ² * dimension) / 2000  (dimension in meters)
                val deflIn = (lambdaIn.pow(2) * (t / 1000.0)) / 2000.0
                val deflOut = (lambdaOut.pow(2) * (b / 1000.0)) / 2000.0
                val mAddIn = Pu * deflIn
                val mAddOut = Pu * deflOut
                val mDesIn = MextIn + mAddIn
                val mDesOut = MextOut + mAddOut
                steps_s.add(CalculationStep(
                    stepNum, "Additional Moment (Long Column - P-Delta)",
                    codeReference = when(code) { DesignCode.ECP -> "ECP 203 §9-4-2"; else -> "ACI 318 §6.6.4" },
                    formula = "delta = (lambda^2 * dimension) / 2000\nM_add = Pu * delta",
                    formulaWithValues = "defl_in = (${String.format("%.2f", lambdaIn)}^2 * ${(t/1000.0)}) / 2000 = ${String.format("%.4f", deflIn)} m\n" +
                        "defl_out = (${String.format("%.2f", lambdaOut)}^2 * ${(b/1000.0)}) / 2000 = ${String.format("%.4f", deflOut)} m\n" +
                        "M_add_in = $Pu * ${String.format("%.4f", deflIn)} = ${String.format("%.2f", mAddIn)} kN.m\n" +
                        "M_add_out = $Pu * ${String.format("%.4f", deflOut)} = ${String.format("%.2f", mAddOut)} kN.m\n" +
                        "M_des_in = ${String.format("%.2f", MextIn)} + ${String.format("%.2f", mAddIn)} = ${String.format("%.2f", mDesIn)} kN.m\n" +
                        "M_des_out = ${String.format("%.2f", MextOut)} + ${String.format("%.2f", mAddOut)} = ${String.format("%.2f", mDesOut)} kN.m",
                    result = "M_add_in = ${String.format("%.2f", mAddIn)} kN.m, M_add_out = ${String.format("%.2f", mAddOut)} kN.m",
                    unit = "kN.m"
                ))
                SlenderDesign(deflIn, deflOut, mAddIn, mAddOut, mDesIn, mDesOut)
            }
        }

        val deflIn = slenderResults.deflIn
        val deflOut = slenderResults.deflOut
        val mAddIn = slenderResults.MaddIn
        val mAddOut = slenderResults.MaddOut
        val MdesIn = slenderResults.MdesIn
        val MdesOut = slenderResults.MdesOut

        val eccIn = if (Pu > 0) (MdesIn * 1000.0) / (Pu * 1000.0) * 1000.0 else 0.0
        val eccOut = if (Pu > 0) (MdesOut * 1000.0) / (Pu * 1000.0) * 1000.0 else 0.0

        // ===== STEP 4: Design (Axial + Biaxial) =====
        stepNum++
        val d = t - cover - 10.0  // effective depth
        val d_prime = cover + 10.0  // to compression steel
        val Pu_N = Pu * 1000.0
        val MdesIn_Nmm = MdesIn * 1e6
        val MdesOut_Nmm = MdesOut * 1e6

        var ecpPmSafe = true
        var ecpAxialInDomain = true
        val reinf = when (code) {
            DesignCode.ECP -> {
                // Steel from the P-M interaction of the section at the design moments (ECP 203-2025
                // Table 4-1 stress block, fy/gs inside the diagram; Eq 4-12-a as the axial limit). The
                // previous expression divided fy by gamma_s inside Eq 4-12-a (0.67 fy already carries it)
                // and amplified the load by an unsourced 1 + 2e/d. In-plane moment acts across t, out-of-plane across b.
                val ecpPm = com.civileg.app.domain.calculations.ecp.ECPColumn().calculateReinforcement(
                    fcu, fy, b, t, Pu, MdesIn, MdesOut, LoadCombination.DEAD_LIVE)
                ecpPmSafe = ecpPm.isSafe
                // ECPColumn lists the Eq 4-12-a note only when e <= max(0.05 t, 20 mm); the same domain gates the equation text below.
                ecpAxialInDomain = ecpPm.codeNotes.contains(com.civileg.app.domain.entities.CodeReference.ECP.COLUMN_AXIAL)
                val asReqCalc = ecpPm.astRequired
                // ECP 203-2025 p.6-55 (PDF 246). ASSUMPTION: required concrete area = Ag (no calculated area in app).
                val asMinECP = EcpColumnRules.minSteelArea(ag, ag, classification == "Long", lambdaB = lambdaMax)
                // Max: 4% middle (no position input yet), 5% edge, 6% corner, 8% only at laps
                val asMaxECP = EcpColumnRules.maxSteelRatio(EcpColumnRules.Position.MIDDLE) * ag
                val asReqFinal = max(asMinECP, asReqCalc)
                val asProv = calculateBarSelection(asReqFinal, preferredDia, min(b, t), 4)
                val actualAs = asProv.second
                // The "P-M interaction" row reports the Table 4-1 interaction verdict at the bars THIS screen
                // provides, not ECPColumn's composite isSafe, which also folds in its own stricter perimeter
                // layout rule (fit is checked here separately as "Bars fit in section") and its axial limit
                // (checked here as "Axial Capacity"). The diagram search inside ECPColumn found a steel area
                // that carries the design moment unless it reported the section cannot carry; provided steel
                // at or above that area means the interaction capacity covers (Pu, Mdes).
                ecpPmSafe = ecpPm.isSafe || (ecpPm.warnings.none { it.startsWith("Section cannot carry") } && actualAs >= ecpPm.astRequired - 1e-9)
                // Recalculate capacity
                val pu0 = (0.35 * fcu * (ag - actualAs) + 0.67 * minOf(fy, 420.0) * actualAs) / 1000.0
                ReinforcementReq(asReqFinal, 0.0, 0.0, pu0, asMinECP, asMaxECP, asMinECP/ag*100, 4.0, actualAs/ag*100, asProv)
            }
            else -> {
                val fcPrime = fcu * 0.8
                val phiVal = 0.65
                val alphaVal = 0.80
                // Simplified: Pu/(phi*alpha) with moment
                val e = max(eccIn, eccOut) / 1000.0
                val eRatio = e / d
                val magnification = 1.0 + 2.0 * eRatio.coerceIn(0.0, 1.0)
                val Pu_eff = Pu_N * magnification
                val asReqCalc = max(0.0, (Pu_eff / (alphaVal * phiVal) - 0.85 * fcPrime * ag) / (fy - 0.85 * fcPrime))
                val asMinACI = when(classification) {
                    "Long" -> ((0.25 + 0.05 * lambdaMax) / 100.0) * ag
                    else -> 0.01 * ag
                }
                val asMaxACI = 0.08 * ag
                val asReqFinal = max(asMinACI, asReqCalc)
                val asProv = calculateBarSelection(asReqFinal, preferredDia, min(b, t), 4)
                val actualAs = asProv.second
                val pu0 = (alphaVal * phiVal * (0.85 * fcPrime * (ag - actualAs) + fy * actualAs)) / 1000.0
                ReinforcementReq(asReqFinal, phiVal, alphaVal, pu0, asMinACI, asMaxACI, asMinACI/ag*100, 8.0, actualAs/ag*100, asProv)
            }
        }

        val AsReq = reinf.asReq
        val phi = reinf.phi
        val alpha = reinf.alpha
        val capacity = reinf.capacity
        val asMin = reinf.asMin
        val asMax = reinf.asMax
        val rhoMin = reinf.rhoMin
        val rhoMax = reinf.rhoMax
        val pu0 = reinf.pu0
        val asProv = reinf.asProv

        steps_s.add(CalculationStep(
            stepNum, "Reinforcement Design",
            codeReference = when(code) { DesignCode.ECP -> "ECP 203 §7-9"; DesignCode.ACI -> "ACI 318 §10.6"; else -> "SBC 304" },
            formula = when(code) {
                DesignCode.ECP -> if (ecpAxialInDomain) "As from P-M interaction at (Pu, Mdes); Pu0 = 0.35*fcu*(Ag-As) + 0.67*fy*As (Eq 4-12-a)" else "As from P-M interaction at (Pu, Mdes); e > max(0.05t, 20 mm): the axial formula does not apply"
                else -> "As = (Pu/(phi*alpha) - 0.85*f'c*Ag) / (f'y - 0.85*f'c)"
            },
            formulaWithValues = "As_req = ${String.format("%.1f", AsReq)} mm^2\n" +
                "As_min = ${String.format("%.1f", asMin)} mm^2 (${String.format("%.2f", rhoMin)}%)\n" +
                "As_max = ${String.format(".1f", asMax)} mm^2 ($rhoMax%)\n" +
                "As_provided = ${String.format(".1f", asProv.second)} mm^2 = ${asProv.first}",
            result = "As = ${asProv.first}, rho = ${String.format("%.2f", asProv.second/ag*100)}%",
            unit = "mm^2"
        ))

        // ===== STEP 5: Tie/Stirrup Design =====
        stepNum++
        val tieD = 8
        // One spacing over the full clear height. ECP 203-2025 6-4-7 (ز), gives only
        // s <= min(15 x smallest longitudinal bar, 200 mm) for ordinary columns, with no end-zone
        // densification; SBC 304-CR-18 25.7.2.1 (b), gives s <= min(16 db, 48 dt,
        // smallest dimension). The former end zones (s/2 over min(dimension, 0.15 H)) had no clause
        // in either code and are removed.
        val sMax = when(code) {
            DesignCode.ECP -> EcpColumnRules.tieMaxSpacing(preferredDia.toDouble()) // 6-4-7 (ز): min(15 db, 200)
            else -> minOf(16.0 * preferredDia, 48.0 * tieD, min(b, t))              // 25.7.2.1 (b)
        }
        val nTies = ceil(H / sMax).toInt() + 1
        val tieDesc = "${nTies}x${sMax.toInt()}mm c/c"
        val tieWeight = nTies * 2.0 * ((b - 2*cover) + (t - 2*cover)) / 1000.0 * (tieD.toDouble().pow(2) / 162.0)

        steps_s.add(CalculationStep(
            stepNum, "Tie/Stirrup Design",
            codeReference = when(code) { DesignCode.ECP -> "ECP 203-2025 6-4-7 (ز)"; else -> "SBC 304-CR-18 25.7.2.1" },
            formula = when(code) { DesignCode.ECP -> "s <= min(200, 15*db)  [ECP 203-2025 6-4-7 (ز)]"; else -> "s <= min(16*db, 48*dt, min(b,t))  [SBC 304 25.7.2.1]" },
            formulaWithValues = "s_max = $sMax mm over the full height\nTies = $nTies\nTie weight = ${String.format("%.1f", tieWeight)} kg",
            result = tieDesc, unit = "-"
        ))

        // ===== STEP 6: Verification =====
        stepNum++
        val safetyChecks = mutableListOf<SafetyCheckItem>()
        val util = (Pu / capacity).coerceIn(0.0, 1.5)
        safetyChecks.add(SafetyCheckItem("Axial Capacity", Pu, capacity, "kN", capacity >= Pu, when(code) { DesignCode.ECP -> "ECP 203 §7-9"; else -> "ACI 318" }))
        safetyChecks.add(SafetyCheckItem("Min Reinforcement", asProv.second/ag*100, rhoMin, "%", asProv.second >= asMin))
        safetyChecks.add(SafetyCheckItem("Max Reinforcement", asProv.second/ag*100, rhoMax, "%", asProv.second/ag*100 <= rhoMax))
        val barCountProvided = (asProv.second / (PI * preferredDia.toDouble().pow(2) / 4.0)).roundToInt()
        val barsFit = barCountProvided <= maxBarsFitting(preferredDia, min(b, t))
        safetyChecks.add(SafetyCheckItem("Provided steel >= required", asProv.second, AsReq, "mm2", asProv.second >= AsReq - 1e-6))
        safetyChecks.add(SafetyCheckItem("Bars fit in section", barCountProvided.toDouble(), maxBarsFitting(preferredDia, min(b, t)).toDouble(), "bars", barsFit))
        if (code == DesignCode.ECP) safetyChecks.add(SafetyCheckItem("P-M interaction", Pu, capacity, "kN", ecpPmSafe, "ECP 203-2025 Table 4-1"))
        safetyChecks.add(SafetyCheckItem("Slenderness", lambdaMax, limitLong, "", lambdaMax <= limitLong, when(code) { DesignCode.ECP -> "ECP 203 §9-4"; else -> "ACI 318 §6.2" }))

        val vol = ag * H / 1e9
        val barArea = PI * preferredDia.toDouble().pow(2) / 4.0
        val barCount = (asProv.second / barArea).roundToInt()
        val mainWt = barCount * (H / 1000.0) * (preferredDia.toDouble().pow(2) / 162.0)
        val totalWt = (mainWt + tieWeight) * 1.05
        codeNotes.add(when(code) { DesignCode.ECP -> "ECP 203-2025"; DesignCode.ACI -> "ACI 318 (rows from SBC 304-CR-18 text)"; else -> "SBC 304-CR-18" })

        steps_s.add(CalculationStep(
            stepNum, "Verification & Summary",
            formula = "Check all safety criteria",
            formulaWithValues = "Pn0 = ${String.format("%.1f", capacity)} kN >= Pu = ${String.format("%.1f", Pu)} kN -> ${if(capacity >= Pu) "PASS" else "FAIL"}\n" +
                "Utilization = ${String.format("%.1f", util*100)}%\n" +
                "Concrete = ${String.format("%.3f", vol)} m3, Steel = ${String.format("%.1f", totalWt)} kg",
            result = "${if(capacity >= Pu) "SAFE" else "UNSAFE"}",
            isPass = capacity >= Pu,
            status = if (capacity >= Pu) StepStatus.CHECK_PASS else StepStatus.CHECK_FAIL
        ))

        return ColumnDesignResult(
            columnWidth = b, columnDepth = t, totalHeight = H,
            clearHeightIn = Ho_in, clearHeightOut = Ho_out,
            fcu = fcu, fy = fy, Pu = Pu, MextIn = MextIn, MextOut = MextOut,
            isBraced = isBraced, topCond = topCond, botCond = botCond,
            beamDepthIn = beamDepthIn, beamDepthOut = beamDepthOut, cover = cover,
            designCode = code, KfactorIn = K_in, KfactorOut = K_out,
            lambdaIn = lambdaIn, lambdaOut = lambdaOut, lambdaMax = lambdaMax,
            lambdaLimitShort = limitShort, lambdaLimitLong = limitLong,
            columnClassification = classification,
            deflectionIn = deflIn, deflectionOut = deflOut,
            MaddIn = mAddIn, MaddOut = mAddOut,
            MdesIn = MdesIn, MdesOut = MdesOut,
            eccentricityIn = eccIn, eccentricityOut = eccOut,
            Phi = phi, alphaFactor = alpha, Pu0 = pu0, axialCapacity = capacity,
            utilizationRatio = util, AsRequired = AsReq, AsMin = asMin, AsMax = asMax,
            AsProvided = asProv.second, rhoActual = asProv.second/ag*100,
            rhoMin = rhoMin, rhoMax = rhoMax,
            finalBars = asProv.first, finalBarCount = barCount, finalBarDia = preferredDia,
            rebarAlternatives = listOf(12,14,16,18,20,22,25).map { d ->
                val a = PI * d.toDouble().pow(2) / 4.0
                RebarAlternative(ceil(AsReq / a).toInt().coerceAtLeast(4), d, a, "${ceil(AsReq/a).toInt().coerceAtLeast(4)}Ø$d")
            },
            tieDia = tieD, tieSpacingMax = sMax, tieSpacingDense = sMax,
            tieSpacingNormal = sMax, condensationZoneLength = 0.0,
            tieDescription = tieDesc, tieWeightKg = tieWeight,
            isSafe = capacity >= Pu && safetyChecks.all { it.isSafe }, safetyChecks = safetyChecks,
            warnings = warnings, codeNotes = codeNotes,
            concreteVolume = vol, steelWeight = totalWt,
            calculationSteps = steps_s
        )
    }

    /** Bars are never capped: when they do not fit the section the "Bars fit" check fails (see [barsFit]). */
    private fun calculateBarSelection(asReq: Double, preferredDia: Int, minSide: Double, minBars: Int): Pair<String, Double> {
        val areaOne = PI * preferredDia.toDouble().pow(2) / 4.0
        val n = ceil(asReq / areaOne).toInt().coerceAtLeast(minBars)
        return Pair("${n}Ø$preferredDia", n * areaOne)
    }

    /** Largest bar count that fits the section with 50 mm cover and clear spacing of one bar diameter along the faces. */
    private fun maxBarsFitting(preferredDia: Int, minSide: Double): Int {
        val usable = minSide - 2.0 * 50.0 - preferredDia
        val maxBarsPerSide = (usable / (preferredDia * 2.0)).toInt().coerceAtLeast(1)
        return 2 * (maxBarsPerSide + 1)
    }
}
