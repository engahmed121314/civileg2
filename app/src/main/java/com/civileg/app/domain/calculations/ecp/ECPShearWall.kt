package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.RebarSubsets

import com.civileg.app.domain.*
import com.civileg.app.domain.entities.CalculationStep
import com.civileg.app.domain.entities.CodeReference
import com.civileg.app.domain.entities.StepStatus
import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.base.ShearWallDesign
import kotlin.math.*
import com.civileg.app.domain.entities.CheckDirection

/**
 * ECP 203 6-8-3 Shear Wall Design Implementation
 *
 * References:
 *  - ECP 203 §6-8: Structural walls (general provisions)
 *  - ECP 203 §4-2-1-2: Flexural design (K-method / strain compatibility)
 *  - ECP 203 §4-2-2: Shear limit state
 *  - No ECP 201 text is held; the special and ordinary wall requirements are ECP 203 6-8-3
 *  - Ties and confinement: 6-8-3-3-3 item (د) refers the concentrated end bars to the column-tie rule of
 *    6-8-2-3-2, whose item (ي) prints the s0 limits below; the grade branch the app applies is the app's
 *    own, not the column rule's
 *
 * Material safety factors: γc = 1.5, γs = 1.15
 *
 * Key design rules:
 *  - Wall as column: flexural design using K-method or strain compatibility
 *  - Axial + bending interaction
 *  - Concrete shear: Vc = 0.4×√fcu × b × L  (simplified for walls)
 *    or Vc = 0.24×√(fcu + 0.1×Nu/(b×d)) × b × d / γc
 *  - Steel shear: Vs = Asv×(fyv/γs)×d / s
 *  - Boundary element: when c/d > 0.3 or compression strain > 0.003 at boundary
 *  - Minimum ρv = 0.0025, ρh = 0.0025
 *  - Max spacing vertical: min(L/3, 3t, 450mm)
 *  - Max spacing horizontal: min(L/5, 3t, 450mm)
 *  - Slenderness: H/t ratio check (H = total height, t = thickness)
 */
class ECPShearWall : ShearWallDesign {

    companion object {
        // Material safety factors — ECP 203 §2-3-1
        private const val GAMMA_C = 1.5        // concrete
        private const val GAMMA_S = 1.15       // steel

        // Stress block parameters
        private const val EPSILON_CU = 0.003    // extreme fiber strain at failure
        private const val ES = 200000.0         // steel modulus (MPa)

        // Reinforcement limits — ECP 203 §6-8 (structural walls)
        private const val RHO_V_MIN = 0.0025   // min vertical reinforcement ratio
        private const val RHO_H_MIN = 0.0025   // min horizontal reinforcement ratio

        // ECP 203 4-2-2-1-6 item (هـ): "يجب ألا تؤخذ قيمة إجهاد الخضوع لصلب
        // التسليح الجذعي أكبر من ٤٢٠ ن/مم2" - the yield stress of web reinforcement steel shall not be taken
        // greater than 420 N/mm2. One value, with no bar-type condition in that item.
        private const val FY_WEB_MAX = 420.0

        // Available bar diameters (mm)
        private val BAR_DIAMETERS = RebarSubsets.BARS_10_TO_32.diameters
        // Distributed bars >= 10 mm: ECP 203 6-8-3-3-1 (b) and 6-8-3-3-2 (b)
        private val SMALL_BAR_DIAMETERS = RebarSubsets.BARS_10_TO_16.diameters
    }

    // ══════════════════════════════════════════════════════════════════
    // 1. MAIN ENTRY POINT — designWall
    // ══════════════════════════════════════════════════════════════════

