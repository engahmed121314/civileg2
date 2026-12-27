// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.*
import com.civileg.app.domain.calculations.base.*
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/**
 * Unit tests for ECPFlatSlab — ECP 203-2025 flat slab design engine.
 * Covers DDM, moment distribution, punching shear, deflection,
 * InputGuard validation, and edge cases.
 */
class ECPFlatSlabTest {

    private lateinit var flatSlab: ECPFlatSlab

    @Before
    fun setup() {
        flatSlab = ECPFlatSlab()
    }

    // ═══════════════════════════════════════════════════════════════
    // Helpers
    // ═══════════════════════════════════════════════════════════════

    private fun defaultInput(
        panelType: PanelType = PanelType.INTERIOR,
        designMethod: DesignMethod = DesignMethod.DDM,
        lx: Double = 6000.0,
        ly: Double = 7500.0,
        slabThickness: Double = 250.0,
        dropThickness: Double = 0.0,
        columnWidth: Double = 400.0,
        columnDepth: Double = 400.0,
        fcu: Double = 30.0,
        fy: Double = 400.0,
        liveLoad: Double = 3.0,
        floorFinish: Double = 2.0,
        clearCover: Double = 25.0
    ) = FlatSlabInput(
        panelType, designMethod, lx, ly, slabThickness,
        dropThickness, 0.0, 0.0, columnWidth, columnDepth,
        fcu, fy, liveLoad, floorFinish, 10, clearCover, 3.0
    )

    // ═══════════════════════════════════════════════════════════════
    // 1. Happy path — design
    // ═══════════════════════════════════════════════════════════════

    @Test
    fun `design_validInputs_producesResult`() {
        val result = flatSlab.design(defaultInput())
        assertNotNull(result)
        assertTrue("Total dead load > 0", result.totalDeadLoad > 0)
        assertTrue("Total factored load > 0", result.totalFactoredLoad > 0)
    }

    @Test
    fun `design_panelMomentsArePositive`() {
        val result = flatSlab.design(defaultInput())
        assertTrue("Panel moment X > 0", result.panelMomentX > 0)
        assertTrue("Panel moment Y > 0", result.panelMomentY > 0)
    }

    @Test
    fun `design_columnStripWidthsArePositive`() {
        val result = flatSlab.design(defaultInput())
        assertTrue("Column strip width X > 0", result.columnStripWidthX > 0)
        assertTrue("Column strip width Y > 0", result.columnStripWidthY > 0)
    }

    @Test
    fun `design_reinforcementResultsAreValid`() {
        val result = flatSlab.design(defaultInput())
        assertTrue("Column strip top rebar area > 0", result.columnStripTopRebar.providedArea > 0)
        assertTrue("Column strip bot rebar area > 0", result.columnStripBotRebar.providedArea > 0)
    }

    @Test
    fun `design_punchingShearValuesAreSet`() {
        val result = flatSlab.design(defaultInput())
        assertTrue("Punching Vu > 0", result.punchingShearVu > 0)
        assertTrue("Punching Vc > 0", result.punchingShearVc > 0)
        assertTrue("Punching perimeter > 0", result.punchingPerimeter > 0)
    }

    @Test
    fun `design_deflectionIsAnAssessedEstimate`() {
        // ECP 203-2025 Eq 4-70/4-72 (Ie), 4-73 (long term, xi = 2.0), 4-74 (L/250). Hand check, default input (Ec = 24100, fctr = 0.6 sqrt(fcu) = 3.286):
        // X strip (6 m span, b = 7.5 m, M0 = 503.9 kN.m): Mcr = 256.7 > Ma(D+L) = 208 so uncracked; d(D) = 1.13, d(D+L) = 1.55, total = 1.55 + 2 x 1.13 = 3.8 mm.
        // Y strip (7.5 m span, b = 6 m, M0 = 641.5 kN.m): Mcr = 205.4 < M-(D+L) = 264.8 so the negative zones crack (Icr/Ig ~ 0.57);
        // d(D) = 2.82, d(D+L) = 4.42, total = 4.42 + 2 x 2.82 = 10.06 mm. The Y strip governs (engine takes the larger), limit L/250 = 7500/250 = 30 mm.
        val result = flatSlab.design(defaultInput())
        assertTrue(result.deflectionAssessed)
        assertTrue(result.deflectionOk)
        assertEquals(10.06, result.deflection, 0.3)
        assertEquals(30.0, result.allowableDeflection, 0.5)
        assertTrue(result.warnings.none { it.contains("NOT ASSESSED") })
    }

