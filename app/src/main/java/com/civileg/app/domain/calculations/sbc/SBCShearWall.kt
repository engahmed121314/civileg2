// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.*
import com.civileg.app.domain.entities.CalculationStep
import com.civileg.app.domain.entities.CodeReference
import com.civileg.app.domain.entities.StepStatus
import com.civileg.app.domain.calculations.base.ShearWallDesign
import com.civileg.app.domain.entities.CheckDirection
import kotlin.math.*

/**
 * SBC 304 Shear Wall Design Implementation
 *
 * References:
 *  - SBC 304 §11: Structural walls (general provisions)
 *  - SBC 304 §22.3: Flexural design (K-method with fcu directly)
 *  - SBC 304 §22.5: Shear design
 *  - SBC 304 §4-2-6: Ties and confinement
 *
 * Key SBC differences from ACI 318:
 *  - Uses fcu directly (cube strength), not f'c = 0.8×fcu
 *  - Material safety factors: γc = 1.5, γs = 1.15
 *  - Strength reduction: φ_flexure = 0.9, φ_shear = 0.75, φ_axial = 0.65
 *  - Load factors: 1.4DL + 1.6LL
 *
 * Key design rules:
 *  - Wall as column: flexural design using K-method or strain compatibility
 *  - Axial + bending interaction with φ factors
 *  - Concrete shear: Vc = 0.24×√(fcu + 0.1×Nu/(b×d)) × b × d
 *    then φ × Vc where φ = 0.75
 *  - Steel shear: Vs = Asv×(fyv/γs)×d / s
 *  - Boundary element: when c/d > 0.3 (special) or c/d > 0.5 (ordinary)
 *  - Minimum ρv and ρh: Table 11.6.1 while Vu <= 0.5 phi Vc, otherwise 0.0025 (11.6.2)
 *  - Max spacing vertical: min(L/3, 3t, 450mm)
 *  - Max spacing horizontal: min(L/5, 3t, 450mm)
 *  - Coupling beam: diagonal reinforcement when V/(√fcu × bw × d) > 0.15
 */
class SBCShearWall : ShearWallDesign {

    companion object {
        // Material safety factors — SBC 304 §4.2

        // Strength reduction factors — SBC 304
        private const val PHI_FLEXURE = 0.9
        private const val PHI_SHEAR = 0.75
        /** 21.2.4.1: a member designed to resist E whose nominal shear strength is below the shear at its
         *  nominal moment strength takes this instead of the table value. */
        internal const val PHI_SHEAR_EARTHQUAKE = 0.60
        private const val PHI_AXIAL = 0.65

        // Stress block parameters
        private const val ALPHA = 0.85
        private const val BETA_1_BASE = 0.85
        private const val EPSILON_CU = 0.003
        private const val ES = 200000.0

        // Reinforcement limits — SBC 304 §11.6
        private const val RHO_V_MIN = 0.0025
        private const val RHO_H_MIN = 0.0025
        private const val RHO_V_MAX = 0.06

        // Available bar diameters (mm)
        private val BAR_DIAMETERS = listOf(10.0, 12.0, 14.0, 16.0, 18.0, 20.0, 22.0, 25.0, 28.0, 32.0)
        private val SMALL_BAR_DIAMETERS = listOf(8.0, 10.0, 12.0, 14.0, 16.0)
    }

    // ══════════════════════════════════════════════════════════════════
    // 1. MAIN ENTRY POINT — designWall
    // ══════════════════════════════════════════════════════════════════

