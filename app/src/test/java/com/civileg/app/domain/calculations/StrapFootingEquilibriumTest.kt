package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import com.civileg.core.engineering.StrapFootingDesignEngine
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A strap footing whose reactions cannot be solved from equilibrium gets no design at all.
 *
 * The engine used to substitute R1 and R2 when x2 - c1 fell at or below 0.10 m, warn, and then size both pads,
 * check soil pressure, punching, flexure and shear, and set isSafe, all on the substituted forces. Every one of
 * those checks passed because each was computed from the same invented pressure, so a footing far too small for
 * the real reaction read as safe. A warning beside a full set of numbers is what let it survive; the state is the
 * fix, so these tests assert that no numbers come back.
 */
class StrapFootingEquilibriumTest {

    /** The worked case: 500 mm spacing, 200x200 and 400x400 columns, 500 and 800 kN, 150 kPa. */
    private fun unsolvable() = StrapFootingDesignEngine.design(
        StrapFootingDesignEngine.Inputs(
            column1Load = 500.0, column2Load = 800.0,
            distanceBetweenColumns = 500.0,
            column1Width = 200.0, column1Depth = 200.0,
            column2Width = 400.0, column2Depth = 400.0,
            soilBearingCapacity = 150.0, fcu = 25.0, fy = 420.0
        )
    )

    @Test
    fun `a spacing that cannot be solved produces no design`() {
        val r = unsolvable()
        assertTrue("the equilibrium state must be reported, not a design", r.equilibriumNotSolved)
        assertEquals(0.0, r.footing1.width, 1e-9)
        assertEquals(0.0, r.footing1.length, 1e-9)
        assertEquals(0.0, r.footing1.thickness, 1e-9)
        assertEquals(0.0, r.footing2.width, 1e-9)
        assertEquals(0.0, r.footing2.thickness, 1e-9)
        assertEquals(0.0, r.strapBeam.depth, 1e-9)
        assertEquals(0, r.footing1.reinforcement.numberOfBars)
        assertEquals(0.0, r.soilPressure1, 1e-9)
        assertEquals(0.0, r.punchingCapacity1, 1e-9)
        assertEquals(0.0, r.strapMoment, 1e-9)
    }

    @Test
    fun `nothing was checked, so nothing failed`() {
        val r = unsolvable()
        assertTrue("an unsolved equilibrium is not a strength failure", r.isSafe)
        assertEquals("no warning stands beside numbers that do not exist", emptyList<String>(), r.warnings)
        assertEquals("one reason, not three warnings", 1, r.assessmentIncomplete.size)
        assertTrue(r.assessmentIncomplete.single().startsWith("Equilibrium not solved"))
    }

    @Test
    fun `the reason does not carry a substituted reaction`() {
        val reason = unsolvable().assessmentIncomplete.single()
        // The old path forced R1 = P1*3 = 1500 kN and sized on it; the reason must not present that as a result.
        assertFalse("the fabricated reaction must not appear: $reason", reason.contains("1500"))
        assertTrue("the reason states no design was produced: $reason", reason.contains("No size, no steel and no check"))
    }

    @Test
    fun `a solvable spacing still designs on the equilibrium reactions`() {
        val r = StrapFootingDesignEngine.design(
            StrapFootingDesignEngine.Inputs(
                800.0, 1200.0, 5000.0, 400.0, 400.0, 400.0, 400.0, 200.0, 30.0, 400.0
            )
        )
        assertFalse(r.equilibriumNotSolved)
        assertEquals(emptyList<String>(), r.assessmentIncomplete)
        assertEquals(898.876, r.reactions.first, 0.01)
        assertEquals(1101.124, r.reactions.second, 0.01)
        assertTrue(r.footing1.width > 0.0)
        assertTrue(r.footing1.thickness > 0.0)
        assertTrue(r.strapBeam.depth > 0.0)
    }

    @Test
    fun `the engine result carries the state to the result the screens read`() {
        val engine = CalculatorEngine(mockk(relaxed = true))
        val r = engine.calculateStrapFooting(
            col1Load = 500.0, col2Load = 800.0, distance = 500.0,
            col1W = 200.0, col1D = 200.0, col2W = 400.0, col2D = 400.0,
            soil = 150.0, fcu = 25.0, fy = 420.0,
            code = DesignCode.ECP, preferredDiameter = 16
        )
        // The dispatch result is the object the screen and the report read, so every claim is asserted on it,
        // not on the engine result that fed it.
        assertTrue("the dispatch must carry the state, not just the engine", r.equilibriumNotSolved)
        assertEquals("no check ran, so no check row exists", 0, r.safetyChecks.size)
        assertTrue("neither pad carries a check row either", r.footing1.safetyChecks.isEmpty() && r.footing2.safetyChecks.isEmpty())
        assertEquals("one reason, not three warnings", 1, r.assessmentIncomplete.size)
        assertTrue(r.assessmentIncomplete.single().startsWith("Equilibrium not solved"))
        assertEquals("both pads carry the reason too", r.assessmentIncomplete, r.footing1.assessmentIncomplete)
        assertEquals(r.assessmentIncomplete, r.footing2.assessmentIncomplete)
        // No invented reaction survives the dispatch, and no pad was sized on one.
        assertEquals(0.0 to 0.0, r.reactions)
        assertEquals(0.0, r.footing1.width, 1e-9)
        assertEquals(0.0, r.footing1.length, 1e-9)
        assertEquals(0.0, r.footing1.thickness, 1e-9)
        assertEquals(0.0, r.footing2.width, 1e-9)
        assertEquals(0.0, r.footing2.thickness, 1e-9)
        assertEquals(0.0, r.strapBeamDepth, 1e-9)
        assertEquals(0, r.footing1.barsX)
        assertEquals(0, r.footing1.barDiameter)
        assertEquals(0.0, r.concreteVolume, 1e-9)
        assertEquals(0.0, r.steelWeight, 1e-9)
        assertEquals(0.0, r.utilizationRatio, 1e-9)
        assertTrue("the verdict stays pending, not unsafe", r.isSafe)
    }
}
