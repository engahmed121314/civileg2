package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The Strap Footing page calls CalculatorEngine.calculateStrapFooting and nothing else.
 * The three hand-check files construct ECPStrapFooting, ACIStrapFooting and SBCStrapFooting directly,
 * so the page's own entry point - the code dispatch, the input guards and the mapping from screen
 * arguments onto StrapFootingDesignEngine.Inputs - had no test. This file tests that entry point and
 * does not restate the per-code hand checks.
 */
class CalculatorEngineStrapFootingDispatchTest {

    private val engine = CalculatorEngine(mockk(relaxed = true))

    private fun design(
        code: DesignCode = DesignCode.ECP,
        col1Load: Double = 800.0,
        col2Load: Double = 1200.0,
        distance: Double = 3000.0,
        col1W: Double = 300.0,
        col1D: Double = 400.0,
        col2W: Double = 500.0,
        col2D: Double = 600.0,
        soil: Double = 200.0,
        fcu: Double = 25.0,
        fy: Double = 360.0,
        strapWidth: Double = 400.0
    ) = engine.calculateStrapFooting(
        col1Load, col2Load, distance, col1W, col1D, col2W, col2D,
        soil, fcu, fy, code, 16, strapWidth
    )

    @Test
    fun everyCodeIsDispatchedAndAssembled() {
        DesignCode.entries.forEach { code ->
            val r = design(code = code)
            assertTrue("$code: footing 1 has no plan size", r.footing1.width > 0.0 && r.footing1.length > 0.0)
            assertTrue("$code: footing 2 has no plan size", r.footing2.width > 0.0 && r.footing2.length > 0.0)
            assertTrue("$code: strap beam has no section", r.strapBeamWidth > 0.0 && r.strapBeamDepth > 0.0)
            assertTrue("$code: no concrete volume", r.concreteVolume > 0.0)
            assertTrue("$code: no steel weight", r.steelWeight > 0.0)
            assertTrue("$code: utilization not finite", r.utilizationRatio.isFinite())
            // The eight rows the page prints: two bearing, two punching, strap flexure, strap shear, two footing flexure.
            assertEquals("$code: the safety list the page renders changed shape", 8, r.safetyChecks.size)
            assertEquals(
                "$code: the safety row labels the page renders changed",
                listOf(
                    "Soil Bearing - Footing 1", "Soil Bearing - Footing 2",
                    "Punching Shear - Footing 1", "Punching Shear - Footing 2",
                    "Strap Beam Flexure (As)", "Strap Beam Shear",
                    "Flexure Steel - Footing 1", "Flexure Steel - Footing 2"
                ),
                r.safetyChecks.map { it.name }
            )
        }
    }

    @Test
    fun screenArgumentsLandInTheRightSlots() {
        val r = design(col1W = 300.0, col1D = 400.0, col2W = 500.0, col2D = 600.0, distance = 3000.0)
        // The result echoes what the engine was given. A swap between column 1 and column 2, or a
        // distance taken in metres where the engine wants millimetres, shows up here and nowhere else
        // in the suite, because the hand checks never go through this call.
        assertEquals(300.0, r.col1WidthMm, 1e-9)
        assertEquals(500.0, r.col2WidthMm, 1e-9)
        assertEquals(3000.0, r.distanceMm, 1e-9)
    }

    @Test
    fun everyGuardedInputIsRefusedRatherThanDefaulted() {
        val guarded: List<Pair<String, () -> Any>> = listOf(
            "col1Load" to { design(col1Load = 0.0) },
            "col2Load" to { design(col2Load = -1.0) },
            "distance" to { design(distance = 0.0) },
            "col1W" to { design(col1W = 0.0) },
            "col1D" to { design(col1D = 0.0) },
            "col2W" to { design(col2W = 0.0) },
            "col2D" to { design(col2D = 0.0) },
            "soil" to { design(soil = 0.0) },
            "fcu" to { design(fcu = 0.0) },
            "fy" to { design(fy = 0.0) },
            "strapWidth" to { design(strapWidth = 0.0) }
        )
        guarded.forEach { (name, call) ->
            assertThrows("$name is not guarded: a zero reaches the engine", IllegalArgumentException::class.java) { call() }
        }
    }

    @Test
    fun strapSpansTheDistanceItWasGiven() {
        val near = design(distance = 3000.0)
        val far = design(distance = 4000.0)
        assertTrue(
            "concrete volume does not grow when the columns move a metre apart: the strap length is not taken from distance",
            far.concreteVolume > near.concreteVolume
        )
    }
}