    override fun designWall(input: ShearWallInput): ShearWallResult {
        // ── InputGuard (ADR-010) — SBC 304 ──
        InputGuard.notNull("input", input)
        InputGuard.positive("input.fcu", input.fcu)
        InputGuard.positive("input.fy", input.fy)
        InputGuard.positive("input.wallLength", input.wallLength)
        InputGuard.positive("input.wallThickness", input.wallThickness)
        // A shear wall can be in net tension, and this refuses it before any clause is reached. It is the second
        // reason the app cannot design that case: the ECP wall refuses it because Table 6-14's all-tension row is not
        // implemented, and this one because the input never gets that far. Two codes, two reasons, one case refused.
        InputGuard.nonNegative("input.axialLoad", input.axialLoad)
        InputGuard.nonNegative("input.bendingMoment", input.bendingMoment)
        InputGuard.notNull("input.wallType", input.wallType)

        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()
        val safetyChecks = mutableListOf<ShearWallSafetyCheck>()

        codeNotes.add(CodeReference.SBC.SW_SHEAR)
        codeNotes.add("SBC 304 §11: Shear Wall Design")
        codeNotes.add("Wall Type: ${input.wallType.displayName}")
        codeNotes.add("SBC 304 Table 21.2.1: φ_flex = $PHI_FLEXURE, φ_shear = $PHI_SHEAR, φ_tied = $PHI_AXIAL - SBC 304 has no γc/γs material factors")

        // ── Effective section properties ───────────────────────────
        val Lw = input.wallLength
        val bw = input.wallThickness
        val Hw = input.wallHeight * input.numberOfStories
        val d = 0.8 * Lw
        val Ag = Lw * bw
        val cover = input.clearCover

        // Effective flange width for L/T walls
        val flangeW = if (input.flangeWidth > 0) {
            min(input.flangeWidth, min(6.0 * bw + Lw / 2.0, Lw))
        } else 0.0
        val effectiveBw = bw + if (input.flangeThickness > 0) input.flangeThickness else 0.0

        codeNotes.add(String.format(
            "Lw = %.0f mm, bw = %.0f mm, Hw = %.0f mm (%d stories)",
            Lw, bw, Hw, input.numberOfStories
        ))

        // Input validation
        if (Lw < 5 * bw) warnings.add("SBC: Wall length < 5× thickness — may behave as a column")
        if (bw < 150.0) warnings.add("SBC: Wall thickness < 150mm — minimum recommended")

        // Sourced in-plane shear (SBC 304 11.5.4 / 18.10.4). It is computed first because 11.7.2.1 and 11.7.3.1
        // both make lw/3 and lw/5 conditional on shear reinforcement being required for in-plane strength, and the
        // vertical layout below has to know that before it can choose a spacing. Nothing in it reads the layouts.
        val sbcShear = sbcWallShear(input)
        val shearSteelFromDemand = sbcShear.horizontalSizedFromDemand

        // ── 1-2. Flexure and axial: SBC 304 22.2 / 22.4 / 21.2 (see sbcFlexure) ──
        val sbcFlex = sbcFlexure(input, shearSteelFromDemand)
        val flexRes = sbcFlex.result
        val c = flexRes?.c ?: Double.NaN
        val a = flexRes?.a ?: Double.NaN
        val phiMn = flexRes?.phiMn ?: 0.0
        val phiPn = flexRes?.phiPnMax ?: 0.0
        val flexOk = flexRes != null && flexRes.mnOk
        var flexGap: String? = null
        flexRes?.let {
            // A ratio needs a capacity to divide by. When the section forms no flexural capacity at the steel provided
            // there is no Mu/phiMn, so the row is not added and the gap is named in the unassessed list below - the
            // same shape the ACI page takes, and the reason both pages stop printing a 2.00 that was never computed.
            if (it.phiMn > 0) {
                safetyChecks.add(ShearWallSafetyCheck("Flexure Mu <= phi Mn (SBC 22.4)", input.bendingMoment, it.phiMn, "kN.m", it.mnOk))
            } else {
                flexGap = String.format(
                        "Flexure (Mu/phiMn): no flexural capacity is formed for this section at the steel provided " +
                            "(phi Mn = %.1f kN.m at Pu = %.0f kN), so Mu/phiMn has no value",
                        it.phiMn, input.axialLoad
                    )
            }
            safetyChecks.add(ShearWallSafetyCheck("Axial Pu <= phi Pn,max (SBC 22.4.2.1)", input.axialLoad, it.phiPnMax, "kN", it.axialOk))
            codeNotes.add(String.format(
                "Flexure (SBC 304 22.2/22.4, 21.2.2): c = %.1f mm, a = beta1 c = %.1f mm, phi = %.3f, phi Mn = %.1f kN.m (Mu = %.1f), phi Pn,max = 0.65 x 0.80 Po = %.0f kN. Entered strength used as f'c.",
                it.c, it.a, it.phi, it.phiMn, input.bendingMoment, it.phiPnMax))
        }

        // ── 3. Vertical reinforcement selection ────────────────────
        val vertRebar = flexRes?.rebar ?: designVerticalReinforcement(input, 0.0, d, 0.0, shearSteelFromDemand)
        codeNotes.add(String.format(
            "Vertical: %dΦ%d @ %d mm c/c (As = %.0f mm², req = %.0f mm²)",
            vertRebar.bars, vertRebar.diameter, vertRebar.spacing,
            vertRebar.providedArea, vertRebar.requiredArea
        ))
        // 11.7.2.1 makes lw/3 conditional on the shear steel being required for in-plane strength, so the page names
        // the branch the longitudinal spacing was held to rather than leaving a reader to guess which cap it met.
        if (shearSteelFromDemand) {
            codeNotes.add(String.format(
                "Longitudinal spacing (11.7.2.1): s = %d mm is within lw/3 = %.0f mm, which applies because in-plane shear reinforcement is required for strength here - the demand, not the minimum ratio, set it.",
                vertRebar.spacing, Lw / 3.0))
        } else {
            codeNotes.add(String.format(
                "Longitudinal spacing (11.7.2.1): s = %d mm is within the lesser of 3h and 450 mm = %.0f mm; lw/3 = %.0f mm does not apply because in-plane shear reinforcement is not required for strength here, the minimum ratio having set it.",
                vertRebar.spacing, minOf(3 * bw, 450.0), Lw / 3.0))
        }
        // 11.6.1's table governs an ordinary wall's distributed minima while Vu <= 0.5 phi Vc. The page names the row
        // it took: a reader who sees 0.12 % where the page used to print 0.25 % is owed the reason.
        val table1161 = input.wallType == WallType.ORDINARY &&
            SbcWallMinMesh.governsTable1161(input.shearForce, input.fcu, bw, 0.8 * Lw, PHI_SHEAR)
        val vcVert = SbcWallMinMesh.vcOrdinary(input.fcu, bw, 0.8 * Lw)
        val vertRow = SbcWallMinMesh.row(input.fy, vertRebar.diameter.toDouble())
        if (table1161) {
            codeNotes.add(String.format(
                "Vertical steel minimum (Table 11.6.1): Vu = %.1f kN does not exceed 0.5 phi Vc = 0.5 x %.2f x %.1f = %.1f kN, so rho_l = %.4f governs instead of the 0.0025 of 11.6.2 a (row: %s).",
                input.shearForce, PHI_SHEAR, vcVert, 0.5 * PHI_SHEAR * vcVert, vertRow.rhoL, vertRow.label))
        }

        // ── 4. Shear design ────────────────────────────────────────
        // Horizontal reinforcement, from the shear design computed above.
        val horzRebar = sbcShear.rebar
        val unassessed = mutableListOf<String>()
        sbcFlex.reason?.let { unassessed.add("Flexure and axial: $it") }
        flexGap?.let { unassessed.add(it) }
        // Table 11.3.1.1 - Minimum wall thickness h. The nonbearing row is the one that applies without a condition:
        // the bearing row and the exterior basement/foundation row carry footnote [1], which limits them to walls
        // designed by the simplified method of 11.5.3, and this page does not implement 11.5.3. The page cannot tell a
        // bearing wall from a nonbearing one either, so it applies the row that needs no such answer and names it.
        val unsupported = minOf(Lw, input.wallHeight * input.numberOfStories)
        val minThickness = maxOf(100.0, unsupported / 30.0)
        val (thicknessOk, _) = checkSlenderness(input)
        // Below the table the row cannot decide: 11.3.1.1 permits a thinner wall where adequate strength and
        // stability are demonstrated by structural analysis, and this page does not implement that route. So the
        // case becomes a named gap that holds the verdict, not a failing row that calls a permitted wall a
        // violation. The row used is the nonbearing one because the page does not collect the wall type: a bearing
        // wall is judged here by the looser number, which is unconservative, and that waits on an input.
        if (thicknessOk) {
            safetyChecks.add(ShearWallSafetyCheck(
                "Minimum wall thickness (SBC 304 Table 11.3.1.1, nonbearing row)",
                input.wallThickness, minThickness, "mm", true))
        } else {
            unassessed.add(String.format(
                    "Minimum wall thickness (Table 11.3.1.1, nonbearing row): h = %.0f mm is below the %.1f mm the table requires for the row this page used. 11.3.1.1 permits a thinner wall where adequate strength and stability are demonstrated by structural analysis, and this page does not implement that route, so the thickness is not decided here.",
                    input.wallThickness, minThickness))
        }
        codeNotes.add(String.format(
            "Minimum wall thickness (Table 11.3.1.1): the lesser of the unsupported length %.0f mm and the unsupported height %.0f mm is %.0f mm, and one thirtieth of it is %.1f mm; 100 mm is the floor on the same row, so h >= %.1f mm. The bearing row gives one twenty-fifth and the exterior basement and foundation row 190 mm, but footnote [1] limits both to walls designed by 11.5.3, which this page does not implement.",
            Lw, input.wallHeight * input.numberOfStories, unsupported, unsupported / 30.0, minThickness))
        if (input.wallType == WallType.COUPLED) unassessed.add("Coupling beam (SBC 304 18.10.7): the beam demand is not computed from the wall analysis")
        // Boundary elements, SBC 304 18.10.6: the requirement, the zone and the confinement amount are reported
        // from the clause; the two things the print does not give are stated as gaps rather than filled.
        val be: BoundaryElementDesign? = if (input.wallType != WallType.ORDINARY && input.flangeThickness <= 0.0) {
            designBoundaryElements(input)
        } else null
        if (be != null) {
            codeNotes.addAll(be.notes)
            if (be.type != BoundaryElementType.NONE) {
                unassessed.add("Boundary element longitudinal steel (18.10.6.4): the print sets no minimum for the zone, so none is designed here and the zone carries the distributed vertical steel")
                unassessed.add("Boundary element hoops (18.10.6.4(e)): the spacing requirement, which refers to 18.7.5.2(a) through (e) and 18.7.5.3, is not verified here")
                unassessed.add("Boundary element trigger (18.10.6.2): the displacement route needs the design displacement, which is not entered, so only the 18.10.6.3 stress route is applied")
            } else {
                val sigma = input.axialLoad * 1000.0 / (bw * Lw) + 6.0 * input.bendingMoment * 1e6 / (bw * Lw * Lw)
                codeNotes.add(String.format(
                    "Special boundary element not required by 18.10.6.3 (extreme fibre stress %.1f MPa <= 0.2 f'c = %.1f MPa, gross section)",
                    sigma, 0.2 * input.fcu))
            }
        } else if (input.flangeThickness > 0.0 && input.wallType != WallType.ORDINARY) {
            unassessed.add("Boundary elements (SBC 304 18.10.6.3): flanged wall, effective flange stress not modelled")
        }
        // sbcWallShear always states a result: a wall over the cap comes back with a failing row, not with null. The
        // null branch that stood here could never be taken, and its sentence described a state the function does not have.
        sbcShear.check?.let { safetyChecks.add(it) }
        sbcShear.unassessedNote?.let { unassessed.add(it) }
        sbcShear.note?.let { codeNotes.add(it) }
        codeNotes.add(String.format(
            "Horizontal: %dΦ%d @ %d mm c/c (As = %.0f mm², req = %.0f mm²)",
            horzRebar.bars, horzRebar.diameter, horzRebar.spacing,
            horzRebar.providedArea, horzRebar.requiredArea
        ))
        // 11.7.3.1 makes lw/5 conditional, so the page has to say which branch the spacing was held to.
        val capTransverse = minOf(3 * bw, 450.0)
        if (sbcShear.horizontalSizedFromDemand) {
            codeNotes.add(String.format(
                "Transverse spacing (11.7.3.1): s = %d mm is within lw/5 = %.0f mm, which applies because in-plane shear reinforcement is required for strength here - the demand, not the minimum ratio, set it.",
                horzRebar.spacing, Lw / 5.0))
        } else {
            codeNotes.add(String.format(
                "Transverse spacing (11.7.3.1): s = %d mm is within the lesser of 3h and 450 mm = %.0f mm; lw/5 = %.0f mm does not apply because in-plane shear reinforcement is not required for strength here, the minimum ratio having set it.",
                horzRebar.spacing, capTransverse, Lw / 5.0))
        }

        // Check reinforcement ratios
        val rhoV = vertRebar.providedArea / (bw * 1000.0)
        val rhoH = horzRebar.providedArea / (bw * 1000.0)
        // The minimum that applies to this wall, not the constant: below 11.6.1's threshold the table's row governs
        // and a wall at the table's ratio is not short of anything.
        val rhoVMin = if (table1161) vertRow.rhoL else RHO_V_MIN
        val rhoHMin = if (table1161) SbcWallMinMesh.row(input.fyv, horzRebar.diameter.toDouble()).rhoT else RHO_H_MIN
        if (rhoV < rhoVMin - 1e-12) {
            warnings.add("Vertical ρ = ${"%.4f".format(rhoV)} < min ${"%.4f".format(rhoVMin)}")
        }
        if (rhoH < rhoHMin - 1e-12) {
            warnings.add("Horizontal ρ = ${"%.4f".format(rhoH)} < min ${"%.4f".format(rhoHMin)}")
        }

        // ── Minimum web reinforcement, SBC 304 18.10.2 ──────
        // The layout already enforces these - rho at least 0.0025 each way, spacing at most min(3h, 450, lw/3) -
        // so the rows report the layout that was chosen, not a requirement nobody can check. A requirement the
        // engine meets silently is the one a reader has no way to verify. Special and coupled walls only:
        // 18.10.2 is the Chapter 18 requirement, and an ordinary wall's minimum is 11.6.1, which is not reported
        // as a row here. 18.10.2.2's two-curtain trigger is met on this wall (Vu against 0.17 Acv lambda sqrt
        // f'c, and hw/lw against 2.0) but is not a row: the vertical layout lays out one distributed set whose
        // area is the total, so a "two curtains" row would assert a count the layout does not model.
        if (input.wallType != WallType.ORDINARY) {
            // 18.10.2.1's reduction, the same test the shear function uses: below 0.083 Acv lambda sqrt(f'c) the
            // minimums are the 11.6 ones, and below 0.5 phi Vc as well that is Table 11.6.1's row, whose two ratios
            // differ - so the row is split in two rather than one row comparing the smaller ratio to a single limit.
            val reduced = SbcWallMinMesh.governsTable1161(input.shearForce, input.fcu, bw, 0.8 * Lw, PHI_SHEAR) &&
                input.shearForce <= 0.083 * (Lw * bw) * sqrt(input.fcu) / 1000.0
            if (reduced) {
                val rhoLRule = SbcWallMinMesh.row(input.fy, vertRebar.diameter.toDouble()).rhoL
                val rhoTRule = SbcWallMinMesh.row(input.fyv, horzRebar.diameter.toDouble()).rhoT
                safetyChecks.add(ShearWallSafetyCheck(
                    "Web reinforcement rho_l >= the Table 11.6.1 row (SBC 18.10.2.1 reduced)",
                    rhoV * 100.0, rhoLRule * 100.0, "%", rhoV >= rhoLRule - 1e-12,
                    direction = CheckDirection.MINIMUM))
                safetyChecks.add(ShearWallSafetyCheck(
                    "Web reinforcement rho_t >= the Table 11.6.1 row (SBC 18.10.2.1 reduced)",
                    rhoH * 100.0, rhoTRule * 100.0, "%", rhoH >= rhoTRule - 1e-12,
                    direction = CheckDirection.MINIMUM))
            } else {
                val rhoMin = minOf(rhoV, rhoH)
                safetyChecks.add(ShearWallSafetyCheck(
                    "Web reinforcement rho_l and rho_t >= 0.0025 (SBC 18.10.2.1)",
                    rhoMin * 100.0, RHO_V_MIN * 100.0, "%", rhoMin >= RHO_V_MIN - 1e-12,
                    direction = CheckDirection.MINIMUM))
            }
            val spacingUsed = maxOf(vertRebar.spacing.toDouble(), horzRebar.spacing.toDouble())
            safetyChecks.add(ShearWallSafetyCheck(
                "Web reinforcement spacing <= 450 mm (SBC 18.10.2.1)",
                spacingUsed, 450.0, "mm", spacingUsed <= 450.0))
        }

        // Boundary elements: reported above from 18.10.6.3 and 18.10.6.4(a). The former 1 % and c-over-d rules had no
        // source in the print and are gone.

        // Coupling beam and slenderness H/t: no SBC 304 source implemented, rows removed (see unassessed).
        val couplingResult: CouplingBeamResult? = null
        // No slenderness is assessed here, so no pass is claimed and no ratio is reported.
        val slenderOk = false
        val slendernessRatio = Double.NaN

        // ── 8. Quantities per story ────────────────────────────────
        val concreteVolPerStory = Lw * bw * input.wallHeight / 1e9
        val vertBarsCount = (Lw / vertRebar.spacing) + 1
        val vertLength = vertBarsCount * input.wallHeight / 1000.0
        val vertWeight = vertLength * PI * (vertRebar.diameter / 2.0).pow(2) / 1e6 * 7850.0
        val horzBarsCount = (input.wallHeight / horzRebar.spacing) + 1
        val horzLength = horzBarsCount * Lw / 1000.0
        val horzWeight = horzLength * PI * (horzRebar.diameter / 2.0).pow(2) / 1e6 * 7850.0
        val totalWeight = vertWeight + horzWeight

        // ── 9. Overall safety ──────────────────────────────────────
        // Derived from the rows that render and the gaps that remain, never set by hand: a failing row is a
        // failure, an open gap keeps the wall short of safe, and only a clean list with no gaps is safe.
        val overallSafe = safetyChecks.none { !it.isSafe } && unassessed.isEmpty()
        val maxUtil = Double.NaN

        // ── Calculation steps ──────────────────────────────────────
        // The page, the report and the reader get one list, built from the same locals the result below is built
        // from, so a step cannot drift from the result field it explains. What this engine declines is a NOT_RUN step
        // carrying its own sentence from unassessed, because the report prints those sentences and a screen without
        // them would show less than the paper.
        val steps = mutableListOf<CalculationStep>()
        fun step(
            title: String,
            formula: String,
            values: String,
            result: String,
            code: String = "",
            status: StepStatus = StepStatus.CALCULATION,
            pass: Boolean = true
        ) {
            steps.add(
                CalculationStep(
                    stepNumber = steps.size + 1,
                    title = "Step ${steps.size + 1}: $title",
                    formula = formula,
                    formulaWithValues = values,
                    result = result,
                    codeReference = code,
                    isPass = pass,
                    status = status
                )
            )
        }

        step(
            title = "Section",
            formula = "Lw x bw; Hw = n x h; Acv = Lw x bw",
            values = String.format(
                "Lw = %.0f mm, bw = %.0f mm, n = %d, h = %.0f mm, f'c = %.1f MPa",
                Lw, bw, input.numberOfStories, input.wallHeight, input.fcu),
            result = String.format("Hw = %.0f mm, Acv = %.0f mm2", input.wallHeight * input.numberOfStories, Lw * bw),
            code = "SBC 304 11.5 / 18.10"
        )

        // The flexure pair, when the shared flexure could run. When it could not, `flexRes` is null and the reason is
        // already in unassessed: no step is invented for a check that did not run.
        flexRes?.let { f ->
            step(
                title = "Flexural capacity",
                formula = "phi Mn from strain compatibility, phi from Table 21.2.2 at the strain the section reaches",
                values = String.format(
                    "Mu = %.1f kN.m, Pu = %.0f kN, phi = %.3f",
                    input.bendingMoment, input.axialLoad, f.phi),
                result = if (f.phiMn > 0)
                    String.format(
                        "phi Mn = %.1f kN.m, c = %.1f mm, a = %.1f mm, Mu/phiMn = %.2f",
                        f.phiMn, f.c, f.a, input.bendingMoment / f.phiMn)
                else
                    String.format(
                        "phi Mn = %.1f kN.m, c = %.1f mm, a = %.1f mm; no Mu/phiMn: the section forms no flexural " +
                            "capacity at the steel provided",
                        f.phiMn, f.c, f.a),
                code = "SBC 304 22.4",
                status = if (f.mnOk) StepStatus.CHECK_PASS else StepStatus.CHECK_FAIL,
                pass = f.mnOk
            )
            step(
                title = "Axial capacity",
                formula = "phi Pn,max = 0.65 x 0.80 Po",
                values = String.format("Pu = %.0f kN", input.axialLoad),
                result = String.format("phi Pn,max = %.0f kN", f.phiPnMax),
                code = "SBC 304 22.4.2.1",
                status = if (f.axialOk) StepStatus.CHECK_PASS else StepStatus.CHECK_FAIL,
                pass = f.axialOk
            )
        }

        step(
            title = "Vertical reinforcement",
            formula = "As provided >= As required, spacing within the 11.7.2.1 branch this wall is on",
            values = String.format("required As = %.0f mm2", vertRebar.requiredArea),
            result = String.format(
                "%d phi %d @ %d mm, As = %.0f mm2",
                vertRebar.bars, vertRebar.diameter, vertRebar.spacing, vertRebar.providedArea),
            code = "SBC 304 11.7.2"
        )

        step(
            title = "Horizontal reinforcement",
            formula = "Ast/(bw s) >= the minimum that applies, spacing within the 11.7.3.1 branch this wall is on",
            values = String.format("required As = %.0f mm2", horzRebar.requiredArea),
            result = String.format(
                "%d phi %d @ %d mm, As = %.0f mm2",
                horzRebar.bars, horzRebar.diameter, horzRebar.spacing, horzRebar.providedArea),
            code = "SBC 304 11.7.3"
        )

        sbcShear.check?.let { row ->
            step(
                title = "Wall shear",
                formula = "in-plane shear demand against the capacity the row names",
                values = String.format("Vu = %.1f kN", input.shearForce),
                result = String.format("%s = %.3f against %.3f %s", row.name, row.value, row.limit, row.unit),
                code = "SBC 304 11.5.4 / 18.10.4",
                status = if (row.isSafe) StepStatus.CHECK_PASS else StepStatus.CHECK_FAIL,
                pass = row.isSafe
            )
        }

        // The minimum web reinforcement rows this engine reports, one step each: the ratio the layout provides against
        // the ratio the clause requires. Read off the rows themselves so the step and the row cannot say different
        // things, and skipped when the wall type adds none.
        safetyChecks.filter { it.name.startsWith("Web reinforcement") }.forEach { row ->
            step(
                title = row.name.substringBefore(" (").removePrefix("Web reinforcement "),
                formula = "provided against required",
                values = "",
                result = String.format("%.3f against %.3f %s", row.value, row.limit, row.unit),
                code = "SBC 304 18.10.2.1",
                status = if (row.isSafe) StepStatus.CHECK_PASS else StepStatus.CHECK_FAIL,
                pass = row.isSafe
            )
        }

        unassessed.forEach { reason ->
            step(
                title = "Not computed",
                formula = "",
                values = "",
                result = reason,
                status = StepStatus.NOT_RUN,
                pass = false
            )
        }

        return ShearWallResult(
            isSafe = overallSafe, utilizationRatio = maxUtil,
            flexuralOk = flexOk, momentCapacity = phiMn, axialCapacity = phiPn,
            compressionDepth = a, neutralAxisDepth = c, verticalReinforcement = vertRebar,
            verticalBarsSizedFromDemand = flexRes?.verticalSizedFromDemand,
            boundaryElementType = be?.type,
            boundaryElementReinforcement = null,
            boundaryElementLength = be?.lengthMm ?: Double.NaN,
            shearCapacity = Double.NaN,
            concreteShearCapacity = Double.NaN, steelShearCapacity = Double.NaN,
            horizontalReinforcement = horzRebar,
            horizontalBarsSizedFromDemand = sbcShear.horizontalSizedFromDemand,
            slendernessOk = slenderOk, slendernessRatio = slendernessRatio,
            couplingBeamResult = couplingResult,
            concreteVolumePerStory = concreteVolPerStory, steelWeightPerStory = totalWeight,
            warnings = warnings, codeNotes = codeNotes, safetyChecks = safetyChecks,
            unassessed = unassessed,
            // The basis of every number above: which edition was read, and how the entered strength was read.
            basisNotes = listOf("Basis: SBC 304, read from the print. The entered strength is used as f'c (cylinder), lambda = 1 for normal-weight concrete, and the fyt used for the shear steel is capped at 420 MPa (22.5.3.3 and Table 20.2.2.4a)."),
            calculationSteps = steps,
        )
    }

