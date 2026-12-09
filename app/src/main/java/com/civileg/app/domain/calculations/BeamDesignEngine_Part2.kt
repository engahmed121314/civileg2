// NOTE: not referenced by any production code in app/src/main (only tests use it); the live beam path is CalculatorEngine.designBeam -> ECPBeam/ACIBeam/SBCBeam. Not deleted pending a compile check.
package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.entities.*
import com.civileg.app.domain.calculations.beam.RcDevelopmentLength
import kotlin.math.*

/**
 * Part 2 of BeamDesignEngine - Shear, Torsion, Deflection, Crack Width, Development Length
 * These helper functions are called from BeamDesignEngine.designBeam()
 */
object BeamDesignEnginePart2 {

    private const val GAMMA_C_ECP = 1.5
    private const val GAMMA_S_ECP = 1.15
    private const val BETA_WHITNEY = 0.8
    private const val PHI_SHEAR_ACI = 0.75
    private const val PI = 3.141592653589793

    // ==================== SHEAR DESIGN ====================

    data class ShearDesignResult(
        val vc: Double, val vcFormula: String,
        val maxStress: Double, val appliedStress: Double,
        val vs: Double, val avRequired: Double, val avProvided: Double,
        val stirrupDia: Int, val legs: Int,
        val spacingSupport: Double, val spacingMidspan: Double,
        val condensationZone: Double,
        val avMin: Double, val maxSpacing: Double, val minSpacing: Double,
        val steps: List<CalculationStep>,
        val warnings: List<String>, val codeNotes: List<String>,
        /** False when even Ø12 (2 legs) at 75 mm does not carry the shear: the section must grow. */
        val stirrupsAdequate: Boolean = true
    )

