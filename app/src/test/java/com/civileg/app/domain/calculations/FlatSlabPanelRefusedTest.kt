package com.civileg.app.domain.calculations

import com.civileg.app.domain.FlatSlabInput
import com.civileg.app.domain.calculations.aci.ACIFlatSlab
import com.civileg.app.domain.calculations.ecp.ECPFlatSlab
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The flat-slab geometry gate refuses a panel whose column is as wide as the span. The refusal is a whole-panel
 * state, carried by FlatSlabResult.panelRefused, and the zero fields behind it are the absence of a design.
 *
 * These tests pin the flag at the two places the refusal is decided: ECP 203 and the ACI 318 / SBC 304 core.
 */
class FlatSlabPanelRefusedTest {

    /** A 6 m span with a 6 m column: lx <= columnWidth, so the gate rejects the panel before any design is formed. */
    private val refusedInput = FlatSlabInput(columnWidth = 6000.0, columnDepth = 6000.0)

    @Test
    fun `ecp geometry gate marks the panel refused`() {
        val r = ECPFlatSlab().design(refusedInput)
        assertTrue(
            "a panel whose column is as wide as the span must carry panelRefused=true, got ${r.panelRefused}",
            r.panelRefused
        )
        assertFalse("a refused panel must not be reported safe, got isSafe=${r.isSafe}", r.isSafe)
        assertTrue(
            "the refusal must carry the engine's own sentence in warnings, got ${r.warnings}",
            r.warnings.isNotEmpty()
        )
    }

    @Test
    fun `aci geometry gate marks the panel refused`() {
        val r = ACIFlatSlab().design(refusedInput)
        assertTrue(
            "a panel whose column is as wide as the span must carry panelRefused=true, got ${r.panelRefused}",
            r.panelRefused
        )
        assertFalse("a refused panel must not be reported safe, got isSafe=${r.isSafe}", r.isSafe)
        assertTrue(
            "the refusal must carry the engine's own sentence in warnings, got ${r.warnings}",
            r.warnings.isNotEmpty()
        )
    }

    @Test
    fun `ecp designed panel is not marked refused`() {
        val r = ECPFlatSlab().design(FlatSlabInput())
        assertFalse(
            "a panel that was designed must carry panelRefused=false, got ${r.panelRefused}",
            r.panelRefused
        )
        assertTrue(
            "the designed panel must carry a computed dead load, got totalDeadLoad=${r.totalDeadLoad}",
            r.totalDeadLoad > 0.0
        )
    }

    @Test
    fun `aci designed panel is not marked refused`() {
        val r = ACIFlatSlab().design(FlatSlabInput())
        assertFalse(
            "a panel that was designed must carry panelRefused=false, got ${r.panelRefused}",
            r.panelRefused
        )
        assertTrue(
            "the designed panel must carry a computed dead load, got totalDeadLoad=${r.totalDeadLoad}",
            r.totalDeadLoad > 0.0
        )
    }
}