    internal class SbcFlexResult(
        val c: Double, val a: Double, val phi: Double, val phiMn: Double, val phiPnMax: Double,
        val mnOk: Boolean, val axialOk: Boolean, val rebar: RebarResult,
        /**
         * true when the smallest layout that meets rho_l >= 0.0025 (11.6.2 a) did not carry the demand, so a
         * larger layout was selected. false means that smallest layout already satisfied Mu <= phi Mn at Pu, so
         * the bars are the code minimum with the app choosing the bar and the spacing, not an area computed from
         * a load. The page states which of the two it is; without this it can only print the bars and say nothing.
         */
        val verticalSizedFromDemand: Boolean)
    internal class SbcFlex(val result: SbcFlexResult?, val reason: String?)

    /** beta1, SBC 304 Table 22.2.2.4.3: 0.85 up to 28 MPa, 0.85 - 0.05 (f'c - 28)/7 to 55, then 0.65. */
    internal fun sbcBeta1(fc: Double): Double = when {
        fc <= 28.0 -> 0.85
        fc < 55.0 -> 0.85 - 0.05 * (fc - 28.0) / 7.0
        else -> 0.65
    }

    /**
     * Strength reduction factor, Table 21.2.2 columns "Other" (b), (d), (f).
     *
     * 21.2.2.1: ety shall be fy / Es, and for Grade 420 deformed reinforcement it shall be permitted
     * to take ety equal to 0.002. The app takes that permission, so a Grade 420 wall is not held to the 0.0021 the
     * division gives - a slightly lower phi across the transition band than the permission allows, which costs steel
     * the code does not ask for.
     */
    internal fun sbcPhi(epsT: Double, fy: Double): Double {
        val ety = if (abs(fy - 420.0) <= 1.0) 0.002 else fy / ES
        return when {
            epsT <= ety -> 0.65
            epsT >= 0.005 -> 0.90
            else -> 0.65 + 0.25 * (epsT - ety) / (0.005 - ety)
        }
    }

