package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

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
        loadCombination = LoadCombination.DEAD_LIVE
    )

    // 6.0 m panel, 220 mm slab, 2000 mm drop 80 mm thicker, 400 mm column, fcu 30, qu = (5 + 4) x 1.5 = 13.5 kN/m2.
    // d at the drop edge = 220 - 30 = 190 mm; bo = 4 x (2000 + 190) = 8760 mm; the area inside it is 2.19^2 = 4.7961 m2,
    // so Vu = 13.5 x (36 - 4.7961) = 421.25 kN. qcup is the smallest of Eq 4-46-a/b/c with the 1.70 ceiling:
    // (a) 1.0259, (b) 2.1198, (c) 1.4132 MPa, so (a) governs; Vc = 1.0259 x 8760 x 190 / 1000 = 1707.6 kN, U = 0.25.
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
    // Drop edge: d = 130 mm, bo = 4 x 930 = 3720 mm, Vu = 15 x (64 - 0.8649) = 947.0 kN; Eq 4-46 gives
    // (a) 1.2157 governing, so Vc = 587.9 kN and U = 1.61, FAILS.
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

    // The case where the correction changes the verdict, kept executable so the old-pass/new-fail condition is pinned
    // rather than described. 9.0 m panel, 200 mm slab, 2600 mm drop, 400 mm column, fcu 25, dead 10, live 6, so
    // qu = (10 + 6) x 1.5 = 24 kN/m2. d at the drop edge = 200 - 30 = 170 mm, bo = 4 x (2600 + 170) = 11080 mm, the
    // area inside it is 2.77^2 = 7.6729 m2, so Vu = 24 x (81 - 7.6729) = 1759.9 kN.
    // Eq 4-46 at this section: (a) 0.8536, (b) 1.9351, (c) 1.2901 MPa, so qcup = 0.8536 MPa and Vc = 1607.6 kN.
    // The bare (c) term that stood before gives 1.2901 MPa and Vc = 2430.0 kN, which is above the demand: the old
    // expression passed this section and the clause does not.
    @Test
    fun aDemandBetweenTheTwoCapacitiesFlipsFromPassToFail() {
        val r = design(
            flatSlab(thickness = 200.0, dropThickness = 300.0, dropSize = 2600.0, panel = 9.0),
            fcu = 25.0,
            dead = 10.0,
            live = 6.0
        )
        val p = r.punchingOutsideDropCheck
        assertNotNull("the drop-edge section must be reported for this fixture", p)
        // The perimeter and the loaded area come from the drop edge, not from the column: bo = 4 x (drop + d).
        assertEquals("the section must use the edge perimeter 4 x (2600 + 170)", 11080.0, p!!.criticalPerimeter, 0.5)
        assertEquals("the demand is the panel less the area inside the edge perimeter", 1759.9, p.appliedShear, 1.0)
        assertEquals("Eq 4-46 at this section gives 0.8536 MPa", 1607.6, p.shearCapacity, 1.0)
        assertEquals("U = 1759.9 / 1607.6", 1.0947, p.utilizationRatio, 0.003)
        assertFalse("the corrected capacity must fail this demand", p.isSafe)
        // The old expression, computed here independently, passes the same demand. That is the flip this test exists for.
        val oldCapacityKn = 0.316 * Math.sqrt(25.0 / 1.5) * p.criticalPerimeter * 170.0 / 1000.0
        assertEquals("the bare (c) term gives 2430.0 kN at this section", 2430.0, oldCapacityKn, 1.0)
        assertTrue(
            "the old capacity must be above the demand, or this fixture does not demonstrate a flip: old $oldCapacityKn kN against Vu ${p.appliedShear} kN",
            oldCapacityKn > p.appliedShear
        )
        assertTrue(
            "a failing drop-edge section must be named in the warnings, not left to the note alone",
            r.warnings.any { it.contains("drop edge") && it.contains("4-2-2-3") }
        )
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
        val p = design(flatSlab()).punchingOutsideDropCheck
        assertNotNull("the drop-edge section must be reported", p)
        assertEquals(8760.0, p!!.criticalPerimeter, 0.5)
        assertEquals(421.25, p.appliedShear, 0.5)
        assertEquals(1707.6, p.shearCapacity, 1.0)
        assertEquals(0.2467, p.utilizationRatio, 0.002)
        assertTrue(p.isSafe)
    }
}
