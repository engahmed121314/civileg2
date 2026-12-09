package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203-2025 6-4-6 for a column under moments about both axes, on the column engine.
 *
 * The page used to design about whichever component was larger and to size the steel from
 * Mu = sqrt(Mx^2 + My^2). Both are gone: an axis is dropped only by the 6-4-3 minimum eccentricity, and a section with
 * both moments above it is sized by the 6-4-6 item 5 load contour (Eq 6-47). These cases pin that, not a number that
 * came back from the engine.
 */
class ECPColumnBiaxialContourTest {

    private val column = ECPColumn()

    private fun run(b: Double, d: Double, pu: Double, mx: Double, my: Double) =
        column.calculateReinforcement(30.0, 420.0, b, d, pu, mx, my, LoadCombination.DEAD_LIVE, false)

    @Test
    fun `steel never falls as a moment rises, across the point where the two components were once compared`() {
        // The defect this closes: the engine designed about whichever component was larger, so a moment pair either
        // side of mx = my got two different sections and the demand that fell got the larger one. Both axes are now
        // held by the 6-4-3 test and the pair is sized by one contour, so the steel can only grow with the demand.
        val sweep = listOf(0.0, 20.0, 40.0, 60.0, 80.0, 90.0, 95.0, 110.0)
            .map { mx -> mx to run(400.0, 400.0, 1200.0, mx, 90.0).astRequired }
        sweep.zipWithNext { a, b ->
            assertTrue(
                "steel fell from ${a.second} mm2 at mx=${a.first} to ${b.second} mm2 at mx=${b.first}",
                b.second >= a.second - 1e-9
            )
        }
        // and the crossover itself is no step: mx 90 and mx 95 are one demand apart and one sizing step (0.05 % Ag).
        val at90 = run(400.0, 400.0, 1200.0, 90.0, 90.0).astRequired
        val at95 = run(400.0, 400.0, 1200.0, 95.0, 90.0).astRequired
        assertTrue("one step across the crossover: $at90 then $at95", at95 - at90 <= 80.0 + 1e-6)
    }

    @Test
    fun `the second axis is dropped only by the 6-4-3 minimum eccentricity`() {
        // Pu 1000 kN, Mx 60 kN.m: e_x = 60 mm. My 5 kN.m gives e_y = 5 mm, below max(0.05 x 400, 20) = 20 mm, so
        // 6-4-6-1 item 2 allows that moment to be neglected and the section is the uniaxial one for Mx alone.
        val uniaxial = run(400.0, 400.0, 1000.0, 60.0, 0.0)
        val negligible = run(400.0, 400.0, 1000.0, 60.0, 5.0)
        assertEquals(uniaxial.astRequired, negligible.astRequired, 1e-9)
        assertTrue(
            "the note says which clause dropped the axis: ${negligible.codeNotes}",
            negligible.codeNotes.any { it.contains("6-4-6-1 item 2") && it.contains("My is neglected") }
        )
    }

    @Test
    fun `a moment above the minimum on each axis is not dropped by comparing the components`() {
        // My is the smaller component but e_y = 25 mm is above its own 20 mm minimum, so it stays in the design and the
        // section is the biaxial one: more steel than Mx alone at the same Pu.
        val uniaxial = run(400.0, 400.0, 1000.0, 60.0, 0.0)
        val biaxial = run(400.0, 400.0, 1000.0, 60.0, 25.0)
        assertTrue(biaxial.astRequired >= uniaxial.astRequired - 1e-9)
        assertTrue(
            "no axis was dropped: ${biaxial.codeNotes}",
            biaxial.codeNotes.none { it.contains("6-4-6-1 item 2") }
        )
    }

    @Test
    fun `both moments below their minimum design for Pu x e_min about the deeper side`() {
        // Pu 1000 kN with Mx 5 and My 5 kN.m: e = 5 mm each, below both minimums, so the section is designed for
        // Pu x e_min = 1000 x max(0.05 x 400, 20) = 20 kN.m about the depth (4-2-1-3 item ج), which is the same
        // section as a 20 kN.m moment about x.
        val both = run(400.0, 400.0, 1000.0, 5.0, 5.0)
        val same = run(400.0, 400.0, 1000.0, 20.0, 0.0)
        assertEquals(same.astRequired, both.astRequired, 1e-9)
        assertTrue(both.codeNotes.any { it.contains("both moments are below the minimum eccentricity") })
    }

    @Test
    fun `a biaxial pair the section cannot carry fails instead of defaulting`() {
        // 250 x 250 at Pu 1500 kN with 90 kN.m on each axis: the contour cannot be formed inside the 4 % steel limit, so
        // the result is unsafe and says so; nothing is clamped to a passing value.
        val r = run(250.0, 250.0, 1500.0, 90.0, 90.0)
        assertFalse(r.isSafe)
        assertTrue(
            "the failure names the contour: ${r.warnings}",
            r.warnings.any { it.contains("6-4-6") || it.contains("Eq 6-47") }
        )
    }

    @Test
    fun `a circular section refuses the biaxial check instead of checking an equivalent square`() {
        // The print offers the 6-4-6 method for a rectangular section only; for any other shape its route is strain
        // compatibility, which this app does not implement with the neutral axis at an angle. So a circular section
        // under a biaxial pair is not assessed, and the steel shown is the 6-4-7 minimum rather than a contour number.
        val r = column.calculateReinforcement(30.0, 420.0, 400.0, 400.0, 1200.0, 90.0, 90.0, LoadCombination.DEAD_LIVE, true)
        assertFalse("a circular section must not report a biaxial pass", r.isSafe)
        assertTrue(
            "the refusal says the section is not rectangular: ${r.codeNotes}",
            r.codeNotes.any { it.contains("this section is not rectangular") }
        )
        assertTrue(
            "nothing claims the contour sized the steel: ${r.codeNotes}",
            r.codeNotes.none { it.contains("steel from the 6-4-6 load contour") }
        )
        assertTrue(
            "the refusal says the interaction capacity is not computed: ${r.codeNotes}",
            r.codeNotes.any { it.contains("interaction capacity of a circular section is not computed") }
        )
    }

    @Test
    fun `a circular section refuses the uniaxial moment row too, not only a biaxial pair`() {
        // The page does not compute a circular section's interaction capacity at all: the diagram behind it is built over
        // a rectangle of side D, which overestimates the concrete by about 27 per cent. So a single moment above the
        // 6-4-3 minimum is refused as well, and the steel shown is the 6-4-7 minimum.
        val r = column.calculateReinforcement(30.0, 420.0, 400.0, 400.0, 1200.0, 90.0, 0.0, LoadCombination.DEAD_LIVE, true)
        assertFalse("a circular section must not report a moment pass", r.isSafe)
        assertTrue(
            "the refusal names the missing integration: ${r.codeNotes}",
            r.codeNotes.any { it.contains("interaction capacity of a circular section is not computed") }
        )
        assertTrue(
            "the steel shown is the 6-4-7 minimum: ${r.codeNotes}",
            r.codeNotes.any { it.contains("6-4-7 minimum") }
        )
    }

    @Test
    fun `the same section checked as rectangular still gets a contour verdict`() {
        // The refusal is the shape's, not the demand's: the identical dimensions and demand as a rectangular section
        // are sized and checked by the contour.
        val rect = run(400.0, 400.0, 1200.0, 90.0, 90.0)
        assertTrue("the rectangular case must still be assessed: ${rect.codeNotes}", rect.isSafe)
        assertTrue(rect.codeNotes.any { it.contains("steel from the 6-4-6 load contour") })
    }
}