    /** Axial force (N, compression +) and moment about Lw/2 (N.mm) at neutral axis depth c. Bars inside the stress block
     *  displace concrete (0.85 f'c deducted), equilibrium 22.2.1.1. layers = (distance from compression face, area). */
    internal fun sbcSectionForces(
        Lw: Double, bw: Double, fc: Double, fy: Double, layers: List<Pair<Double, Double>>, c: Double
    ): Pair<Double, Double> {
        val a = min(sbcBeta1(fc) * c, Lw)
        val f85 = 0.85 * fc
        var p = f85 * bw * a
        var m = p * (Lw / 2.0 - a / 2.0)
        for ((x, area) in layers) {
            var fs = (ES * 0.003 * (c - x) / c).coerceIn(-fy, fy)
            if (x <= a) fs -= f85
            p += fs * area
            m += fs * area * (Lw / 2.0 - x)
        }
        return Pair(p, m)
    }

    /** phi*Pn (kN), phi*Mn (kN.m), phi at depth c. */
    internal fun sbcDesignPoint(
        Lw: Double, bw: Double, fc: Double, fy: Double, layers: List<Pair<Double, Double>>, c: Double
    ): Triple<Double, Double, Double> {
        val (p, m) = sbcSectionForces(Lw, bw, fc, fy, layers, c)
        val xFar = layers.maxOf { it.first }
        val epsT = 0.003 * (xFar - c) / c
        val phi = sbcPhi(epsT, fy)
        return Triple(phi * p / 1000.0, phi * m / 1e6, phi)
    }

    /**
     * Wall flexure and axial, SBC 304 (entered strength used as f'c): 22.2.2.1 (eps_cu 0.003), 22.2.2.4 (0.85 f'c over
     * a = beta1 c), 20.2.2.2 (Es 200000 MPa), 22.4.2 (Pn,max = 0.80 Po, Po = 0.85 f'c (Ag - Ast) + fy Ast, ties), 21.2.2 (phi).
     * Rectangular ORDINARY walls only: for special walls the end-steel placement is not specified, flanged walls are not modelled.
     * Vertical steel is chosen here: rho_l from Table 11.6.1 while Vu <= 0.5 phi Vc and 0.0025 above it (11.6.2 a),
     * spacing <= min(3h, 450, lw/3) (11.7.2.1), two curtains, smallest layout (bars 10 to 32 mm, spacing >= 100 mm,
     * the app's layout range) that satisfies Mu <= phi Mn. The table's row depends on the bar diameter, so the ratio
     * is asked per candidate inside the loop and not once for the wall.
     */
    internal fun sbcFlexure(input: ShearWallInput, shearSteelFromDemand: Boolean): SbcFlex {
        if (input.flangeThickness > 0.0) return SbcFlex(null, "L/T flanged wall section is not modelled")
        if (input.wallType != WallType.ORDINARY) {
            return SbcFlex(null, "special wall: placement of the concentrated end steel is not specified")
        }
        val lw = input.wallLength; val h = input.wallThickness; val fc = input.fcu; val fy = input.fy
        val pu = input.axialLoad; val mu = input.bendingMoment; val cover = input.clearCover
        // 11.7.2.1: the lesser of 3h and 450 mm always; lw/3 only "if shear reinforcement is required for in-plane
        // strength", which the caller passes in because it decides the shear design before this layout.
        val sMax = Math.floor(
            (if (shearSteelFromDemand) minOf(3 * h, 450.0, lw / 3.0) else minOf(3 * h, 450.0)) / 5.0) * 5.0
        val span = lw - 2 * cover
        class Cand(val dia: Double, val s: Double, val layers: List<Pair<Double, Double>>, val ast: Double,
                   /** The longitudinal minimum that applied to this diameter: Table 11.6.1's row, or 0.0025 above it. */
                   val rhoMin: Double)
        // Table 11.6.1 governs while Vu <= 0.5 phi Vc, and its row turns on the bar diameter: 16 mm or smaller at
        // fy >= 420 MPa takes 0.0012, larger bars take 0.0015 at any fy. phi is Table 21.2.1's 0.75 because 21.2.4
        // does not reach an ordinary wall, so the threshold is fixed for this engine.
        val table1161 = SbcWallMinMesh.governsTable1161(input.shearForce, fc, h, 0.8 * lw, PHI_SHEAR)
        val cands = mutableListOf<Cand>()
        for (dia in BAR_DIAMETERS) {
            val ab = PI * dia * dia / 4.0
            val rhoMinL = if (table1161) SbcWallMinMesh.row(fy, dia).rhoL else RHO_V_MIN
            var s = sMax
            while (s >= 100.0) {
                if (2.0 * ab * 1000.0 / s >= rhoMinL * h * 1000.0) {
                    val n = ceil(span / s).toInt() + 1
                    val layers = (0 until n).map { i -> Pair(cover + i * span / (n - 1), 2.0 * ab) }
                    cands.add(Cand(dia, s, layers, 2.0 * ab * n, rhoMinL))
                }
                s -= 5.0
            }
        }
        if (cands.isEmpty()) return SbcFlex(null, "no vertical layout satisfies the minimum rho_l with spacing >= 100 mm")
        cands.sortBy { it.ast }
        var lastReason = ""
        for ((layoutIndex, cd) in cands.withIndex()) {
            val ag = lw * h
            val po = (0.85 * fc * (ag - cd.ast) + fy * cd.ast) / 1000.0
            val phiPnMax = 0.65 * 0.80 * po
            val cTop = lw / sbcBeta1(fc)
            val grid = (0..400).map { i -> 0.5 + (cTop * 3.0 - 0.5) * (i / 400.0) * (i / 400.0) }
            val pts = grid.map { c -> Pair(c, sbcDesignPoint(lw, h, fc, fy, cd.layers, c)) }
            if (pts.zipWithNext().any { (p, q) -> q.second.first < p.second.first - 1e-9 }) {
                return SbcFlex(null, "phi Pn is not monotonic in c for this section")
            }
            if (pu > phiPnMax) { lastReason = "axial"; continue }
            if (pu > pts.last().second.first) { lastReason = "axial"; continue }
            var k = pts.indexOfFirst { it.second.first >= pu }
            if (k <= 0) k = 1
            val p0 = pts[k - 1]; val p1 = pts[k]
            val t = if (p1.second.first > p0.second.first) (pu - p0.second.first) / (p1.second.first - p0.second.first) else 0.0
            val c = p0.first + t * (p1.first - p0.first)
            val (_, phiMn, phi) = sbcDesignPoint(lw, h, fc, fy, cd.layers, c)
            if (phiMn + 1e-9 < mu) { lastReason = "moment"; continue }
            val rebar = RebarResult(
                bars = 2 * cd.layers.size, diameter = cd.dia.toInt(), spacing = cd.s.toInt(),
                providedArea = cd.ast, requiredArea = cd.rhoMin * h * lw, ratio = 1.0)
            // layoutIndex 0 is the smallest layout the minimum ratio allows: when it carries the demand the bars
            // are the code minimum, and any later index means a larger layout was needed to carry it.
            return SbcFlex(SbcFlexResult(c, min(sbcBeta1(fc) * c, lw), phi, phiMn, phiPnMax, true, true, rebar,
                verticalSizedFromDemand = layoutIndex > 0), null)
        }
        // No layout in the range works: report the largest layout so the failure is visible and not a pass.
        val cd = cands.last()
        val ag = lw * h
        val po = (0.85 * fc * (ag - cd.ast) + fy * cd.ast) / 1000.0
        val phiPnMax = 0.65 * 0.80 * po
        val cTop = lw / sbcBeta1(fc)
        val axialOver = pu > phiPnMax || pu > sbcDesignPoint(lw, h, fc, fy, cd.layers, cTop * 3.0).first
        val c = if (axialOver) Double.NaN else {
            var lo = 0.5; var hi = cTop * 3.0
            repeat(80) { val mid = 0.5 * (lo + hi); if (sbcDesignPoint(lw, h, fc, fy, cd.layers, mid).first < pu) lo = mid else hi = mid }
            hi
        }
        val phiMn = if (c.isNaN()) 0.0 else sbcDesignPoint(lw, h, fc, fy, cd.layers, c).second
        val rebar = RebarResult(bars = 2 * cd.layers.size, diameter = cd.dia.toInt(), spacing = cd.s.toInt(),
            providedArea = cd.ast, requiredArea = cd.rhoMin * h * lw, ratio = 1.0)
        // Every layout in the range was tried and the largest one is reported: the demand, not the minimum ratio,
        // is what set these bars, and the failing row above says the layout is still short.
        return SbcFlex(SbcFlexResult(if (c.isNaN()) lw / 2 else c, if (c.isNaN()) lw / 2 else min(sbcBeta1(fc) * c, lw),
            0.65, phiMn, phiPnMax, !axialOver && phiMn >= mu, !axialOver, rebar,
            verticalSizedFromDemand = true), null)
    }

    internal class SbcShear(
        val rebar: RebarResult, val check: ShearWallSafetyCheck?, val note: String?, val unassessedNote: String?,
        /** true when the shear demand asked for more than the 0.0025 floor (11.6.2 b), so the demand set the bars. */
        val horizontalSizedFromDemand: Boolean
    )