    fun designShear(
        b: Double, d: Double, vu: Double,
        fcu: Double, fy: Double,
        code: DesignCode, span: Double
    ): ShearDesignResult {
        // ── InputGuard (ADR-010) ──
        InputGuard.positive("b", b)
        InputGuard.positive("d", d)
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("span", span)
        InputGuard.nonNegative("vu", vu)

        val steps = mutableListOf<CalculationStep>()
        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()

        // Shear stress at critical section (at d from face of support)
        val qu = (vu * 1000.0) / (b * d) // MPa

        // One shear core per code (BeamShearCore): ECP 203-2025 0.16/0.12 model, ACI/SBC phi-corrected Vc/Vs.
        val lim = BeamShearCore.limits(code, fcu, fy)
        val vc = lim.concreteStress
        val vcFormula = lim.formulaText
        val quMax = lim.quMax

        steps.add(CalculationStep(
            1, "Shear Design",
            codeReference = lim.reference,
            formula = "qu = Vu/(b×d), qcu = concrete capacity, qu,max = max allowed",
            formulaWithValues = "qu = ${String.format("%.1f", vu)}×1000/($b × ${String.format("%.0f", d)}) = ${String.format("%.3f", qu)} MPa\n$vcFormula\nqu,max = ${String.format("%.3f", quMax)} MPa",
            result = "qu = ${String.format("%.3f", qu)} MPa ${if (qu <= lim.noStirrupLimit) "≤ ${String.format("%.3f", lim.noStirrupLimit)} MPa → No calculated stirrups (minimum only)" else if (qu <= quMax) "→ Stirrups required" else "> qu,max → SECTION TOO SMALL"}",
            unit = "MPa",
            isPass = qu <= quMax,
            status = if (qu <= quMax) StepStatus.CALCULATION else StepStatus.CHECK_FAIL
        ))

        // Stirrup design
        var vs = 0.0
        var avRequired = 0.0
        var stirrupDia = 8
        var spacingSupport = 200.0
        var spacingMidspan = 250.0
        // ECP: b >= 400 mm takes at least 4 legs with leg spacing <= 250 mm (same rule as ECPBeam.kt); ACI/SBC keep 2 legs.
        val legs = BeamShearCore.legs(code, b)
        var stirrupsAdequate = true
        // Minimum stirrup steel, mm2 per mm of length. ECP: Eq 4-40, mu_st,min = max(0.4/fy, floor) on characteristic fy (floors 0.15% for fy <= 280, else 0.10%).
        // ACI/SBC: the repo's existing 0.062 sqrt(f'c) b / fy, not re-verified here.
        val avMin = when(code) {
            DesignCode.ECP -> maxOf(0.4 / fy, if (fy <= 280.0) 0.0015 else 0.0010) * b
            else -> 0.062 * sqrt(fcu * 0.8) * b / fy
        }
        // ECP: s <= 200 mm, clause 4-2-2-1-6(و) (QA-verified; not d/2). ACI/SBC cap unchanged and unverified in-repo.
        val maxSpacingCap = if (code == DesignCode.ECP) 200.0 else minOf(d / 2.0, 300.0)

        // Smallest of 8, 10, 12 mm whose governing spacing is at least 75 mm. Governing spacing = the smaller of the spacing the shear
        // needs (Av fyd / (vs b)) and the spacing at which the chosen stirrup just gives the minimum steel (Av / avMin); then rounded
        // down to 25 mm and capped at the maximum spacing.
        val calculated = qu > lim.noStirrupLimit
        if (calculated) {
            vs = BeamShearCore.stirrupStress(code, qu, fcu)
            avRequired = vs * b / lim.fyd * maxSpacingCap // mm2 within the spacing cap
        }
        var chosen = false
        for (dia in intArrayOf(8, 10, 12)) {
            val av = legs * PI * dia.toDouble().pow(2) / 4.0
            val sShear = if (calculated) BeamShearCore.requiredSpacing(av, vs, b, lim.fyd) else Double.POSITIVE_INFINITY
            val raw = minOf(sShear, av / avMin)
            if (raw >= 75.0 || dia == 12) {
                stirrupDia = dia
                spacingSupport = max(75.0, floor(minOf(raw, maxSpacingCap) / 25.0) * 25.0)
                if (raw < 75.0) stirrupsAdequate = false
                chosen = true
                break
            }
        }
        check(chosen)
        if (!stirrupsAdequate) warnings.add("Required stirrup spacing (shear or minimum stirrup steel) is below 75 mm even with Ø12 ($legs legs): increase the section")

        // Midspan spacing (reduced shear at midspan for SS/FH)
        val limitMid = if (code == DesignCode.ECP) 250.0 else 300.0
        spacingMidspan = minOf(spacingSupport * 1.5, limitMid)
        spacingMidspan = floor(spacingMidspan / 25.0) * 25.0

        val condensationZone = minOf(d, span / 4.0 * 1000.0) // d or L/4
        val avProvided = legs * PI * stirrupDia.toDouble().pow(2) / 4.0
        val maxSpacing = maxSpacingCap
        val minSpacing = maxOf(75.0, if (code == DesignCode.SBC) 100.0 else 75.0)

        val stirrupDesc = "${ceil(span*1000.0/spacingSupport).toInt()}Ø$stirrupDia @ ${spacingSupport.toInt()}mm c/c"
        codeNotes.add(lim.reference)

        steps.add(CalculationStep(
            2, "Stirrup Design",
            formula = lim.stirrupFormula,
            formulaWithValues = "Stirrups: $stirrupDesc\nAv = $legs×Ø$stirrupDia = ${String.format("%.1f", avProvided)} mm²\nAv/min = ${String.format("%.2f", avMin)} mm²/mm",
            result = "Support zone: Ø$stirrupDia @ ${spacingSupport.toInt()}mm c/c\nMidspan: Ø$stirrupDia @ ${spacingMidspan.toInt()}mm c/c\nCondensation zone: ${String.format("%.0f", condensationZone)}mm from supports",
            unit = "mm"
        ))

        if (qu > quMax) warnings.add("Shear stress exceeds maximum - increase section")

        return ShearDesignResult(
            vc = vc, vcFormula = vcFormula, maxStress = quMax, appliedStress = qu,
            vs = vs, avRequired = avRequired, avProvided = avProvided,
            stirrupDia = stirrupDia, legs = legs,
            spacingSupport = spacingSupport, spacingMidspan = spacingMidspan,
            condensationZone = condensationZone,
            avMin = avMin, maxSpacing = maxSpacing, minSpacing = minSpacing,
            steps = steps, warnings = warnings, codeNotes = codeNotes,
            stirrupsAdequate = stirrupsAdequate
        )
    }

