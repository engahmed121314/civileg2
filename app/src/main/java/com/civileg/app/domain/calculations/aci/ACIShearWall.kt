package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.*
import com.civileg.app.domain.entities.CalculationStep
import com.civileg.app.domain.entities.CodeReference
import com.civileg.app.domain.entities.StepStatus
import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.base.ShearWallDesign
import com.civileg.app.domain.calculations.sbc.SBCShearWall
import kotlin.math.*

/**
 * ACI 318 Shear Wall Design Implementation
 *
 * References:
 *  - ACI 318 Ch.11: Walls (general)
 *  - ACI 318 §18.10: Special structural walls
 *  - ACI 318 §18.10.4: Shear strength
 *  - ACI 318 §18.10.6: Boundary elements
 *  - ACI 318 §18.10.7: Coupling beams
 *  - ACI 318 §22.5: Shear strength provisions
 *  - ACI 318 §25.4: Development length
 *
 * Strength reduction factors:
 *  φ_flexure = 0.9 (tension-controlled)
 *  φ_compression = 0.65 (compression-controlled)
 *  φ_shear = 0.75
 *
 * Key design rules:
 *  - Special walls: ρv ≥ 0.0025, ρh ≥ 0.0025
 *  - Shear: Vn = Acv × (αc × √fc' + ρt × fy) for special walls
 *  - Boundary elements: when c ≥ hw/6 or c ≥ 400mm (compression-controlled)
 *  - Coupling beam: 18.10.7 is not implemented; no coupling beam result is produced
 *  - fcu (cube) converted to f'c (cylinder) via f'c = 0.8 × fcu
 */
class ACIShearWall : ShearWallDesign {

    companion object {
        // Strength reduction factors — ACI 318 Table 21.2.1
        private const val PHI_FLEXURE = 0.9
        private const val PHI_COMPRESSION = 0.65
        private const val PHI_AXIAL = 0.65

        // Stress block
        private const val BETA_1_BASE = 0.85
        private const val EPSILON_CU = 0.003
        private const val EPSILON_T_LIMIT = 0.005  // tension-controlled limit
        private const val ES = 200000.0  // MPa

        // Reinforcement limits — ACI 318
        private const val RHO_V_MIN = 0.0025
        private const val RHO_V_MAX = 0.06

        // Available bars
        private val BAR_DIAMETERS = listOf(10.0, 12.0, 14.0, 16.0, 18.0, 20.0, 22.0, 25.0, 28.0, 32.0)

        // Cube to cylinder conversion
        private const val CUBE_TO_CYLINDER = 0.8
    }

    // ══════════════════════════════════════════════════════════════════
    // 1. MAIN ENTRY POINT
    // ══════════════════════════════════════════════════════════════════