    /**
     * In-plane wall shear, SBC 304. The entered strength is used as f'c (SBC 304 is cylinder based and gives
     * no cube conversion); normal weight concrete, lambda = 1; fyt = fyv capped at 420 MPa (22.5.3.3 with Table 20.2.2.4a), no gamma_s in SBC 304; d = 0.8 lw (11.5.4.2);
     * phi = 0.75 (Table 21.2.1 b); h = wall thickness; Av = both curtains per spacing.
     *  ORDINARY: 11.5.4: Vn = Vc + Vs (11.5.4.4), Vc = 0.17 lambda sqrt(f'c) h d, compression (11.5.4.5, Table 11.5.4.6 a),
     *   Vs = Av fyt d / s (11.5.4.8), Vn <= 0.83 sqrt(f'c) h d (11.5.4.3), rho_t from Table 11.6.1 while
 *   Vu <= 0.5 phi Vc and 0.0025 above it (11.6.2 b), s <= min(lw/5, 3h, 450) (11.7.3.1).
     *  SPECIAL/COUPLED: 18.10.4.1: Vn = Acv (alpha_c lambda sqrt(f'c) + rho_t fyt) <= 0.66 Acv sqrt(f'c) (18.10.4.4;
     *   the wall is taken as one of a group of vertical segments sharing a common lateral force, so the group cap
     *   governs and the per-segment 0.83 Acw cap of the same clause is not applied),
     *   alpha_c = 0.25 (hw/lw <= 1.5), 0.17 (>= 2), linear between. phi for shear is 0.75 (Table 21.2.1 b).
     *   21.2.4 covers structures relying on special moment frames, special structural walls or intermediate precast
     *   structural walls to resist earthquake effects; 21.2.4.1 sets phi = 0.60 for a member designed to resist E
     *   where the nominal shear strength is less than the shear corresponding to the development of the nominal
     *   moment strength. That shear is not computed on this page, so a special or coupled wall that passes at 0.75
     *   returns no row and the note states the limit in words.
     */
    internal fun sbcWallShear(
        input: ShearWallInput,
        label: String = "SBC",
        /**
         * Nominal moment strength at the entered factored axial load, for the 21.2.4.1 phi condition. null means the
         * caller's engine cannot compute one for this wall, and the condition is then not evaluated rather than
         * assumed: the row is not reported and the note says why.
         */
        mnAtPu: Double? = null
    ): SbcShear {
        val lw = input.wallLength; val h = input.wallThickness
        val fc = input.fcu; val rootFc = sqrt(fc)
        val d = 0.8 * lw
        val vu = input.shearForce
        val ordinary = input.wallType == WallType.ORDINARY
        val acv = lw * h
        val hw = input.wallHeight * input.numberOfStories
        val r = hw / lw
        val alphaC = when { r <= 1.5 -> 0.25; r >= 2.0 -> 0.17; else -> 0.25 + (0.17 - 0.25) * (r - 1.5) / 0.5 }
        val vc = 0.17 * rootFc * h * d / 1000.0
        val capVn = if (ordinary) 0.83 * rootFc * h * d / 1000.0 else 0.66 * rootFc * acv / 1000.0
        // Capped at 420 MPa: SBC 304 22.5.3.3 sends the fy and fyt used to calculate Vs to
        // 20.2.2.4, and Table 20.2.2.4a permits 420 MPa for stirrups, ties and hoops in deformed
        // bars. The flexural steel of the wall keeps the entered fy.
        val fyt = minOf(input.fyv, 420.0)
        // 11.6.1's table governs the transverse minimum while Vu <= 0.5 phi Vc; above it 11.6.2(b) sets 0.0025 and
        // there is nothing to reduce. phi is Table 21.2.1's 0.75 for an ordinary wall, which 21.2.4 does not reach, so
        // this threshold does not move with the 21.2.4.1 selection. The horizontal loop below only ever picks 10 to 16
        // mm bars, so the table's 16 mm-or-smaller rows always describe it: that is why 16 is passed here rather than
        // the chosen diameter, and it has to become a per-candidate question if that list ever grows past 16 mm.
        // 18.10.2.1: the ratios shall be at least 0.0025, except that if Vu does not exceed
        // 0.083 Acv lambda sqrt(f'c) they may be reduced to the values in 11.6. Those values are conditional in turn -
        // Table 11.6.1 below 0.5 phi Vc, 11.6.2's 0.0025 above it - so the reduction changes the steel only where both
        // hold, and the page says which minimum it applied rather than leaving a special wall reading 0.0012 unexplained.
        val lowShear1161 = SbcWallMinMesh.governsTable1161(vu, fc, h, d, PHI_SHEAR)
        val below18102 = !ordinary && vu <= 0.083 * acv * rootFc / 1000.0
        val ordinaryTable = ordinary && lowShear1161
        val reducedTable = below18102 && lowShear1161
        val minRatio = if (ordinaryTable || reducedTable) SbcWallMinMesh.row(input.fyv, 16.0).rhoT else RHO_H_MIN
        // 11.7.3.1: the transverse cap is the lesser of 3h and 450 mm. lw/5 joins it only "if shear reinforcement is
        // required for in-plane strength", which is the demand asking for more steel than the minimum - the same test
        // that decides horizontalSizedFromDemand below. The cap is chosen once the factor is known, because a smaller
        // factor asks for more steel and can turn a minimum-governed wall into a demand-governed one.
        val capBase = minOf(3 * h, 450.0)
        fun sMaxAt(demandGoverned: Boolean): Double =
            Math.floor((if (demandGoverned) minOf(capBase, lw / 5.0) else capBase) / 5.0) * 5.0
        var sMax = sMaxAt(false)

        /** The nominal shear strength the wall has with [prov] mm2/m of horizontal steel, both curtains. */
        fun vnOf(prov: Double): Double {
            val rho = prov / (h * 1000.0)
            val vs = prov / 1000.0 * fyt * d / 1000.0     // Av/s (mm2/mm) x fyt x d, kN
            return if (ordinary) min(vc + vs, capVn)
                   else min(acv * (alphaC * rootFc + rho * fyt) / 1000.0, capVn)
        }

        /** The ratio the shear demand alone asks for, before the 0.0025 floor and before the cap no steel can fix. */
        fun ratioFromDemand(phi: Double): Double {
            val needVn = vu / phi
            return if (needVn > capVn) 0.0 else if (ordinary) {
                max(0.0, needVn - vc) * 1000.0 / (fyt * d) / h
            } else {
                (needVn * 1000.0 / acv - alphaC * rootFc) / fyt
            }
        }

        /** The total horizontal steel ratio the wall needs at strength reduction factor [phi]. */
        fun ratioReqAt(phi: Double): Double = max(minRatio, ratioFromDemand(phi))

        /** The bar layout the wall needs at strength reduction factor [phi]: (diameter, spacing, provided mm2/m). */
        fun layoutAt(phi: Double): Triple<Double, Double, Double> {
            val ratioReq = ratioReqAt(phi)
            val reqPerM = ratioReq * h * 1000.0      // mm2/m, both curtains
            var dia = 16.0; var s = 50.0
            var found = false
            for (cand in listOf(10.0, 12.0, 14.0, 16.0)) {
                val sc = minOf(sMax, Math.floor(2.0 * PI * cand * cand / 4.0 * 1000.0 / reqPerM / 5.0) * 5.0)
                if (sc >= 150.0) { dia = cand; s = sc; found = true; break }
            }
            if (!found) { s = minOf(sMax, Math.floor(2.0 * PI * 16.0 * 16.0 / 4.0 * 1000.0 / reqPerM / 5.0) * 5.0).coerceAtLeast(50.0) }
            val prov = 2.0 * PI * dia * dia / 4.0 * 1000.0 / s
            return Triple(dia, s, prov)
        }

        // ── Strength reduction factor for shear, 21.2.4.1 ────────────────────────────────
        // Table 21.2.1 row (b) gives 0.75, with its exception column sending a structure designed to resist earthquake
        // effects to 21.2.4. 21.2.4.1 then gives 0.60 where the nominal shear strength of the member is less than the
        // shear corresponding to the development of its nominal moment strength, taken at the most critical factored
        // axial load including E. 21.2.4 names special structural walls; an ordinary wall is not in its list and keeps
        // 0.75.
        //
        // The print gives that sentence and no formation, so the formation is the demand ratio the analysis already
        // produced: V = Mn x Vu / Mu, the nominal moment carried by the entered shear-to-moment ratio. It assumes no
        // boundary condition the page never asks about. When Mu is zero the ratio does not exist, and when the caller
        // has no nominal moment there is nothing to compare, so in both cases the condition is not evaluated and the
        // page says so instead of picking a factor.
        val vnAt075 = vnOf(layoutAt(PHI_SHEAR).third)
        val vAtMn = if (mnAtPu != null && !mnAtPu.isNaN() && input.bendingMoment > 0.0)
            mnAtPu * vu / input.bendingMoment else null
        val phi: Double? = when {
            ordinary -> PHI_SHEAR
            vAtMn == null -> null
            vnAt075 < vAtMn -> PHI_SHEAR_EARTHQUAKE
            else -> PHI_SHEAR
        }
        // Sized at 0.75 first, then once more at 0.60 when the condition selects it. One direct solve: Vn is linear in
        // rho_t at a fixed phi, and the larger steel can only raise Vn, which can only make the condition false and
        // phi x Vn larger still, so nothing about the second pass can make the wall less safe.
        val phiForSizing = if (phi == PHI_SHEAR_EARTHQUAKE) PHI_SHEAR_EARTHQUAKE else PHI_SHEAR
        // The floor is the minimum ratio either way; the page has to be able to say which of the two set the bars, so
        // the demand is kept apart from the floor instead of being folded into it by the max().
        val horizontalSizedFromDemand = ratioFromDemand(phiForSizing) > minRatio + 1e-12
        // The demand is a function of the factor and the minimum alone, so this is exact on the first pass even though
        // the spacing cap it selects feeds the layout below.
        sMax = sMaxAt(horizontalSizedFromDemand)
        val (dia, s, prov) = layoutAt(phiForSizing)
        // requiredArea is the steel the wall needs at the factor it was sized at, and ratio is provided over that. Both
        // were set to the provided area and to 1.0 while this function was rewritten for the 21.2.4.1 condition, which
        // made every wall read as exactly its own requirement and hid a wall carrying 2 per cent more steel than asked.
        val reqPerM = ratioReqAt(phiForSizing) * h * 1000.0
        val rebar = RebarResult(
            bars = 2 * Math.ceil(1000.0 / s).toInt(), diameter = dia.toInt(), spacing = s.toInt(),
            providedArea = prov, requiredArea = reqPerM, ratio = if (reqPerM > 0.0) prov / reqPerM else 1.0)
        val vn = vnOf(prov)
        val phiUsed = phi ?: PHI_SHEAR
        val phiVn = phiUsed * vn
        val ref = if (ordinary) "SBC 304 11.5.4" else "SBC 304 18.10.4"
        val note = String.format(
            "Wall shear, %s: d = 0.8 lw = %.0f mm, Vn = %.1f kN (cap %.1f kN), phi*Vn(%.2f) = %.1f kN vs Vu = %.1f kN. Entered strength used as f'c, lambda = 1.",
            ref, d, vn, capVn, phiUsed, phiVn, vu) +
            (if (ordinary) "" else " The wall is taken as one of a group of vertical segments sharing a common lateral force, so the group cap 0.66 Acv governs (18.10.4.4). The same clause caps any one vertical segment at 0.83 Acw; a wall entered as a single segment has Acw = Acv, so that cap is the higher of the two and does not govern here.") +
            (if (!ordinaryTable) "" else String.format(
                " Horizontal steel minimum (Table 11.6.1): Vu = %.1f kN does not exceed 0.5 phi Vc = 0.5 x %.2f x %.1f = %.1f kN, so rho_t = %.4f governs instead of the 0.0025 of 11.6.2 b (row: %s).",
                vu, PHI_SHEAR, vc, 0.5 * PHI_SHEAR * vc, minRatio, SbcWallMinMesh.row(input.fyv, 16.0).label)) +
            (if (!below18102) "" else if (lowShear1161) String.format(
                " Horizontal steel minimum (18.10.2.1 reduced): Vu = %.1f kN does not exceed 0.083 Acv lambda sqrt(f'c) = %.1f kN, so the 11.6 minimums apply, and Vu does not exceed 0.5 phi Vc = %.1f kN either, so Table 11.6.1's row governs at rho_t = %.4f (row: %s).",
                vu, 0.083 * acv * rootFc / 1000.0, 0.5 * PHI_SHEAR * vc, minRatio, SbcWallMinMesh.row(input.fyv, 16.0).label)
            else String.format(
                " Horizontal steel minimum (18.10.2.1 reduced): Vu = %.1f kN does not exceed 0.083 Acv lambda sqrt(f'c) = %.1f kN, so the 11.6 minimums apply; Vu exceeds 0.5 phi Vc = %.1f kN, so the 11.6 value is the 0.0025 of 11.6.2 and the ratio is unchanged at %.4f.",
                vu, 0.083 * acv * rootFc / 1000.0, 0.5 * PHI_SHEAR * vc, minRatio)) +
            (if (ordinary) "" else if (phi == PHI_SHEAR_EARTHQUAKE) String.format(
                " SBC 304 21.2.4.1: Vn = %.1f kN is below the shear at the nominal moment strength, so phi = 0.60, " +
                    "and the steel was sized at 0.60 because the condition held at the 0.75 design. The clause states " +
                    "the condition in words and gives no formation for it; the shear at the nominal moment strength is " +
                    "taken here as Mn x Vu / Mu = %.1f x %.1f / %.1f = %.1f kN, this app's reading of it.",
                vn, mnAtPu!!, vu, input.bendingMoment, vAtMn!!)
            else if (phi != null) String.format(
                " SBC 304 21.2.4.1 evaluated: the clause states the condition in words and gives no formation " +
                    "for it; the shear at the nominal moment strength is taken here as Mn x Vu / Mu = %.1f x %.1f / " +
                    "%.1f = %.1f kN, this app's reading of it, and Vn = %.1f kN is not below that, so phi = 0.75.",
                mnAtPu!!, vu, input.bendingMoment, vAtMn!!, vn)
            else "")
        val fails = vu > phiVn + 1e-9
        return if (ordinary) {
            SbcShear(rebar, ShearWallSafetyCheck("Wall shear Vu <= phi Vn ($label 11.5.4)", vu, phiVn, "kN", !fails), note, null,
                horizontalSizedFromDemand)
        } else if (phi == null) {
            // The factor cannot be selected, so a PASS is not established and no pass row is written. A FAILURE is
            // another matter: phi 0.60 can only be below 0.75, so a wall already over phi Vn at 0.75 fails under any
            // factor the clause could have chosen. That row is written, says it failed, and names the cap it broke -
            // a failing check with nothing for the reader to see is the shape this app keeps deleting.
            val unassessedNote =
                "Special/coupled wall shear (SBC 304 18.10.4, phi per 21.2.4.1): phi could not be selected. 21.2.4.1 needs the shear at the nominal moment strength, and that needs a nominal moment strength at the entered axial load and a non-zero design moment: " +
                    (if (mnAtPu == null || mnAtPu.isNaN()) "this engine computes no nominal moment strength for this wall" else "the entered design moment is zero") +
                    (if (fails) ", so the 0.60 case is not covered by this result; the row reported is the 0.75 comparison, which this wall already fails."
                     else ", so the 0.60 case is not covered by this result and no row is reported.")
            SbcShear(
                rebar,
                if (fails) ShearWallSafetyCheck(
                    "Wall shear Vu <= phi Vn ($label 18.10.4) - cap 0.66 sqrt(f'c) Acv (18.10.4.4) exceeded at phi 0.75, 21.2.4.1 not evaluated",
                    vu, phiVn, "kN", false) else null,
                note, unassessedNote, horizontalSizedFromDemand)
        } else {
            SbcShear(rebar, ShearWallSafetyCheck(
                "Wall shear Vu <= phi Vn ($label 18.10.4, phi " + String.format("%.2f", phiUsed) + " per 21.2.4.1)",
                vu, phiVn, "kN", !fails), note, null, horizontalSizedFromDemand)
        }
    }