    override fun designWall(input: ShearWallInput): ShearWallResult {
        // ── InputGuard (ADR-010) — ECP 203 ──
        InputGuard.notNull("input", input)
        InputGuard.positive("fcu", input.fcu)
        InputGuard.positive("fy", input.fy)
        InputGuard.positive("fyv", input.fyv)
        InputGuard.positive("wallLength", input.wallLength)
        InputGuard.positive("wallThickness", input.wallThickness)
        InputGuard.positive("wallHeight", input.wallHeight)
        InputGuard.positive("clearCover", input.clearCover)
        // ECP 203-2025 Table 6-14 prints an all-tension row - 0.80 % for fy = 240, 0.45 % for fy >= 350, total of both
        // faces - that this page does not implement: the design runs a compression block, so a wall in net tension is
        // outside what it can check. Refusing is the honest answer and checking such a wall against the compression
        // row's 0.40 % would be checking it against the wrong row. Expressed as a refusal with a reason, not as a bare
        // "must be non-negative", because the number is not the point: the row is missing.
        require(input.axialLoad >= 0.0) {
            com.civileg.app.utils.LocaleHelper.errorText(
                "الحائط في شد صافٍ خارج ما تفحصه هذه الصفحة: صف «القطاع معرض بأكمله لإجهادات شد» في جدول \u200E6-14\u200E (\u200E0.80\u200E % للصلب \u200E240\u200E و\u200E0.45\u200E % للصلب \u200E350\u200E أو أكثر) غير ممثل هنا، ولا يُفحص هذا الحائط بصف الضغط \u200E0.40\u200E %.",
                "A wall in net tension is outside what this page checks: Table 6-14's all-tension row (0.80 % for fy = 240, 0.45 % for fy >= 350, total of both faces) is not implemented here, and such a wall is not checked against the compression row's 0.40 %.",
                null
            )
        }
        InputGuard.nonNegative("shearForce", input.shearForce)
        InputGuard.nonNegative("bendingMoment", input.bendingMoment)
        InputGuard.notNull("wallType", input.wallType)
        input.shearDepth?.let { InputGuard.positive("shearDepth", it) }

        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()
        val safetyChecks = mutableListOf<ShearWallSafetyCheck>()

        codeNotes.add(CodeReference.ECP.SW_SHEAR)
        codeNotes.add("ECP 203 §6-8: Shear Wall Design")
        codeNotes.add("Wall Type: ${input.wallType.displayName}")
        // A coupled wall is designed here as a wall. The beam that couples it is not designed on this page, and saying so
        // is the difference between a page that did less and a page that pretends it did not.
        if (input.wallType == WallType.COUPLED) {
            codeNotes.add("Coupling beam: the wall is designed on this page; the beam between the walls is not sized here, but its 6-8-3-7 band, the Eq 6-66 stress and the entered demand against that capacity are checked.")
        }
        // Which number the 6-8-3-5 (c) test is made against: the engine has one axial load and no load
        // combinations, so a reader has to know the threshold was applied to what the page collected.
        codeNotes.add("The axial load entered is the value the 6-8-3-5 (c) test is made against: check the wall with its maximum axial compression under the earthquake combination.")
        codeNotes.add("γc = $GAMMA_C, γs = $GAMMA_S")

        // ── Effective section properties ───────────────────────────
        val Lw = input.wallLength
        val bw = input.wallThickness
        val Hw = input.wallHeight * input.numberOfStories  // total height (mm)
        val d = 0.8 * Lw  // effective depth (mm)
        val Ag = Lw * bw  // gross area (mm²)
        val cover = input.clearCover

        // Effective flange width for L/T walls
        val flangeW = if (input.flangeWidth > 0) {
            min(input.flangeWidth, 6.0 * bw + Lw / 2.0)  // ECP: min(6bw, Lw/2 from web face)
        } else 0.0
        val flangeT = if (input.flangeThickness > 0) input.flangeThickness else 0.0
        val effectiveBw = bw + if (flangeT > 0) flangeT else 0.0

        codeNotes.add(String.format("Lw = %.0f mm, bw = %.0f mm, Hw = %.0f mm (%d stories)",
            Lw, bw, Hw, input.numberOfStories))
        if (flangeW > 0) {
            codeNotes.add(String.format("Flange: %.0f × %.0f mm, effective bw = %.0f mm",
                flangeW, flangeT, effectiveBw))
        }

        // (Removed: "Lw < 5 bw" and "bw < 150 mm" warnings had no ECP 203 source.)

        // ── 1-2. Flexure: strain compatibility, ECP 203 4-2-1-1 ─────────
        // Rectangular stress block 0.67 fcu/gamma_c over a = 0.8 c, ecu = 0.003, Es = 200 kN/mm2, steel fy/gamma_s.
        val (flex, flexReason) = flexureFor(input)
        val c = flex?.c ?: Double.NaN
        val a = if (flex != null) 0.8 * c else Double.NaN
        val Mn = flex?.mn ?: 0.0
        val Pn = flex?.pMax ?: 0.0
        val flexOk = flex != null && input.bendingMoment <= Mn
        val flexUtilRatio = if (flex != null && Mn > 0) input.bendingMoment / Mn else 0.0
        if (flex != null) {
            safetyChecks.add(ShearWallSafetyCheck("Flexure Mu <= Mn (strain compatibility)", input.bendingMoment, Mn, "kN.m", flexOk))
            codeNotes.add(String.format("Neutral axis c = %.1f mm at Pu = %.0f kN, a = 0.8c = %.1f mm, Mn = %.1f kN.m (Mu = %.1f kN.m)",
                c, input.axialLoad, a, Mn, input.bendingMoment))
        }

        // ── 3. Vertical reinforcement selection ────────────────────
        val vertLayout = designVerticalReinforcement(input, a, d, c)
        val vertRebar = vertLayout.rebar
        codeNotes.add(String.format("Vertical: %dΦ%d @ %d mm c/c (As = %.0f mm², req = %.0f mm²)",
            vertRebar.bars, vertRebar.diameter, vertRebar.spacing,
            vertRebar.providedArea, vertRebar.requiredArea))

        // The ceiling the vertical bars were held under is a row, as the horizontal one is: the clause sets a
        // maximum spacing (250 mm ordinary, 200 mm ductile) and the layout above places the bars at or under it, so
        // the page states the two numbers instead of leaving a reader to take the spacing in the note as the clause's
        // maximum. It cannot fail, for the same reason the ratio rows cannot: the layout is what put the bars there.
        val vertClause = if (input.wallType == WallType.ORDINARY) "6-5-2-2-1" else "6-8-3-3-1/2"
        val vertSMax = verticalSpacingCap(input)
        safetyChecks.add(ShearWallSafetyCheck(
            "Vertical bar spacing ($vertClause)", vertRebar.spacing.toDouble(), vertSMax, "mm",
            vertRebar.spacing <= vertSMax + 1e-9, direction = CheckDirection.MAXIMUM))

        // ── 4. Shear design ────────────────────────────────────────
        // No kN shear capacity is reported. The only sourced wall-shear evaluation is the Eq 6-65 stress
        // check (6-8-3-5), which needs the effective depth the user enters and runs further down. The
        // former Vc/Vs/Vn rested on d = 0.8 Lw, which the code does not define for walls, and for ordinary
        // walls on a ch.4 beam rule whose applicability here is unverified. Those numbers were saved with
        // the design, so they are reported as not assessed rather than kept as a value.
        val Vc = Double.NaN
        val Vs = Double.NaN
        val Vn = Double.NaN

        // ── Wall shear, ductile walls: ECP 203 Eq 6-65 ──
        val ws = wallShearEval(input)

        // Horizontal reinforcement (sized for shear when the Eq 6-65 row runs and qu is within the 0.55 sqrt cap)
        val horzLayout = designHorizontalReinforcement(input, ws?.let { if (it.qu <= it.cap) it.muReq else 0.0 } ?: 0.0)
        val horzRebar = horzLayout.rebar
        ws?.let {
            it.muProv = horzRebar.providedArea / (bw * 1000.0)   // mu_st = Ast/(b s), Eq 4-34
            // qu above 0.55 sqrt(fcu/gc): no steel can raise qumax past the Eq 6-65 cap, so the cap is the limit shown
            // (steel is not enlarged in that case, a minimum-steel qumax would wrongly suggest more steel helps).
            it.qumax = if (it.qu > it.cap) it.cap
                else ECP2025WallShear.wallQumax(it.qc, it.muProv, minOf(input.fyv, FY_WEB_MAX), GAMMA_S, input.fcu, GAMMA_C)
        }
        codeNotes.add(String.format("Horizontal: %dΦ%d @ %d mm c/c (As = %.0f mm², req = %.0f mm²)",
            horzRebar.bars, horzRebar.diameter, horzRebar.spacing,
            horzRebar.providedArea, horzRebar.requiredArea))

        // The horizontal minimum is the same kind of requirement as the vertical one, so it is reported the same
        // way and next to the layout that meets it: the ratio provided against the ratio the clause requires, and
        // the ceiling the bars were held under. Neither row can fail, because the layout above is sized from the
        // minimum (the vertical row is the same), and neither is a capacity check. What they buy is that a reader
        // sees the requirement and the number that meets it, instead of taking the note's "req" on trust.
        val horzClause = if (input.wallType == WallType.ORDINARY) "6-5-2-2-2" else "6-8-3-3-1/2"
        val horzPct = horzRebar.providedArea / (bw * 1000.0) * 100.0
        val horzMinPct = minHorizontalRatio(input) * 100.0
        safetyChecks.add(ShearWallSafetyCheck(
            "Horizontal steel, both faces ($horzClause)", horzPct, horzMinPct, "%",
            horzPct >= horzMinPct - 1e-9, direction = CheckDirection.MINIMUM))
        val horzSMax = horizontalSpacingCap(input)
        safetyChecks.add(ShearWallSafetyCheck(
            "Horizontal bar spacing ($horzClause)", horzRebar.spacing.toDouble(), horzSMax, "mm",
            horzRebar.spacing <= horzSMax + 1e-9, direction = CheckDirection.MAXIMUM))

        // Minimum-steel ratios are met by construction (see minVerticalRatio / minHorizontalRatio), and each of the
        // two directions reports its own: the horizontal one above, the vertical one below, on either wall type.
        // Both rows can only pass, for the same reason: the layout is sized from the ratio the row states.

        // ── 5. Boundary element design ────────────────────────────
        val be = designBoundaryElements(input)
        val beType = be.type
        val beRebar = be.reinforcement
        if (beType != BoundaryElementType.NONE) {
            codeNotes.add(String.format("Boundary element: %s", beType.displayName))
            beRebar?.let {
                codeNotes.add(String.format("  BE rebar: %dΦ%d @ %d mm", it.bars, it.diameter, it.spacing))
            }
        }

        // ── 7. Slenderness check ───────────────────────────────────
        val (slenderOk, slendernessRatio) = checkSlenderness(input)
        val unassessed = mutableListOf<String>()
        if (flex == null) unassessed.add("Flexure capacity: " + flexReason)
        if (be.tieSpacingMm == null && input.wallType != WallType.ORDINARY) {
            unassessed.add(
                "Tie spacing s0 (6-8-3-3-3 (d) via 6-8-2-3-2 (y)): not computed, because the tie diameter field was " +
                    "emptied and the clause's 24 x tie diameter term needs it. Enter a tie diameter, or leave the " +
                    "field blank.")
        }
        // A Pu above the force at a = Lw leaves the block model with no equilibrium depth. That is not the section being
        // wholly in compression: it is a case this model does not carry, so the check fails with the comparison it can
        // make, instead of a stress state being read into it. The row is the model's own bound, named as a bound.
        val pMaxKn = if (input.wallType == WallType.ORDINARY && flex == null && input.flangeThickness <= 0.0)
            sectionForces(input.wallLength, input.wallThickness, input.fcu, input.fy, layersFor(input), input.wallLength / 0.8).first / 1000.0
        else Double.NaN
        if (!pMaxKn.isNaN()) {
            safetyChecks.add(ShearWallSafetyCheck(
                "Axial load within what the block model carries in compression (ECP 4-2-1-1)", input.axialLoad, pMaxKn, "kN", false))
        }
        // An ordinary wall has no shear row on this page: 6-5-2 sets its minimum steel only, so there is no shear
        // strength clause to check. The reason is printed on the page as a code note (see the ordinary-wall block
        // below), not left here, because a missing row with its explanation only in the source reads as an omission.
        // Ductile walls are checked by Eq 6-65 below.
        if (input.wallType != WallType.ORDINARY) {
            if (ws == null) {
                unassessed.add("Wall shear capacity (ECP Eq 6-65): effective depth d not entered (the code gives no wall d for qu = Q/(bw d), Eq 4-24)")
            } else {
                val ok = ws.qu <= ws.qumax + 1e-9
                safetyChecks.add(ShearWallSafetyCheck("Wall shear qu <= qumax (Eq 6-65)", ws.qu, ws.qumax, "N/mm2", ok))
                codeNotes.add(String.format(
                    "Wall shear (ECP 203 Eq 6-65), critical zone: qu = 1.25 Q/(bw d) = %.3f N/mm2; " +
                    "concrete term 0.9 ac sqrt(fcu/gc) = %.3f (ac = %.3f, hw/Lw = %.2f%s); mu_st = %.4f; qumax = %.3f N/mm2. " +
                    "Vu entered is taken as the shear from earthquake loads.",
                    ws.qu, ws.qc, ws.alphaC, ws.hwOverLw,
                    if (ws.qc == 0.0) ", Pu >= 0.05 fcu Ac: concrete term neglected, 6-8-3-5 c" else "",
                    ws.muProv, ws.qumax))
            }
        }
        // Three statements of absence stood here and are deleted rather than kept as open items: the coupling
        // beam shear demand (6-8-3-7), the minimum flexural strength (6-8-3-4 c) and the 24 x tie diameter term
        // of s0 (6-8-3-3-3 d). None of them was a computation this page could ever complete, so each held every
        // ductile and coupled wall at PRELIMINARY for the life of the page while claiming nothing. The page now
        // says nothing about them, which is true, instead of saying something is missing, which reads as a check
        // that a user could satisfy. The axial-load case above the solved range is NOT deleted: that one is a
        // missing computation that would move a flexure result, and it stays reported.
        // 6-8-3-3-3 (d) refers the end-zone bars to the column tie rule, whose s0 takes 24 x the tie diameter. With
        // no diameter entered that term cannot be applied and the spacing on the sheet is only an upper bound; the
        // sheet says so rather than leaving the reader to assume the whole rule was read. A field the user emptied is
        // a different input from a field he never filled: there the spacing is refused, and the note says that instead.
        if (input.wallType != WallType.ORDINARY && beType != BoundaryElementType.NONE && input.tieDiameterCleared) {
            codeNotes.add(
                "Tie spacing s0: refused, not bounded. The tie diameter field was emptied, and the 24 x tie diameter " +
                    "term of 6-8-2-3-2, referred by 6-8-3-3-3 (d), cannot be computed without it. No tie spacing is " +
                    "printed, drawn or scheduled."
            )
        } else if (input.wallType != WallType.ORDINARY && beType != BoundaryElementType.NONE &&
            (input.tieDiameter == null || input.tieDiameter <= 0.0)
        ) {
            codeNotes.add(
                "Tie spacing s0: the 24 x tie diameter term of 6-8-2-3-2, referred by 6-8-3-3-3 (d), was not " +
                    "applied because the tie diameter was not entered, so the spacing shown is an upper bound. " +
                    "Enter the tie diameter and the term is applied."
            )
        }

        if (input.wallType == WallType.ORDINARY) {
            // ECP 203 6-5-1-1 / 6-5-3: wall thickness >= 120 mm.
            safetyChecks.add(ShearWallSafetyCheck("Minimum wall thickness 120 mm (6-5-1-1)", bw, 120.0, "mm", bw >= 120.0, direction = CheckDirection.MINIMUM))
            // No slenderness row: no second-order rule for an ordinary wall is held, so none is claimed.
            // A grade with no column in the tables takes the 240 column, which is the larger of the two and
            // therefore the conservative one; the note names the column the layout used.
            // 6-5-2-2-1's Ac,req floor is a statement about this page, not about the grade: the page does not compute
            // Ac,req, so the floor is not applied, and that is true of every ordinary wall. It was nested inside the
            // grade band below, so it printed only for a grade that borrows the 240 column and said nothing on the
            // fy 400 wall most pages hold. The band's own note stays where it belongs, inside the band.
            // The engineer sees no shear row on this wall and nothing that says why. The reason belongs on the page, not
            // only in this file, and the sentence has to be exact about what the print gives: 6-5 states no in-plane
            // shear strength for a reinforced wall, the only wall shear strength clause is Eq 6-65 under 6-8-3-5, and
            // 6-5-3-6's waiver covers a wall the code treats as unreinforced, which this one is not. It does not say
            // "not assessed" - nothing is being declined - and it does not settle 6-5-1-4 against 6-8-3-1: that
            // conflict is a code question recorded in the register, not something to explain on a design page.
            codeNotes.add(
                "Wall shear: no shear row is given for an ordinary wall. 6-5 states no in-plane shear strength for " +
                    "a reinforced wall: the print's only wall shear strength clause is Eq 6-65, under 6-8-3-5, and " +
                    "6-8-3-1 scopes that section to ductile shear walls forming part of the seismic-force-resisting " +
                    "system. 6-5-3-6 waives the shear calculation for a wall it treats as unreinforced where the design " +
                    "horizontal shear is under 0.25 of the design vertical axial force, or the mean service shear " +
                    "stress is under 0.40 N/mm2; this wall is reinforced to the 6-5-2 minimums, so that waiver is not " +
                    "its case. No shear check is computed here and none is withheld. 6-5-2 sets this wall's minimum " +
                    "steel, and that is what the rows above report.")
            codeNotes.add("6-5-2-2-1 also sets a floor of 0.50 % of the concrete area required by design (Ac,req); this page does not compute Ac,req, so that floor is not applied here.")
            if (input.fy != 240.0 && input.fy < 350.0) {
                codeNotes.add("Vertical steel minimum (Table 6-14): fy = %.0f MPa takes the 240 column, %.2f %% tension-side steel in bending".format(input.fy, tensionSideRatio(input) * 100.0))
            }
            if (input.fyv != 240.0 && input.fyv < 350.0) {
                codeNotes.add("Horizontal steel minimum (6-5-2-2-2): fyv = %.0f MPa takes the 240 column, %.2f %% of the section".format(input.fyv, minHorizontalRatio(input) * 100.0))
            }
            // Table 6-14 gives a minimum per stress state, and the section's own state selects the row. The all-tension row
            // cannot apply: Pu is entered as compression. Total steel is 0.40 % in both remaining rows (compression, and
            // the total floor of the bending row), so the layout does not depend on the state; the state only decides
            // whether the bending row's tension-side ratio is also checked.
            val totalPct = vertRebar.providedArea / (Lw * bw) * 100.0
            safetyChecks.add(ShearWallSafetyCheck(
                "Vertical steel, total of both faces (Table 6-14)", totalPct, 0.40, "%", totalPct >= 0.40 - 1e-9,
                direction = CheckDirection.MINIMUM))
            when (tableState(input, flex)) {
                TableState.COMPRESSION -> codeNotes.add("Table 6-14 row: section wholly in compression (c >= Lw), minimum 0.40 % of the section, total of both faces.")
                TableState.BENDING -> {
                    val rhoT = tensionSideRatio(input)
                    val asT = layersFor(input).filter { it.first > c }.sumOf { it.second }
                    codeNotes.add(String.format("Table 6-14 row: bending (c = %.0f mm < Lw), tension-side steel not less than %.2f %% of the section and the total not less than 0.40 %%.", c, rhoT * 100.0))
                    if (input.fy >= 350.0 && input.fcu > 30.0 && input.fcu < 40.0) {
                        // The print states two columns and no function between them. This ratio is the app's own
                        // choice and the sheet says so rather than presenting it as a citation.
                        codeNotes.add("Table 6-14 prints 0.15 % at fcu 30 and 0.18 % at fcu 40 and nothing between them: the ratio used here is interpolated linearly between the two printed columns, which is this app's choice and not a value the table states.")
                    }
                    safetyChecks.add(ShearWallSafetyCheck(
                        "Tension-side vertical steel (Table 6-14, bending)", asT, rhoT * Lw * bw, "mm2", asT >= rhoT * Lw * bw - 1e-9,
                        direction = CheckDirection.MINIMUM))
                }
                null -> if (input.flangeThickness > 0.0) {
                    codeNotes.add("Table 6-14: the stress state of a flanged wall is not derived (flexure of a flanged section is not modelled), so the bending row's tension-side ratio is not checked; the total of 0.40 % holds in both rows that can apply and is checked above.")
                } else {
                    codeNotes.add(String.format("Table 6-14: no flexure state is established (the axial load is above the force at a = Lw = %.0f kN, so the block model has no equilibrium depth), and no state row is selected. The total 0.40 %% row above still holds.", pMaxKn))
                }
            }
        }

        // A ductile wall's vertical minimum is 6-8-3-3-1: 0.25 % of the section, total of both faces, which is the
        // ratio designVerticalReinforcement sizes the distributed bars from. It is the same row as the ordinary
        // wall's Table 6-14 total, in the same shape and with the same meaning, so the two wall types report the
        // requirement the same way instead of one of them holding it silently.
        if (input.wallType != WallType.ORDINARY) {
            val totalPct = vertRebar.providedArea / (Lw * bw) * 100.0
            val minPct = minVerticalRatio(input) * 100.0
            safetyChecks.add(ShearWallSafetyCheck(
                "Vertical steel, total of both faces (6-8-3-3-1)", totalPct, minPct, "%",
                totalPct >= minPct - 1e-9, direction = CheckDirection.MINIMUM))
        }

        // ── Cross ties: 6-8-3-3-2 ج (ductile) / 6-5-2-2-2 (ordinary) ──
        // The code requires closed cross ties (>= 4/m2, tying both faces) when distributed vertical
        // steel exceeds 1% of the section or (ordinary) the wall is entirely in compression (c >= Lw).
        // This app does not schedule cross ties, so there is nothing here to pass and nothing to fail: the note
        // states the comparison and what it means for this wall. It is a note in both cases, not a row in one and
        // a note in the other. The row that stood here could only pass, and it appeared on exactly the wall that
        // needed no ties, while the wall that needed them got no row at all: a reader took the passing row for
        // evidence that the page checks cross ties, on the one wall where it does not.
        val crossTieClause = if (input.wallType == WallType.ORDINARY) "6-5-2-2-2" else "6-8-3-3-2 ج"
        val rhoVProv = vertRebar.providedArea / (input.wallThickness * input.wallLength)
        val rhoTrigger = rhoVProv > 0.01 + 1e-9
        val allCompUnknown = input.wallType == WallType.ORDINARY && (flex == null || c.isNaN())
        val allCompression = !allCompUnknown && input.wallType == WallType.ORDINARY && c >= input.wallLength
        if (rhoTrigger) {
            // A limitation, not a failed design: the code requires the ties, this app does not schedule them.
            codeNotes.add("Cross ties ($crossTieClause): %.2f %% of the section is distributed vertical steel, above the 1.00 %% beyond which the clause requires closed cross ties; they are required for this wall and this page does not schedule them".format(rhoVProv * 100.0))
        } else if (allCompUnknown) {
            codeNotes.add("Cross ties ($crossTieClause): required where the whole section is in compression (c >= Lw); " +
                "flexure did not run, so that state is not established; this page does not schedule cross ties")
        } else if (allCompression) {
            codeNotes.add("Cross ties ($crossTieClause): the section is wholly in compression (c = %.0f mm >= Lw = %.0f mm), where the clause requires closed cross ties, and %.2f %% of the section is distributed vertical steel; they are required for this wall and this page does not schedule them".format(c, input.wallLength, rhoVProv * 100.0))
        } else if (input.wallType == WallType.ORDINARY) {
            codeNotes.add("Cross ties ($crossTieClause): %.2f %% of the section is distributed vertical steel, not above the 1.00 %% beyond which the clause requires closed cross ties, and the neutral axis c = %.0f mm is inside Lw = %.0f mm, so the section is not wholly in compression; no cross ties are required for this wall, and this page does not schedule them".format(rhoVProv * 100.0, c, input.wallLength))
        } else {
            codeNotes.add("Cross ties ($crossTieClause): %.2f %% of the section is distributed vertical steel, not above the 1.00 %% beyond which the clause requires closed cross ties; no cross ties are required for this wall, and this page does not schedule them".format(rhoVProv * 100.0))
        }
        if (thicknessRuleApplies(input)) {
            val hu = input.clearHeight
            if (hu == null || hu <= 0.0) {
                unassessed.add("Wall thickness bw >= hu/10 (ECP 203 6-8-3-2): clear storey height hu not entered")
            } else {
                safetyChecks.add(ShearWallSafetyCheck(
                    "Thickness (hu/bw <= 10)", slendernessRatio, 10.0, "ratio", slenderOk
                ))
                codeNotes.add(String.format(
                    "bw >= hu/10 (ECP 203 6-8-3-2): hu = %.0f mm, hu/10 = %.0f mm, bw = %.0f mm",
                    hu, hu / 10.0, bw))
            }
        }

        // ── 7b. Flexural strength against the larger of cracking and the applied moment ────────────────────
        // ECP 203 6-8-3-4 (ج): "يجب التأكد من أن المقاومة القصوى للانحناء
        // لقطاع حائط القص لا تقل عن القيمة الأكبر من مقاومة التشريخ للقطاع أو العزوم القصوى المعرض لها القطاع."
        // Mn is the capacity this engine computes with the distributed and the concentrated vertical steel both
        // counted, which is what 6-8-3-4 (ب) on the same page requires. Mcr is Eq 4-71-a, fctr Ig / yt, with fctr
        // from Eq 4-71-b/c: 0.6 sqrt(fcu) for fy up to 500 N/mm2 and
        // 0.37 sqrt(fcu) above. The section is taken rectangular because that is the section the flexure solves; an
        // L/T wall does not reach here, its flexure refuses it.
        if (thicknessRuleApplies(input) && flex != null) {
            val fctr = if (input.fy <= 500.0) 0.6 * sqrt(input.fcu) else 0.37 * sqrt(input.fcu)
            val ig = bw * Lw * Lw * Lw / 12.0
            val mcrKnm = fctr * ig / (Lw / 2.0) / 1e6
            val muKnm = input.bendingMoment
            val crackingGoverns = mcrKnm >= muKnm
            val requiredKnm = if (crackingGoverns) mcrKnm else muKnm
            safetyChecks.add(ShearWallSafetyCheck(
                "Flexural strength vs max(Mcr, Mu) (6-8-3-4 ج)",
                Mn, requiredKnm, "kN.m", Mn >= requiredKnm - 1e-9, direction = CheckDirection.MINIMUM
            ))
            // The row says which of the two terms it compared against, and that the moment is the engineer's own
            // input: a pass that does not say which term governed cannot be told from a pass on the other one.
            if (crackingGoverns) {
                codeNotes.add(
                    "Flexural strength (6-8-3-4 ج): the cracking resistance governs, Mcr = %.0f kN.m (fctr = %.2f " +
                        "N/mm2, Eq 4-71-b/c; Ig = bw Lw^3/12, yt = Lw/2), against the entered moment " +
                        "%.0f kN.m. Mn = %.0f kN.m.".format(mcrKnm, fctr, muKnm, Mn))
            } else {
                codeNotes.add(
                    "Flexural strength (6-8-3-4 ج): the moment entered by the engineer governs, %.0f kN.m, above the " +
                        "cracking resistance Mcr = %.0f kN.m (fctr = %.2f N/mm2, Eq 4-71-b/c). That " +
                        "moment is the demand supplied on the page, not one this app derived. Mn = %.0f kN.m."
                            .format(muKnm, mcrKnm, fctr, Mn))
            }
        }

        // ── 7c. Coupling beams between shear walls, 6-8-3-7 ─────────────────────────────────────────────────
        // 6-8-3-7 items (أ) and (ب) and items (ج) to (هـ). The clause
        // is banded on the clear span over the overall depth: at or above 4 the beam follows 6-8-2-3-1, at or below
        // 2 it is reinforced with two intersecting diagonal groups symmetric about midspan, and between the two
        // either is allowed. Its shear is capped by Eq 6-66, qu = 2 Asd fy sin(alpha) / (b d gamma_s) not above
        // 0.7 sqrt(fcu / gamma_c), and the demand that cap is compared with comes from the frame analysis, which this
        // page does not perform: the entered shear is the engineer's value, named as such.
        val cbLn = input.couplingBeamClearSpan
        val cbH = input.couplingBeamHeight
        if (input.wallType != WallType.ORDINARY && cbLn > 0.0 && cbH > 0.0) {
            val lnOverH = cbLn / cbH
            when {
                lnOverH >= 4.0 -> codeNotes.add(
                    ("Coupling beam (6-8-3-7 أ): Ln/h = %.2f, at or above 4, so the beam follows the frame-beam " +
                        "conditions of 6-8-2-3-1, which ask for no diagonal reinforcement. The four-bars-per-group " +
                        "minimum, Eq 6-66 and its 0.7 sqrt(fcu/gamma_c) cap are the requirements of 6-8-3-7 (د) for " +
                        "a beam reinforced with diagonal groups, and this band is not offered that route: those " +
                        "rows are not run for this beam and no diagonal figure is printed.").format(lnOverH))
                lnOverH <= 2.0 -> codeNotes.add(
                    ("Coupling beam (6-8-3-7 ب): Ln/h = %.2f, at or below 2, so it is reinforced with two " +
                        "intersecting groups of diagonal bars symmetric about midspan (Fig 6-44).").format(lnOverH))
                else -> codeNotes.add(
                    ("Coupling beam (6-8-3-7 ج): Ln/h = %.2f, between 2 and 4, so either the 6-8-2-3-1 conditions " +
                        "or the two diagonal groups of Fig 6-44 apply.").format(lnOverH))
            }
            val cbB = input.couplingBeamLength
            val cbD = input.couplingBeamEffectiveDepth
            val nDiag = input.couplingDiagonalBarCount
            val dDiag = input.couplingDiagonalBarDiameter
            val alphaDeg = input.couplingDiagonalAngleDeg
            // 6-8-3-7 (د) is conditional: it governs the beams «التى يتم تسليحها باستخدام التسليح القطرى المتماثل حول
            // منتصف البحر», the ones reinforced with diagonal groups, and the clause names that route only in (ب) at or
            // below 2 and (ج) between 2 and 4. At or above 4, (أ) sends the beam to 6-8-2-3-1, whose items are the
            // width-to-depth ratio, the positive-to-negative capacity ratio, tension splices with hoops, the design
            // shear taken from the plastic moments with the concrete contribution neglected, and the hoop spacing:
            // none of them is a diagonal bar, a group count or Eq 6-66. So the three rows below belong to the bands
            // that offer the diagonal route, and not to this one.
            if (lnOverH < 4.0) {
                if (nDiag != null && dDiag != null && dDiag > 0.0) {
                    // 6-8-3-7 (د): each diagonal group holds at least four bars.
                    safetyChecks.add(ShearWallSafetyCheck(
                        "Diagonal bars per group (6-8-3-7 د)", nDiag.toDouble(), 4.0, "bars",
                        nDiag >= 4, direction = CheckDirection.MINIMUM))
                }
                if (cbB > 0.0 && cbD != null && cbD > 0.0 && nDiag != null && dDiag != null && alphaDeg != null) {
                    val asd = nDiag * PI * dDiag * dDiag / 4.0
                    val qu = 2.0 * asd * input.fy * sin(Math.toRadians(alphaDeg)) / (cbB * cbD * GAMMA_S)
                    val quCap = 0.7 * sqrt(input.fcu / GAMMA_C)
                    safetyChecks.add(ShearWallSafetyCheck(
                        "Coupling beam qu vs 0.7 sqrt(fcu/gamma_c) (Eq 6-66)", qu, quCap, "N/mm2",
                        qu <= quCap, direction = CheckDirection.CAPACITY))
                    val vCapKn = quCap * cbB * cbD / 1000.0
                    val demand = input.couplingBeamShear
                    if (demand == null) {
                        // A blank demand is a refusal that names the input, not a zero that passes.
                        unassessed.add(
                            "Coupling beam shear demand (6-8-3-7 هـ): the shear on the beam was not entered, so the " +
                                "capacity of Eq 6-66 has nothing to be compared with. The demand comes from the frame " +
                                "analysis, which this page does not perform.")
                    } else {
                        safetyChecks.add(ShearWallSafetyCheck(
                            "Coupling beam shear vs Eq 6-66 capacity", demand, vCapKn, "kN",
                            demand <= vCapKn, direction = CheckDirection.CAPACITY))
                        codeNotes.add(
                            "Coupling beam shear (6-8-3-7 هـ): the demand %.0f kN is the value entered by the engineer, " +
                                "not one this app derived; Eq 6-66 capacity = %.0f kN.".format(demand, vCapKn))
                    }
                } else {
                    unassessed.add(
                        "Coupling beam (6-8-3-7 هـ): the beam width, its effective depth, the diagonal bar count and " +
                            "diameter or the diagonal angle is not entered, so Eq 6-66 is not assessed.")
                }
            }
            // (د) also requires the diagonal groups to be tied per 6-8-2-3-2 and anchored in the wall by at least
            // Ld. Neither is a number this page computes, and neither is claimed here - and neither is a statement
            // about a beam at or above 4, which the clause sends to 6-8-2-3-1 and which has no diagonal groups here.
            if (lnOverH < 4.0) {
                codeNotes.add(
                    "Coupling beam detailing (6-8-3-7 د): the diagonal groups are tied to 6-8-2-3-2 and anchored in " +
                        "the wall by at least the development length Ld; this page does not compute or schedule either.")
            }
        }

        // ── 8. Quantities per story ────────────────────────────────
        val concreteVolPerStory = Lw * bw * input.wallHeight / 1e9  // m³
        val vertBarsCount = vertRebar.bars.toDouble()
        val vertLength = vertBarsCount * input.wallHeight / 1000.0  // m
        val vertWeight = vertLength * PI * (vertRebar.diameter / 2.0).pow(2) / 1e6 * 7850.0  // kg
        val horzBarsCount = 2.0 * ((input.wallHeight / horzRebar.spacing) + 1)
        val horzLength = horzBarsCount * Lw / 1000.0
        val horzWeight = horzLength * PI * (horzRebar.diameter / 2.0).pow(2) / 1e6 * 7850.0
        val totalWeight = vertWeight + horzWeight

        // ── 9. Overall safety ──────────────────────────────────────
        val beOk = beRebar?.let { it.providedArea >= it.requiredArea } ?: true
        if (beRebar != null) {
            safetyChecks.add(ShearWallSafetyCheck(
                // provided against the required area, in the order every other row uses: the limit cell is the floor.
                "End-zone vertical steel (As,req <= As,prov)", beRebar.providedArea, beRebar.requiredArea, "mm2", beOk, direction = CheckDirection.MINIMUM
            ))
        }
        // isSafe means every required check ran and passed; unassessed items keep it false (verdict INCOMPLETE).
        // The thickness rule covers ductile walls only (6-8-3-1), so a wall outside it is not held to a
        // slenderness result it never had; every wall it does cover still has to pass the pair.
        // The rows are read first: without that term a wall whose flexure row failed came back isSafe = true,
        // because flexure is reported as a row and not as one of the three values beside it. SBC and ACI both
        // carry the term; this lane did not.
        val overallSafe = safetyChecks.none { !it.isSafe } &&
            unassessed.isEmpty() && (!thicknessRuleApplies(input) || slenderOk) && beOk
        // Utilization only from assessed checks (thickness ratio/10, end-zone steel req/prov).
        // NaN when no ratio was assessed: never a fake zero.
        val assessedRatios = listOfNotNull(
            if (slendernessRatio > 0.0) slendernessRatio / 10.0 else null,
            beRebar?.let { if (it.providedArea > 0) it.requiredArea / it.providedArea else 2.0 },
            if (flex != null) flexUtilRatio else null)
        val maxUtil = assessedRatios.maxOrNull() ?: Double.NaN

        // ── Calculation steps ──────────────────────────────────────
        // The page, the report and the reader get one list. Each step's number is read off the same local the
        // result field above was built from, so a step cannot drift from the result it explains, and the test can
        // hold the two against each other. A check the engine declined is a step of its own (NOT_RUN) with the
        // reason the result carries in `unassessed`, because the report prints that sentence and a screen that
        // dropped it would be the shorter of the two. A check this page never makes on this wall type - an ordinary
        // wall's in-plane shear strength, which 6-5 does not give - gets no step: there is no result field to
        // explain, and a step saying so would read as a check a user could satisfy.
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
            formula = "Lw x bw; Hw = n x h",
            values = String.format(
                "Lw = %.0f mm, bw = %.0f mm, n = %d, h = %.0f mm",
                Lw, bw, input.numberOfStories, input.wallHeight),
            result = String.format("Hw = %.0f mm, Ag = %.0f mm2, d = %.0f mm", Hw, Ag, d),
            code = "ECP 203 6-8-3"
        )