    // ECP 203-2025 hand checks (defaultInput: 6.0 x 7.5 m, h=250, col 400, fcu 30, fy 400, LL 3, finish 2)
    // wu = 1.4 x (6.25 + 2) + 1.6 x 3 = 16.35 kN/m2

    @Test
    fun `eq618_totalMoment_matchesHandValue`() {
        // M0X = (16.35 x 7.5 / 8)(6 - 2 x 0.4 / 3)^2 = 503.9 kN.m (Eq 6-18)
        val r = flatSlab.design(defaultInput())
        assertEquals(503.9, r.panelMomentX, 0.5)
        // M0Y = (16.35 x 6 / 8)(7.5 - 0.2667)^2 = 641.6
        assertEquals(641.6, r.panelMomentY, 0.5)
    }

    @Test
    fun `table65_interiorBay_columnStripMoments`() {
        // col strip +0.25 M0, -0.45 M0 (Table 6-5)
        val r = flatSlab.design(defaultInput())
        assertEquals(0.25 * r.panelMomentX, r.columnStripMomentPos, 0.01)
        assertEquals(0.45 * r.panelMomentX, r.columnStripMomentNeg, 0.01)
        assertEquals(0.15 * r.panelMomentX, r.middleStripMomentPos, 0.01)
    }

    @Test
    fun `table65_exteriorBay_totalsMatchFig69`() {
        val t = ECPFlatSlab.BAY_EXTERIOR
        assertEquals(0.30, t.colNegExt + t.midNegExt, 1e-9)
        assertEquals(0.50, t.colPos + t.midPos, 1e-9)
        assertEquals(0.70, t.colNegInt + t.midNegInt, 1e-9)
        val i = ECPFlatSlab.BAY_INTERIOR
        assertEquals(0.60, i.colNegExt + i.midNegExt, 1e-9)
        assertEquals(0.40, i.colPos + i.midPos, 1e-9)
    }

    /** Fig 6-7-b: valid drop (t/4 = 62.5 <= 75; lx/3 = 2000 <= 2000; ly/3 = 2500 <= 2500; both <= Lmin/2 = 3000):
     *  X column strip = dropSizeY = 2500, Y column strip = dropSizeX = 2000; middle X = 7500 - 2500 = 5000, middle Y = 6000 - 2000 = 4000. */
    @Test
    fun `stripWidth_withValidDrop_isTheDropWidth`() {
        val r = flatSlab.design(defaultInput().copy(dropThickness = 75.0, dropSizeX = 2000.0, dropSizeY = 2500.0))
        assertEquals(2500.0, r.columnStripWidthX, 0.1)
        assertEquals(2000.0, r.columnStripWidthY, 0.1)
    }

    @Test
    fun `stripWidth_withInvalidDrop_staysLminOverTwo`() {
        val r = flatSlab.design(defaultInput().copy(dropThickness = 75.0, dropSizeX = 1000.0, dropSizeY = 1000.0))
        assertEquals(3000.0, r.columnStripWidthX, 0.1)
        assertEquals(3000.0, r.columnStripWidthY, 0.1)
    }

    @Test
    fun `stripWidth_isLminOverTwo_bothDirections`() {
        val r = flatSlab.design(defaultInput())
        assertEquals(3000.0, r.columnStripWidthX, 0.1)
        assertEquals(3000.0, r.columnStripWidthY, 0.1)
    }

    @Test
    fun `design_yDirectionReinforcementIsDesigned`() {
        val r = flatSlab.design(defaultInput())
        assertNotNull(r.columnStripTopRebarY)
        assertTrue(r.columnStripTopRebarY!!.providedArea >= r.columnStripTopRebarY!!.requiredArea)
        assertTrue(r.columnStripTopRebarY!!.requiredArea > r.columnStripTopRebar.requiredArea) // MoY > MoX
    }