    // ══════════════════════════════════════════════════════════════════
    // 2. FLEXURAL STRENGTH — Wall as column (K-method, SBC with fcu)
    // ══════════════════════════════════════════════════════════════════

    /**
     * Calculate nominal flexural (Mn) and axial (Pn) capacity.
     * Uses K-method per SBC 304 §22.3 with fcu directly.
     * φ factors are applied in designWall, not here.
     *
     * @return Pair<Mn_kN_m, Pn_kN> (nominal, before φ)
     */
    override fun calculateFlexuralStrength(input: ShearWallInput): Pair<Double, Double> {
        val s = sbcFlexuralState(input)
        return Pair(s.mn, s.pn)
    }

    /** Nominal Mn and Pn with the section's own phi, in the shape the ACI engine reports. */
    internal fun sbcFlexuralState(input: ShearWallInput): SbcFlexuralState {
        // ── InputGuard (ADR-010) — SBC 304 ──
        InputGuard.notNull("input", input)
        InputGuard.positive("input.fcu", input.fcu)
        InputGuard.positive("input.fy", input.fy)
        InputGuard.positive("input.wallLength", input.wallLength)
        InputGuard.positive("input.wallThickness", input.wallThickness)

        val Lw = input.wallLength
        val bw = input.wallThickness
        val fcu = input.fcu
        val fy = input.fy
        val d = 0.8 * Lw
        val MuNmm = input.bendingMoment * 1e6
        val PuN = input.axialLoad * 1000.0

        // SBC 304 = ACI 318 format: no gamma_c/gamma_s. Concrete uses the Whitney block
        // stress 0.85.f'c on cylinder f'c = 0.8.fcu (22.2.2.4); steel works at fy under phi
        // (Table 21.2.1).
        val fcDesign = 0.85 * 0.8 * fcu
        val fsDesign = fy
        val Ag = Lw * bw

        // phi and the section are solved together, as the ACI engine's state does: Table 21.2.2 sets phi by the net
        // tensile strain the section reaches, phi sets the steel the design moment asks for, and the steel sets the
        // strain. The section is not clamped into the tension-controlled band - the clamp that stood here rewrote
        // the neutral axis to c <= 0.3 d, which sized the steel from a lever arm the section does not have.
        val beta1 = calculateBeta1(0.8 * fcu)

        fun aFor(asArea: Double): Double =
            if (bw > 0 && fcDesign > 0) (asArea * fsDesign + PuN) / (fcDesign * bw) else 0.0

        fun asFor(phi: Double, a: Double): Double {
            val lever = d - a / 2.0
            if (lever <= 0.0) return Double.NaN
            return max(0.0, (MuNmm / phi - PuN * (d - Lw / 2.0)) / (fsDesign * lever))
        }

        var a = 50.0
        var phi = 0.9
        repeat(200) {
            val asTrial = asFor(phi, a)
            if (!asTrial.isNaN()) {
                a = 0.5 * (a + aFor(asTrial))
                val cTrial = a / beta1.coerceAtLeast(0.01)
                phi = sbcPhi(0.003 * (d - cTrial) / cTrial, fsDesign)
            }
        }

        val leverArm = d - a / 2.0
        val AsRequired = if (leverArm > 0) {
            max(0.0, (MuNmm / phi - PuN * (d - Lw / 2.0)) / (fsDesign * leverArm))
        } else 0.0

        val distAsPerMeter = RHO_V_MIN * bw * 1000.0

        // Select bars for tension side
        var tenDia = 16.0
        var tenCount = 4
        var tenSpacing = 200.0
        for (dia in BAR_DIAMETERS) {
            val barArea = PI * dia * dia / 4
            val count = ceil(AsRequired / barArea).toInt().coerceAtLeast(4)
            val spacing = if (count > 1) (Lw - 2 * input.clearCover) / (count - 1) else Lw
            // 11.7.2.1: this is a capacity calculation's own bar search, not the page's layout, and it has no access to
            // the shear branch (the interface override takes the input alone). It keeps lw/3; the layout the page
            // reports is chosen in sbcFlexure and designVerticalReinforcement, which do take the branch.
            val maxSp = minOf(Lw / 3.0, 3 * bw, 450.0)
            if (spacing >= 100.0 && spacing <= maxSp) {
                tenDia = dia; tenCount = count; tenSpacing = spacing; break
            }
        }
        val AsProvided = tenCount * PI * tenDia * tenDia / 4

        // Compression side reinforcement
        var compDia = tenDia
        var compCount = max(2, tenCount / 3)
        val AsCompProvided = compCount * PI * compDia * compDia / 4

        // Nominal moment capacity Mn, at the section the provided steel makes: the bars chosen above change a and c,
        // and the strain, phi and Mn follow from them rather than from the trial lever arm.
        val aProv = aFor(AsProvided)
        val cProv = aProv / beta1.coerceAtLeast(0.01)
        val epsT = 0.003 * (d - cProv) / cProv
        val phiUsed = sbcPhi(epsT, fsDesign)
        val Mn = (AsProvided * fsDesign * (d - aProv / 2.0) + PuN * (d - Lw / 2.0)) / 1e6

        // Nominal axial capacity Pn (before φ)
        // Eq 22.4.2.2: Po = 0.85.f'c.(Ag - Ast) + fy.Ast - the 0.85 belongs
        // to the concrete term only and f'c is the cylinder strength; fcDesign = 0.85.f'c above.
        val totalAs = AsProvided + AsCompProvided + distAsPerMeter * Lw / 1000.0
        val AstCapped = totalAs.coerceAtMost(Ag * 0.08)
        val Pn = (fcDesign * (Ag - AstCapped) + fsDesign * AstCapped) / 1000.0

        return SbcFlexuralState(AsRequired, AsProvided, cProv, aProv, epsT, phiUsed, Mn, Pn)
    }