        if (flex != null) {
            step(
                title = "Flexural capacity",
                formula = "0.67 fcu/gamma_c on a = 0.8c, ecu = 0.003, steel at fy/gamma_s",
                values = String.format(
                    "fcu = %.0f MPa, Pu = %.0f kN, Mu = %.1f kN.m",
                    input.fcu, input.axialLoad, input.bendingMoment),
                result = String.format(
                    "Mn = %.1f kN.m, c = %.1f mm, a = %.1f mm, Mu/Mn = %.2f",
                    Mn, c, a, flexUtilRatio),
                code = "ECP 203 4-2-1-1",
                status = if (flexOk) StepStatus.CHECK_PASS else StepStatus.CHECK_FAIL,
                pass = flexOk
            )
        }

        step(
            title = "Vertical reinforcement",
            formula = "As provided >= As required, spacing <= the clause maximum",
            values = String.format(
                "required As = %.0f mm2, spacing maximum %.0f mm",
                vertRebar.requiredArea, vertSMax),
            result = String.format(
                "%d phi %d @ %d mm, As = %.0f mm2",
                vertRebar.bars, vertRebar.diameter, vertRebar.spacing, vertRebar.providedArea),
            code = "ECP 203 $vertClause"
        )

        val horzMinOk = horzPct >= horzMinPct - 1e-9
        step(
            title = "Horizontal reinforcement",
            formula = "Ast/(bw s) >= the clause minimum, spacing <= the clause maximum",
            values = String.format(
                "minimum = %.2f %%, spacing maximum %.0f mm", horzMinPct, horzSMax),
            result = String.format(
                "%d phi %d @ %d mm, As = %.0f mm2, provided %.2f %%",
                horzRebar.bars, horzRebar.diameter, horzRebar.spacing, horzRebar.providedArea, horzPct),
            code = "ECP 203 $horzClause",
            status = if (horzMinOk) StepStatus.CHECK_PASS else StepStatus.CHECK_FAIL,
            pass = horzMinOk
        )