    // ==================== TORSION DESIGN ====================

    data class TorsionDesignResult(
        val threshold: Double = 0.0,
        val combinedStress: Double = 0.0, val combinedCapacity: Double = 0.0,
        val isSafe: Boolean = true,
        val reinforcementDesc: String = "",
        val stirrupSpacing: Double = 0.0,
        val longitudinalAs: Double = 0.0,
        val longitudinalBarsDesc: String = "",
        val steps: List<CalculationStep> = emptyList()
    )

    fun designTorsion(
        b: Double, h: Double, d: Double,
        Tu: Double, Vu: Double,
        fcu: Double, fy: Double,
        code: DesignCode, cover: Double
    ): TorsionDesignResult {
        // ── InputGuard (ADR-010) ──
        InputGuard.positive("b", b)
        InputGuard.positive("h", h)
        InputGuard.positive("d", d)
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.nonNegative("Tu", Tu)
        InputGuard.nonNegative("Vu", Vu)
        InputGuard.nonNegative("cover", cover)

        if (code == DesignCode.ECP) return designTorsionEcp(b, h, d, Tu, Vu, fcu, fy, cover)

        val steps = mutableListOf<CalculationStep>()

        // Torsional threshold (below which torsion can be neglected)
        val TuTh = when(code) {
            DesignCode.ECP -> 0.083 * sqrt(fcu / GAMMA_C_ECP) * b * b * d / 1e6 // kN.m
            else -> 0.083 * sqrt(fcu * 0.8) * b * b * d / 1e6 * 0.75
        }

        if (Tu <= TuTh) {
            steps.add(CalculationStep(
                1, "Torsion Check",
                formula = "Tu,th = 0.083√(f'cu/γc)×b²×d / 10⁶",
                formulaWithValues = "Tu,th = ${String.format("%.3f", TuTh)} kN.m ≥ Tu = ${String.format("%.3f", Tu)} kN.m → Torsion neglected",
                result = "No torsion design needed",
                unit = "kN.m",
                status = StepStatus.INFO
            ))
            return TorsionDesignResult(threshold = TuTh, steps = steps)
        }

        // Combined shear + torsion
        val vt = Tu * 1e6 * 2.0 / (b * b * (d - cover)) // torsional shear stress
        val qu = Vu * 1000.0 / (b * d)
        val combined = qu + vt
        val capacity = when(code) {
            DesignCode.ECP -> 0.7 * sqrt(fcu / GAMMA_C_ECP)
            else -> 0.5 * sqrt(fcu * 0.8)
        }

        // Torsional reinforcement
        val Aoh = (b - 2*cover) * (d - 2*cover) // area inside stirrups
        val Ao = 0.85 * Aoh
        val theta = 45.0 // degrees
        // FIX: Use code-appropriate steel stress for torsion (ECP uses fy/γs, ACI uses fy directly with φ)
        val fsTorsion = when(code) { DesignCode.ECP -> fy / GAMMA_S_ECP else -> fy }
        val AtOverS = (Tu * 1e6) / (2.0 * Ao * fsTorsion * sin(theta * PI / 180.0))
        val Al = (AtOverS * 2.0 * (b + d) * fsTorsion) / fsTorsion
        val stirrupSpacingTorsion = (PI * 8.0.pow(2) / 4.0) / AtOverS
        val clampedSpacing = maxOf(75.0, minOf(stirrupSpacingTorsion, b / 4.0, 200.0))

        val longBarCount = max(4, ceil(Al / (PI * 12.0.pow(2) / 4.0)).toInt())
        val longBarDia = 12

        steps.add(CalculationStep(
            1, "Torsion Design",
            codeReference = when(code) { DesignCode.ECP -> "ECP 203 §4-2-7" else -> "ACI 318 §22.7" },
            formula = "τt + τv ≤ τmax\nAt/s = Tu/(2×Ao×fs×sinθ)\nAl = At/s × 2×(b+d)×(fs_t/fs_l)",
            formulaWithValues = "τv = ${String.format("%.3f", qu)} MPa\nτt = ${String.format("%.3f", vt)} MPa\nτv + τt = ${String.format("%.3f", combined)} MPa ≤ ${String.format("%.3f", capacity)} MPa → ${if (combined <= capacity) "OK" else "FAIL"}",
            result = "Torsion stirrups: additional legs required\nLongitudinal torsion: ${longBarCount}Ø${longBarDia}",
            unit = "MPa",
            isPass = combined <= capacity,
            status = if (combined <= capacity) StepStatus.CHECK_PASS else StepStatus.CHECK_FAIL
        ))

        return TorsionDesignResult(
            threshold = TuTh, combinedStress = combined, combinedCapacity = capacity,
            isSafe = combined <= capacity,
            reinforcementDesc = "Additional torsional legs + ${longBarCount}Ø${longBarDia} longitudinal",
            stirrupSpacing = clampedSpacing,
            longitudinalAs = Al, longitudinalBarsDesc = "${longBarCount}Ø$longBarDia",
            steps = steps
        )
    }

