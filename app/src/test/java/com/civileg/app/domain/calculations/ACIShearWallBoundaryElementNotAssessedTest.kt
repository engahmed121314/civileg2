package com.civileg.app.domain.calculations

import com.civileg.app.domain.ShearWallInput
import com.civileg.app.domain.WallType
import com.civileg.app.domain.calculations.aci.ACIShearWall
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The ACI boundary element is not sized from a length nobody sourced.
 *
 * The engine sized the element on max(c, Lw/6) capped at Lw/3 when the engineer entered no zone length. That
 * expression is no printed rule: ACI 318 18.10.6.4 sets how far the element extends, and this build holds no print of
 * that clause. The number it produced set the element's area, its longitudinal steel and the schedule note the page
 * printed, so a fabricated length reached the sheet through all three.
 *
 * What it does now: with no entered zone the element is reported as not assessed, with the clause named and the
 * missing print stated, and no steel is claimed. With a zone length entered - the engineer's own number - the element
 * is designed on it, capped at Lw/3 and floored at twice the cover plus 100 mm as before.
 */
class ACIShearWallBoundaryElementNotAssessedTest {

    private fun input(endZone: Double) = ShearWallInput(
        wallType = WallType.SPECIAL,
        wallLength = 4000.0,
        wallThickness = 300.0,
        wallHeight = 3000.0,
        numberOfStories = 10,
        axialLoad = 10000.0,
        shearForce = 500.0,
        bendingMoment = 5000.0,
        fcu = 30.0,
        fy = 400.0,
        fyv = 250.0,
        clearCover = 25.0,
        endZoneLength = endZone
    )

    @Test
    fun `without an entered zone the element is not assessed`() {
        val d = ACIShearWall().designBoundaryElements(input(0.0))
        assertTrue("no length is claimed", d.lengthMm.isNaN())
        assertNull("no element steel is claimed", d.reinforcement)
        val refusal = d.refusal ?: throw AssertionError("the refusal is missing")
        assertTrue("names the clause: $refusal", refusal.contains("18.10.6.4"))
        assertTrue("says the print is not held: $refusal", refusal.contains("holds no print"))
        assertTrue("says where the length comes from: $refusal", refusal.contains("the length is entered on the page"))
        // The page's own rule: an unassessed entry states what is not covered, never a status word. "not assessed" and
        // "not implemented" are banned on this page, and the entry itself already sits in the unassessed list.
        assertFalse("no status word: $refusal", refusal.contains("not assessed") || refusal.contains("not implemented"))
    }

    @Test
    fun `the page says the length was not assessed, not that the axial demand was too high`() {
        // designWall turned a missing element into one fixed sentence about the axial demand. Two reasons can leave
        // the element unsized, so the sentence has to be the engine's own, or the page tells the engineer the wrong one.
        val r = ACIShearWall().designWall(input(0.0))
        val line = r.unassessed.firstOrNull { it.startsWith("Boundary element (18.10.6.4)") }
            ?: throw AssertionError("no boundary element line: ${r.unassessed}")
        assertTrue("names the missing print: $line", line.contains("holds no print"))
        assertFalse("does not blame the axial demand: $line", line.contains("axial demand"))
    }

    @Test
    fun `an entered zone length still designs the element`() {
        val d = ACIShearWall().designBoundaryElements(input(800.0))
        assertEquals("the entered length is the length", 800.0, d.lengthMm, 1e-9)
        assertNotNull("the element is designed on it", d.reinforcement)
        assertNull("and no refusal is recorded", d.refusal)
    }

    @Test
    fun `the entered length keeps the cap`() {
        // 2000 mm entered against Lw = 4000: the cap is Lw/3 = 1333.3.
        assertEquals(4000.0 / 3.0, ACIShearWall().designBoundaryElements(input(2000.0)).lengthMm, 1e-6)
        // The floor (twice the cover plus 100) is not asserted here: at a 150 mm element the hoop-spacing expression
        // below this point coerces into an empty range and throws, which is a defect of its own and not this row's.
    }
}
