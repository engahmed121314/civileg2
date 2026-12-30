package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.entities.EdgeCondition
import com.civileg.app.domain.entities.LoadCombination
import com.civileg.app.domain.entities.SlabSupportConditions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The ACI two-way slab's four moment coefficients are the app's own approximations, and the page now says so.
 *
 * The defect: the coefficients were attributed to ACI 318's direct-design applicability table. That table governs
 * when the direct design method may be used, not what a panel's coefficients are, and the method itself forms its
 * moments from the panel's total static moment and distributes them - neither of which this page does. The four
 * numbers are unchanged by this patch; what changed is that the page stops claiming a basis they do not have.
 *
 * The basis sentence and the four moments were also built into a list that was then dropped, so none of it reached
 * the page. They now go on the directions' own notes, which is the list the page prints.
 */
class AciSlabCoefficientBasisTest {

    private fun design() = ACISlab().designTwoWaySlab(
        fcu = 25.0,
        fy = 420.0,
        slabThickness = 200.0,
        shortSpan = 4000.0,
        longSpan = 6000.0,
        supportConditions = SlabSupportConditions(
            EdgeCondition.FIXED, EdgeCondition.FIXED,
            EdgeCondition.FIXED, EdgeCondition.FIXED
        ),
        totalLoad = 10.0,
        loadCombination = LoadCombination.DEAD_LIVE
    )

    @Test
    fun `the coefficients on the worked panel are the ladder the page uses`() {
        val r = design()
        // ly/lx = 6.0/4.0 = 1.5, so the ladder takes the second band; all four edges fixed, so cs and cm are the
        // fixed-edge values. longMomentCoeff = 0.070 x (1/1.5^2).
        assertEquals("short positive coefficient", 0.070, r.momentCoefficients.positiveShort, 1e-12)
        assertEquals("short negative coefficient", 0.033, r.momentCoefficients.negativeShort, 1e-12)
        assertEquals("long negative coefficient", 0.063, r.momentCoefficients.negativeLong, 1e-12)
        assertEquals("long positive coefficient", 0.070 / 2.25, r.momentCoefficients.positiveLong, 1e-12)
    }

    @Test
    fun `the four moments on the worked panel are the hand calculation`() {
        val r = design()
        // q = 10 kN/m2, lx = 4.0 m: q x lx^2 = 160 kN.m/m before the coefficient.
        // Short: 160 x 0.070 = 11.2 positive, 160 x 0.033 = 5.28 negative.
        // Long:  160 x (0.070/2.25) = 4.978 positive, 160 x 0.063 = 10.08 negative.
        val shortNotes = r.shortDirection.codeNotes
        val longNotes = r.longDirection.codeNotes
        assertTrue("short moments on the page: $shortNotes", shortNotes.contains("Short: M+=11.2, M-=5.3 kN.m/m"))
        assertTrue("long moments on the page: $longNotes", longNotes.contains("Long: M+=5.0, M-=10.1 kN.m/m"))
    }

    @Test
    fun `the page says the coefficients are the app's and names no table for them`() {
        val r = design()
        val notes = r.shortDirection.codeNotes
        assertTrue(
            "the basis sentence does not reach the page: $notes",
            notes.any { it.contains("app's approximate coefficients") && it.contains("No printed coefficient table") }
        )
        assertTrue(
            "the page still names the direct-design applicability table as the coefficients' source: $notes",
            notes.none { it.contains("Table 8.10.2.2") }
        )
        assertTrue(
            "the page still calls itself the direct design method: $notes",
            notes.none { it.contains("Two-Way Slab (Direct Design Method)") }
        )
        assertTrue(
            "the long direction does not carry the same basis sentence",
            r.longDirection.codeNotes.containsAll(notes.filter { it.contains("approximate coefficients") })
        )
    }
}
