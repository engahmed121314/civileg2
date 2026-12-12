package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.*
import com.civileg.app.domain.entities.CodeReference
import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.base.ShearWallDesign
import kotlin.math.*
import com.civileg.app.domain.entities.CheckDirection

/**
 * ECP 203-2025 6-8-3 Shear Wall Design Implementation
 *
 * References:
 *  - ECP 203-2025 §6-8: Structural walls (general provisions)
 *  - ECP 203-2025 §4-2-1-2: Flexural design (K-method / strain compatibility)
 *  - ECP 203-2025 §4-2-2: Shear limit state
 *  - No ECP 201 text is held; the special and ordinary wall requirements are ECP 203-2025 6-8-3
 *  - Ties and confinement: 6-8-3-3-3 item (د) refers the concentrated end bars to the column-tie rule of
 *    6-8-2-3-2, whose item (ي) prints the four s0 terms below; that item carries no steel grade, so no grade
 *    branch is applied to this spacing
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

        // Reinforcement limits — ECP 203-2025 §6-8 (structural walls)
        private const val RHO_V_MIN = 0.0025   // min vertical reinforcement ratio
        private const val RHO_H_MIN = 0.0025   // min horizontal reinforcement ratio

        // ECP 203-2025 4-2-2-1-6 item (هـ): "يجب ألا تؤخذ قيمة إجهاد الخضوع لصلب
        // التسليح الجذعي أكبر من ٤٢٠ ن/مم2" - the yield stress of web reinforcement steel shall not be taken
        // greater than 420 N/mm2. One value, with no bar-type condition in that item.
        // Scope: this is the print's GENERAL web-reinforcement limit, not a wall requirement. The item itself
        // carries no beam qualifier, but its siblings أ, ب and ج are each written «في الكمرات», and the two
        // clauses before it are 4-2-2-1-4 «مقاومة صلب التسليح الجذعي للقص في الكمرات» and 4-2-2-1-5
        // «التسليح الجذعي في الكمرات». The value the page applies is the print's; this comment is where the
        // page says which limit it is applying, since a wall page has no wall-specific web limit to cite.
        private const val FY_WEB_MAX = 420.0

        // Available bar diameters (mm)
        private val BAR_DIAMETERS = listOf(10.0, 12.0, 14.0, 16.0, 18.0, 20.0, 22.0, 25.0, 28.0, 32.0)
        // Distributed bars >= 10 mm: ECP 203-2025 6-8-3-3-1 (b) and 6-8-3-3-2 (b)
        private val SMALL_BAR_DIAMETERS = listOf(10.0, 12.0, 14.0, 16.0)

        // The diameters the vertical-steel demand search walks. The bottom is the clause minimum (10 mm, the same
        // two items plus 6-5-2-2-1). The top, 20 mm, is this app's ceiling: no clause read so far sets a maximum
        // distributed bar diameter, so the note on the page says the range is the app's and names both ends.
        private val SEARCH_BAR_DIAMETERS = listOf(10.0, 12.0, 14.0, 16.0, 18.0, 20.0)
        // Spacing walk: 5 mm steps down from the clause ceiling to a buildability floor. Both are the app's.
        private const val SEARCH_SPACING_STEP = 5.0
        private const val SEARCH_SPACING_FLOOR = 50.0
    }

    // ══════════════════════════════════════════════════════════════════
    // 1. MAIN ENTRY POINT — designWall
    // ══════════════════════════════════════════════════════════════════

    override fun designWall(input: ShearWallInput): ShearWallResult {
        // ── InputGuard (ADR-010) — ECP 203-2025 ──
        InputGuard.notNull("input", input)
        InputGuard.positive("fcu", input.fcu)
        InputGuard.positive("fy", input.fy)
        InputGuard.positive("fyv", input.fyv)
        InputGuard.positive("wallLength", input.wallLength)
        InputGuard.positive("wallThickness", input.wallThickness)
        InputGuard.positive("wallHeight", input.wallHeight)
        InputGuard.positive("clearCover", input.clearCover)
        InputGuard.nonNegative("axialLoad", input.axialLoad)
        InputGuard.nonNegative("shearForce", input.shearForce)
        InputGuard.nonNegative("bendingMoment", input.bendingMoment)
        InputGuard.notNull("wallType", input.wallType)
        input.shearDepth?.let { InputGuard.positive("shearDepth", it) }

        // ── The member has to be a wall before it is designed as one ──
        // ECP 203 6-5-1 item 1: a wall is a vertical plate member whose section's longer
        // dimension exceeds five times the smaller one, and whose thickness is at least 120 mm. A member
        // outside that is not a wall under the clause this page implements, so it is refused here, before
        // any design runs: no result, no sheet, no numbers. The thickness half stays a check on the page
        // ("Minimum wall thickness 120 mm (6-5-1 item 1)"), which is the same clause.
        // The condition is on the section, so it is the longer dimension against five times the smaller.
        // The SBC and ACI engines carry the narrower form, Lw against 5 bw, which agrees for a normal wall
        // and disagrees with the print for a section wider than it is long; the print's form is the one
        // applied here.
        val longerDim = max(input.wallLength, input.wallThickness)
        val smallerDim = min(input.wallLength, input.wallThickness)
        require(longerDim > 5.0 * smallerDim) {
            String.format(
                "Not a wall under 6-5-1 item 1: the longer dimension of the section must exceed five times the " +
                    "smaller, and the thickness must be at least 120 mm. Lw = %.0f mm against bw = %.0f mm: " +
                    "the longer dimension is %.0f mm and would have to exceed %.0f mm. Design it on the column page.",
                input.wallLength, input.wallThickness, longerDim, 5.0 * smallerDim) +
                String.format(
                    " / ليس حائطاً طبقاً للبند 6-5-1 فقرة 1: يجب أن يزيد البعد الأطول للمقطع على خمسة أضعاف " +
                        "البعد الأصغر، وألا يقل السمك عن 120 مم. Lw = %.0f مم وbw = %.0f مم: البعد الأطول " +
                        "%.0f مم وكان يجب أن يزيد على %.0f مم. يُصمم هذا العنصر في صفحة الأعمدة.",
                    input.wallLength, input.wallThickness, longerDim, 5.0 * smallerDim)
        }

        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()
        val safetyChecks = mutableListOf<ShearWallSafetyCheck>()

        codeNotes.add(CodeReference.ECP.SW_SHEAR)
        // The section that gives the wall itself is 6-5 (الحوائط / Walls). 6-8 is the special requirements for
        // resisting earthquake loads and covers both the wall and the frame systems, so it is named only where a
        // seismic requirement is actually being applied, never as the title of the design. The code, the wall type
        // and the two partial factors are the page's basis: they are held as a field on the result and printed from
        // there, not written into the notes as prose.
        val basisCode = if (input.wallType == WallType.ORDINARY) "ECP 203 §6-5: Walls"
                        else "ECP 203 §6-8: special requirements for resisting earthquake loads"
        // A coupled wall is designed here as a wall. The beam that couples it is not designed on this page, and saying so
        // is the difference between a page that did less and a page that pretends it did not.
        if (input.wallType == WallType.COUPLED) {
            codeNotes.add("Coupling beam: not designed on this page (the wall itself is designed; the beam between the walls is not part of this page's output). " +
                "ECP 203-2025 6-8-3-7 prints rules for it, none of which this page checks: the span to depth limit, the diagonal reinforcement route and its bar requirements.")
        }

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

        // (Removed earlier: a "bw < 150 mm" warning had no ECP 203 source. A "Lw < 5 bw" warning was removed
        // here too, as unsourced, and that was wrong: 6-5-1 item 1 defines a wall by exactly that ratio, with
        // the 120 mm thickness. It is not a warning now - designWall refuses the member before any
        // design runs.)

        // ── 1-2. Flexure: strain compatibility, ECP 203-2025 4-2-1-1 ─────────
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
            // 6-8-3-4 item (ج) is two requirements, not one: the maximum flexural resistance must be not less than
            // the greater of the cracking resistance and the moments applied to the section. The row above checks the
            // applied moment; this one checks the other half, so a wall whose Mn sits below Mcr fails here instead of
            // passing unremarked. The capacity is not clamped to Mcr: Mn stays the number the section gives and the
            // row reports whether it clears the floor.
            val mcr = crackingMomentKn(input)
            val flexFloor = maxOf(mcr, input.bendingMoment)
            safetyChecks.add(ShearWallSafetyCheck(
                "Flexural resistance >= greater of Mcr and Mu (6-8-3-4)", Mn, flexFloor, "kN.m", Mn >= flexFloor))
            codeNotes.add(String.format(
                "Cracking moment (4-3-1 Eq 4-71): f_ctr = %.3f N/mm2 from %s, Ig = %.0f mm4 about the centroid, " +
                    "y_t = %.0f mm, so Mcr = %.1f kN.m; Mn = %.1f kN.m against the floor of %.1f kN.m that 6-8-3-4 " +
                    "requires, which is the greater of Mcr and Mu.",
                fCtr(input), fCtrClause(input), grossInertia(input), input.wallLength / 2.0, mcr, Mn, flexFloor))
        }

        // ── 3. Vertical reinforcement selection ────────────────────
        val vertLayout = designVerticalReinforcement(input, a, d, c)
        val vertRebar = vertLayout.rebar
        codeNotes.add(String.format("Vertical: %dΦ%d @ %d mm c/c (As = %.0f mm², req = %.0f mm²)",
            vertRebar.bars, vertRebar.diameter, vertRebar.spacing,
            vertRebar.providedArea, vertRebar.requiredArea))
        // The basis for sizing the vertical steel from the moment at all. The clause's own title is printed on the
        // page; the clause range it sends the reader to is not printed, because that range has not been read with
        // certainty from the scan and a number this page cannot stand behind is worse than no number.
        codeNotes.add("Vertical steel basis (6-5-2-1-1 (a)): the wall section is designed as a column section under " +
            "bending moment accompanied by axial compression, and the distributed vertical bars are sized from the " +
            "entered moment by the strain-compatibility section design this page applies.")
        if (vertLayout.sizedFromDemand && !vertLayout.chosenMn.isNaN()) {
            if (vertLayout.searchCovered) {
                codeNotes.add(String.format(
                    "Vertical steel search: the least layout covering Mu = %.1f kN.m, widest spacing and smallest bar " +
                        "first, over Φ%d to Φ%d mm at %.0f mm spacing steps from %.0f mm down to %.0f mm; " +
                        "%dΦ%d @ %d mm gives Mn = %.1f kN.m. The searched range and the order are this app's choice " +
                        "(no clause read here sets a maximum distributed bar diameter), and the flexure row above is " +
                        "this layout's own capacity rather than a second opinion.",
                    input.bendingMoment,
                    SEARCH_BAR_DIAMETERS.first().toInt(), SEARCH_BAR_DIAMETERS.last().toInt(),
                    SEARCH_SPACING_STEP, vertLayout.searchedToSpacing, SEARCH_SPACING_FLOOR,
                    vertRebar.bars, vertRebar.diameter, vertRebar.spacing, vertLayout.chosenMn))
            } else {
                codeNotes.add(String.format(
                    "Vertical steel search: no layout in the searched range covers Mu = %.1f kN.m. The largest this " +
                        "page can place, %dΦ%d @ %d mm, gives Mn = %.1f kN.m; the section or the load has to change, " +
                        "or the vertical steel has to be given outside this page.",
                    input.bendingMoment, vertRebar.bars, vertRebar.diameter, vertRebar.spacing, vertLayout.chosenMn))
            }
        }

        // ── 4. Shear design ────────────────────────────────────────
        // No kN shear capacity is reported. The only sourced wall-shear evaluation is the Eq 6-65 stress
        // check (6-8-3-5), which needs the effective depth the user enters and runs further down. The
        // former Vc/Vs/Vn rested on d = 0.8 Lw, which the code does not define for walls, and for ordinary
        // walls on a ch.4 beam rule whose applicability here is unverified. Those numbers were saved with
        // the design, so they are reported as not assessed rather than kept as a value.
        val Vc = Double.NaN
        val Vs = Double.NaN
        val Vn = Double.NaN

        // ── Wall shear, ductile walls: ECP 203-2025 Eq 6-65 ──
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

        // Minimum-steel ratios are met by construction (see minVerticalRatio / minHorizontalRatio).

        // ── 5. Boundary element design ────────────────────────────
        val (beType, beRebar) = designBoundaryElements(input)
        if (beType != BoundaryElementType.NONE) {
            codeNotes.add(String.format("Boundary element: %s", beType.displayName))
            beRebar?.let {
                codeNotes.add(String.format("  BE rebar: %dΦ%d @ %d mm", it.bars, it.diameter, it.spacing))
                // The row above is an upper bound on s0. Without the line below a reader sees a spacing and cannot
                // tell which of the clause's four terms set it, or that the tie-diameter term was never applied.
                val terms = tieSpacingTerms(input, it.diameter.toDouble())
                val governing = terms.filter { t -> t.valueMm != null }.minByOrNull { t -> t.valueMm!! }!!
                // Every term that can be computed is printed with its own value: a reader checking the work needs the
                // four numbers, and the term that governed is the conclusion drawn from them, not the evidence.
                val tieTerm = terms[1].valueMm?.let { v -> String.format("24 x the tie bar diameter = %.0f mm", v) }
                    ?: "24 x the tie bar diameter (not applied: no tie diameter is entered on this page)"
                codeNotes.add(String.format(
                    "  Tie spacing s0 (6-8-2-3-2): the least of 8 x the smallest longitudinal bar = %.0f mm, " +
                        "%s, half the smallest section dimension = %.0f mm, and 150 mm. Of those, %s governs, so %s.",
                    terms[0].valueMm, tieTerm, terms[2].valueMm, governing.name,
                    if (terms[1].valueMm != null) String.format("s0 = %.0f mm", governing.valueMm)
                    else String.format("%.0f mm is an upper bound on s0", governing.valueMm)))
            }
        }

        // ── 7. Slenderness check ───────────────────────────────────
        val (slenderOk, slendernessRatio) = checkSlenderness(input)
        val unassessed = mutableListOf<String>()
        if (flex == null) unassessed.add("Flexure capacity: " + flexReason)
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
        // An ordinary wall has no shear STRENGTH clause to check: 6-5-2 sets its minimum steel only. What 6-5
        // does give is 6-5-3-6 المقاومة للقص, a waiver with two conditions. Both are
        // printed: (أ) is computed, (ب) needs a service shear stress this page does not hold and is printed with
        // its status rather than skipped, because a reader who sees only (أ) would conclude the exemption is gone.
        // (ب) is not in the unassessed list: it could only make the design easier, so it informs without holding
        // the verdict.
        if (input.wallType == WallType.ORDINARY) {
            val quarterAxial = 0.25 * input.axialLoad
            val exemptA = input.shearForce <= quarterAxial + 1e-9
            safetyChecks.add(ShearWallSafetyCheck(
                "6-5-3-6 (أ) Vu <= 0.25 Nu: the shear check may be dispensed with",
                input.shearForce, quarterAxial, "kN", exemptA, direction = CheckDirection.CAPACITY))
            codeNotes.add("6-5-3-6 (ب) mean service shear stress <= 0.40 N/mm2: not evaluated - this page holds the factored shear force only, and no service load case is entered here")
            if (!exemptA) {
                // The silence was the defect: an ordinary wall correctly gets no shear row, and used to say nothing
                // about why, which reads as a gap. The reason is the scope clause, not a missing read: the wall shear
                // provision sits in 6-8-3, and 6-8-3-1 limits that whole section to ductile structural walls forming
                // part of the seismic-force-resisting system. Chapter 4's shear family is beams, slabs, footings,
                // punching, shear friction and short cantilevers; 6-8-3-6 covers elements outside the seismic system
                // with ductility and design-force requirements and gives no shear strength equation. So the print
                // gives no wall shear clause outside 6-8-3, and no equation is invented to fill the gap.
                codeNotes.add("Not exempt under 6-5-3-6 (أ), and this page does not design ordinary wall shear: ECP 203-2025's wall shear provision sits in 6-8-3, whose scope clause limits it to ductile structural walls forming part of the seismic-force-resisting system, and the print gives no wall shear clause outside that section, so the wall's shear capacity is not established here and the next step is the engineer's.")
            }
        }
        if (input.wallType != WallType.ORDINARY) {
            if (ws == null) {
                unassessed.add("Wall shear capacity (ECP Eq 6-65): effective depth d not entered (the code gives no wall d for qu = Q/(bw d), Eq 4-24)")
            } else {
                val ok = ws.qu <= ws.qumax + 1e-9
                safetyChecks.add(ShearWallSafetyCheck("Wall shear qu <= qumax (Eq 6-65)", ws.qu, ws.qumax, "N/mm2", ok))
                codeNotes.add(String.format(
                    "Wall shear (ECP 203 Eq 6-65), critical zone: qu = 1.25 Q/(bw d) = %.3f N/mm2; " +
                    "concrete term 0.9 ac sqrt(fcu/gc) = %.3f (ac = %.3f, hw/Lw = %.2f); mu_st = %.4f; qumax = %.3f N/mm2. " +
                    "Vu entered is taken as the shear from earthquake loads.",
                    ws.qu, ws.qc, ws.alphaC, ws.hwOverLw, ws.muProv, ws.qumax))
                // Which side of the 6-8-3-5 threshold the entered axial load is on, with both values, so a reader
                // can see why the concrete term is in the total or not. The clause neglects it BELOW 0.05 fcu Ac.
                val thresholdKn = 0.05 * input.fcu * input.wallThickness * input.wallLength / 1000.0
                if (ws.qc == 0.0) {
                    codeNotes.add(String.format(
                        "Pu = %.0f kN is below 0.05 fcu Ac = %.0f kN, so 6-8-3-5 neglects the concrete term in the " +
                            "critical regions and the design shear is carried by the reinforcement alone.",
                        input.axialLoad, thresholdKn))
                } else {
                    codeNotes.add(String.format(
                        "Pu = %.0f kN is at or above 0.05 fcu Ac = %.0f kN, so 6-8-3-5 does not neglect the concrete " +
                            "term in the critical regions.",
                        input.axialLoad, thresholdKn))
                }
            }
        }
        // Two statements of absence stood here and are deleted rather than kept as open items: the coupling beam
        // shear demand (6-8-3-7) and the 24 x tie diameter term of s0 (6-8-3-3-3 d). Neither is a computation this
        // page can complete, so each held every ductile and coupled wall at PRELIMINARY for the life of the page
        // while claiming nothing; the page says nothing about them, which is true, instead of saying something is
        // missing, which reads as a check a user could satisfy. The third statement that stood here, the minimum
        // flexural strength of 6-8-3-4, was deleted on the same ground and that ground was wrong: Mcr = f_ctr Ig / y_t
        // is two lines on geometry this page already has, so the requirement is now a row above rather than a
        // statement of absence. The axial-load case above the solved range is NOT deleted: that one is a missing
        // computation that would move a flexure result, and it stays reported.
        if (input.wallType == WallType.ORDINARY) {
            // ECP 203-2025 6-5-1 item 1 / 6-5-3: wall thickness >= 120 mm.
            safetyChecks.add(ShearWallSafetyCheck("Minimum wall thickness 120 mm (6-5-1 item 1)", bw, 120.0, "mm", bw >= 120.0, direction = CheckDirection.MINIMUM))
            // No slenderness row: no second-order rule for an ordinary wall is held, so none is claimed.
            // A grade with no column in the tables takes the 240 column, which is the larger of the two and
            // therefore the conservative one; the note names the column the layout used.
            // 6-5-2-2-1's Ac,req floor is a statement about this page, not about the grade: the page does not compute
            // Ac,req, so the floor is not applied, and that is true of every ordinary wall. It was nested inside the
            // grade band below, so it printed only for a grade that borrows the 240 column and said nothing on the
            // fy 400 wall most pages hold. The band's own note stays where it belongs, inside the band.
            codeNotes.add("6-5-2-2-1 also sets a floor of 0.50 % of the concrete area required by design (Ac,req); this page does not compute Ac,req, so that floor is not applied here.")
            if (input.fy != 240.0 && input.fy < 350.0) {
                codeNotes.add("Vertical steel minimum (Table 6-14): the entered grade takes the 240 column, %.2f %% tension-side steel in bending".format(tensionSideRatio(input) * 100.0))
            }
            if (input.fyv != 240.0 && input.fyv < 350.0) {
                codeNotes.add("Horizontal steel minimum (6-5-2-2-2): the entered grade takes the 240 column, %.2f %% of the section".format(minHorizontalRatio(input) * 100.0))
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

        // ── Cross ties: 6-8-3-3-2 (ج) ductile / 6-5-2-2-2 ordinary ──
        // Two clauses carry two rules, and the page prints them apart so it says which one this wall met
        // and by how much. Ductile, 6-8-3-3-2 (ج): distributed vertical steel above 1 % of the section
        // requires closed hoops. Ordinary, 6-5-2-2-2: distributed vertical steel above 1 % of the section,
        // OR stresses on the wall all compressive, requires closed hoops. The hoop size is not the same in
        // the two clauses: 8 mm or 0.25 x the vertical bar diameter for a ductile wall, 6 mm or 0.25 x for
        // an ordinary one, whichever is greater, tying the vertical and horizontal steel together on both
        // faces through the wall thickness, at least four points per square metre. This app does not
        // schedule the hoops, so the page states the requirement instead of a design.
        val ordinaryWall = input.wallType == WallType.ORDINARY
        val crossTieClause = if (ordinaryWall) "6-5-2-2-2" else "6-8-3-3-2 (ج)"
        val hoopDiaFloor = if (ordinaryWall) 6 else 8
        val rhoVProv = vertRebar.providedArea / (input.wallThickness * input.wallLength)
        // The 1 % branch below is now REACHED, and it was unreached until the vertical steel was sized from the
        // moment: while the distributed steel was the minimum ratio laid out as whole bars, a member that is a
        // wall under 6-5-1 item 1 could not get above 1 % that way. The row that sizes the steel from the moment
        // made it reachable and this commit brings the test it owed (ShearWallHoopTriggerReachedTest): a 4000 x
        // 300 wall at Mu = 15000 lands on 2.09 % of the section and the note below prints.
        val rhoTrigger = rhoVProv > 0.01 + 1e-9
        // The compression condition is the ordinary wall's own; a ductile wall is held to the 1 % test alone.
        val compressionKnown = !ordinaryWall || (flex != null && !c.isNaN())
        val compressionMet = ordinaryWall && compressionKnown && c >= input.wallLength
        val tieRequired = rhoTrigger || compressionMet
        if (rhoTrigger) {
            codeNotes.add(String.format(
                "Cross ties (%s): the distributed vertical steel is %.2f %% of the section, above the 1.00 %% that requires closed hoops.",
                crossTieClause, rhoVProv * 100.0))
        }
        if (compressionMet) {
            codeNotes.add(String.format(
                "Cross ties (%s): c = %.0f mm against Lw = %.0f mm, so the whole section is in compression, which requires closed hoops.",
                crossTieClause, c, input.wallLength))
        }
        if (ordinaryWall && !compressionKnown) {
            // The condition did not run, so the page says that rather than what its answer would have been.
            codeNotes.add(String.format(
                "Cross ties (%s): whether the whole section is in compression could not be determined, because flexure did not run, and closed hoops are required where it is.",
                crossTieClause))
        }
        if (tieRequired) {
            codeNotes.add(String.format(
                "Closed hoops not less than %d mm or 0.25 x the vertical bar diameter, whichever is greater, " +
                    "tying the vertical and horizontal steel together on both faces through the wall thickness, " +
                    "at least four points per square metre; this page does not schedule them.",
                hoopDiaFloor))
        } else if (compressionKnown) {
            // The row prints only when both conditions were evaluated, so it never reports "not required"
            // for a wall whose compression condition did not run.
            safetyChecks.add(ShearWallSafetyCheck(
                "Cross ties not required ($crossTieClause)",
                rhoVProv * 100.0, 1.0, "%", true))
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

        // ── 8. Quantities per story ────────────────────────────────
        val concreteVolPerStory = Lw * bw * input.wallHeight / 1e9  // m³
        val vertBarsCount = vertRebar.bars.toDouble()
        val vertLength = vertBarsCount * input.wallHeight / 1000.0  // m
        val vertWeight = vertLength * PI * (vertRebar.diameter / 2.0).pow(2) / 1e6 * 7850.0  // kg
        val horzBarsCount = 2.0 * ((input.wallHeight / horzRebar.spacing) + 1)
        val horzLength = horzBarsCount * Lw / 1000.0
        val horzWeight = horzLength * PI * (horzRebar.diameter / 2.0).pow(2) / 1e6 * 7850.0
        val totalWeight = vertWeight + horzWeight

        // The member is the whole wall: Hw above is wallHeight x numberOfStories, and every check in this
        // function is made on it. What a project total may add is therefore the full-height quantity. The
        // horizontal layers are counted at Hw rather than multiplying the per-storey count by the number of
        // storeys: the "+1" above puts a layer at the top of every storey, so a multiplication would count the
        // layer at each floor level twice, once as the top of the storey below and once as the bottom of the one
        // above. The vertical bars are the same bars continued over the full height; laps are not counted.
        val concreteVolTotal = Lw * bw * Hw / 1e9  // m³
        val vertWeightTotal = vertBarsCount * Hw / 1000.0 * PI * (vertRebar.diameter / 2.0).pow(2) / 1e6 * 7850.0
        val horzBarsTotal = 2.0 * ((Hw / horzRebar.spacing) + 1)
        val horzWeightTotal = horzBarsTotal * Lw / 1000.0 * PI * (horzRebar.diameter / 2.0).pow(2) / 1e6 * 7850.0
        val totalWeightAll = vertWeightTotal + horzWeightTotal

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
        // A failed row is a failure here too: without the first term a wall whose flexure row failed came back
        // isSafe = true (the verdict was right, since it reads the rows itself, but the field is what a report or
        // an export would read next). SBC and ACI both carry this term; this lane did not.
        val overallSafe = safetyChecks.none { !it.isSafe } &&
            unassessed.isEmpty() && (!thicknessRuleApplies(input) || slenderOk) && beOk
        // Utilization only from assessed checks (thickness ratio/10, end-zone steel req/prov).
        // NaN when no ratio was assessed: never a fake zero.
        val assessedRatios = listOfNotNull(
            if (slendernessRatio > 0.0) slendernessRatio / 10.0 else null,
            beRebar?.let { if (it.providedArea > 0) it.requiredArea / it.providedArea else 2.0 },
            if (flex != null) flexUtilRatio else null)
        val maxUtil = assessedRatios.maxOrNull() ?: Double.NaN

        return ShearWallResult(
            basis = ShearWallBasis(
                code = basisCode,
                wallType = input.wallType,
                gammaC = GAMMA_C,
                gammaS = GAMMA_S,
                fy = input.fy,
                fyv = input.fyv
            ),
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
            concreteVolumeTotal = concreteVolTotal,
            steelWeightTotal = totalWeightAll,
            warnings = warnings,
            codeNotes = codeNotes,
            safetyChecks = safetyChecks,
            unassessed = unassessed,
            sourceVerified = true
        )
    }

    // ══════════════════════════════════════════════════════════════════
    // 2. FLEXURAL STRENGTH — Wall as column (K-method)
    // ══════════════════════════════════════════════════════════════════

    /**
     * Calculate flexural (Mn) and axial (Pn) capacity.
     * Uses the simplified K-method per ECP 203-2025 §4-2-1-2.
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
    private data class WallBarLayout(
        val rebar: RebarResult,
        val sizedFromDemand: Boolean,
        /** true when the search found a layout whose Mn covers Mu; false when it ran out (the largest is placed). */
        val searchCovered: Boolean = true,
        /** Mn of the chosen layout, kN.m, when the section solver could run; NaN otherwise. */
        val chosenMn: Double = Double.NaN,
        /** The clause spacing ceiling the search walked down from, mm. */
        val searchedToSpacing: Double = Double.NaN
    )

    /** Distributed bars of the laid-out wall (two curtains, evenly spread between the covers). Ordinary walls only:
     *  the coordinates of the concentrated end steel of ductile walls are not specified by the code (Fig 6-43
     *  gives no placement), so ductile flexure is not assessed. */
    internal fun layersFor(input: ShearWallInput): List<Pair<Double, Double>> =
        layersForLayout(input, designVerticalReinforcement(input, 0.0, 0.0, 0.0).rebar)

    /** The layers a given distributed layout produces. Split out so the demand search can evaluate a candidate
     *  layout without going back through [designVerticalReinforcement], which would search again inside the search. */
    private fun layersForLayout(input: ShearWallInput, vert: RebarResult): List<Pair<Double, Double>> {
        val Lw = input.wallLength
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
     * Strain-compatibility capacity of a rectangular wall, ECP 203-2025 4-2-1-1.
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
    // 3. SHEAR STRENGTH — ECP 203-2025 §4-2-2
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
    override fun calculateShearStrength(input: ShearWallInput): Pair<Double, Double> {
        // ── InputGuard (ADR-010) — ECP 203-2025 ──
        InputGuard.notNull("input", input)
        InputGuard.positive("fcu", input.fcu)
        InputGuard.positive("fyv", input.fyv)
        InputGuard.positive("wallLength", input.wallLength)
        InputGuard.positive("wallThickness", input.wallThickness)

        val Lw = input.wallLength
        val bw = input.wallThickness
        val fcu = input.fcu
        // Capped at 420 N/mm2 for the shear steel only: ECP 203-2025 4-2-2-1-6 item (هـ).
        // The flexural and vertical steel of the wall keep the entered fyv.
        val fyv = minOf(input.fyv, FY_WEB_MAX)
        val Vu = input.shearForce       // kN
        val Nu = input.axialLoad         // kN (compression positive)
        val d = 0.8 * Lw
        val NuN = Nu * 1000.0           // N

        // ── Concrete shear capacity ────────────────────────────────
        // ECP 203-2025 §4-2-2 for walls with axial load:
        // Vc = 0.24 × √(fcu + 0.1 × Nu/(b×d)) × b × d / γc
        // ECP 203-2025 6-8-3-5 (Eq 6-65) replaces the former 0.24 formula:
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
        // ECP 203-2025 6-8-3-3-2: distributed steel spacing <= 200 mm in shear walls.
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
    // 4. BOUNDARY ELEMENT DESIGN — ECP 203-2025 6-8-3-3-3
    // ══════════════════════════════════════════════════════════════════

    /**
     * End-zone (concentrated) vertical steel and ties for ductile walls.
     * ECP 203-2025 6-8-3-3-3; ordinary walls return NONE.
     */
    override fun designBoundaryElements(input: ShearWallInput): Pair<BoundaryElementType, RebarResult?> {
        InputGuard.notNull("input", input)
        InputGuard.positive("fcu", input.fcu)
        InputGuard.positive("fy", input.fy)
        InputGuard.positive("wallLength", input.wallLength)
        InputGuard.positive("wallThickness", input.wallThickness)

        // ECP 203-2025 6-8-3 (concentrated end steel, ties) applies to ductile walls only (6-8-3-1).
        // No ECP criterion for ordinary walls was found: nothing is designed or shown for them.
        if (input.wallType == WallType.ORDINARY) return Pair(BoundaryElementType.NONE, null)

        val Lw = input.wallLength
        val bw = input.wallThickness
        // End-zone length c/2 (Fig 6-42) is reported from the flexural neutral axis (result.neutralAxisDepth).
        val bn = input.endBarCount
        val bd = input.endBarDiameter
        val entered = endZoneLayers(input) != null && bn != null && bd != null

        // ECP 203-2025 6-8-3-3-3 (c): concentrated vertical steel at each wall end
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

        // Ties: 6-8-3-3-3 item (د) is a pure referral. It states no tie spacing of its own: the concentrated
        // vertical bars are tied with ties meeting 6-8-2-3-2, whose item (ي) prints the whole rule, as the least
        // of four terms - eight times the smallest longitudinal bar of the column, 24 times the tie bar diameter,
        // half the smallest dimension of the column section, and 150 mm. The print puts no steel grade in that
        // item, so this spacing does not branch on grade: the eight-times term applies at every grade. A
        // six-times term at 500 steel belongs to the beam item 6-8-2-3-1, which is not the clause that governs
        // these ties, and the app does not apply it here.
        // The "column section" is the boundary element itself: its depth is the entered end-zone length and its
        // width is the wall thickness, so the section term is half the smaller of the two. With no end-zone
        // length entered only the thickness is known, and half of it is what that term can give.
        // The 24 x tie-diameter term is printed and not applied: the tie bar diameter is not an input on this
        // page, and a diameter the user did not enter may not be supplied. Leaving one term out of a least-of set
        // can only raise the value, so the spacing returned is an upper bound on s0, and the note beside the row
        // prints all four terms with the one that governed named.
        val tieSpacing = tieSpacingS0(input, beBarDia)

        val rebarResult = RebarResult(
            bars = beBarCount,
            diameter = beBarDia.toInt(),
            spacing = tieSpacing.toInt(),
            providedArea = provAsBe,
            requiredArea = reqAsBe,
            ratio = provAsBe / reqAsBe
        )
        return Pair(BoundaryElementType.SPECIAL, rebarResult)
    }

    /** One printed term of s0 (6-8-2-3-2 item (ي)): the clause's own words for it and its value in mm, or null
     *  when the term cannot be computed from what the user entered. No value is supplied for a term the page has
     *  no input for. */
    internal data class TieSpacingTerm(val name: String, val valueMm: Double?)

    /** The four s0 terms in the order item (ي) prints them. The "column section" is the boundary element: its
     *  depth is the entered end-zone length and its width is the wall thickness. */
    internal fun tieSpacingTerms(input: ShearWallInput, smallestBarDia: Double): List<TieSpacingTerm> {
        val bw = input.wallThickness
        val smallerDim = if (input.endZoneLength > 0) min(input.endZoneLength, bw) else bw
        return listOf(
            TieSpacingTerm("8 x the smallest longitudinal bar", 8.0 * smallestBarDia),
            // The user's own tie diameter, when he entered one. Nothing is supplied for a diameter he did not enter.
            TieSpacingTerm("24 x the tie bar diameter", input.tieBarDiameter?.let { 24.0 * it }),
            TieSpacingTerm("half the smallest section dimension", smallerDim / 2.0),
            TieSpacingTerm("150 mm", 150.0)
        )
    }

    /** s0 as far as the entered inputs allow: the least of the terms that can be computed. With every term computed
     *  this is s0 itself; a term that cannot be computed can only reduce s0, so the value is then an upper bound. */
    internal fun tieSpacingS0(input: ShearWallInput, smallestBarDia: Double): Double =
        tieSpacingTerms(input, smallestBarDia).mapNotNull { t -> t.valueMm }.minOrNull()!!

    // ══════════════════════════════════════════════════════════════════
    // 5. COUPLING BEAM DESIGN
    // ══════════════════════════════════════════════════════════════════

    // Coupling beams: ECP 203-2025 6-8-3-7 is the clause (not 6-8-7: the numbering runs 6-8-3-1 to 6-8-3-7 and then
    // opens 6-9 precast). It prints six items and none of them is implemented here.
    //  (أ) a beam whose clear span to total depth is 4 or more meets the requirements of 6-8-2-3-1.
    //  (ب) a beam at 2 or less is reinforced with two intersecting groups of diagonal bars about mid-span, as Fig 6-44.
    //  (ج) between 2 and 4 either route is permitted.
    //  (د) the diagonal route needs at least four bars in each group, each group tied as 6-8-2-2-3 says, the bars
    //      extended into the wall by the development length, and the shear stress limited by Eq 6-66:
    //      qu = (2 Asd / (b d)) (fy / gamma_s) sin(alpha) <= 0.7 sqrt(fcu / gamma_c), Asd the area of one group of
    //      diagonal bars and alpha their angle to the beam axis.
    //  (ه) the ultimate flexural resistance of the beam counts the diagonal bars.
    //  (و) the longitudinal and transverse steel meet the minimum steel requirements of the two chapter 4 clauses
    //      the item names.
    // Items (أ) and (ب) are on the first page of the clause, and the figure, (ج) to (و) and Eq 6-66 on the next.
    // So the function returns null, and the wall page says on the sheet that the beam is not designed and that the
    // clause prints rules this page does not check. The former body (0.15 diagonal trigger, 30% shear redistribution,
    // transverse spacing rule) was unsourced and is deleted rather than kept behind a null.
    override fun designCouplingBeam(input: ShearWallInput): CouplingBeamResult? = null

    // ══════════════════════════════════════════════════════════════════
    // 6. SLENDERNESS CHECK — H/t ratio
    // ══════════════════════════════════════════════════════════════════

    /**
     * Wall slenderness as the thickness rule of ECP 203-2025 6-8-3-2: bw >= hu/10, hu the clear storey
     * height. No second-order H/t rule is implemented: no text stating one is held, so none is claimed
     * here and the unassessed list carries that statement for the page.
     *
     * @return Pair(isOk, ratio); (false, NaN) when hu is not entered, because a missing input is not a pass.
     */
    override fun checkSlenderness(input: ShearWallInput): Pair<Boolean, Double> {
        // ── InputGuard (ADR-010) — ECP 203-2025 ──
        InputGuard.notNull("input", input)
        InputGuard.positive("wallLength", input.wallLength)
        InputGuard.positive("wallThickness", input.wallThickness)
        InputGuard.positive("wallHeight", input.wallHeight)

        // ECP 203-2025 6-8-3-2: wall thickness >= hu/10, hu = clear storey height.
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
    /** Minimum vertical steel ratio (total of both faces), ECP 203-2025.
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
    /**
     * The distributed vertical bars, sized from the entered moment.
     *
     * ECP 203-2025 6-5-2-1-1 (أ), whose own title is "التصميم كقطاع عمود معرض لعزوم انحناء مصحوبة بقوى ضغط
     * محورية", lets a wall section be designed as a column section under bending moment accompanied by axial
     * compression. That is the basis for choosing the vertical steel from the moment at all, and the section
     * design this page applies to the entered layout (strain compatibility) is the same design, so the search
     * below runs the page's own solver on each candidate layout.
     *
     * The walk order and the range are this app's choice, not the code's: widest spacing first and smallest bar
     * first, diameters 10 to 20 mm in 5 mm spacing steps from the clause ceiling down to a 50 mm floor. The page
     * prints that range so a reader can see what was searched.
     *
     * a, d and c are not used: the capacity comes from the section solver, not from a lever arm.
     */
    private fun designVerticalReinforcement(
        input: ShearWallInput, a: Double, d: Double, c: Double
    ): WallBarLayout {
        val Lw = input.wallLength
        val bw = input.wallThickness
        val reqMinTotal = minVerticalRatio(input) * bw * Lw                       // mm2
        val sMax = if (input.wallType == WallType.ORDINARY) 250.0 else 200.0
        val endLayers = endZoneLayers(input)
        // The solver needs a section it can model: a flanged wall is not modelled, and a ductile wall without its
        // end-zone bars has no known layout. Where it cannot run there is no capacity to compare with, so the
        // minimum layout is placed and the result says the bars were not sized from demand.
        if (input.flangeThickness > 0.0 || (input.wallType != WallType.ORDINARY && endLayers == null)) {
            return minimumLayout(input, sMax, sizedFromDemand = false)
        }
        val extra = endLayers ?: emptyList()
        val puN = input.axialLoad * 1000.0
        // The layout the minimum ratio alone produces. The search walks from the widest spacing down, so its first
        // ratio-satisfying candidate can be exactly this one: when it is, the demand did not set the bars and the flag
        // must say so, because the page prints the bars as the code's minimum only when this flag is false.
        val minOnly = minimumLayout(input, sMax, sizedFromDemand = false)
        var s = sMax
        while (s >= SEARCH_SPACING_FLOOR - 1e-9) {
            for (dia in SEARCH_BAR_DIAMETERS) {
                val candidate = layoutAt(input, dia, s)
                if (candidate.rebar.providedArea < reqMinTotal - 1e-9) continue
                val r = solveFlexure(Lw, bw, input.fcu, input.fy, layersForLayout(input, candidate.rebar) + extra, puN)
                    ?: continue
                if (r.mn + 1e-9 >= input.bendingMoment) {
                    return WallBarLayout(
                        candidate.rebar,
                        sizedFromDemand = candidate.rebar.providedArea > minOnly.rebar.providedArea + 1e-9,
                        searchCovered = true,
                        chosenMn = r.mn, searchedToSpacing = sMax
                    )
                }
            }
            s -= SEARCH_SPACING_STEP
        }
        // Nothing in the range covers the moment. The largest layout the range allows is placed so the flexure row
        // prints the real shortfall against a capacity this page can actually place, and the page says so.
        val largest = layoutAt(input, SEARCH_BAR_DIAMETERS.last(), SEARCH_SPACING_FLOOR)
        val mnLargest = solveFlexure(
            Lw, bw, input.fcu, input.fy, layersForLayout(input, largest.rebar) + extra, puN
        )?.mn ?: Double.NaN
        if (mnLargest.isNaN()) {
            // The axial load is above the range the solver covers: that is the reason nothing was sized, and the
            // flexure line already reports it. Placing the minimum layout is the honest answer here.
            return minimumLayout(input, sMax, sizedFromDemand = false)
        }
        return WallBarLayout(
            largest.rebar, sizedFromDemand = true, searchCovered = false,
            chosenMn = mnLargest, searchedToSpacing = sMax
        )
    }

    /** The distributed layout for one diameter and one spacing: two curtains, bars spread evenly between the covers. */
    private fun layoutAt(input: ShearWallInput, dia: Double, s: Double): WallBarLayout {
        val Lw = input.wallLength
        val bw = input.wallThickness
        val perCurtain = Math.floor((Lw - 2 * input.clearCover) / s).toInt() + 1
        val bars = 2 * perCurtain
        val prov = bars * PI * dia * dia / 4.0
        val reqMinTotal = minVerticalRatio(input) * bw * Lw
        return WallBarLayout(
            RebarResult(
                bars = bars, diameter = dia.toInt(), spacing = s.toInt(),
                providedArea = prov, requiredArea = reqMinTotal,
                ratio = if (reqMinTotal > 0) prov / reqMinTotal else 1.0
            ),
            sizedFromDemand = false
        )
    }

    /** The minimum-ratio layout: the bars this page places when there is no moment to size against. */
    private fun minimumLayout(input: ShearWallInput, sMax: Double, sizedFromDemand: Boolean): WallBarLayout {
        val Lw = input.wallLength
        val bw = input.wallThickness
        val reqTotal = minVerticalRatio(input) * bw * Lw                       // mm2
        val perCurtainPerM = minVerticalRatio(input) * bw * 1000.0 / 2.0         // mm2/m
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
            sizedFromDemand = sizedFromDemand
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
    /** Ductile-wall Eq 6-65 evaluation (ECP 203-2025 6-8-3-5), or null when it cannot run. */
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

    private fun designHorizontalReinforcement(
        input: ShearWallInput, shearRatio: Double = 0.0
    ): WallBarLayout {
        val bw = input.wallThickness
        val vert = designVerticalReinforcement(input, 0.0, 0.0, 0.0).rebar
        val ordinary = input.wallType == WallType.ORDINARY
        val minDia = if (ordinary) max(8.0, 0.25 * vert.diameter) else 10.0
        val sMax = if (ordinary) min(15.0 * vert.diameter, 200.0) else 200.0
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

    // ══════════════════════════════════════════════════════════════════
    // 12. MAXIMUM SHEAR CAPACITY CHECK
    // ══════════════════════════════════════════════════════════════════

    /** Cracking tensile stress f_ctr, N/mm2: ECP 203-2025 4-3-1 Eq 4-71-b for fy <= 500 and Eq 4-71-c above it.
     *  The branch is the wall's own steel grade, not its concrete: 0.37 is 62 per cent of 0.6, so taking the wrong
     *  one makes the cracking moment smaller than the print says and lets a section pass that should not. */
    internal fun fCtr(input: ShearWallInput): Double =
        if (input.fy > 500.0) 0.37 * sqrt(input.fcu) else 0.6 * sqrt(input.fcu)

    /** Which printed branch [fCtr] took, for the page to print beside the value. */
    internal fun fCtrClause(input: ShearWallInput): String =
        if (input.fy > 500.0) "Eq 4-71-c, fy above 500" else "Eq 4-71-b, fy 500 or below"

    /** Gross moment of inertia of the wall section about its centroid axis, mm4: Eq 4-71-a's Ig, cracks ignored and
     *  steel neglected, so bw Lw^3 / 12 on the rectangle. */
    internal fun grossInertia(input: ShearWallInput): Double =
        input.wallThickness * input.wallLength * input.wallLength * input.wallLength / 12.0

    /** Cracking moment, kN.m: Eq 4-71-a Mcr = f_ctr Ig / y_t with y_t from the centroid axis to the extreme tension
     *  fibre, Lw / 2 on the rectangle, cracks ignored and steel neglected. Rectangular section only: on a flanged
     *  wall both Ig and y_t move to the flange, which is the same reason the flexure refuses there. */
    internal fun crackingMomentKn(input: ShearWallInput): Double =
        fCtr(input) * grossInertia(input) / (input.wallLength / 2.0) / 1.0e6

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