    /**
     * The flexural state of a wall at its design moment, in the same shape the ACI engine reports: the steel asked
     * for, the steel provided, the section the provided steel makes, the strain there, and the phi Table 21.2.2
     * assigns to it. Mn and Pn are nominal; the phi is the section's own, not the tension-controlled 0.90 by
     * assumption.
     */
    internal class SbcFlexuralState(
        val asReq: Double,
        val asProv: Double,
        val c: Double,
        val a: Double,
        val epsT: Double,
        val phi: Double,
        val mn: Double,
        val pn: Double
    )

    // ══════════════════════════════════════════════════════════════════
    // 4. BOUNDARY ELEMENT DESIGN — SBC 304 §11
    // ══════════════════════════════════════════════════════════════════

    /**
     * Special boundary element for SBC 304 18.10.6, read from the print.
     *
     * 18.10.6.3: structural walls not designed in accordance with 18.10.6.2 shall have special boundary elements where
     * the maximum extreme fibre compressive stress, for the factored load combinations including earthquake effects,
     * exceeds 0.2 f'c, calculated on the gross section with a linearly elastic model, and the element may be
     * discontinued where that stress falls under 0.15 f'c. The c/d thresholds this used to trigger on, 0.3 and 0.2 for
     * a special wall and 0.5 and 0.35 for an ordinary one, are not in that clause and are gone.
     *
     * 18.10.6.4(a): the element extends horizontally from the extreme compression fibre a distance at least the greater
     * of c - 0.1 lw and c/2, c the largest neutral axis depth for the factored axial force and nominal moment strength
     * consistent with the design displacement. That is the zone reported here.
     *
     * What this does not design, because the print does not state it: 18.10.6.4 sets no longitudinal minimum for the
     * zone, so the 1 % of the zone area this used to apply is gone, and the zone's vertical steel is the distributed
     * vertical steel the page designs. The hoop spacing of 18.10.6.4(e), which refers to 18.7.5.2(a) through (e) and
     * 18.7.5.3 with a modified hx and a one-third spacing limit, is not verified here. The confinement amount of
     * 18.10.6.4(f) is stated as the ratio its table sets, with the numbers, and no bars are selected from it.
     */
    override fun designBoundaryElements(input: ShearWallInput): BoundaryElementDesign {
        // ── InputGuard (ADR-010) — SBC 304 ──
        InputGuard.notNull("input", input)
        InputGuard.positive("input.fcu", input.fcu)
        InputGuard.positive("input.fy", input.fy)
        InputGuard.positive("input.wallLength", input.wallLength)
        InputGuard.positive("input.wallThickness", input.wallThickness)

        val Lw = input.wallLength
        val bw = input.wallThickness
        val cover = input.clearCover

        // 18.10.6.3 trigger: extreme fibre stress on the gross section, linearly elastic, from the factored loads.
        val sigma = input.axialLoad * 1000.0 / (bw * Lw) + 6.0 * input.bendingMoment * 1e6 / (bw * Lw * Lw)
        if (sigma.isNaN() || sigma <= 0.2 * input.fcu) {
            return BoundaryElementDesign(BoundaryElementType.NONE, null)
        }
        val beType = BoundaryElementType.SPECIAL

        val c = calculateNeutralAxisDepth(
            Mu = input.bendingMoment, Pu = input.axialLoad,
            Lw = Lw, bw = bw, fcu = input.fcu, fy = input.fy
        )

        // No depth inside the wall means no zone: past the axial force the block carries at a = lw the model has no
        // equilibrium depth, and a clause zone that would run past the wall is not a zone this model can report.
        val pMaxN = 0.85 * 0.8 * input.fcu * bw * Lw
        if (input.axialLoad * 1000.0 > pMaxN) {
            return BoundaryElementDesign(beType, null, Double.NaN, String.format(
                "the axial demand %.0f kN is above the %.0f kN the compression block carries at a = lw = %.0f mm, so the block model has no depth inside the wall and no boundary zone is sized",
                input.axialLoad, pMaxN / 1000.0, Lw))
        }

        // 18.10.6.4(a): the greater of c - 0.1 lw and c/2 from the extreme compression fibre.
        val clauseBeLength = maxOf(c - 0.1 * Lw, c / 2.0)
        if (clauseBeLength > Lw) {
            return BoundaryElementDesign(beType, null, Double.NaN, String.format(
                "the clause zone %.0f mm runs past the wall it belongs to (lw = %.0f mm), so no boundary zone is sized",
                clauseBeLength, Lw))
        }
        val beLength = (if (input.endZoneLength > 0) maxOf(input.endZoneLength, clauseBeLength) else clauseBeLength)
            .coerceAtLeast(2 * cover + 100.0)

        val notes = mutableListOf<String>()
        notes.add(String.format(
            "Boundary element (18.10.6.4(a)): zone %.0f mm from the extreme compression face, c = %.0f mm; the zone's vertical steel is the distributed vertical steel designed on this page",
            beLength, c))
        // 18.10.6.4(f) / Table 18.10.6.4(f): Ash/(s bc) for a rectilinear hoop is at least the greater of the two
        // expressions. Ach is taken over the core inside the clear cover, which is the cover the page is given.
        val coreL = (beLength - 2 * cover).coerceAtLeast(0.0)
        val coreT = (bw - 2 * cover).coerceAtLeast(0.0)
        val ach = coreL * coreT
        val ag = beLength * bw
        if (ach > 0.0) {
            val fcPrime = 0.8 * input.fcu
            val rho = maxOf(0.3 * (ag / ach - 1.0), 0.09) * fcPrime / input.fy
            notes.add(String.format(
                "Confinement (18.10.6.4(f), Table 18.10.6.4(f)): Ash/(s bc) for a rectilinear hoop shall be at least the greater of 0.3 (Ag/Ach - 1) f'c/fyt and 0.09 f'c/fyt = %.4f with Ag/Ach = %.3f; the hoop spacing of 18.10.6.4(e) is not verified here and no bars are selected from this ratio",
                rho, ag / ach))
        }
        return BoundaryElementDesign(beType, null, beLength, null, notes)
    }

    // ══════════════════════════════════════════════════════════════════
    // 5. COUPLING BEAM DESIGN — SBC 304 §11
    // ══════════════════════════════════════════════════════════════════

    override fun designCouplingBeam(input: ShearWallInput): CouplingBeamResult? {
        // ── InputGuard (ADR-010) — SBC 304 ──
        InputGuard.notNull("input", input)
        InputGuard.notNull("input.wallType", input.wallType)

        if (input.wallType != WallType.COUPLED) return null
        if (input.couplingBeamLength <= 0 || input.couplingBeamHeight <= 0) return null

        val Lb = input.couplingBeamClearSpan.let { if (it > 0) it else input.couplingBeamLength }
        val hb = input.couplingBeamHeight
        val bw = input.wallThickness
        val fcu = input.fcu
        val fy = input.fy

        // Coupling beam shear estimate
        val Vb = if (input.shearForce > 0 && input.couplingBeamClearSpan > 0) {
            input.shearForce * 0.3
        } else if (input.bendingMoment > 0) {
            input.bendingMoment * 1000.0 / (input.wallLength / 2.0) * 0.15 / 1000.0
        } else {
            input.shearForce * 0.3
        }

        // Check if diagonal reinforcement needed
        val d = hb - 50.0
        val vuRatio = if (bw > 0 && d > 0) {
            Vb * 1000.0 / (sqrt(fcu) * bw * d)
        } else 0.0

        val needsDiagonal = vuRatio > 0.15 || input.wallType == WallType.COUPLED

        if (!needsDiagonal) {
            return CouplingBeamResult(0, 0, 10, 150, true, 0.5)
        }

        // Diagonal reinforcement design (SBC with φ = 0.9)
        val theta = atan(hb / Lb)
        val sinT = sin(theta)
        val fsDesign = fy  // no gamma_s in SBC 304 (Table 21.2.1 phi factors only)
        val AsdPerLeg = if (sinT > 0.1) {
            Vb * 1000.0 / (2.0 * PHI_FLEXURE * fsDesign * sinT)
        } else 0.0

        var diagDia = 20.0
        var diagCount = 4
        for (dia in BAR_DIAMETERS) {
            val barArea = PI * dia * dia / 4
            val count = ceil(AsdPerLeg / barArea).toInt().coerceAtLeast(2)
            if (count <= 8 && barArea >= AsdPerLeg / 4.0) {
                diagDia = dia; diagCount = count * 2; break
            }
        }

        // Transverse reinforcement around diagonal bars
        val transDia = max(8.0, diagDia / 3.0).coerceAtLeast(10.0)
        val transSpacing = minOf(hb / 4.0, 6 * diagDia, 100.0).toInt().coerceAtLeast(50)

        // Utilization check
        val providedAs = diagCount / 2 * PI * diagDia * diagDia / 4
        val capacityV = 2.0 * PHI_FLEXURE * providedAs * fsDesign * sinT / 1000.0
        val utilRatio = if (capacityV > 0) Vb / capacityV else 2.0

        return CouplingBeamResult(
            diagonalBars = diagCount, diagonalBarDiameter = diagDia.toInt(),
            transverseBarsDiameter = transDia.toInt(), transverseBarsSpacing = transSpacing,
            isSafe = utilRatio <= 1.0, utilizationRatio = utilRatio
        )
    }

    // ══════════════════════════════════════════════════════════════════
    // 6. SLENDERNESS CHECK — H/t ratio
    // ══════════════════════════════════════════════════════════════════

    /**
     * SBC 304 Table 11.3.1.1: the minimum thickness is measured against the lesser of the unsupported length and the
     * unsupported height, not against the height alone, and the row the page prints reads this same decision.
     */
    override fun checkSlenderness(input: ShearWallInput): Pair<Boolean, Double> {
        // ── InputGuard (ADR-010) — SBC 304 ──
        InputGuard.notNull("input", input)
        InputGuard.positive("input.wallThickness", input.wallThickness)
        InputGuard.positive("input.wallHeight", input.wallHeight)

        val unsupported = minOf(input.wallLength, input.wallHeight * input.numberOfStories)
        val minThickness = maxOf(100.0, unsupported / 30.0)
        return Pair(input.wallThickness >= minThickness, unsupported / input.wallThickness)
    }