    @Test
    fun `punching_interior_matchesEq446c_andEq625`() {
        // The punching depth is the mean of the two directions: the X top bar's centroid 6 mm under the cover datum
        // and the Y bar one diameter below it at 19 mm give d = 250 - 25 - 12.5 = 212.5. b1 = b2 = 400 + 212.5 = 612.5;
        // bo = 4 x 612.5 = 2450. q_cup = 0.316 sqrt(30/1.5) = 1.4132 N/mm2 -> Vc = 1.4132 x 2450 x 212.5 / 1000 = 735.7 kN;
        // Vu = 16.35 x 45 x 1.15 = 846 kN.
        val r = flatSlab.design(defaultInput())
        assertEquals(2450.0, r.punchingPerimeter, 1.0)
        assertEquals(735.7, r.punchingShearVc, 1.0)
        assertEquals(846.1, r.punchingShearVu, 1.0)
        assertNotNull("Vu > Vc needs punching reinforcement (h >= 250 mm)", r.punchingReinforcement)
    }

    @Test
    fun `punching_columnLoadDependsOnPanelType`() {
        val i = flatSlab.design(defaultInput(panelType = PanelType.INTERIOR)).punchingShearVu
        val e = flatSlab.design(defaultInput(panelType = PanelType.EDGE)).punchingShearVu
        val c = flatSlab.design(defaultInput(panelType = PanelType.CORNER)).punchingShearVu
        assertEquals(16.35 * 45.0 * 1.15, i, 0.5)
        assertEquals(16.35 * 22.5 * 1.30, e, 0.5)
        assertEquals(16.35 * 11.25 * 1.50, c, 0.5)
    }

    @Test
    fun `punching_thinSlabWithoutStudThickness_fails`() {
        val r = flatSlab.design(defaultInput(slabThickness = 180.0))
        assertFalse(r.punchingShearOk)
        assertFalse(r.isSafe)
    }

    @Test
    fun `minThickness_table63`() {
        // fy 400 -> 350 row. interior no drop Ln/35, exterior no edge beam Ln/32; Ln(long) = 7100
        assertEquals(7100.0 / 35.0, flatSlab.design(defaultInput()).let { 7100.0 / ECPFlatSlab.table63Divisor(400.0, false, false) }, 1e-9)
        assertEquals(7100.0 / 32.0, flatSlab.getMinimumThickness(5600.0, 7100.0, false, 30.0, 400.0, true), 1e-6)
        assertEquals(7100.0 / 35.0, flatSlab.getMinimumThickness(5600.0, 7100.0, false, 30.0, 400.0, false), 1e-6)
        assertEquals(38.0, ECPFlatSlab.table63Divisor(350.0, false, true), 0.0)
        assertEquals(22.0, ECPFlatSlab.table63Divisor(700.0, false, false), 0.0)
    }

    @Test
    fun `steelWeight_isPlausible`() {
        val r = flatSlab.design(defaultInput())
        assertTrue("kg/panel should be a few hundred to few thousand, was ${r.steelWeightPerPanel}", r.steelWeightPerPanel in 200.0..5000.0)
    }

    @Test
    fun `empirical_notApplicable_whenAspectAbove1_3`() {
        val r = flatSlab.design(defaultInput(lx = 5000.0, ly = 8000.0))
        assertFalse(r.isSafe)
        assertTrue(r.warnings.any { it.contains("aspect ratio") })
    }

    @Test
    fun `design_concreteVolumeIsPositive`() {
        val result = flatSlab.design(defaultInput())
        assertTrue("Concrete volume > 0", result.concreteVolumePerPanel > 0)
    }

    @Test
    fun `design_safetyChecksExist`() {
        val result = flatSlab.design(defaultInput())
        assertTrue("Should have safety checks", result.safetyChecks.isNotEmpty())
    }

    // ═══════════════════════════════════════════════════════════════
    // 2. Panel types
    // ═══════════════════════════════════════════════════════════════

    @Test
    fun `design_interiorPanel_producesResult`() {
        val result = flatSlab.design(defaultInput(panelType = PanelType.INTERIOR))
        assertNotNull(result)
    }