    override fun designWall(input: ShearWallInput): ShearWallResult {
        // ── Input validation ────────────────────────────────────────
        InputGuard.positive("wallLength", input.wallLength)
        InputGuard.positive("wallThickness", input.wallThickness)
        InputGuard.positive("wallHeight", input.wallHeight)
        InputGuard.positive("numberOfStories", input.numberOfStories)
        InputGuard.positive("fcu", input.fcu)
        InputGuard.positive("fy", input.fy)
        InputGuard.positive("clearCover", input.clearCover)

        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()
        val safetyChecks = mutableListOf<ShearWallSafetyCheck>()

        codeNotes.add(CodeReference.ACI.SW_SHEAR)
        codeNotes.add("ACI 318: Shear Wall Design")
        codeNotes.add("Wall Type: ${input.wallType.displayName}")

        // Convert fcu (cube) to f'c (cylinder)
        val fc = input.fcu * CUBE_TO_CYLINDER
        val fy = input.fy
        val fyv = input.fyv

        // Effective section
        val Lw = input.wallLength
        val bw = input.wallThickness
        val Hw = input.wallHeight * input.numberOfStories
        val d = 0.8 * Lw
        val Ag = Lw * bw
        val cover = input.clearCover

        // Flange
        val flangeW = if (input.flangeWidth > 0) {
            min(input.flangeWidth, min(6.0 * bw, Lw / 2.0))
        } else 0.0
        if (flangeW > 0) {
            codeNotes.add(String.format("Flange width = %.0f mm", flangeW))
        }

        // Input checks
        if (Lw < 5 * bw) {
            warnings.add("ACI 18.10.1: Wall length < 5× thickness — design as column")
        }
        if (bw < 150.0 && input.wallType == WallType.SPECIAL) {
            warnings.add("ACI 18.10.1.1: Special wall min thickness = 150mm (seismic)")
        }

        codeNotes.add(String.format("f'c = %.1f MPa (entered value; the legacy 0.8 fcu conversion is not used by the shear row)", input.fcu))
        codeNotes.add(String.format("Lw = %.0f mm, bw = %.0f mm, Hw = %.0f mm (%d stories)",
            Lw, bw, Hw, input.numberOfStories))

        // ── 1. Flexural design ──────────────────────────────────────
        // φ is the section's own, from Table 21.2.2 at the strain it reaches, not the tension-controlled 0.90 by
        // assumption: a wall past the limit is designed and reported as the section it is.
        val flex = aciFlexState(input)
        val phiMn = flex.phiMn
        val phiPn = PHI_AXIAL * flex.pn
        val flexOk = input.bendingMoment <= phiMn && input.axialLoad <= phiPn
        // A ratio needs a capacity to divide by. When the section forms no flexural capacity at the steel provided there
        // is no Mu/phiMn: the row is replaced by a named gap below, so the verdict stays short of safe and the page
        // prints the reason instead of 200%. The unused flexUtilRatio local that stood here carried that same 2.0 and a
        // 0.0 for the axial term - a zero that read as a pass - and is deleted with it.
        val flexRatioNotFormed = if (phiMn > 0) null else String.format(
            "Flexure (Mu/phiMn): no flexural capacity is formed for this section at the steel provided (phi Mn = %.1f " +
                "kN.m at Pu = %.0f kN), so Mu/phiMn has no value",
            phiMn, input.axialLoad)
        if (phiMn > 0) {
            safetyChecks.add(ShearWallSafetyCheck(
                "Flexure (Mu/φMn)",
                input.bendingMoment / phiMn,
                1.0, "ratio", flexOk
            ))
        }
        safetyChecks.add(ShearWallSafetyCheck(
            "Axial (Pu/φPn)",
            if (phiPn > 0) input.axialLoad / phiPn else 2.0,
            1.0, "ratio", input.axialLoad <= phiPn
        ))
        codeNotes.add(String.format("φMn = %.1f kN.m (Mu = %.1f kN.m)", phiMn, input.bendingMoment))
        codeNotes.add(String.format("φPn = %.1f kN (Pu = %.1f kN)", phiPn, input.axialLoad))

        // ── 2. Compression zone depth ──────────────────────────────
        // The section the flexural state reports, so the page prints one c and one a rather than a second pair from
        // a solve that assumed the tension-controlled φ.
        val c = flex.c
        val a = flex.a
        codeNotes.add(String.format("Neutral axis c = %.1f mm, a = β1×c = %.1f mm", c, a))

        // ── 3. Vertical reinforcement ───────────────────────────────
        // 11.7.2.1's lw/3 is conditional on the shear steel being required for in-plane strength. This engine reuses
        // the SBC layout before its own shear design has run, so it cannot answer that question here and passes true,
        // which is the spacing it has always used. The ACI path's own conditional is a row of its own, not a silent
        // default in the shared layout.
        val sbcF = SBCShearWall().sbcFlexure(input, shearSteelFromDemand = true)
        val fr = sbcF.result
        val vertRebar = fr?.rebar ?: designVerticalReinforcement(input, a, d, c)
        codeNotes.add(String.format("Vertical: %dΦ%d @ %d mm (As = %.0f, req = %.0f mm²)",
            vertRebar.bars, vertRebar.diameter, vertRebar.spacing,
            vertRebar.providedArea, vertRebar.requiredArea))

        // ── 4. Shear design ─────────────────────────────────────────
        // No ACI 318 text is held, so no kN shear capacity is reported: the three capacity fields are
        // not assessed. There is no ACI shear helper on this page: the one that stood here computed Vc and Vs
        // with a flat phi 0.75 that no row read, and it was deleted rather than left as the thing the next
        // reader would take for the page's basis. The row and the steel come from the SBC 304 in-plane
        // provisions below, which select 0.60 or 0.75 per 21.2.4.1.

        // Horizontal reinforcement
        // ACI 318 evaluated from the SBC 304 text (11.5.4 / 18.10.4); the entered strength is f'c.
        // The wall shear row for this page is built in SBCShearWall.sbcWallShear, not here: this engine sets
        // shearCapacity = NaN and hands the demand to the shared SBC 304 function, which owns the row, the note and
        // the 21.2.4.1 phi condition. The nominal moment strength that condition needs is this engine's own, at the
        // entered axial load, so it is passed in rather than recomputed there.
        val aciShear = SBCShearWall().sbcWallShear(input, "ACI 318 via SBC 304", mnAtPu = flex.mn)
        // The shared function always states a result, so the horizontal steel is its answer: there is no second path.
        val horzRebar = aciShear.rebar
        codeNotes.add(String.format("Horizontal: %dΦ%d @ %d mm (As = %.0f, req = %.0f mm²)",
            horzRebar.bars, horzRebar.diameter, horzRebar.spacing,
            horzRebar.providedArea, horzRebar.requiredArea))

        // Max shear: no separate row. The in-plane cap is applied inside the sourced wall-shear row
        // (sbcWallShear), as 0.83 sqrt(f'c) h d for ordinary walls (11.5.4.3) and 0.66 Acv sqrt(f'c)
        // with Acv = bw x Lw for special and coupled walls (18.10.4.4). The row that stood here was
        // wiped by the section-9 clear and computed its cap from bw x d, 20 percent below the clause.

        // ── 5. Boundary elements ────────────────────────────────────
        val be = designBoundaryElements(input)
        val beType = be.type
        val beRebar = be.reinforcement

        // ── 6. Coupling beam ────────────────────────────────────────
        // No coupling beam row and no coupling beam note: the beam demand is not computed from the wall
        // analysis, so 18.10.7 has nothing to check against. The unassessed list carries the statement.

        // ── 7. Slenderness ──────────────────────────────────────────
        // No row here: a row added before section 9 is cleared there, so the minimum-thickness row is added
        // after that clear. What stands here is nothing, not a gap - the code asks for a thickness, not a
        // slenderness, and Table 11.3.1.1 is where it asks for it.

        // ── 8. Quantities ───────────────────────────────────────────
        val concreteVol = Lw * bw * input.wallHeight / 1e9
        val vertBars = (Lw / vertRebar.spacing) + 1
        val vertWeight = vertBars * input.wallHeight / 1000.0 * PI * (vertRebar.diameter / 2.0).pow(2) / 1e6 * 7850.0
        val horzBars = (input.wallHeight / horzRebar.spacing) + 1
        val horzWeight = horzBars * Lw / 1000.0 * PI * (horzRebar.diameter / 2.0).pow(2) / 1e6 * 7850.0

        // ── 9. Overall ──────────────────────────────────────────────
        // Rows built above from sources we do not hold are cleared here; what follows is the SBC 304
        // evaluation the page stands on, and any row added after this point is one that renders.
        safetyChecks.clear()
        codeNotes.removeAll { it.startsWith("φMn =") || it.startsWith("φPn =") || it.startsWith("Neutral axis") ||
            it.startsWith("Boundary element") || it.startsWith("  BE:") || it.startsWith("Coupling beam:") }
        codeNotes.add("ACI 318 evaluated from SBC 304 text")

        fr?.let {
            safetyChecks.add(ShearWallSafetyCheck("Flexure Mu <= phi Mn (ACI 318 via SBC 304 22.4)", input.bendingMoment, it.phiMn, "kN.m", it.mnOk))
            safetyChecks.add(ShearWallSafetyCheck("Axial Pu <= phi Pn,max (ACI 318 via SBC 304 22.4.2.1)", input.axialLoad, it.phiPnMax, "kN", it.axialOk))
            codeNotes.add(String.format(
                "Flexure (SBC 304 22.2/22.4, 21.2.2): c = %.1f mm, a = beta1 c = %.1f mm, phi = %.3f, phi Mn = %.1f kN.m (Mu = %.1f), phi Pn,max = 0.65 x 0.80 Po = %.0f kN.",
                it.c, it.a, it.phi, it.phiMn, input.bendingMoment, it.phiPnMax))
        }
        // The gaps are collected before the thickness row, which adds to this list when the wall is below the table.
        val unassessed = mutableListOf(
            "Coupling beam (ACI 318 18.10.7): the beam demand is not computed from the wall analysis, so 18.10.7.1 to 18.10.7.3 are not checked")
        flexRatioNotFormed?.let { unassessed.add(it) }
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
                "Minimum wall thickness (ACI 318 Table 11.3.1.1, nonbearing row)",
                input.wallThickness, minThickness, "mm", true))
        } else {
            unassessed.add(String.format(
                    "Minimum wall thickness (Table 11.3.1.1, nonbearing row): h = %.0f mm is below the %.1f mm the table requires for the row this page used. 11.3.1.1 permits a thinner wall where adequate strength and stability are demonstrated by structural analysis, and this page does not implement that route, so the thickness is not decided here.",
                    input.wallThickness, minThickness))
        }
        codeNotes.add(String.format(
            "Minimum wall thickness (Table 11.3.1.1): the lesser of the unsupported length %.0f mm and the unsupported height %.0f mm is %.0f mm, and one thirtieth of it is %.1f mm; 100 mm is the floor on the same row, so h >= %.1f mm. The bearing row gives one twenty-fifth and the exterior basement and foundation row 190 mm, but footnote [1] limits both to walls designed by 11.5.3, which this page does not implement.",
            Lw, input.wallHeight * input.numberOfStories, unsupported, unsupported / 30.0, minThickness))
        val basisNotes = mutableListOf(
            "ACI 318 evaluated from SBC 304 text: the strength entered is used as f'c (no cube conversion in the text)")
        sbcF.reason?.let { unassessed.add("Flexure and axial: $it") }
        if (beType != BoundaryElementType.NONE && beRebar == null) {
            // The engine's own sentence for why no element is sized, not one composed here: there are two reasons now
            // (an axial demand past what the block carries, and no entered zone length while the clause that sets the
            // length is not held), and a sentence written at this call site named the first for both.
            // The engine's sentence carries the reason and the clause, so it is printed as it comes: a sentence composed
            // here would be a second author of the fact, and one with no Arabic twin on an Arabic page.
            unassessed.add(be.refusal ?: "Boundary element (18.10.6.4): the zone is not sized and no reason was recorded")
        }
        if (input.wallType != WallType.ORDINARY) {
            val sg = if (input.flangeThickness > 0.0) Double.NaN
                else input.axialLoad * 1000.0 / (bw * Lw) + 6.0 * input.bendingMoment * 1e6 / (bw * Lw * Lw)
            if (!sg.isNaN()) {
                codeNotes.add(if (sg > 0.2 * input.fcu) String.format(
                    "Special boundary element required by 18.10.6.3 via SBC 304: extreme fibre stress %.1f MPa > 0.2 f'c = %.1f MPa", sg, 0.2 * input.fcu)
                else String.format(
                    "Special boundary element not required by 18.10.6.3 via SBC 304: %.1f MPa <= 0.2 f'c = %.1f MPa", sg, 0.2 * input.fcu))
            }
            unassessed.add(
                if (sg.isNaN()) "Boundary elements (18.10.6.3 via SBC 304): flanged wall, effective flange stress not modelled"
                else if (sg > 0.2 * input.fcu) String.format(
                    "Special boundary element required by 18.10.6.3 via SBC 304 (extreme fibre stress %.1f MPa > 0.2 f'c = %.1f MPa); detailing to 18.10.6.4 is not applied", sg, 0.2 * input.fcu)
                else String.format(
                    "Special boundary element not required by 18.10.6.3 via SBC 304 (%.1f MPa <= 0.2 f'c = %.1f MPa); end detailing to 18.10.6.5 is not applied", sg, 0.2 * input.fcu))
        }
        unassessed.add(
            "Boundary elements (18.10.6.4): none is designed or reported on this page, because the ACI text for the zone, its longitudinal steel and its confinement is not held in the tree; the model's own bound is stated here when the block has no depth for the demand")
        aciShear.let { s ->
            s.check?.let { safetyChecks.add(it) }
            s.note?.let { codeNotes.add(it) }
            s.unassessedNote?.let { unassessed.add(it) }
        }
        // Derived from the rows that render and the gaps that remain, never set by hand: a failing row is a
        // failure, an open gap keeps the wall short of safe, and only a clean list with no gaps is safe.
        val overallSafe = safetyChecks.none { !it.isSafe } && unassessed.isEmpty()
        val maxUtil = Double.NaN

        // ── Calculation steps ──────────────────────────────────────
        // The page, the report and the reader get one list, built from the same locals the result below is built
        // from, so a step cannot drift from the result field it explains. The rows this engine clears before it
        // returns - the unsourced flexure pair and the shear capacity it does not assert - get no step: what the page
        // computes is what it steps through. What it declines is a NOT_RUN step, carried from unassessed in the
        // engine's own words, because the report prints those sentences and a screen without them would show less
        // than the paper.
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
            result = String.format("Hw = %.0f mm, Acv = %.0f mm2", Hw, Ag),
            code = "ACI 318 via SBC 304 11.5 / 18.10"
        )

        // The flexure pair runs on the SBC 304 text, which is where this page's ACI numbers come from. When it could
        // not run, `fr` is null and the reason is already in unassessed: no step is invented for it here.
        fr?.let { f ->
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
                code = "ACI 318 via SBC 304 22.4",
                status = if (f.mnOk) StepStatus.CHECK_PASS else StepStatus.CHECK_FAIL,
                pass = f.mnOk
            )
            step(
                title = "Axial capacity",
                formula = "phi Pn,max = 0.65 x 0.80 Po",
                values = String.format("Pu = %.0f kN", input.axialLoad),
                result = String.format("phi Pn,max = %.0f kN", f.phiPnMax),
                code = "ACI 318 via SBC 304 22.4.2.1",
                status = if (f.axialOk) StepStatus.CHECK_PASS else StepStatus.CHECK_FAIL,
                pass = f.axialOk
            )
        }

        step(
            title = "Vertical reinforcement",
            formula = "As provided >= As required",
            values = String.format("required As = %.0f mm2", vertRebar.requiredArea),
            result = String.format(
                "%d phi %d @ %d mm, As = %.0f mm2",
                vertRebar.bars, vertRebar.diameter, vertRebar.spacing, vertRebar.providedArea),
            code = "ACI 318 via SBC 304 11.7.2"
        )

        step(
            title = "Horizontal reinforcement",
            formula = "Ast/(bw s) >= the clause minimum, spacing <= the clause maximum",
            values = String.format("required As = %.0f mm2", horzRebar.requiredArea),
            result = String.format(
                "%d phi %d @ %d mm, As = %.0f mm2",
                horzRebar.bars, horzRebar.diameter, horzRebar.spacing, horzRebar.providedArea),
            code = "ACI 318 via SBC 304 11.5.4 / 18.10.4"
        )

        // The in-plane shear row belongs to the shared SBC 304 function; the step repeats its numbers rather than
        // computing a second shear capacity here, which is the same rule the result follows.
        aciShear.check?.let { row ->
            step(
                title = "Wall shear",
                formula = "in-plane shear demand against the capacity the row names",
                values = String.format("Vu = %.1f kN", input.shearForce),
                result = String.format("%s = %.3f against %.3f %s", row.name, row.value, row.limit, row.unit),
                code = "ACI 318 via SBC 304 11.5.4 / 18.10.4",
                status = if (row.isSafe) StepStatus.CHECK_PASS else StepStatus.CHECK_FAIL,
                pass = row.isSafe
            )
        }

        // Every check this engine declines, in its own words.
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
            flexuralOk = fr?.mnOk == true,
            momentCapacity = fr?.phiMn ?: 0.0,
            axialCapacity = fr?.phiPnMax ?: 0.0,
            compressionDepth = fr?.a ?: Double.NaN,
            neutralAxisDepth = fr?.c ?: Double.NaN,
            verticalReinforcement = vertRebar,
            // The bars are the SBC function's own choice, so the basis it recorded is the basis to state. When the
            // flexure could not run, the bars come from this engine's fallback and their basis is not known here:
            // null, and the page says nothing rather than claim the minimum or a demand.
            verticalBarsSizedFromDemand = fr?.verticalSizedFromDemand,
            // Not reported: no ACI text is held in the tree, so this page does not assert a boundary element or a zone
            // (ACIShearWallTest.designWall_doesNotAssertBoundaryElementTypeWithoutHeldText). What the model itself
            // cannot do is still stated, in unassessed: an axial demand past what the block carries inside the wall.
            boundaryElementType = null,
            boundaryElementReinforcement = null,
            boundaryElementLength = Double.NaN,
            shearCapacity = Double.NaN,
            concreteShearCapacity = Double.NaN,
            steelShearCapacity = Double.NaN,
            horizontalReinforcement = horzRebar,
            horizontalBarsSizedFromDemand = aciShear.horizontalSizedFromDemand,
            // No slenderness is assessed here, so no pass is claimed and no ratio is reported.
            slendernessOk = false,
            slendernessRatio = Double.NaN,
            couplingBeamResult = null,
            concreteVolumePerStory = concreteVol,
            steelWeightPerStory = vertWeight + horzWeight,
            warnings = warnings,
            codeNotes = codeNotes,
            safetyChecks = safetyChecks,
            unassessed = unassessed,
            basisNotes = basisNotes,
            calculationSteps = steps,
        )
    }

    // ══════════════════════════════════════════════════════════════════
    // 2. FLEXURAL STRENGTH — ACI 318 §22.2 / §18.10
    // ══════════════════════════════════════════════════════════════════

    /**
     * Calculate nominal moment (Mn) and axial (Pn) capacities.
     *
     * ACI 318 §18.10.2: Walls designed as columns under combined
     * axial load and bending.
     *
     * Uses iterative solution for neutral axis with:
     *  - Whitney stress block: a = β1 × c
     *  - φ = 0.9 for tension-controlled (εt ≥ 0.005)
     *  - φ = 0.65 for compression-controlled (εt ≤ 0.002)
     *  - Linear transition between
     *
     * @return Pair<Mn_kN_m, Pn_kN>
     */
    /**
     * The flexural state of a wall at its design moment: the steel asked for, the steel provided, the section the
     * provided steel makes, the strain there, and the φ Table 21.2.2 assigns to it.
     */
    internal class AciFlexState(
        val asReq: Double,
        val asProv: Double,
        val c: Double,
        val a: Double,
        val epsT: Double,
        val phi: Double,
        val mn: Double,
        val phiMn: Double,
        val pn: Double,
        private val epsTy: Double
    ) {
        /** 21.2.2's three bands, by the net tensile strain at the section. */
        val classification: String
            get() = when {
                epsT >= EPSILON_T_LIMIT -> "tension-controlled"
                epsT <= epsTy -> "compression-controlled"
                else -> "transition"
            }
    }

    override fun calculateFlexuralStrength(input: ShearWallInput): Pair<Double, Double> {
        val s = aciFlexState(input)
        return Pair(s.mn, s.pn)
    }

    /**
     * The flexural state of the wall at its design moment, with φ taken from Table 21.2.2 at the strain the section
     * actually reaches.
     *
     * The section is not clamped into the tension-controlled band. Table 21.2.2 sets φ by the net
     * tensile strain: 0.65 at or below εty, 0.90 at or above 0.005, and 0.65 + 0.25 (εt - εty) / (0.005 - εty) between.
     * 21.2.2.1 takes εty = fy / Es and permits 0.002 for Grade 420 reinforcement. The section used to be rewritten to
     * c <= 0.375 d inside the iteration, which sized the steel from a lever arm the section does not have and kept
     * every wall inside the 0.90 band by construction, so a wall past the limit was designed and reported as if it
     * were not.
     */
    internal fun aciFlexState(input: ShearWallInput): AciFlexState {
        val fc = input.fcu * CUBE_TO_CYLINDER
        val fy = input.fy
        val Lw = input.wallLength
        val bw = input.wallThickness
        val Mu = input.bendingMoment
        val Pu = input.axialLoad
        val d = 0.8 * Lw
        val MuNmm = Mu * 1e6
        val PuN = Pu * 1000.0
        val beta1 = calculateBeta1(fc)
        val epsTy = if (abs(fy - 420.0) <= 1.0) 0.002 else fy / ES

        fun phiAt(epsT: Double): Double = when {
            epsT <= epsTy -> PHI_COMPRESSION
            epsT >= EPSILON_T_LIMIT -> PHI_FLEXURE
            else -> PHI_COMPRESSION + (PHI_FLEXURE - PHI_COMPRESSION) * (epsT - epsTy) / (EPSILON_T_LIMIT - epsTy)
        }

        /** The compression block depth the given steel and the factored axial load equilibrate: C = As fy + Pu. */
        fun aFor(asArea: Double): Double = if (bw > 0 && fc > 0) (asArea * fy + PuN) / (0.85 * fc * bw) else 0.0

        /** The steel the design moment asks for at a trial φ and lever arm. */
        fun asFor(phi: Double, a: Double): Double {
            val lever = d - a / 2.0
            if (lever <= 0.0) return Double.NaN
            return max(0.0, (MuNmm / phi - PuN * (d - Lw / 2.0)) / (fy * lever))
        }

        // φ and the section are solved together: the strain sets φ, φ sets the steel, the steel sets the strain. The
        // step is damped because a deeper section asks for less steel, which in turn makes it shallower.
        var a = 50.0
        var phi = PHI_FLEXURE
        repeat(200) {
            val asTrial = asFor(phi, a)
            if (!asTrial.isNaN()) {
                val aNew = aFor(asTrial)
                a = 0.5 * (a + aNew)
                val cTrial = a / beta1.coerceAtLeast(0.01)
                phi = phiAt(EPSILON_CU * (d - cTrial) / cTrial)
            }
        }
        val leverArm = d - a / 2.0
        val AsReq = if (leverArm > 0) {
            max(0.0, (MuNmm / phi - PuN * (d - Lw / 2.0)) / (fy * leverArm))
        } else 0.0

        // Distributed minimum reinforcement
        val distAsPerMeter = RHO_V_MIN * bw * 1000.0

        // Select tension bars
        var tenDia = 16.0
        var tenCount = 4
        var tenSpacing = 200.0
        val maxSp = minOf(Lw / 3.0, 3 * bw, 450.0)
        for (dia in BAR_DIAMETERS) {
            val area = PI * dia * dia / 4
            val count = ceil(AsReq / area).toInt().coerceAtLeast(4)
            val spacing = if (count > 1) (Lw - 2 * input.clearCover) / (count - 1) else Lw
            if (spacing >= 100.0 && spacing <= maxSp) {
                tenDia = dia; tenCount = count; tenSpacing = spacing; break
            }
        }
        val AsProv = tenCount * PI * tenDia * tenDia / 4

        // Compression bars
        val compDia = tenDia
        val compCount = max(2, tenCount / 3)
        val AsCompProv = compCount * PI * compDia * compDia / 4

        // ── Nominal moment capacity Mn, at the section the provided steel makes ──
        // Not at the trial lever arm: the bars chosen above change a and c, and the strain, φ and Mn follow from them.
        val aProv = aFor(AsProv)
        val cProv = aProv / beta1.coerceAtLeast(0.01)
        val epsT = EPSILON_CU * (d - cProv) / cProv
        val phiUsed = phiAt(epsT)
        val Mn = (AsProv * fy * (d - aProv / 2.0) + PuN * (d - Lw / 2.0)) / 1e6

        // ── Nominal axial capacity Pn ──────────────────────────────
        // ACI 22.4.2: Pn = 0.85 × f'c × (Ag - Ast) + fy × Ast
        val totalAs = AsProv + AsCompProv + distAsPerMeter * Lw / 1000.0
        val AstCapped = totalAs.coerceAtMost(0.06 * Lw * bw)
        val Pn = 0.85 * (0.85 * fc * (Lw * bw - AstCapped) + fy * AstCapped) / 1000.0

        return AciFlexState(AsReq, AsProv, cProv, aProv, epsT, phiUsed, Mn, phiUsed * Mn, Pn, epsTy)
    }

    // ══════════════════════════════════════════════════════════════════
    // 3. BOUNDARY ELEMENTS — ACI 18.10.6
    // ══════════════════════════════════════════════════════════════════

    /**
     * Check and design boundary elements per ACI 18.10.6.
     *
     * ACI 18.10.6.2: Boundary elements required if:
     *  - c ≥ lw / (600 × δu / hw) for special walls (displacement-based)
     *  - Simplified (ACI 18.10.6.3): c ≥ lw / 6 for special walls
     *    when δu/hw ≥ 0.005
     *
     * Alternative: if extreme fiber compression strain > 0.003
     *
     * Confinement (ACI 18.10.6.4):
     *  - ρs = 0.12 × f'c / fy × (Ag/Ach - 1)
     *  - Tie spacing: min(hc/4, 6db, 100mm) for special
     */
    override fun designBoundaryElements(input: ShearWallInput): BoundaryElementDesign {
        val fc = input.fcu * CUBE_TO_CYLINDER
        val fy = input.fy
        val Lw = input.wallLength
        val bw = input.wallThickness
        val d = 0.8 * Lw
        val cover = input.clearCover

        // Neutral axis depth
        val c = calculateNeutralAxisDepth(input)
        val cOverLw = c / Lw

        // ── Determine if BE needed ──────────────────────────────────
        val beType = when (input.wallType) {
            WallType.SPECIAL -> {
                // ACI 18.10.6.3: c ≥ Lw/6 or Pu > 0.35 × f'c × Ag
                val puRatio = input.axialLoad * 1000.0 / (0.35 * fc * Lw * bw).coerceAtLeast(1.0)
                when {
                    cOverLw > 0.167 || puRatio > 1.0 -> BoundaryElementType.SPECIAL
                    cOverLw > 0.10 -> BoundaryElementType.STANDARD
                    else -> BoundaryElementType.NONE
                }
            }
            WallType.COUPLED -> {
                when {
                    cOverLw > 0.167 -> BoundaryElementType.SPECIAL
                    cOverLw > 0.10 -> BoundaryElementType.STANDARD
                    else -> BoundaryElementType.NONE
                }
            }
            WallType.ORDINARY -> {
                when {
                    cOverLw > 0.25 -> BoundaryElementType.SPECIAL
                    cOverLw > 0.15 -> BoundaryElementType.STANDARD
                    else -> BoundaryElementType.NONE
                }
            }
        }

        if (beType == BoundaryElementType.NONE) {
            return BoundaryElementDesign(BoundaryElementType.NONE, null)
        }

        // The block model has a depth inside the wall only while the axial demand is under what the block carries at
        // a = lw, pMax = 0.85 fc bw lw. Past that there is no equilibrium depth to report, so no zone is produced rather
        // than a number the model cannot stand behind; designWall states the bound.
        val pMaxN = 0.85 * fc * bw * Lw
        if (input.axialLoad * 1000.0 > pMaxN) {
            return BoundaryElementDesign(beType, null, Double.NaN, String.format(
                "Boundary element (18.10.6.4): the axial demand %.0f kN is above the %.0f kN the compression block carries at a = lw = %.0f mm, so the block model has no depth inside the wall and no boundary zone is sized",
                input.axialLoad, pMaxN / 1000.0, Lw))
        }

        // ── BE length ───────────────────────────────────────────────
        // ACI 18.10.6.4 governs how far the element extends, and this build holds no print of that clause, so the
        // engine does not size the element. The expression that stood here, max(c, Lw/6) capped at Lw/3, is no printed
        // rule: it set the element's area, its longitudinal steel and the boundary element note the page printed, so a
        // fabricated length was reaching the sheet through all three. An entered zone length is the engineer's number
        // and still designs the element; without one the element is reported as not assessed, with the reason.
        if (input.endZoneLength <= 0) {
            return BoundaryElementDesign(
                beType, null, Double.NaN,
                "Boundary element (18.10.6.4): ACI 318 18.10.6.4 sets how far the boundary element extends from the extreme compression fibre; this " +
                    "build holds no print of that clause, so the length is entered on the page and the element is " +
                    "designed on it"
            )
        }
        val beLength = input.endZoneLength.coerceAtMost(Lw / 3.0).coerceAtLeast(2 * cover + 100.0)

        // ── Longitudinal reinforcement ──────────────────────────────
        val beArea = beLength * bw
        val minLongitAs = 0.01 * beArea
        val PuBe = input.axialLoad * 1000.0 * (beLength / Lw)
        var reqAsBe = if (fc > 0) {
            max(minLongitAs, (PuBe - 0.85 * fc * beArea) / (fy - 0.85 * fc).coerceAtLeast(1.0))
        } else minLongitAs
        reqAsBe = max(0.0, reqAsBe)

        var beBarDia = 16.0
        var beBarCount = 4
        var beBarSpacing = 100.0
        for (dia in BAR_DIAMETERS) {
            val area = PI * dia * dia / 4
            val count = ceil(reqAsBe / area).toInt().coerceAtLeast(4)
            val nLayers = ceil(count / 2.0).toInt()
            val spacing = if (nLayers > 1) (beLength - 2 * 25.0) / (nLayers - 1) else beLength
            if (spacing >= 75.0 && spacing <= 200.0 && count <= 12) {
                beBarDia = dia; beBarCount = count; beBarSpacing = spacing; break
            }
        }
        val provAsBe = beBarCount * PI * beBarDia * beBarDia / 4

        // ── Confinement ties — ACI 18.10.6.4 ───────────────────────
        // ρs = 0.12 × f'c / fy × (Ag/Ach - 1)
        val tieCover = 25.0
        val coreL = beLength - 2 * tieCover
        val coreT = bw - 2 * tieCover
        val Ach = coreL * coreT
        val reqVolRatio = if (Ach > 0) 0.12 * fc / fy * (beArea / Ach - 1.0) else 0.0

        val tieDia = max(10.0, beBarDia / 4.0).coerceAtLeast(10.0)
        val tieArea = PI * tieDia * tieDia / 4
        val maxTieSp = when (beType) {
            BoundaryElementType.SPECIAL -> minOf(beLength / 4.0, 6 * beBarDia, 100.0)
            BoundaryElementType.STANDARD -> minOf(beLength / 3.0, 8 * beBarDia, 150.0)
            BoundaryElementType.NONE -> 200.0
        }
        val tieSpacing = if (reqVolRatio > 0 && coreL > 0) {
            (tieArea * (coreL - 2 * tieDia) / (reqVolRatio * Ach))
                .coerceIn(50.0, maxTieSp)
        } else maxTieSp

        return BoundaryElementDesign(beType, RebarResult(
            bars = beBarCount,
            diameter = beBarDia.toInt(),
            spacing = tieSpacing.toInt(),
            providedArea = provAsBe,
            requiredArea = reqAsBe,
            ratio = if (reqAsBe > 0) provAsBe / reqAsBe else 1.0
        ), lengthMm = beLength)
    }

    // ══════════════════════════════════════════════════════════════════
    // 4. COUPLING BEAM — not designed by this engine
    // ══════════════════════════════════════════════════════════════════
    //
    // The interface default returns null, so a coupled wall gets the page's refusal and no row. The method that
    // stood here took Vb = 0.3 x the wall shear and Mb = 0.15 x the wall moment, and on the route that needed no
    // diagonal steel it returned isSafe = true with utilizationRatio = 0.5 as literals: a verdict from a demand
    // nobody calculated. 18.10.7 with a real demand is its own row, not this one.

    // ══════════════════════════════════════════════════════════════════
    // 5. SLENDERNESS CHECK
    // ══════════════════════════════════════════════════════════════════

    // The limit is Table 11.3.1.1's, and the table measures it against the lesser of the unsupported length and the
    // unsupported height - not against the height alone. The row the page prints reads this same decision, so the
    // number here and the number on the page cannot drift apart.
    override fun checkSlenderness(input: ShearWallInput): Pair<Boolean, Double> {
        val unsupported = minOf(input.wallLength, input.wallHeight * input.numberOfStories)
        val minThickness = maxOf(100.0, unsupported / 30.0)
        return Pair(input.wallThickness >= minThickness, unsupported / input.wallThickness)
    }

    // ══════════════════════════════════════════════════════════════════
    // HELPER: β1 FACTOR
    // ══════════════════════════════════════════════════════════════════

    /**
     * ACI 318 Table 22.2.2.4.3: β1 for rectangular stress block.
     * β1 = 0.85 for f'c ≤ 28 MPa, reduce by 0.05 per 7 MPa above.
     * Minimum β1 = 0.65.
     */
    private fun calculateBeta1(fc: Double): Double {
        return if (fc <= 28.0) BETA_1_BASE
        else (BETA_1_BASE - 0.05 * ((fc - 28.0) / 7.0)).coerceAtLeast(0.65)
    }

    // ══════════════════════════════════════════════════════════════════
    // HELPER: NEUTRAL AXIS DEPTH
    // ══════════════════════════════════════════════════════════════════

    private fun calculateNeutralAxisDepth(input: ShearWallInput): Double {
        val fc = input.fcu * CUBE_TO_CYLINDER
        val fy = input.fy
        val Lw = input.wallLength
        val bw = input.wallThickness
        val d = 0.8 * Lw
        val MuNmm = input.bendingMoment * 1e6
        val PuN = input.axialLoad * 1000.0
        val beta1 = calculateBeta1(fc)

        // Neutral axis depth from the section equilibrium, not from an iteration.
        //
        // Forces: the compression block C = 0.85 fc bw a, at a/2 from the compression face; the tension steel force T at
        // d = 0.8 lw; the factored axial load Pu at the wall centroid lw/2. Moment about the centroid:
        //     Mu / phi = C (lw/2 - a/2) + T (d - lw/2)
        // and vertical equilibrium gives C = T + Pu, so T = C - Pu. Substituting and collecting:
        //     0.85 fc bw a (d - a/2) = Mu / phi + Pu (d - lw/2)
        // a quadratic in a, with c = a / beta1 and T = 0.85 fc bw a - Pu.
        //
        // The loop this replaces solved T = [Mu/phi - Pu (d - lw/2)] / (d - a/2) and then iterated a = (T + Pu)/(0.85 fc
        // bw). That is this balance with the axial term on the wrong side: it subtracts the Pu moment from the design
        // moment and divides the result by the steel's lever arm, where the equilibrium adds that moment to the design
        // moment and puts the axial force on the compression side, in C = T + Pu. With Pu = 0 the two are the same
        // equation; every difference between them is the axial term. On this wall at fcu 30, Mu 2000 kN.m and
        // Pu 1000 kN the loop settles at c = 255.8 mm and the equilibrium gives 211.5 mm.
        //
        // When the quadratic's block implies compression steel (T < 0) the section is in compression over its whole
        // depth and the block carries the axial load alone: a = Pu / (0.85 fc bw), which is the answer the loop reached
        // with the steel clamped at zero, so that case does not move. When the discriminant closes, the moment is past
        // what the block can take inside the depth and a is taken at d.
        val k = 0.85 * fc * bw
        if (k <= 0.0) return 0.0
        val rhs = MuNmm / PHI_FLEXURE + PuN * (d - Lw / 2.0)
        val disc = d * d - 2.0 * rhs / k
        val aBlock = if (disc < 0.0) d else d - sqrt(disc)
        val aUsed = if (k * aBlock - PuN < 0.0) PuN / k else aBlock
        return (aUsed / beta1).coerceIn(0.0, 0.5 * d)
    }

    // ══════════════════════════════════════════════════════════════════
    // HELPER: VERTICAL REINFORCEMENT DESIGN
    // ══════════════════════════════════════════════════════════════════

    private fun designVerticalReinforcement(
        input: ShearWallInput, a: Double, d: Double, c: Double
    ): RebarResult {
        val Lw = input.wallLength
        val bw = input.wallThickness
        val fy = input.fy
        val cover = input.clearCover
        val MuNmm = input.bendingMoment * 1e6
        val PuN = input.axialLoad * 1000.0

        val leverArm = d - a / 2.0
        val AsReq = if (leverArm > 0) {
            max(0.0, (MuNmm / PHI_FLEXURE - PuN * (d - Lw / 2.0)) / (fy * leverArm))
        } else 0.0

        val minDistAs = RHO_V_MIN * bw * 1000.0
        val totalAsNeeded = max(AsReq, minDistAs * Lw / 1000.0)
        val maxSpacing = minOf(Lw / 3.0, 3 * bw, 450.0)
        val netLength = Lw - 2 * cover

        var selDia = 16.0
        var selCount = 4
        var selSpacing = 200.0

        for (dia in BAR_DIAMETERS) {
            val barArea = PI * dia * dia / 4
            val count = ceil(totalAsNeeded / barArea).toInt().coerceAtLeast(4)
            val spacing = if (count > 1) netLength / (count - 1) else Lw
            if (spacing >= 100.0 && spacing <= maxSpacing) {
                selDia = dia; selCount = count; selSpacing = spacing; break
            }
        }
        val provArea = selCount * PI * selDia * selDia / 4

        return RebarResult(
            bars = selCount,
            diameter = selDia.toInt(),
            spacing = selSpacing.toInt(),
            providedArea = provArea,
            requiredArea = AsReq,
            ratio = if (AsReq > 0) provArea / AsReq else 1.0
        )
    }
}