        if (input.wallType != WallType.ORDINARY && ws != null) {
            val shearOk = ws.qu <= ws.qumax + 1e-9
            step(
                title = "Wall shear, critical zone",
                formula = "qu = 1.25 Q/(bw d) <= qumax (Eq 6-65)",
                values = String.format(
                    "Q = %.1f kN, bw = %.0f mm, ac = %.3f, hw/Lw = %.2f",
                    input.shearForce, bw, ws.alphaC, ws.hwOverLw),
                result = String.format(
                    "qu = %.3f N/mm2, qumax = %.3f N/mm2", ws.qu, ws.qumax),
                code = "ECP 203 6-8-3-5 (Eq 6-65)",
                status = if (shearOk) StepStatus.CHECK_PASS else StepStatus.CHECK_FAIL,
                pass = shearOk
            )
        }

        if (beType != BoundaryElementType.NONE && beRebar != null) {
            // The same expression the result field carries, so the step's zone length and
            // boundaryElementLength are one number and not two.
            val beLength = if (c.isFinite()) c / 2.0 else Double.NaN
            // One wording for the tie, shared with the result card and the DXF sheet: the three states are the
            // engine's own, and a second spelling here is how the page and the sheet drift apart.
            val ties = ", ties " + com.civileg.app.domain.ShearWallTieText.of(be.tieDiameterMm, be.tieSpacingMm)
            val beOk = beRebar.ratio >= 1.0
            step(
                title = "Boundary element",
                formula = "zone length = c/2, end bars sized from the compression zone",
                values = String.format(
                    "end bars %d phi %d",
                    beRebar.bars, beRebar.diameter),
                result = String.format(
                    "%s, zone = %.0f mm, As = %.0f mm2 against %.0f mm2",
                    beType.displayName, beLength, beRebar.providedArea, beRebar.requiredArea) + ties,
                code = "ECP 203 6-8-3-3-3",
                status = if (beOk) StepStatus.CHECK_PASS else StepStatus.CHECK_FAIL,
                pass = beOk
            )
        }