    /** ECP 203-2025 4-2-3 torsion (Eq 4-27, 4-28, 4-57 to 4-63), see [com.civileg.app.domain.calculations.ecp.ECPTorsion]. */
    private fun designTorsionEcp(
        b: Double, h: Double, d: Double, Tu: Double, Vu: Double, fcu: Double, fy: Double, cover: Double
    ): TorsionDesignResult {
        val steps = mutableListOf<CalculationStep>()
        val qu = Vu * 1000.0 / (b * d)
        val r = com.civileg.app.domain.calculations.ecp.ECPTorsion.design(Tu, qu, b, h, cover, fcu, fy)
        val g = r.geometry
        val thresholdKnm = r.qtuNeglectLimit * 2.0 * g.ao * g.te / 1e6
        if (r.torsionNeglected) {
            steps.add(CalculationStep(
                1, "Torsion Check (PDF-10)",
                codeReference = "ECP 203-2025 Eq 4-57, Eq 4-28 (printed 4-43, 4-18)",
                formula = "qtu = Mtu / (2 Ao te) <= 0.06 sqrt(fcu/gc)",
                formulaWithValues = "qtu = ${String.format("%.3f", r.qtu)} N/mm2 <= ${String.format("%.3f", r.qtuNeglectLimit)} N/mm2 (Tu = ${String.format("%.3f", Tu)} kN.m, equivalent threshold ${String.format("%.3f", thresholdKnm)} kN.m) -> torsion neglected",
                result = "No torsion design needed",
                unit = "N/mm2",
                status = StepStatus.INFO
            ))
            return TorsionDesignResult(threshold = thresholdKnm, combinedStress = r.combinedStress, combinedCapacity = r.qumax, isSafe = r.combinedOk, steps = steps)
        }
        val ok = r.combinedOk
        steps.add(CalculationStep(
            1, "Torsion Design (PDF-10)",
            codeReference = "ECP 203-2025 Eq 4-57, 4-58, 4-60, 4-62, 4-63 (printed 4-43 to 4-47)",
            formula = "qtu = Mtu/(2 Ao te); sqrt(qu^2 + qtu^2) <= qu,max\nAstr/s = Mtu/(2 Ao fy,st/gs)\nAsl = (Astr/s) Ph (fy,st/fy)",
            formulaWithValues = "qu = ${String.format("%.3f", qu)}, qtu = ${String.format("%.3f", r.qtu)} N/mm2\nsqrt(qu^2 + qtu^2) = ${String.format("%.3f", r.combinedStress)} N/mm2 <= ${String.format("%.3f", r.qumax)} -> ${if (ok) "OK" else "FAIL"}\nAstr/s = ${String.format("%.4f", r.astrOverS)} mm2/mm, Asl = ${String.format("%.0f", r.aslDesign)} mm2",
            result = "Closed torsion stirrups Ø${r.stirrupDia.toInt()} @ ${String.format("%.0f", r.stirrupSpacing)} mm (one leg each, added to shear per Table 4-5)\nLongitudinal torsion: ${r.longBars}Ø${r.longDia.toInt()}",
            unit = "N/mm2",
            isPass = ok,
            status = if (ok) StepStatus.CHECK_PASS else StepStatus.CHECK_FAIL
        ))
        return TorsionDesignResult(
            threshold = thresholdKnm, combinedStress = r.combinedStress, combinedCapacity = r.qumax,
            isSafe = ok,
            reinforcementDesc = "Torsion stirrups Ø${r.stirrupDia.toInt()} @ ${String.format("%.0f", r.stirrupSpacing)} + ${r.longBars}Ø${r.longDia.toInt()} longitudinal",
            stirrupSpacing = r.stirrupSpacing,
            longitudinalAs = r.aslDesign, longitudinalBarsDesc = "${r.longBars}Ø${r.longDia.toInt()}",
            steps = steps
        )
    }

