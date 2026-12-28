package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203-2025 4-2-1-5 item 2: a moment may be neglected only when its own eccentricity is below the minimum
 * 4-2-1-3 sets for the plane it bends in. The engine used to drop the smaller component because it was the
 * smaller one, so the design jumped when |Mx| crossed |My|: on a 300 x 500 column at Pu = 1000 kN, Mx 92 / My 88
 * required 1200 mm2 while the mirror pair required 2100, on the same section and the same axial force.
 *
 * The steel is now sized on the 6-4-6 Load Contour, Eq 6-47 - the same interaction the verdict reads at the steel
 * provided - so the sizing and the verdict are one measure. What the pair below pins is that the design is
 * continuous across the crossover and ordered by physics: a 300 x 500 resists less about its width, so the pair
 * whose larger moment acts about the width needs at least as much steel, and a 4.5 per cent swap must not move the
 * design by a jump.
 *
 * The 6-47 biaxial check at the steel provided is not touched by this row and still decides the verdict; the
 * pair's verdict is read from it.
 */
class EcpColumnBiaxialSizingTest {
    private val engine = ECPColumn(coverMm = 40.0)

    private fun design(mx: Double, my: Double) = engine.calculateReinforcement(
        fcu = 30.0, fy = 420.0, width = 300.0, depth = 500.0,
        axialLoad = 1000.0, momentX = mx, momentY = my,
        loadCombination = LoadCombination.DEAD_LIVE, circular = false,
        position = EcpColumnRules.Position.MIDDLE
    )

    @Test
    fun `swapping the two moments between the axes moves the steel a little and in the right direction`() {
        val strongFirst = design(92.0, 88.0)   // the larger moment about the depth
        val equal = design(90.0, 90.0)         // the crossover itself
        val weakFirst = design(88.0, 92.0)     // the larger moment about the width
        // A 300 x 500 resists less about its width, so the same pair swapped needs at least as much steel, and the
        // change is small: a 4.5 per cent swap must not move the design by a jump. The sizing step is 75 mm2.
        assertTrue(
            "weak-axis-dominant ${weakFirst.astRequired} < strong-axis-dominant ${strongFirst.astRequired}",
            weakFirst.astRequired >= strongFirst.astRequired - 1e-9
        )
        assertTrue(
            "the swap moved the steel from ${strongFirst.astRequired} to ${weakFirst.astRequired}, more than one sizing step",
            weakFirst.astRequired - strongFirst.astRequired <= 75.0 + 1e-9
        )
        assertTrue(
            "the crossover sits outside the pair: ${strongFirst.astRequired} / ${equal.astRequired} / ${weakFirst.astRequired}",
            equal.astRequired >= strongFirst.astRequired - 1e-9 && equal.astRequired <= weakFirst.astRequired + 1e-9
        )
        // The steel is sized on the same Eq 6-47 interaction that decides the verdict, so a section the sizing reached
        // passes it. A failure here would mean the two measures have come apart again.
        assertTrue(strongFirst.isSafe)
        assertTrue(weakFirst.isSafe)
        assertEquals(strongFirst.isSafe, weakFirst.isSafe)
    }

    @Test
    fun `a moment that survives item 2 is designed, and the note says both are`() {
        val notes = design(92.0, 88.0).codeNotes
        assertTrue(notes.toString(), notes.any { it.contains("both moments survive the neglect test") && it.contains("Load Contour") })
        // The Eq 6-47 check at the steel provided still runs and still reports its formula.
        assertTrue(notes.toString(), notes.any { it.contains("6-47") })
    }

    @Test
    fun `a moment below its own e_min drops, and the note names it with the eccentricity`() {
        // My = 19.9 kN.m at Pu = 1000 kN is e = 19.9 mm, below the 20 mm minimum of the 300 mm plane.
        val notes = design(80.0, 19.9).codeNotes
        assertTrue(notes.toString(), notes.any { it.contains("My = 19.9 kN.m is neglected") && it.contains("19.9 mm") })
    }

    @Test
    fun `the item 2 boundary holds from both sides`() {
        val below = design(80.0, 19.9).codeNotes.toString()
        val above = design(80.0, 20.1).codeNotes.toString()
        assertTrue(below, below.contains("My = 20.1") == false && below.contains("is neglected"))
        assertTrue(above, above.contains("My = 20.1") == false && above.contains("both moments survive"))
    }

    @Test
    fun `both moments below their minima design for Pu x e_min and say so`() {
        val r = design(5.0, 5.0)
        assertTrue(r.codeNotes.toString(), r.codeNotes.any { it.contains("both moments are below the minimum eccentricity") })
        // Eq 4-12-a is the design route at that point, and the note for it is the axial one.
        assertTrue(r.codeNotes.toString(), r.codeNotes.any { it.contains("4-12-a") || it.contains("Pu x e_min") })
    }

    @Test
    fun `a circular section with both moments surviving item 2 is refused, with the four facts and no number`() {
        val r = engine.calculateReinforcement(
            fcu = 30.0, fy = 420.0, width = 500.0, depth = 500.0,
            axialLoad = 1000.0, momentX = 90.0, momentY = 85.0,
            loadCombination = LoadCombination.DEAD_LIVE, circular = true,
            position = EcpColumnRules.Position.MIDDLE
        )
        assertFalse("a circular biaxial section is not designed by this engine", r.placeable)
        assertEquals(0.0, r.astRequired, 0.0)
        assertEquals(0, r.numberOfBars)
        assertTrue("no ratio was measured, so the row must not print one", r.utilizationIsFailureMarker)
        val reason = r.placementProblem.orEmpty()
        // The four facts, each with its source.
        assertTrue(reason, reason.contains("6-4-6") && reason.contains("Table 6-12-c"))
        assertTrue(reason, reason.contains("circular") && reason.contains("D = 500"))
        assertTrue(reason, reason.contains("4-2-1-5 item 2") && reason.contains("Eq 4-11"))
        assertTrue(reason, reason.contains("no steel, capacity or utilization"))
        // No verdict word and no figure: the bar row prints the reason instead of a count.
        assertTrue(r.barString, r.barString.contains("Not designed"))
        assertTrue(r.utilizationMarkerCheck.orEmpty(), r.utilizationMarkerCheck.orEmpty().contains("6-4-6"))
    }

    @Test
    fun `a circular section with one moment surviving item 2 is still designed`() {
        val r = engine.calculateReinforcement(
            fcu = 30.0, fy = 420.0, width = 500.0, depth = 500.0,
            axialLoad = 1000.0, momentX = 90.0, momentY = 5.0,
            loadCombination = LoadCombination.DEAD_LIVE, circular = true,
            position = EcpColumnRules.Position.MIDDLE
        )
        assertTrue("one axis has no sum to form, so the section is designed", r.placeable)
        assertTrue(r.numberOfBars > 0)
    }

    @Test
    fun `a rectangular section with both moments surviving item 2 is designed, not refused`() {
        val r = design(90.0, 85.0)
        assertTrue(r.placeable)
        assertTrue(r.numberOfBars > 0)
    }
}
