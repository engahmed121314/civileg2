package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIJoistSlab
import com.civileg.app.domain.calculations.ecp.ECPHordiSlabWrapper
import com.civileg.app.domain.calculations.sbc.SBCHordiSlabDesign
import com.civileg.app.domain.calculations.base.HordiSlabDesign
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The hordi review sheet printed no safety table because the report was handed an empty list. The list
 * is now the engine's own: each row carries the check name, the number it compared, the limit it
 * compared against and the clause it applied. These tests pin the rows at the engine, where the numbers
 * and the clauses live.
 */
class HordiSafetyChecksTest {

    private fun design(engine: HordiSlabDesign) = engine.designHordiSlab(
        fcu = 30.0, fy = 420.0,
        ribWidth = 150.0, ribSpacing = 550.0,
        totalThickness = 270.0, toppingThickness = 70.0,
        span = 5000.0,
        designMoment = 45.0, designShear = 25.0,
        loadCombination = LoadCombination.DEAD_LIVE
    )

    @Test
    fun theSbcRibbedEngineReportsItsChecksWithNumbersAndClauses() {
        val result = design(SBCHordiSlabDesign())

        val names = result.safetyChecks.map { it.name }
        assertTrue("the flexure check must be listed: $names", names.any { it.startsWith("Flexure (rib)") })
        assertTrue("the shear check must be listed: $names", names.any { it.startsWith("Shear (rib") })
        assertTrue("the steel-area check must be listed: $names", names.contains("Main steel area (rib)"))
        assertTrue("the cover check must be listed: $names", names.contains("Cover to links"))
        assertTrue("the topping check must be listed: $names", names.contains("Slab over ribs (topping)"))

        result.safetyChecks.forEach { check ->
            assertFalse("${check.name} must name a clause", check.reference.isNullOrBlank())
            assertFalse("${check.name} must carry a unit", check.unit.isBlank())
            assertTrue("${check.name} must carry a limit", check.limit > 0.0)
            assertTrue("${check.name} must carry a value", check.calculated > 0.0)
        }

        val flexure = result.safetyChecks.first { it.name.startsWith("Flexure (rib)") }
        assertEquals("the flexure row compares the demand with the capacity", 45.0, flexure.calculated, 1e-9)
        assertTrue(flexure.reference!!.contains("21.2.2"))
    }

    @Test
    fun theAciJoistEngineReportsItsChecksWithNumbersAndClauses() {
        val result = design(ACIJoistSlab())

        val names = result.safetyChecks.map { it.name }
        assertTrue("the flexure check must be listed: $names", names.any { it.startsWith("Flexure (rib)") })
        assertTrue("the shear check must be listed: $names", names.any { it.startsWith("Shear (rib") })
        assertTrue("the steel-area check must be listed: $names", names.contains("Main steel area (rib)"))

        result.safetyChecks.forEach { check ->
            assertFalse("${check.name} must name a clause", check.reference.isNullOrBlank())
            assertTrue("${check.name} must carry a limit", check.limit > 0.0)
        }
        val shear = result.safetyChecks.first { it.name.startsWith("Shear (rib") }
        assertEquals("the shear row compares the demand with the capacity", 25.0, shear.calculated, 1e-9)
        assertTrue(shear.reference!!.contains("22.5.5.1"))
    }

    @Test
    fun theEcpRibbedEngineReportsTheChecksItCompares() {
        val result = design(ECPHordiSlabWrapper())

        val names = result.safetyChecks.map { it.name }
        assertTrue("the shear check must be listed: $names", names.any { it.startsWith("Shear (rib") })
        assertTrue("the steel-area check must be listed: $names", names.contains("Main steel area (rib)"))
        result.safetyChecks.forEach { check ->
            assertFalse("${check.name} must name a clause", check.reference.isNullOrBlank())
            assertTrue("${check.name} must carry a limit", check.limit > 0.0)
        }
        val shear = result.safetyChecks.first { it.name.startsWith("Shear (rib") }
        assertEquals("the shear row compares the demand with the capacity", 25.0, shear.calculated, 1e-9)
        assertTrue(shear.reference!!.contains("4-29"))
    }
}
