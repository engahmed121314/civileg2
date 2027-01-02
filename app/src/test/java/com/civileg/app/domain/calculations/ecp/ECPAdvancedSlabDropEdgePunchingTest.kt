package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import com.civileg.app.domain.calculations.exposure.EcpDurabilityRow
import com.civileg.app.domain.calculations.exposure.EcpExposureClass

/**
 * ECP 203-2025 Table 4-13, exposure class 1 with the very-dry carbonation row of Table 2-21: 20 mm of cover at fcu
 * above 25 N/mm2. That is the case the old hard-coded 20 mm was silently assuming, so it is named here once and
 * every number in this file is stated on it. A test about another class states its own.
 */
private val EXPOSURE_CLASS = EcpExposureClass.FIRST
private val DURABILITY_ROW = EcpDurabilityRow.CARBONATION_VERY_DRY


/**
 * The advanced slab page checked one punching section, at the column face, with the drop's thickness folded in. A drop
 * panel has a second critical section at its own edge, where the slab is thinner; the solid-slab page has always checked
 * both (ECP 203-2025 4-2-2-3). These tests pin the second section: that it is reported, that it can fail while the
 * column section passes, that the single square drop value is stated as such, and that a drop whose plan size is missing
 * is refused by name instead of passing.
 *
 * The printed page of the clause was not available when this was written; the citation is the clause number the sibling
 * page uses for the same section. The numbers below are the page's own formulas applied by hand.
 */
class ECPAdvancedSlabDropEdgePunchingTest {

    private val engine = ECPAdvancedSlab()

    private fun flatSlab(
        thickness: Double = 220.0,
        dropThickness: Double = 80.0,
        dropSize: Double = 2000.0,
        panel: Double = 6.0,
        column: Double = 400.0
    ) = SlabType.FlatSlab(
        thickness = thickness,
        dropPanelThickness = dropThickness,
        dropPanelSize = dropSize,
        panelLength = panel,
        panelWidth = panel,
        columnSize = column
    )

    private fun design(
        slab: SlabType.FlatSlab,
        fcu: Double = 30.0,
        dead: Double = 5.0,
        live: Double = 4.0
    ) = engine.designSlab(
        slabType = slab,
        fcu = fcu,
        fy = 400.0,
        deadLoad = dead,
        liveLoad = live,
        inventory = null,
        loadCombination = LoadCombination.DEAD_LIVE,
        exposureClass = EXPOSURE_CLASS,
        durability = DURABILITY_ROW
    )

    // 6.0 m panel, 220 mm slab, 2000 mm drop 80 mm thicker, 400 mm column, fcu 30, qu = (5 + 4) x 1.5 = 13.5 kN/m2.
    // d at the drop edge = 220 - 30 = 190 mm; bo = 4 x (2000 + 190) = 8760 mm; the area inside it is 2.19^2 = 4.7961 m2,
    // so Vu = 13.5 x (36 - 4.7961) = 421.25 kN. Vc = 0.316 x sqrt(30/1.5) x 8760 x 190 / 1000 = 2351.7 kN, U = 0.18.
    @Test
    fun theDropEdgeSectionIsReportedOnTheSheet() {
        val r = design(flatSlab())
        val line = r.codeNotes.firstOrNull { it.contains("4-2-2-3") && it.contains("bo = 8760") }
        assertNotNull("the sheet must carry the section at the drop edge with its own perimeter", line)
        assertTrue("d there is the slab's own depth, 190 mm for a 220 mm slab", line!!.contains("d = 190 mm"))
        assertTrue("the drop-edge demand is the panel less the load inside its perimeter", line.contains("Vu = 421.3 kN"))
    }

    // 8.0 m panel, 160 mm slab, 800 mm drop 150 mm thicker, 400 mm column, fcu 30, qu = (6 + 4) x 1.5 = 15 kN/m2.
    // Column section: d = 280 mm, bo = 2720 mm, Vu = 15 x (64 - 0.4624) = 953.1 kN, Vc = 1076.2 kN, U = 0.89, passes.
    // Drop edge: d = 130 mm, bo = 4 x 930 = 3720 mm, Vu = 15 x (64 - 0.8649) = 947.0 kN, Vc = 683.4 kN, U = 1.39, FAILS.
    @Test
    fun aFailingDropEdgeSectionIsNamedOnTheSheet() {
        val r = design(
            flatSlab(thickness = 160.0, dropThickness = 150.0, dropSize = 800.0, panel = 8.0),
            dead = 6.0,
            live = 4.0
        )
        assertTrue("the column section passes on this case", r.punchingShearCheck!!.isSafe)
        assertTrue(
            "a section at the drop edge that fails must be named on the sheet, not left silent",
            r.warnings.any { it.contains("drop edge") && it.contains("4-2-2-3") }
        )
    }