        val hu = input.clearHeight
        if (hu != null && hu > 0.0 && slendernessRatio.isFinite()) {
            step(
                title = "Slenderness",
                formula = "hu/bw <= 10",
                values = String.format("hu = %.0f mm, bw = %.0f mm", hu, bw),
                result = String.format("hu/bw = %.2f", slendernessRatio),
                code = "ECP 203 6-8-3-2",
                status = if (slenderOk) StepStatus.CHECK_PASS else StepStatus.CHECK_FAIL,
                pass = slenderOk
            )
        }

        // Every check the engine declined, in the engine's own words: the report prints these sentences, so the
        // step list carries them instead of a gap where a row used to be.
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
            isSafe = overallSafe,
            utilizationRatio = maxUtil,
            flexuralOk = flexOk,
            momentCapacity = Mn,
            axialCapacity = Pn,
            compressionDepth = a,
            neutralAxisDepth = c,
            verticalReinforcement = vertRebar,
            verticalBarsSizedFromDemand = vertLayout.sizedFromDemand,
            boundaryElementType = beType,
            boundaryElementReinforcement = beRebar,
            // ECP 203 6-8-3-3-3: the concentrated end zone is c/2 from Fig 6-42, read off the flexural neutral
            // axis this page already reports, so the drawing draws the zone the design took rather than a fraction.
            boundaryElementLength = if (beRebar != null && c.isFinite()) c / 2.0 else Double.NaN,
            // The tie the end bars are tied with and the s0 it produced: the page prints them and the drawing draws
            // them, and neither may invent one.
            boundaryElementTieDiameterMm = be.tieDiameterMm,
            boundaryElementTieSpacingMm = be.tieSpacingMm,
            shearCapacity = Vn,
            concreteShearCapacity = Vc,
            steelShearCapacity = Vs,
            horizontalReinforcement = horzRebar,
            horizontalBarsSizedFromDemand = horzLayout.sizedFromDemand,
            slendernessOk = slenderOk,
            slendernessRatio = slendernessRatio,
            couplingBeamResult = null,  // invented coupling-beam estimate removed (see unassessed)
            concreteVolumePerStory = concreteVolPerStory,
            steelWeightPerStory = totalWeight,
            warnings = warnings,
            codeNotes = codeNotes,
            safetyChecks = safetyChecks,
            unassessed = unassessed,
            // The basis of every number above: which edition was read, and how the entered strength was read. A pass
            // that does not say this cannot be checked by the person reading it.
            basisNotes = listOf("Basis: ECP 203 6-8-3, read from the print. The entered strength is fcu (cube) and is used directly, with gamma_c = 1.5 and gamma_s = 1.15 and no cube-to-cylinder conversion."),
            calculationSteps = steps,
        )
    }

    // ══════════════════════════════════════════════════════════════════
    // 2. FLEXURAL STRENGTH — Wall as column (K-method)
    // ══════════════════════════════════════════════════════════════════

    /**
     * Calculate flexural (Mn) and axial (Pn) capacity.
     * Uses the simplified K-method per ECP 203 §4-2-1-2.
     *
     * Treats the wall section as a column with:
     *  - Distributed reinforcement (minimum ρ = 0.0025)
     *  - Concentrated reinforcement at tension/compression ends
     *
     * Iterative solution for neutral axis depth under combined loading.
     */
    override fun calculateFlexuralStrength(input: ShearWallInput): Pair<Double, Double> {
        InputGuard.notNull("input", input)
        InputGuard.positive("fcu", input.fcu)
        InputGuard.positive("fy", input.fy)
        InputGuard.positive("wallLength", input.wallLength)
        InputGuard.positive("wallThickness", input.wallThickness)
        val flex = flexureFor(input).first ?: return Pair(0.0, 0.0)
        return Pair(flex.mn, flex.pMax)
    }

    /** Neutral axis c (mm), Mn at the applied Pu (kN.m), pMax = axial force at a = Lw (kN). */
    internal data class FlexureResult(val c: Double, val mn: Double, val pMax: Double)

    /** Bars laid out by this engine, with the fact the page has to print beside them: were they sized from a
     *  required area, or are they the code's minimum ratio with the app choosing the bar? The flag is set inside
     *  the function that makes the choice, so the screen reads a fact instead of inferring one from whether a
     *  check ran. */
    private data class WallBarLayout(val rebar: RebarResult, val sizedFromDemand: Boolean)

    /** Distributed bars of the laid-out wall (two curtains, evenly spread between the covers). Ordinary walls only:
     *  the coordinates of the concentrated end steel of ductile walls are not specified by the code (Fig 6-43
     *  gives no placement), so ductile flexure is not assessed. */
    internal fun layersFor(input: ShearWallInput): List<Pair<Double, Double>> {
        val Lw = input.wallLength
        val vert = designVerticalReinforcement(input, 0.0, 0.0, 0.0).rebar
        val perCurtain = vert.bars / 2
        val area = 2.0 * PI * vert.diameter * vert.diameter / 4.0
        val span = Lw - 2 * input.clearCover
        return (0 until perCurtain).map { i ->
            val x = if (perCurtain > 1) input.clearCover + i * span / (perCurtain - 1) else Lw / 2.0
            Pair(x, area)
        }
    }

    /** The concentrated end steel of a ductile wall as flexure layers, from the bars the user enters: [ShearWallInput.endBarCount] bars of
     *  [ShearWallInput.endBarDiameter] at each end, spread evenly over the zone length [ShearWallInput.endZoneLength] measured from the
     *  wall end, first bar at the cover and last at the zone edge less the cover, two bars per station (one per face).
     *  null = any of the three not entered, or a zone that does not fit. No value is supplied for the user. */
    internal fun endZoneLayers(input: ShearWallInput): List<Pair<Double, Double>>? {
        if (input.wallType == WallType.ORDINARY) return null
        val n = input.endBarCount ?: return null
        val dia = input.endBarDiameter ?: return null
        val zone = input.endZoneLength
        if (n < 2 || dia <= 0.0 || zone <= 2 * input.clearCover || zone > input.wallLength / 2.0) return null
        val stations = (n + 1) / 2
        val areaPerStation = n * PI * dia * dia / 4.0 / stations
        val xs = (0 until stations).map { i ->
            if (stations > 1) input.clearCover + i * (zone - 2 * input.clearCover) / (stations - 1) else input.clearCover
        }
        val left = xs.map { Pair(it, areaPerStation) }
        val right = xs.map { Pair(input.wallLength - it, areaPerStation) }
        return left + right
    }

    private fun flexureFor(input: ShearWallInput): Pair<FlexureResult?, String?> {
        if (input.flangeThickness > 0.0) return Pair(null, "L/T flanged wall section is not modelled")
        val endLayers = endZoneLayers(input)
        if (input.wallType != WallType.ORDINARY && endLayers == null) {
            return Pair(null, "ductile wall: the end-zone bars are not entered (number per end, diameter and zone length), so the layout the flexure runs on is not known")
        }
        val r = solveFlexure(input.wallLength, input.wallThickness, input.fcu, input.fy, layersFor(input) + (endLayers ?: emptyList()), input.axialLoad * 1000.0)
            ?: return Pair(null, "axial load is above the range solved (near pure compression, the e0 = 0.002 rule of 4-2-1-1 item 7 is not applied)")
        return Pair(r, null)
    }

    /** Internal axial force (N, compression +) and moment about Lw/2 (N.mm) at neutral axis depth c. */
    internal fun sectionForces(
        Lw: Double, bw: Double, fcu: Double, fy: Double,
        layers: List<Pair<Double, Double>>, c: Double
    ): Pair<Double, Double> {
        val fc = 0.67 * fcu / GAMMA_C
        val fyd = fy / GAMMA_S
        val a = min(0.8 * c, Lw)
        var p = fc * bw * a
        var m = p * (Lw / 2.0 - a / 2.0)
        for ((x, as_) in layers) {
            val eps = EPSILON_CU * (c - x) / c
            var fs = (ES * eps).coerceIn(-fyd, fyd)
            if (x <= a) fs -= fc  // concrete displaced by the bar
            val f = fs * as_
            p += f
            m += f * (Lw / 2.0 - x)
        }
        return Pair(p, m)
    }

    /**
     * Strain-compatibility capacity of a rectangular wall, ECP 203 4-2-1-1.
     * layers = (distance from the compression face in mm, steel area in mm2). PuN in N, compression positive.
     * Returns null when PuN exceeds the force at a = Lw (c = Lw/0.8).
     */
    internal fun solveFlexure(
        Lw: Double, bw: Double, fcu: Double, fy: Double,
        layers: List<Pair<Double, Double>>, PuN: Double
    ): FlexureResult? {
        fun forces(c: Double) = sectionForces(Lw, bw, fcu, fy, layers, c)
        val cTop = Lw / 0.8
        val pMax = forces(cTop).first
        if (PuN > pMax) return null
        var lo = 1e-3
        var hi = cTop
        if (forces(lo).first >= PuN) hi = lo else {
            repeat(80) {
                val mid = 0.5 * (lo + hi)
                if (forces(mid).first < PuN) lo = mid else hi = mid
            }
        }
        val c = hi
        return FlexureResult(c, forces(c).second / 1e6, pMax / 1000.0)
    }

    // ══════════════════════════════════════════════════════════════════
    // 3. SHEAR STRENGTH — ECP 203 §4-2-2
    // ══════════════════════════════════════════════════════════════════

    /**
     * Calculate concrete and steel shear capacities per ECP 203.
     *
     * Concrete shear: Vc = 0.24 × √(fcu + 0.1×Nu/(b×d)) × b × d / γc
     *   Simplified: Vc ≈ 0.4 × √fcu × b × L (for preliminary)
     *
     * Steel shear: Vs = Asv × (fyv/γs) × d / s
     *
     * @return Pair<Vc_kN, Vs_kN>
     */
    fun calculateShearStrength(input: ShearWallInput): Pair<Double, Double> {
        // ── InputGuard (ADR-010) — ECP 203 ──
        InputGuard.notNull("input", input)
        InputGuard.positive("fcu", input.fcu)
        InputGuard.positive("fyv", input.fyv)
        InputGuard.positive("wallLength", input.wallLength)
        InputGuard.positive("wallThickness", input.wallThickness)

        val Lw = input.wallLength
        val bw = input.wallThickness
        val fcu = input.fcu
        // Capped at 420 N/mm2 for the shear steel only: ECP 203 4-2-2-1-6 item (هـ).
        // The flexural and vertical steel of the wall keep the entered fyv.
        val fyv = minOf(input.fyv, FY_WEB_MAX)
        val Vu = input.shearForce       // kN
        val Nu = input.axialLoad         // kN (compression positive)
        val d = 0.8 * Lw
        val NuN = Nu * 1000.0           // N

        // ── Concrete shear capacity ────────────────────────────────
        // ECP 203 §4-2-2 for walls with axial load:
        // Vc = 0.24 × √(fcu + 0.1 × Nu/(b×d)) × b × d / γc
        // ECP 203 6-8-3-5 (Eq 6-65) replaces the former 0.24 formula:
        //  SPECIAL/COUPLED (ductile shear walls): Vc = 0.9 αc √(fcu/γc) bw d, Eq 6-65 concrete term.
        //  ORDINARY: no dedicated wall shear clause was read; the ch.4 beam rule with stirrups is used
        //  (cracked qcu = 0.12 √(fcu/γc) x δc, Eq 4-30/4-31). UNVERIFIED applicability.
        val vcStress = wallConcreteShearStress(input)
        val Vc = vcStress * bw * d / 1000.0  // kN

        // ── Steel shear required ───────────────────────────────────
        val VsRequired = max(0.0, Vu - Vc)
        val fyvDesign = fyv / GAMMA_S

        // ── Select horizontal reinforcement for Vs ─────────────────
        // Minimum: ρh = 0.0025 → Asv/s = 0.0025 × bw
        val minAsvPerS = RHO_H_MIN * bw  // mm²/mm
        val designAsvPerS = max(VsRequired * 1000.0 / (fyvDesign * d).coerceAtLeast(1.0), minAsvPerS)

        // Select bar diameter and spacing
        // Max spacing: min(L/5, 3t, 450mm) per ECP
        // ECP 203 6-8-3-3-2: distributed steel spacing <= 200 mm in shear walls.
        val maxSpacing = if (input.wallType == WallType.ORDINARY) minOf(Lw / 5.0, 3 * bw, 450.0)
                         else minOf(Lw / 5.0, 3 * bw, 200.0)

        // A spacing that was never achieved is not a spacing: when no diameter provides designAsvPerS
        // between the buildability floor and the maximum, this returns no value and the reason, rather
        // than an initialised pair. The floor is 75 mm, a typed buildability default with no clause
        // behind it (neither ECP 203 nor ACI states it as a minimum spacing for wall reinforcement).
        val (Vs, _) = horizontalShearSteel(designAsvPerS, fyvDesign, d, maxSpacing)

        return Pair(Vc, Vs)
    }

    /**
     * Horizontal shear steel for a required [designAsvPerS] (mm²/mm), as (Vs in kN, null) or
     * (NaN, the reason nothing was selected). No spacing is clamped: a required spacing below the floor
     * means that bar cannot provide the ratio at a buildable spacing, so the next diameter is tried, and
     * if none fits nothing is reported.
     */
    private fun horizontalShearSteel(
        designAsvPerS: Double, fyvDesign: Double, d: Double, maxSpacing: Double
    ): Pair<Double, String?> {
        val minSpacing = 75.0
        for (dia in SMALL_BAR_DIAMETERS) {
            val asBar = PI * dia * dia / 4
            val spacing = asBar / designAsvPerS
            if (spacing >= minSpacing && spacing <= maxSpacing) {
                val vs = asBar / spacing * fyvDesign * d / 1000.0
                return Pair(vs, null)
            }
        }
        val largest = SMALL_BAR_DIAMETERS.last()
        val largestSpacing = PI * largest * largest / 4 / designAsvPerS
        return Pair(
            Double.NaN,
            "No bar diameter provides ${"%.4f".format(designAsvPerS)} mm2/mm between " +
                "${"%.0f".format(minSpacing)} mm and ${"%.0f".format(maxSpacing)} mm for this wall: " +
                "the largest bar, ${"%.0f".format(largest)} mm, needs ${"%.1f".format(largestSpacing)} mm. " +
                "No spacing is reported and Vs is not assessed."
        )
    }

    /** The refusal sentence for the horizontal bar selection, or null when a bar was selected. */
    fun horizontalBarRefusal(input: ShearWallInput): String? {
        val bw = input.wallThickness
        val Lw = input.wallLength
        val d = 0.8 * Lw
        val Vc = wallConcreteShearStress(input) * bw * d / 1000.0
        val fyvDesign = input.fyv / GAMMA_S
        val VsRequired = max(0.0, input.shearForce - Vc)
        val minAsvPerS = RHO_H_MIN * bw
        val designAsvPerS = max(VsRequired * 1000.0 / (fyvDesign * d).coerceAtLeast(1.0), minAsvPerS)
        val maxSpacing = if (input.wallType == WallType.ORDINARY) minOf(Lw / 5.0, 3 * bw, 450.0)
                         else minOf(Lw / 5.0, 3 * bw, 200.0)
        return horizontalShearSteel(designAsvPerS, fyvDesign, d, maxSpacing).second
    }

    // ══════════════════════════════════════════════════════════════════
    // 4. BOUNDARY ELEMENT DESIGN — ECP 203 6-8-3-3-3
    // ══════════════════════════════════════════════════════════════════

    /**
     * End-zone (concentrated) vertical steel and ties for ductile walls.
     * ECP 203 6-8-3-3-3; ordinary walls return NONE.
     */
    override fun designBoundaryElements(input: ShearWallInput): BoundaryElementDesign {
        InputGuard.notNull("input", input)
        InputGuard.positive("fcu", input.fcu)
        InputGuard.positive("fy", input.fy)
        InputGuard.positive("wallLength", input.wallLength)
        InputGuard.positive("wallThickness", input.wallThickness)

        // ECP 203 6-8-3 (concentrated end steel, ties) applies to ductile walls only (6-8-3-1).
        // No ECP criterion for ordinary walls was found: nothing is designed or shown for them.
        if (input.wallType == WallType.ORDINARY) return BoundaryElementDesign(BoundaryElementType.NONE, null)

        val Lw = input.wallLength
        val bw = input.wallThickness
        // End-zone length c/2 (Fig 6-42) is reported from the flexural neutral axis (result.neutralAxisDepth).
        val bn = input.endBarCount
        val bd = input.endBarDiameter
        val entered = endZoneLayers(input) != null && bn != null && bd != null

        // ECP 203 6-8-3-3-3 (c): concentrated vertical steel at each wall end
        // >= 0.2 % of the gross wall concrete area inside the critical zone (>= 0.1 % outside it).
        // The design section is the base, i.e. inside the critical zone, so 0.2 % governs.
        // Hand check: Lw 4000, bw 300 -> 0.002 x 4000 x 300 = 2400 mm2 per end.
        val reqAsBe = 0.002 * Lw * bw

        // Bars >= 12 mm (6-8-3-3-3 b). Layout choice (not a code value): first diameter needing <= 12 bars.
        val candidates = BAR_DIAMETERS.filter { it >= 12.0 }
        var beBarDia = candidates.last()
        var beBarCount = ceil(reqAsBe / (PI * beBarDia * beBarDia / 4)).toInt().coerceAtLeast(4)
        for (dia in candidates) {
            val n = ceil(reqAsBe / (PI * dia * dia / 4)).toInt().coerceAtLeast(4)
            if (n <= 12) { beBarDia = dia; beBarCount = n; break }
        }
        // The bars the user entered replace the suggested ones, so the row, the flexure and the drawing read the same steel.
        if (entered) { beBarCount = bn!!; beBarDia = bd!! }
        val provAsBe = beBarCount * PI * beBarDia * beBarDia / 4

        // Ties: 6-8-3-3-3 (d) is a pure referral. It states no tie spacing of its own: the concentrated
        // vertical bars are tied with ties meeting 6-8-2-3-2, and the whole spacing rule lives in that
        // clause, item (ي):
        // s0 = min(bar-dia term, 24 x tie dia, half the smaller section dimension, 150 mm).
        // The referred column rule gives the bar-dia term as 8 x the smallest bar dia, flat, with no
        // grade condition. The 8 at 420 steel / 6 at 500 steel split is the beam clause's (6-8-2-3-1 e),
        // not this one: the app applies it here as its own conservative choice, since a spacing tighter
        // than the clause demands is always permitted. The 6 branch is the smaller, tighter spacing.
        // The tie-diameter rule below is the app's: UNVERIFIED, listed in the patch notes.
        // The 24 x tie-diameter term of the clause is applied when the tie diameter is entered (see below); with no
        // diameter entered the spacing printed is an upper bound on s0, and the sheet says so. When the field was
        // emptied on purpose the spacing is refused: a spacing that drops one of the clause's four terms is a number
        // nobody's rule produced, and this spacing is drawn and scheduled from here.
        // The half-section term is half the smaller dimension of the end zone. When the zone length was not
        // entered, the wall thickness is the only dimension known, so it is used and said: the spacing is then read
        // on a larger dimension than the zone would give, which is the unconservative side, and a note on the sheet
        // is the least this engine can do about it.
        val smallerDim = if (input.endZoneLength > 0) min(input.endZoneLength, bw) else bw
        val barDiaTerm = if (input.fy > 420.0) 6.0 * beBarDia else 8.0 * beBarDia
        // The 24 x tie diameter term of the referred rule, applied from the diameter the engineer enters.
        val tieDia = if (input.tieDiameterCleared) null else input.tieDiameter?.takeIf { it > 0.0 }
        // s0 = min(bar-dia term, 24 x tie dia, half the smaller section dimension, 150 mm). Null when the tie diameter
        // was cleared: the clause's own term cannot be computed, so there is no s0 to print, draw or schedule.
        val tieSpacing: Double? = if (input.tieDiameterCleared) null
            else minOf(barDiaTerm, tieDia?.let { 24.0 * it } ?: Double.MAX_VALUE, smallerDim / 2.0, 150.0)

        val rebarResult = RebarResult(
            bars = beBarCount,
            diameter = beBarDia.toInt(),
            spacing = tieSpacing?.toInt() ?: 0,
            providedArea = provAsBe,
            requiredArea = reqAsBe,
            ratio = provAsBe / reqAsBe
        )
        return BoundaryElementDesign(BoundaryElementType.SPECIAL, rebarResult,
            tieDiameterMm = tieDia, tieSpacingMm = tieSpacing)
    }

    // ══════════════════════════════════════════════════════════════════
    // 5. COUPLING BEAM DESIGN
    // ══════════════════════════════════════════════════════════════════

    // Coupling beams: 6-8-3-7's own checks are reported as rows in designWall (the Ln/h band, the diagonal-bar
    // minimum, Eq 6-66's stress cap and the entered demand against its capacity), because none of them sizes a
    // beam. This function still returns no beam design: the bar schedule and the transverse steel the former body
    // invented (0.15 diagonal trigger, 30% shear redistribution, a transverse spacing rule) were unsourced and are
    // not reinstated here.
    override fun designCouplingBeam(input: ShearWallInput): CouplingBeamResult? = null

    // ══════════════════════════════════════════════════════════════════
    // 6. SLENDERNESS CHECK — H/t ratio
    // ══════════════════════════════════════════════════════════════════

    /**
     * Wall slenderness as the thickness rule of ECP 203 6-8-3-2: bw >= hu/10, hu the clear storey
     * height. No second-order H/t rule is implemented: no text stating one is held, so none is claimed
     * here and the unassessed list carries that statement for the page.
     *
     * @return Pair(isOk, ratio); (false, NaN) when hu is not entered, because a missing input is not a pass.
     */
    override fun checkSlenderness(input: ShearWallInput): Pair<Boolean, Double> {
        // ── InputGuard (ADR-010) — ECP 203 ──
        InputGuard.notNull("input", input)
        InputGuard.positive("wallLength", input.wallLength)
        InputGuard.positive("wallThickness", input.wallThickness)
        InputGuard.positive("wallHeight", input.wallHeight)

        // ECP 203 6-8-3-2: wall thickness >= hu/10, hu = clear storey height.
        // hu is a user input. Not entered => not assessed: (false, NaN), reported in ShearWallResult.unassessed.
        val hu = input.clearHeight
        // The pair reports the 6-8-3-2 test itself, never a claim about a check that did not run: no hu, or a
        // wall the rule does not cover, gives (false, NaN) and the comparison gives its result. A wall outside
        // the rule is kept out of the verdict below instead, so an ordinary wall is not held at a failure for
        // a ratio nobody assessed.
        if (hu == null || hu <= 0.0) return Pair(false, Double.NaN)
        val ratio = hu / input.wallThickness
        return Pair(ratio <= 10.0, ratio)
    }

    /** 6-8-3 covers ductile walls only (6-8-3-1). Flanged/barbell walls: Fig 6-42-b not modelled, so skipped. */
    private fun thicknessRuleApplies(input: ShearWallInput): Boolean =
        input.wallType != WallType.ORDINARY && input.flangeThickness <= 0.0

    // ══════════════════════════════════════════════════════════════════
    // 9. VERTICAL REINFORCEMENT DESIGN
    // ══════════════════════════════════════════════════════════════════

    /**
     * Design vertical reinforcement (distributed + concentrated at ends).
     * Minimum ρv = 0.0025.
     * Maximum spacing: min(L/3, 3t, 450mm).
     */
    /** Minimum vertical steel ratio (total of both faces), ECP 203.
     *  Ductile walls: 6-8-3-3-1 0.25 %.
     *  Ordinary walls: Table 6-14, 6-5-2-2-1. Rows by stress state: all tension 0.80 % (mild) or 0.45 %,
     *  all compression 0.40 %, bending: tension-side ratio per [tensionSideRatio], total not less than 0.40 %.
     *  Pu is entered as compression, so the all-tension row cannot apply and the total is 0.40 % in both rows left. */
    internal fun minVerticalRatio(input: ShearWallInput): Double =
        if (input.wallType != WallType.ORDINARY) 0.0025 else 0.0040

    /** Bending row of Table 6-14, 6-5-2-2-1: tension-side steel as a share of the section. Mild steel (fy = 240) 0.25 %;
     *  fy >= 350: 0.15 % for fcu <= 30, 0.18 % for fcu >= 40, linear between. 240 < fy < 350 is not in the table: the 240 value. */
    internal fun tensionSideRatio(input: ShearWallInput): Double =
        if (input.fy < 350.0) 0.0025
        else if (input.fcu <= 30.0) 0.0015
        else if (input.fcu >= 40.0) 0.0018
        else 0.0015 + (input.fcu - 30.0) / 10.0 * 0.0003

    internal enum class TableState { COMPRESSION, BENDING }

    /** The Table 6-14 row the section's own state selects. null = not derived (flanged wall: flexure is not modelled).
     *  No result from the flexure solve means the axial load is above the force at a = Lw, the whole section in compression. */
    internal fun tableState(input: ShearWallInput, flex: FlexureResult?): TableState? = when {
        input.flangeThickness > 0.0 -> null
        flex == null -> null   // no equilibrium depth under the block model: the state is not established, and none is printed
        flex.c >= input.wallLength -> TableState.COMPRESSION
        else -> TableState.BENDING
    }

    /** Minimum horizontal steel ratio. Ductile: 6-8-3-3-1/2 0.25 %. Ordinary: 6-5-2-2-2:
     *  0.30 % for fy = 240, 0.25 % for fy >= 350 (240 < fy < 350 not in the clause: 0.30 % used). */
    internal fun minHorizontalRatio(input: ShearWallInput): Double =
        if (input.wallType != WallType.ORDINARY) 0.0025
        else if (input.fyv >= 350.0) 0.0025 else 0.0030

    /** Picks the smallest bar (from [dias], >= minDia) whose area at the maximum permitted spacing gives the
     *  required area per curtain; if none does, the largest bar at a reduced spacing. No spacing is invented. */
    private fun pickCurtain(areaPerMeterPerCurtain: Double, sMax: Double, minDia: Double, dias: List<Double>): Pair<Double, Double> {
        val ok = dias.filter { it >= minDia }
        for (dia in ok) {
            if (PI * dia * dia / 4.0 * 1000.0 / sMax >= areaPerMeterPerCurtain) return Pair(dia, sMax)
        }
        val dia = ok.last()
        val s = Math.floor(PI * dia * dia / 4.0 * 1000.0 / areaPerMeterPerCurtain / 5.0) * 5.0
        return Pair(dia, s.coerceAtLeast(50.0))
    }

    /**
     * Minimum-steel LAYOUT of the distributed vertical bars (two curtains, one per face).
     * Not a capacity result: flexure is not assessed. Ordinary: Table 6-14 total 0.40 %, bars >= 10 mm,
     * spacing <= 250 mm (6-5-2-2-1). Ductile: 0.25 %, bars >= 10 mm, spacing <= 200 mm (6-8-3-3-1/2).
     */
    /** The ceiling the distributed vertical bars are held under: 250 mm on an ordinary wall (6-5-2-2-1), 200 mm on
     *  a ductile one (6-8-3-3-1/2). Read here by the layout and by the row that states the ceiling, so the two cannot
     *  drift apart. */
    internal fun verticalSpacingCap(input: ShearWallInput): Double =
        if (input.wallType == WallType.ORDINARY) 250.0 else 200.0

    private fun designVerticalReinforcement(
        input: ShearWallInput, a: Double, d: Double, c: Double
    ): WallBarLayout {
        val Lw = input.wallLength
        val bw = input.wallThickness
        val reqTotal = minVerticalRatio(input) * bw * Lw                       // mm2
        val perCurtainPerM = minVerticalRatio(input) * bw * 1000.0 / 2.0         // mm2/m
        val sMax = verticalSpacingCap(input)
        val (dia, s) = pickCurtain(perCurtainPerM, sMax, 10.0, SMALL_BAR_DIAMETERS)
        val perCurtain = Math.floor((Lw - 2 * input.clearCover) / s).toInt() + 1
        val bars = 2 * perCurtain
        val prov = bars * PI * dia * dia / 4.0
        // a, d and c are not used: the area is the minimum ratio and the bar is the app's pick. The bars this
        // function returns are therefore never sized from a required area, and it says so here rather than
        // leaving the page to infer it from whether some other check ran.
        return WallBarLayout(
            RebarResult(
                bars = bars, diameter = dia.toInt(), spacing = s.toInt(),
                providedArea = prov, requiredArea = reqTotal,
                ratio = if (reqTotal > 0) prov / reqTotal else 1.0
            ),
            sizedFromDemand = false
        )
    }

    // ══════════════════════════════════════════════════════════════════
    // 10. HORIZONTAL REINFORCEMENT DESIGN
    // ══════════════════════════════════════════════════════════════════

    /**
     * Minimum-steel LAYOUT of the horizontal bars (two curtains). Shear capacity is not assessed.
     * Ordinary: 6-5-2-2-2: bar >= max(8 mm, 0.25 x vertical bar), spacing <= min(15 x vertical bar, 200 mm).
     * Ductile: 0.25 %, bars >= 10 mm, spacing <= 200 mm (6-8-3-3-1/2).
     * Result: bars = bars per metre of wall height (both faces), area per metre of height.
     */
    /** Ductile-wall Eq 6-65 evaluation (ECP 203 6-8-3-5), or null when it cannot run. */
    internal class WallShearEval(
        val qu: Double, val qc: Double, val alphaC: Double, val hwOverLw: Double,
        val muReq: Double, val cap: Double, var muProv: Double = 0.0, var qumax: Double = 0.0
    )

    /** Needs a ductile wall and the entered effective depth d. Hw = storey height x stories (total wall height). */
    internal fun wallShearEval(input: ShearWallInput): WallShearEval? {
        val d = input.shearDepth ?: return null
        if (input.wallType == WallType.ORDINARY) return null
        val hw = input.wallHeight * input.numberOfStories
        val ac = input.wallLength * input.wallThickness
        val qu = ECP2025WallShear.ductileDesignStress(input.shearForce, input.wallThickness, d)
        val qc = ECP2025WallShear.ductileConcreteStress(input.fcu, hw, input.wallLength, input.axialLoad * 1000.0, ac, GAMMA_C)
        val muReq = ECP2025WallShear.requiredShearSteelRatio(qu, qc, minOf(input.fyv, FY_WEB_MAX), GAMMA_S)
        val cap = ECP2025WallShear.maxShearStress(input.fcu, GAMMA_C)
        return WallShearEval(qu, qc, ECP2025WallShear.alphaC(hw, input.wallLength), hw / input.wallLength, muReq, cap)
    }

    /** The ceiling the horizontal bars are held under: min(15 x the vertical bar, 200 mm) on an ordinary wall
     *  (6-5-2-2-2), 200 mm on a ductile one (6-8-3-3-1/2). Read here by the layout and by the row that states the
     *  ceiling, so the two cannot drift apart. */
    internal fun horizontalSpacingCap(input: ShearWallInput): Double {
        val vert = designVerticalReinforcement(input, 0.0, 0.0, 0.0).rebar
        return if (input.wallType == WallType.ORDINARY) min(15.0 * vert.diameter, 200.0) else 200.0
    }

    private fun designHorizontalReinforcement(
        input: ShearWallInput, shearRatio: Double = 0.0
    ): WallBarLayout {
        val bw = input.wallThickness
        val vert = designVerticalReinforcement(input, 0.0, 0.0, 0.0).rebar
        val ordinary = input.wallType == WallType.ORDINARY
        val minDia = if (ordinary) max(8.0, 0.25 * vert.diameter) else 10.0
        val sMax = horizontalSpacingCap(input)
        val minRatio = minHorizontalRatio(input)
        val reqPerM = max(minRatio, shearRatio) * bw * 1000.0   // mm2/m, both faces
        val (dia, s) = pickCurtain(reqPerM / 2.0, sMax, minDia, listOf(8.0) + SMALL_BAR_DIAMETERS)
        val perM = 2 * Math.ceil(1000.0 / s).toInt()
        val prov = 2.0 * PI * dia * dia / 4.0 * 1000.0 / s
        // The demand sized the bars only when it set the required area, i.e. when it is above the minimum ratio.
        // At or below it the minimum governs, and the bars are the code's minimum laid out by the app.
        return WallBarLayout(
            RebarResult(
                bars = perM, diameter = dia.toInt(), spacing = s.toInt(),
                providedArea = prov, requiredArea = reqPerM,
                ratio = if (reqPerM > 0) prov / reqPerM else 1.0
            ),
            sizedFromDemand = shearRatio > minRatio + 1e-12
        )
    }

    /** Concrete shear stress of the wall, N/mm2 (see calculateShearStrength for sources). */
    fun wallConcreteShearStress(input: ShearWallInput): Double {
        val acN = input.wallThickness * input.wallLength
        val nu = input.axialLoad * 1000.0
        return when (input.wallType) {
            WallType.ORDINARY -> ECP2025WallShear.ordinaryConcreteStress(input.fcu, nu / acN, GAMMA_C)
            else -> ECP2025WallShear.ductileConcreteStress(
                input.fcu, input.wallHeight * input.numberOfStories, input.wallLength, nu, acN, GAMMA_C)
        }
    }

    // ══════════════════════════════════════════════════════════════════
    // 15. REINFORCEMENT INDEX — ρω (mechanical ratio)
    // ══════════════════════════════════════════════════════════════════

    /**
     * Calculate mechanical reinforcement index ρω = ρ × fy / fcu.
     * Used for ductility checks in seismic design.
     */
    private fun calculateMechanicalRatio(rho: Double, fy: Double, fcu: Double): Double {
        return rho * fy / fcu
    }

}