    // ==================== DEFLECTION CHECK (Enhanced Ie Method) ====================

    data class DeflectionResult(
        val Ig: Double, val Icr: Double, val Ie: Double,
        val Ec: Double, val Mcr: Double,
        val immediate: Double, val longTerm: Double, val allowable: Double,
        val basicRatio: Double, val modifiedRatio: Double,
        val ratioDesc: String,
        val steps: List<CalculationStep>
    )

    fun checkDeflection(
        b: Double, h: Double, d: Double, span: Double,
        mu: Double, fcu: Double, fy: Double,
        code: DesignCode, asProvided: Double,
        nADepth: Double
    ): DeflectionResult {
        // ── InputGuard (ADR-010) ──
        InputGuard.positive("b", b)
        InputGuard.positive("h", h)
        InputGuard.positive("d", d)
        InputGuard.positive("span", span)
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.nonNegative("mu", mu)
        InputGuard.nonNegative("asProvided", asProvided)

        val steps = mutableListOf<CalculationStep>()

        val Ec = when(code) {
            DesignCode.ECP -> 4400.0 * sqrt(fcu)
            else -> 4700.0 * sqrt(fcu * 0.8)
        }
        val Ig = b * h.pow(3) / 12.0 // gross moment of inertia

        // Cracked moment of inertia (simplified)
        val n = 200000.0 / Ec // modular ratio
        val x = nADepth // neutral axis depth from flexure design
        val Icr = b * x.pow(3) / 3.0 + n * asProvided * (d - x).pow(2) // transformed section

        // Cracking moment
        val fr = when(code) {
            DesignCode.ECP -> 0.6 * sqrt(fcu) // ECP modulus of rupture
            else -> 0.62 * sqrt(fcu * 0.8) // ACI
        }
        val yt = h / 2.0
        val Mcr = fr * Ig / yt / 1e6 // kN.m

        // Effective moment of inertia (Branson equation)
        val Ma = mu // applied moment
        val Ie = if (Ma <= Mcr) {
            Ig
        } else {
            (Mcr / Ma).pow(3) * Ig + (1.0 - (Mcr / Ma).pow(3)) * Icr
        }

        // Immediate deflection (simply supported UDL: 5wL⁴/384EI)
        val wu = mu * 8.0 / (span * span)
        val immediate = (5.0 * wu * (span * 1000.0).pow(4)) / (384.0 * Ec * Ie)

        // Long-term multiplier (creep + shrinkage)
        val longTermFactor = when(code) {
            DesignCode.ECP -> 2.0  // ECP simplified
            else -> 2.0    // ACI: λ = ξ/(1+50ρ')
        }
        val longTerm = immediate * longTermFactor

        // Allowable deflection
        val allowable = span * 1000.0 / 250.0 // L/250
        val basicRatio = when(code) {
            DesignCode.ECP -> 20.0 // SS basic L/d
            else -> 16.0  // ACI
        }
        val modifiedRatio = basicRatio * (Ie / Ig).pow(1.0/3.0)

        val ratioDesc = "L/${String.format("%.0f", span*1000.0/max(longTerm, 0.1))}"

        steps.add(CalculationStep(
            1, "Deflection Check (Enhanced Ie Method)",
            codeReference = when(code) { DesignCode.ECP -> "ECP 203 §4-2-3" else -> "ACI 318 §24.2" },
            formula = "Ig = b×h³/12, Icr (transformed section), Ie = (Mcr/Ma)³×Ig + [1-(Mcr/Ma)³]×Icr\nΔ = 5×wu×L⁴/(384×Ec×Ie)",
            formulaWithValues = "Ig = ${String.format("%.0e", Ig)} mm⁴\nIcr = ${String.format("%.0e", Icr)} mm⁴\nIe = ${String.format("%.0e", Ie)} mm⁴\nMcr = ${String.format("%.2f", Mcr)} kN.m\nΔ(immediate) = ${String.format("%.2f", immediate)} mm\nΔ(long-term) = ${String.format("%.2f", longTerm)} mm\nΔ(allowable) = L/250 = ${String.format("%.2f", allowable)} mm",
            result = "${if (longTerm <= allowable) "PASS" else "FAIL"}: Δ = ${String.format("%.2f", longTerm)} mm ≤ ${String.format("%.2f", allowable)} mm",
            unit = "mm",
            isPass = longTerm <= allowable,
            status = if (longTerm <= allowable) StepStatus.CHECK_PASS else StepStatus.CHECK_FAIL
        ))

        return DeflectionResult(
            Ig = Ig, Icr = Icr, Ie = Ie, Ec = Ec, Mcr = Mcr,
            immediate = immediate, longTerm = longTerm, allowable = allowable,
            basicRatio = basicRatio, modifiedRatio = modifiedRatio,
            ratioDesc = ratioDesc, steps = steps
        )
    }