    /**
     * The drop-edge section on the full Eq 4-46 min(a,b,c) with lambda_s and the 1.70 ceiling, above the grade where the
     * bare (c) term stops being the answer.
     *
     * Case: 9.0 m panel, 160 mm slab, 1200 mm drop, fcu 50, qu = (6 + 4) x 1.5 = 15 kN/m2. d = 130 mm,
     * bo = 4 x (1200 + 130) = 5320 mm, the area inside is 1.33^2 = 1.7689 m2, so Vu = 15 x (81 - 1.7689) = 1188.5 kN
     * and the demand stress is 1188.5 x 1000 / (5320 x 130) = 1.7184 MPa.
     * The old expression, 0.316 sqrt(50/1.5) = 1.8244 MPa, gives Vc = 1261.8 kN and reads OK (U = 0.94).
     * Eq 4-46-a at this perimeter: 0.8 x 1 x (4 x 130 / 5320 + 0.2) x sqrt(50/1.5) = 1.3751 MPa governs, Vc = 950.9 kN,
     * so the section fails - and it fails on the (a) term, before the ceiling is even reached. That is the point: the
     * bare (c) expression did not just lose the ceiling, it lost the governing term.
     */
    @Test
    fun theDropEdgeCapacityIsTheClauseMinimumNotTheBareTerm() {
        val r = design(
            flatSlab(thickness = 160.0, dropThickness = 150.0, dropSize = 1200.0, panel = 9.0),
            fcu = 50.0, dead = 6.0, live = 4.0
        )
        val p = r.punchingOutsideDropCheck
        assertNotNull("the drop-edge section must be reported", p)
        assertEquals("bo at the drop edge", 5320.0, p!!.criticalPerimeter, 0.5)
        assertEquals("Vc is the clause minimum, not the bare (c) term", 950.9, p.shearCapacity, 950.9 * 0.01)
        val bare = 0.316 * Math.sqrt(50.0 / 1.5) * 5320.0 * 130.0 / 1000.0
        assertTrue(
            "the bare (c) term would have read OK at ${"%.1f".format(bare)} kN against Vu ${"%.1f".format(p.appliedShear)} kN; the clause minimum must not",
            p.shearCapacity < bare && p.appliedShear < bare
        )
        assertFalse("the section fails on the right number", p.isSafe)
        assertTrue("and the sheet says so", r.warnings.any { it.contains("drop edge") })
    }

    @Test
    fun theSingleSquareDropValueIsStatedAsSuch() {
        val r = design(flatSlab())
        assertTrue(
            "the page takes one square drop value and must say so, so a non-square drop is not read as entered",
            r.codeNotes.any { it.contains("one square value") && it.contains("2000 mm") }
        )
    }

    @Test
    fun aMissingDropPlanSizeIsRefusedByNameAndNotAsAFailure() {
        val r = design(flatSlab(dropSize = 0.0))
        val refusal = (r.flexureResult.missingInputWarnings ?: emptyList())
            .firstOrNull { it.contains("drop edge") && it.contains("4-2-2-3") }
        assertNotNull("a drop with no plan size cannot be located, so the section is refused by name", refusal)
        assertFalse(
            "a refusal is not a failed check",
            r.warnings.any { it.contains("drop edge") }
        )
        assertNull("no section was formed, so none is reported", r.punchingOutsideDropCheck)
    }

    @Test
    fun theReportedNumbersAreTheHandCheck() {
        // The capacity here used to be pinned as 0.316 sqrt(fcu/gc) x bo x d = 2351.7 kN, which is the (c) term alone.
        // The clause takes the smallest of (a), (b) and (c) with lambda_s and the 1.70 ceiling, and at this geometry
        // the (a) term governs: 0.8 x 1 x (4 x 190 / 8760 + 0.2) x sqrt(30/1.5) = 1.0259 MPa, Vc = 1707.6 kN, U = 0.2467.
        // The section still passes; what changed is the number the sheet reports, and the old one overstated it by 38%.
        val p = design(flatSlab()).punchingOutsideDropCheck
        assertNotNull("the drop-edge section must be reported", p)
        assertEquals(8760.0, p!!.criticalPerimeter, 0.5)
        assertEquals(421.25, p.appliedShear, 0.5)
        assertEquals(1707.6, p.shearCapacity, 1.0)
        assertEquals(0.2467, p.utilizationRatio, 0.002)
        assertTrue(p.isSafe)
    }
}
