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

    @Test
    fun theSingleSquareDropValueIsStatedAsSuch() {
        // The row must state the drop size the design was GIVEN, not a number that happens to appear in the text.
        // 2400 mm is used rather than the 2000 default so the printed value cannot be the default or another input:
        // it is still a valid drop for a 6.0 m panel (>= L/3 = 2000, <= the panel).
        val dropSize = 2400.0
        val r = design(flatSlab(dropSize = dropSize))
        val row = requireNotNull(r.codeNotes.firstOrNull { it.contains("one square value") }) {
            "the page takes one square drop value and must say so"
        }
        assertTrue(
            "the row states the drop size the design was given (${dropSize.toInt()} mm): $row",
            row.contains("${dropSize.toInt()} mm")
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
        assertEquals(2351.7, p.shearCapacity, 1.0)
        assertEquals(0.1791, p.utilizationRatio, 0.002)
        assertTrue(p.isSafe)
    }
}