    // ==================== CRACK WIDTH CHECK ====================

    data class CrackWidthResult(
        val calculated: Double, val allowable: Double,
        val avgStrain: Double, val surfaceStrain: Double,
        val step: CalculationStep
    )

    fun checkCrackWidth(
        b: Double, d: Double, span: Double, mu: Double,
        fcu: Double, fy: Double, code: DesignCode,
        asProvided: Double, nADepth: Double,
        es: Double, ec: Double
    ): CrackWidthResult {
        // ── InputGuard (ADR-010) ──
        InputGuard.positive("b", b)
        InputGuard.positive("d", d)
        InputGuard.positive("span", span)
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("es", es)
        InputGuard.positive("ec", ec)

        // The limit this page applies, under ECP 203. The code's exposure classes and their separate limits are not
        // distinguished here, so the sheet says which code the limit came from and no longer calls it "typical for
        // ECP/ACI": a limit that belongs to one code is not a limit of the other.
        val allowable = 0.3 // mm, ECP 203
        if (asProvided <= 0) return CrackWidthResult(0.0, allowable, 0.0, 0.0, CalculationStep(0, "", "", "", "", ""))

        // ACI 318 does not compute a crack width. 24.3.2 sizes the bar spacing from the service stress and the
        // cover, which is a different quantity, and this engine holds no such rule. Printing the ECP width under an
        // ACI reference would put one code's equation under another code's clause, so on that code the step says
        // what was and was not done and carries no width. isPass stays true with an INFO status: false would read
        // as a failed check, and no check was made.
        if (code != DesignCode.ECP) {
            return CrackWidthResult(
                calculated = 0.0, allowable = 0.0, avgStrain = 0.0, surfaceStrain = 0.0,
                step = CalculationStep(
                    1, "Crack Width Check",
                    codeReference = "no crack width is computed under this code",
                    formula = "no crack width formula is applied",
                    formulaWithValues = "ACI 318 does not compute a crack width: 24.3.2 sizes the bar spacing from " +
                        "the service stress and the cover. That spacing rule is not implemented on this page, so no " +
                        "width is printed and the width is not part of this design.",
                    result = "Crack width not computed under ACI 318",
                    unit = "",
                    isPass = true,
                    status = StepStatus.INFO
                )
            )
        }

        // ECP 203: wk = 3.3 × εm × acr
        val fsService = mu * 1e6 / (asProvided * d) * 0.6 // approximate service steel stress
        val surfaceStrain = fsService / es
        val alphaE = es / ec
        val xRatio = if (d > 0) nADepth / d else 0.3
        val avgStrain = surfaceStrain * (1.0 - xRatio) / 3.0
        val acr = sqrt(((b - asProvided.toDouble() / 2.0).pow(2) + (d / 2.0).pow(2))) // distance to nearest bar
        val wk = 3.3 * avgStrain * acr

        val step = CalculationStep(
            1, "Crack Width Check",
            // The clause is the app's existing claim and the audit is confirming it; the edition year is dropped
            // because no edition has been verified for this check, which is the rule DesignCode states for itself.
            codeReference = "ECP 203 4-3-2",
            formula = "wk = 3.3 × εm × acr",
            formulaWithValues = "εs ≈ ${String.format("%.6f", surfaceStrain)}, εm ≈ ${String.format("%.6f", avgStrain)}\nacr ≈ ${String.format("%.0f", acr)} mm\nwk = 3.3 × ${String.format("%.6f", avgStrain)} × ${String.format("%.0f", acr)} = ${String.format("%.3f", wk)} mm",
            result = "wk = ${String.format("%.3f", wk)} mm ≤ ${allowable} mm → ${if (wk <= allowable) "OK" else "FAIL"}",
            unit = "mm",
            isPass = wk <= allowable,
            status = if (wk <= allowable) StepStatus.CHECK_PASS else StepStatus.CHECK_FAIL
        )

        return CrackWidthResult(wk, allowable, avgStrain, surfaceStrain, step)
    }

