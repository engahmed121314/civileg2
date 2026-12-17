package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI

/**
 * The minimum longitudinal steel of an ECP column is not one number. Within Table 6-7 it is 0.80 per cent of the
 * required area, with a 0.60 per cent floor on the actual area. Above Table 6-7 a slender rectangular member takes
 * (0.25 + 0.052 lambda_b) per cent (Eq 6-49), which at lambda_b 40 is 2.33 per cent.
 *
 * The engine took a flat 0.008 for every column, so a slender column was sized against a floor less than a third of the
 * one the print gives it. The rule already existed in EcpColumnRules with its own test; this file pins that the engine
 * now calls it, and pins the one case it deliberately does not apply.
 */
class EcpColumnMinimumSteelTest {

    private val engine = ECPColumn()

    private fun design(slender: Boolean, lambdaB: Double = 0.0, circular: Boolean = false) =
        engine.calculateReinforcement(
            fcu = 25.0, fy = 420.0, width = 300.0, depth = 300.0,
            axialLoad = 1009.45, momentX = 0.0, momentY = 0.0,
            loadCombination = LoadCombination.DEAD_LIVE,
            circular = circular, slender = slender, lambdaB = lambdaB
        )

    @Test
    fun `a slender column is sized against the print's minimum, not 0_8 per cent`() {
        val short = design(slender = false)
        val slender = design(slender = true, lambdaB = 40.0)
        assertEquals("the short column keeps the diagram's need at fy 420", 990.0, short.astRequired, 1.0)
        assertEquals(
            "at lambda_b 40 the print gives (0.25 + 0.052 x 40) = 2.33 per cent of 90000",
            0.0233 * 90000.0, slender.astRequired, 1.0
        )
        assertTrue("the slender column needs more steel than the short one", slender.astRequired > short.astRequired)
    }

    @Test
    fun `a slender circular column keeps the within-table figure and says so`() {
        // No print has been read for the above-Table-6-7 minimum of a circular section, so the app does not invent one:
        // it keeps 0.80 per cent of the concrete area and prints a note instead.
        val r = engine.calculateReinforcement(
            fcu = 25.0, fy = 420.0, width = 400.0, depth = 400.0,
            axialLoad = 800.0, momentX = 0.0, momentY = 0.0,
            loadCombination = LoadCombination.DEAD_LIVE,
            circular = true, slender = true, lambdaB = 40.0
        )
        assertEquals("0.80 per cent of pi D squared over four", 0.008 * PI * 400.0 * 400.0 / 4.0, r.astRequired, 1.0)
        assertTrue(
            "and the page says which figure it used and why: ${r.codeNotes}",
            r.codeNotes.any { it.contains("Slender circular column") }
        )
    }
}
