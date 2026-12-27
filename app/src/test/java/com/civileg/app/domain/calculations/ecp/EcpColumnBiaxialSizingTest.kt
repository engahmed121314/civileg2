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
 * The pair below is the assertion that engine could not pass. It says nothing about whether the section is big
 * enough - a section can genuinely fail on both axes - only that swapping the two moments between the axes
 * changes neither the steel nor the verdict.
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
    fun `swapping the two moments between the axes changes neither the steel nor the verdict`() {
        val a = design(92.0, 88.0)
        val b = design(88.0, 92.0)
        val c = design(90.0, 90.0)   // the crossover itself
        assertEquals(a.astRequired, b.astRequired, 0.0)
        assertEquals(a.astRequired, c.astRequired, 0.0)
        assertEquals(a.astProvided, b.astProvided, 0.0)
        assertEquals(a.astProvided, c.astProvided, 0.0)
        assertEquals(a.numberOfBars, b.numberOfBars)
        assertEquals(a.barDiameter, b.barDiameter, 0.0)
        assertEquals(a.isSafe, b.isSafe)
        assertEquals(a.isSafe, c.isSafe)
        // Not a claim that this section passes: a 300 x 500 column at 1000 kN with these moments may well fail.
        assertFalse("this pair is expected to fail on both axes; if it now passes, say so in the row", a.isSafe)
    }

    @Test
    fun `a moment that survives item 2 is designed, and the note says both are`() {
        val notes = design(92.0, 88.0).codeNotes
        assertTrue(notes.toString(), notes.any { it.contains("both moments survive the neglect test") })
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
}