    // ==================== DEVELOPMENT LENGTH ====================

    data class DevLengthResult(
        val required: Double, val provided: Double,
        val fbd: Double, val lapLength: Double,
        val step: CalculationStep
    )

    fun checkDevelopmentLength(
        fcu: Double, fy: Double, dia: Int,
        code: DesignCode, span: Double, d: Double
    ): DevLengthResult {
        // ── InputGuard (ADR-010) ──
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("dia", dia)
        InputGuard.positive("span", span)
        InputGuard.positive("d", d)

        // ECP only: lengths from RcDevelopmentLength (ECP 203-2020 Eq. 4-66/4-67). Bottom bar (eta = 1.0), straight end,
        // uncoated, normalweight, not bundled; these are stated in the step. ACI/SBC need cylinder strength fc' and the
        // app input is not confirmed to be fc', so they are reported as not computed (required = 0.0).
        val ecp = code == DesignCode.ECP
        val r = if (ecp) RcDevelopmentLength.ecpTension(fcu, fy, dia.toDouble()) else null
        val fbd = if (ecp) 0.30 * sqrt(fcu / RcDevelopmentLength.ECP_GAMMA_C) else 0.0
        val LdMin = r?.length ?: 0.0
        // Available anchorage is not computed. A span/3 stand-in was used before and produced a fake pass/fail.
        val provided = 0.0 // 0.0 = not computed
        val lapLength = if (ecp) RcDevelopmentLength.ecpTensionLap(LdMin, null, null) else 0.0

        val f0 = { v: Double -> String.format("%.0f", v) }
        val step = if (r != null) CalculationStep(
            1, "Development & Lap Length (tension, straight bottom bar; available anchorage not evaluated)",
            codeReference = "ECP 203-2020 section 4-2-5-1 Eq. 4-66/4-67, Tables 4-7/4-8; lap 4-2-5-4-1",
            formula = r.basis,
            formulaWithValues = "Ld,formula = ${f0(r.formulaLength)} mm; minimum ${f0(r.minimum)} mm; Ld = ${f0(LdMin)} mm\n" +
                "Lap = ${f0(lapLength)} mm (1.3 Ld case: area ratio and lapped fraction not known)",
            result = "Ld = ${f0(LdMin)} mm, Lap = ${f0(lapLength)} mm (bottom bar, eta 1.0, no end hook, uncoated, normalweight, not bundled)",
            unit = "mm",
            status = com.civileg.app.domain.entities.StepStatus.WARNING
        ) else CalculationStep(
            1, "Development & Lap Length (not computed; available anchorage not evaluated)",
            codeReference = "${code.displayName}: not computed, cylinder strength fc' basis not resolved",
            formula = "Not computed",
            formulaWithValues = "Not computed",
            result = "Development and lap lengths not computed for this code",
            unit = "mm",
            status = com.civileg.app.domain.entities.StepStatus.WARNING
        )

        return DevLengthResult(LdMin, provided, fbd, lapLength, step)
    }
}