    // ══════════════════════════════════════════════════════════════════
    // 7. NEUTRAL AXIS DEPTH (iterative K-method)
    // ══════════════════════════════════════════════════════════════════

    private fun calculateNeutralAxisDepth(
        Mu: Double, Pu: Double, Lw: Double, bw: Double,
        fcu: Double, fy: Double
    ): Double {
        val d = 0.8 * Lw
        val MuNmm = Mu * 1e6
        val PuN = Pu * 1000.0
        // Block stress 0.85.f'c on f'c = 0.8.fcu; steel at fy (no gamma factors in SBC 304).
        val fcDesign = 0.85 * 0.8 * fcu
        val fsDesign = fy
        val beta1 = calculateBeta1(0.8 * fcu)

        // Neutral axis depth from the section equilibrium, not from an iteration. Same balance as the ACI engine with
        // no strength-reduction factor and with the block stress on f'c = 0.8 fcu:
        //     fcDesign bw a (d - a/2) = Mu + Pu (d - lw/2),  c = a / beta1,  T = fcDesign bw a - Pu
        // The loop this replaces solved T = [Mu - Pu (d - lw/2)] / (d - a/2) and iterated a = (T + Pu)/(fcDesign bw),
        // which puts the axial term on the wrong side of the balance. When T < 0 the block carries the axial load
        // alone: a = Pu / (fcDesign bw).
        val k = fcDesign * bw
        if (k <= 0.0) return 0.0
        val rhs = MuNmm + PuN * (d - Lw / 2.0)
        val disc = d * d - 2.0 * rhs / k
        val aBlock = if (disc < 0.0) d else d - sqrt(disc)
        // The 0.5 d = 0.4 lw clamp that used to sit on the returned depth is gone: no clause sets it, and 18.10.6.4(a)
        // asks for the largest neutral axis depth the section develops, so a limit that can only shorten it cannot come
        // from the code. The equilibrium bounds itself: the flexure root is always under d, since a = d - sqrt(disc)
        // with disc >= 0, and the compression branch cannot carry the load over a block longer than the wall, so it is
        // taken at lw. What the clamp used to catch, a runaway iteration, no longer exists.
        val aUsed = if (k * aBlock - PuN < 0.0) min(PuN / k, Lw) else aBlock
        return (aUsed / beta1).coerceAtLeast(0.0)
    }

    // ══════════════════════════════════════════════════════════════════
    // 8. β1 FACTOR (fcu directly per SBC)
    // ══════════════════════════════════════════════════════════════════

    /**
     * SBC 304: β1 = 0.85 for fcu ≤ 28 MPa, reduce by 0.05 per 7 MPa above.
     * Minimum β1 = 0.65.
     */
    private fun calculateBeta1(fcPrime: Double): Double {
        // Table 22.2.2.4.3: thresholds are on the cylinder strength f'c.
        return if (fcPrime <= 28.0) BETA_1_BASE
        else (BETA_1_BASE - 0.05 * ((fcPrime - 28.0) / 7.0)).coerceAtLeast(0.65)
    }

    // ══════════════════════════════════════════════════════════════════
    // 9. VERTICAL REINFORCEMENT DESIGN
    // ══════════════════════════════════════════════════════════════════

    /**
     * Design vertical reinforcement (distributed + concentrated at ends).
     * Minimum ρv = 0.0025. Max spacing: min(L/3, 3t, 450mm).
     */
    private fun designVerticalReinforcement(
        input: ShearWallInput, a: Double, d: Double, c: Double, shearSteelFromDemand: Boolean
    ): RebarResult {
        val Lw = input.wallLength
        val bw = input.wallThickness
        val cover = input.clearCover
        val fsDesign = input.fy  // no gamma_s in SBC 304
        val MuNmm = input.bendingMoment * 1e6
        val PuN = input.axialLoad * 1000.0

        val leverArm = d - a / 2.0
        val AsRequired = if (leverArm > 0) {
            max(0.0, (MuNmm - PuN * (d - Lw / 2.0)) / (fsDesign * leverArm))
        } else 0.0

        // 18.10.2.1's reduction reaches this fallback too. Below 0.083 Acv lambda sqrt(f'c) and below 0.5 phi Vc the
        // minimum is Table 11.6.1's row, which turns on the bar diameter, so the requirement is asked per candidate
        // diameter instead of once for the wall.
        val reduced18102 = input.wallType != WallType.ORDINARY &&
            input.shearForce <= 0.083 * (Lw * bw) * sqrt(input.fcu) / 1000.0 &&
            SbcWallMinMesh.governsTable1161(input.shearForce, input.fcu, bw, d, PHI_SHEAR)
        fun totalAsFor(dia: Double): Double {
            val rhoMin = if (reduced18102) SbcWallMinMesh.row(input.fy, dia).rhoL else RHO_V_MIN
            val minAs = rhoMin * bw * 1000.0 * Lw / 1000.0
            // AsRequired is NaN when this engine declined the flexural term; the minimum is still computable.
            return if (AsRequired.isNaN()) minAs else max(AsRequired, minAs)
        }
        val minDistributedAs = RHO_V_MIN * bw * 1000.0
        val totalAsNeeded = max(AsRequired, minDistributedAs * Lw / 1000.0)
        // 11.7.2.1's conditional, the same branch the flexure layout takes.
        val maxSpacing = if (shearSteelFromDemand) minOf(Lw / 3.0, 3 * bw, 450.0) else minOf(3 * bw, 450.0)
        val netLength = Lw - 2 * cover

        // Two curtains, one on each face, and the requirement is split between them: exactly as the flexure search
        // above splits it (2.0 * ab * 1000 / s against the same minimum, and ast = 2.0 * ab * n) and as the ECP
        // engine does (perCurtainPerM = minVerticalRatio * bw * 1000 / 2). Sizing one line against the whole
        // requirement halved the spacing the sheet printed - 103 mm against a 205 mm per-curtain setout on the
        // same wall, 3063 mm2 against 3297 - and the spacing is the number a site sets out from.
        val perCurtainAs = totalAsNeeded / 2.0

        var selDia = 16.0
        var selCountPerCurtain = 4
        var selSpacing = 200.0

        for (dia in BAR_DIAMETERS) {
            val barArea = PI * dia * dia / 4
            val countPerCurtain = ceil(totalAsFor(dia) / 2.0 / barArea).toInt().coerceAtLeast(2)
            val spacing = if (countPerCurtain > 1) netLength / (countPerCurtain - 1) else Lw
            if (spacing >= 100.0 && spacing <= maxSpacing) {
                selDia = dia; selCountPerCurtain = countPerCurtain; selSpacing = spacing; break
            }
        }

        val provArea = 2.0 * selCountPerCurtain * PI * selDia * selDia / 4
        // The requirement this layout was chosen against, not the flexural term on its own. totalAsNeeded is the
        // greater of the flexural area and the 18.10.2.1 minimum, and the bar count above was sized from it.
        // Reporting AsRequired printed "req = 0 mm2" whenever the flexural term came out negative, which is the
        // case on every special wall because this engine declines their flexure: the sheet then read 0 required
        // beside 3063 provided. The minimum is always computable from the geometry, so there is no path here
        // that has no requirement to state.
        val requirement = totalAsFor(selDia)

        return RebarResult(
            bars = 2 * selCountPerCurtain, diameter = selDia.toInt(),
            spacing = selSpacing.toInt(),
            providedArea = provArea, requiredArea = requirement,
            ratio = if (requirement > 0) provArea / requirement else 1.0
        )
    }

    // ══════════════════════════════════════════════════════════════════
    // 11. MAXIMUM SHEAR CAPACITY CHECK
    // ══════════════════════════════════════════════════════════════════

    /**
     * SBC 304: Vn_max = 0.5 × √fcu × b × d (nominal, fcu directly)
     */
    private fun checkMaxShearCapacity(input: ShearWallInput): Boolean {
        val Lw = input.wallLength
        val bw = input.wallThickness
        val d = 0.8 * Lw
        val VcMaxNominal = 0.5 * sqrt(input.fcu) * bw * d / 1000.0  // kN nominal
        val VcMax = PHI_SHEAR * VcMaxNominal  // kN factored
        return input.shearForce <= VcMax
    }

    // ══════════════════════════════════════════════════════════════════
    // 12. DEVELOPMENT LENGTH — SBC 304 §25.4
    // ══════════════════════════════════════════════════════════════════

    /**
     * SBC 304: Ld = (fy / (4 × √fcu)) × db (fcu directly, not f'c)
     * Minimum Ld = 20 × db
     */
    private fun calculateDevelopmentLength(barDia: Double, fcu: Double, fy: Double, isTension: Boolean): Double {
        val sqrtFcu = sqrt(fcu).coerceAtLeast(1.0)
        val LdBasic = fy / (4.0 * sqrtFcu) * barDia
        val LdMin = 20.0 * barDia
        return if (isTension) max(LdBasic, LdMin)
        else max(LdBasic * 0.75, LdMin * 0.75)
    }

    // ══════════════════════════════════════════════════════════════════
    // 13. MINIMUM WALL THICKNESS — SBC 304 §11
    // ══════════════════════════════════════════════════════════════════

    private fun checkMinThickness(input: ShearWallInput): Pair<Boolean, Double> {
        val minT = when (input.wallType) {
            WallType.ORDINARY -> 150.0
            WallType.SPECIAL -> 200.0
            WallType.COUPLED -> 200.0
        }
        return Pair(input.wallThickness >= minT, minT)
    }

    // ══════════════════════════════════════════════════════════════════
    // 14. OVERSTRENGTH CHECK — SBC 304 capacity design
    // ══════════════════════════════════════════════════════════════════

    /**
     * SBC 304 capacity design: Vn ≥ 1.2 × Mn / Lw
     * Ensures shear failure doesn't precede flexural failure.
     */
    private fun checkOverstrength(input: ShearWallInput, Mn: Double, Vn: Double): Boolean {
        val Lw = input.wallLength
        val Voverstrength = 1.2 * Mn * 1000.0 / Lw / 1000.0
        return Vn >= Voverstrength
    }
}