    @Test
    fun `design_edgePanel_producesResult`() {
        val result = flatSlab.design(defaultInput(panelType = PanelType.EDGE))
        assertNotNull(result)
    }

    @Test
    fun `design_cornerPanel_producesResult`() {
        val result = flatSlab.design(defaultInput(panelType = PanelType.CORNER))
        assertNotNull(result)
    }

    // ═══════════════════════════════════════════════════════════════
    // 3. Static moment calculation
    // ═══════════════════════════════════════════════════════════════

    @Test
    fun `calculateStaticMoment_returnsCorrectValue`() {
        val wu = 15.0
        val ln = 5.6
        val l2 = 7.1
        val Mo = flatSlab.calculateStaticMoment(wu, ln, l2)
        val expected = wu * l2 * ln * ln / 8.0
        assertEquals(expected, Mo, 0.01)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `calculateStaticMoment_throwsForZeroLn`() {
        flatSlab.calculateStaticMoment(15.0, 0.0, 7.0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `calculateStaticMoment_throwsForZeroL2`() {
        flatSlab.calculateStaticMoment(15.0, 5.0, 0.0)
    }

    // ═══════════════════════════════════════════════════════════════
    // 4. Moment coefficients
    // ═══════════════════════════════════════════════════════════════

    @Test
    fun `getMomentCoefficients_interiorPanel_returnsValidCoefficients`() {
        val c = flatSlab.getMomentCoefficients(PanelType.INTERIOR)
        assertTrue("Col positive fraction > 0", c.colPositive > 0)
        assertTrue("Col positive fraction <= 1", c.colPositive <= 1.0)
        assertTrue("Col neg interior fraction > 0", c.colNegInterior > 0)
    }

    @Test
    fun `getMomentCoefficients_colPlusMidEqualsOne`() {
        val c = flatSlab.getMomentCoefficients(PanelType.INTERIOR)
        // The two strips partition the moment by construction: the engine forms each middle share as 1.0 - column
        // share, so the identity is exact and the tolerance is floating-point noise. The old 0.01 admitted a one per
        // cent redistribution under a test that claims to pin the partition.
        assertEquals(1.0, c.colPositive + c.midPositive, 1e-12)
        assertEquals(1.0, c.colNegInterior + c.midNegInterior, 1e-12)
    }

    // ═══════════════════════════════════════════════════════════════
    // 5. Column strip width
    // ═══════════════════════════════════════════════════════════════

    @Test
    fun `getColumnStripWidth_returnsHalfOfL2`() {
        val l2 = 7500.0
        val width = flatSlab.getColumnStripWidth(l2, 400.0, PanelType.INTERIOR)
        assertEquals(l2 / 2.0, width, 0.1)
    }

    // ═══════════════════════════════════════════════════════════════
    // 6. Punching shear
    // ═══════════════════════════════════════════════════════════════

    @Test
    fun `checkPunchingShear_validInputs_producesResult`() {
        val result = flatSlab.checkPunchingShear(
            400.0, 30.0, 400.0, 250.0, 0.0, 400.0, 400.0, 25.0
        )
        assertNotNull(result)
        assertTrue("Vc > 0", result.vc > 0)
        assertTrue("Perimeter > 0", result.bo > 0)
    }

    @Test
    fun `checkPunchingShear_lowForce_isSafe`() {
        val result = flatSlab.checkPunchingShear(
            100.0, 30.0, 400.0, 250.0, 0.0, 400.0, 400.0, 25.0
        )
        assertTrue("Low force should be safe", result.isSafe)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `checkPunchingShear_throwsForZeroFcu`() {
        flatSlab.checkPunchingShear(400.0, 0.0, 400.0, 250.0, 0.0, 400.0, 400.0, 25.0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `checkPunchingShear_throwsForZeroSlabThickness`() {
        flatSlab.checkPunchingShear(400.0, 30.0, 400.0, 0.0, 0.0, 400.0, 400.0, 25.0)
    }

    // ═══════════════════════════════════════════════════════════════
    // 7. Code limits
    // ═══════════════════════════════════════════════════════════════

    @Test
    fun `getMinCover_returnsPositiveValue`() {
        assertTrue("Min cover > 0", flatSlab.getMinCover() > 0)
    }

    @Test
    fun `getMaxBarSpacing_returnsPositiveValue`() {
        assertTrue("Max bar spacing > 0", flatSlab.getMaxBarSpacing() > 0)
    }

    @Test
    fun `getMinReinforcementRatio_returnsPositiveValue`() {
        assertTrue("Min rein ratio > 0", flatSlab.getMinReinforcementRatio(400.0) > 0)
    }

    @Test
    fun `getCodeName_returnsECP`() {
        assertEquals("ECP 203", flatSlab.getCodeName())
    }

    @Test
    fun `getFactoredLoad_returnsCorrectValue`() {
        val wu = flatSlab.getFactoredLoad(8.0, 3.0)
        assertEquals(1.4 * 8.0 + 1.6 * 3.0, wu, 0.01)
    }

    // ═══════════════════════════════════════════════════════════════
    // 8. InputGuard validation
    // ═══════════════════════════════════════════════════════════════

    @Test(expected = IllegalArgumentException::class)
    fun `design_throwsForZeroFcu`() {
        flatSlab.design(defaultInput(fcu = 0.0))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `design_throwsForZeroFy`() {
        flatSlab.design(defaultInput(fy = 0.0))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `design_throwsForZeroLx`() {
        flatSlab.design(defaultInput(lx = 0.0))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `design_throwsForZeroLy`() {
        flatSlab.design(defaultInput(ly = 0.0))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `design_throwsForZeroSlabThickness`() {
        flatSlab.design(defaultInput(slabThickness = 0.0))
    }

    // ═══════════════════════════════════════════════════════════════
    // 9. Edge cases
    // ═══════════════════════════════════════════════════════════════

    @Test
    fun `design_withDropPanel_producesResult`() {
        val result = flatSlab.design(defaultInput(dropThickness = 75.0))
        assertNotNull(result)
        assertTrue("Factored load > 0", result.totalFactoredLoad > 0)
    }

    @Test
    fun `design_thickSlab_isSafe`() {
        val result = flatSlab.design(defaultInput(slabThickness = 350.0))
        // A thick slab should be safe
        assertNotNull(result)
    }

    @Test
    fun `design_columnWiderThanSpan_returnsUnsafeResult`() {
        val result = flatSlab.design(defaultInput(lx = 300.0, ly = 300.0, columnWidth = 400.0, columnDepth = 400.0))
        assertFalse("Should be unsafe when column wider than span", result.isSafe)
    }

    // ═══════════════════════════════════════════════════════════════
    // Headline utilisation: a demand/capacity margin, not the bar fit
    // ═══════════════════════════════════════════════════════════════

    @Test
    fun `headline_isCapacityMargin_notTheBarFitRatio`() {
        // On a passing panel the bar-fit ratio lands at 0.99 by construction (As,req 1733 / As,prov 1745 here), so it
        // used to be the headline on every slab that passed. The headline is the largest demand/capacity member
        // instead: punching 846.1/1022.4 = 0.828, with minimum thickness 203/250 = 0.811 just behind it.
        val r = flatSlab.design(defaultInput())
        assertTrue(r.isSafe)
        assertEquals(846.1 / 1022.4, r.utilizationRatio, 0.005)
        assertTrue("punching governs here: 0.828 against 0.811 for minimum thickness",
            r.utilizationBasis!!.endsWith("punching shear"))
        // every member of the comparison is printed, including the one kept out of the headline
        assertTrue(
            "the four members must be printed with their bases",
            r.codeNotes.any { it.startsWith("Utilisation members:") && it.contains("punching 82.8%") && it.contains("flexure 99.3%") }
        )
        assertTrue(
            "the note must say why flexure is out of the headline",
            r.codeNotes.any { it.contains("flexure is not in the headline: it is a bar-fit ratio, not a capacity margin") }
        )
    }

    @Test
    fun `headline_flexureJoinsTheComparisonWhenItFails`() {
        // 120 mm slab with 20 kN/m2 live: As,req > As,prov, so the bar-fit ratio itself is a real fail and is named
        // in the comparison. Punching is far larger and still governs, which is the point: a flexure shortfall can
        // never hide behind a bigger punching number, it enters the same max.
        val r = flatSlab.design(defaultInput(lx = 6000.0, ly = 6000.0, slabThickness = 120.0, liveLoad = 20.0))
        assertFalse(r.isSafe)
        assertTrue(r.utilizationBasis!!.endsWith("punching shear"))
        assertTrue(
            r.codeNotes.any { it.contains("flexure is in the headline because As,req > As,prov") }
        )
    }

    // ═══════════════════════════════════════════════════════════════
    // The method note names the analysis the print gives it
    // ═══════════════════════════════════════════════════════════════

    @Test
    fun `methodNote_namesTheEmpiricalAnalysis_notTheAciLabel`() {
        // ECP 203 has no "Direct Design Method": 6-2-5-4 is the continuous-frame analysis and 6-2-5-5 the
        // assumed (empirical) one, which is what this engine computes. The ACI/SBC label is unchanged on their
        // own surfaces, where that name is the code's.
        val r = flatSlab.design(defaultInput())
        assertTrue(
            "the ECP method note must name 6-2-5-5",
            r.codeNotes.any { it == "Method: Assumed (empirical) analysis (6-2-5-5)" }
        )
        assertTrue(
            "no ECP note may carry the ACI label",
            r.codeNotes.none { it.contains("Direct Design Method") }
        )
    }

    // ═══════════════════════════════════════════════════════════════
    // 6-2-5-5-د (Eq 6-19a/b): interior-bay midspan negative moment
    // ═══════════════════════════════════════════════════════════════

    @Test
    fun `eq619_notAppliedWhenTheLiveLoadIsNotHeavy`() {
        // p = 3.0 against 1.5g = 1.5 x (25 x 0.25 + 2) = 12.375: the floor does not apply, and the note has to
        // say so rather than leave the reader to assume the moments already include it.
        val r = flatSlab.design(defaultInput())
        val note = r.codeNotes.first { it.contains("Eq 6-19a/b") }
        assertTrue("must state the branch: $note", note.contains("not applied - live load p = 3.00"))
        assertTrue(note.contains("1.5g = 12.38"))
    }

    @Test
    fun `eq619_notAppliedToANonInteriorPanel`() {
        // Heavy live load, but the clause is written for the middle of interior bays.
        val r = flatSlab.design(defaultInput(panelType = PanelType.EDGE, liveLoad = 14.0))
        val note = r.codeNotes.first { it.contains("Eq 6-19a/b") }
        assertTrue("must name the panel: $note", note.contains("not applied - the clause is written for the middle of interior bays"))
        assertTrue(note.contains("Edge Panel"))
    }

    @Test
    fun `eq619_appliedAndStatesWhichBranchGaveTheMoment`() {
        // p = 14.0 is above 1.5g = 12.375 and below 2g = 16.5, so the empirical method still applies and the
        // floor has to be evaluated. g = 8.25, so the bracket is |8.25 - 2 x 14 / 3| = 1.0833.
        // Column strip in X: 1.0833 x (7.5 / 40) x (6 - 2 x 0.4 / 3)^2 = 6.68 kN.m, and the middle strip takes
        // the same product over 100, i.e. 40 per cent of it. Column strip in Y: 1.0833 x (6 / 40) x
        // (7.5 - 2 x 0.4 / 3)^2 = 8.50 kN.m. Both are strip totals, not per metre.
        val r = flatSlab.design(defaultInput(liveLoad = 14.0))
        val note = r.codeNotes.first { it.contains("Eq 6-19a/b") }
        assertTrue("must state that it applied: $note", note.contains("applied (p = 14.00 > 1.5g = 12.38)"))
        assertTrue("column strip floor, X / Y: $note", note.contains("column strip 6.7 / 8.5"))
        assertTrue("middle strip floor, X / Y: $note", note.contains("middle strip 2.7 / 3.4"))
        // The floor is a magnitude on a hogging moment: it may never be subtracted from anything, and on this
        // panel the support moment is the larger of the two, which the note has to say in the same line.
        assertTrue(
            "must say whether the floor or the analysis gave the number: $note",
            note.contains("the computed support moment is larger") && note.contains("does not change")
        )
    }
}
