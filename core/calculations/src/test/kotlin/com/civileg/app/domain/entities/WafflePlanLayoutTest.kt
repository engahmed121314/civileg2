package com.civileg.app.domain.entities

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The plan's pan pitch is the spacing the page collected, and the leftover at the far edge is topping.
 *
 * The drawing used to divide its drawn panel by the pan count, which made the pitch `span / pans`: 5000 at 600 gave
 * eight pans of 625 and no leftover, while the take-off poured eight pans over 4800 with 200 of plain topping and the
 * section beside the plan drew ribs at the true 600. These cases pin the layout the drawing now reads, and the
 * `closes` assertion is the property that makes a dimensioned plan checkable against its own numbers: the pans plus the
 * band are the span, exactly.
 *
 * Failing-first note for the record: before this object existed these cases had nowhere to run, so the red is a compile
 * failure rather than a watched assertion. What the object guarantees once it compiles is that the pitch cannot become
 * span/pans again without these three cases failing.
 */
class WafflePlanLayoutTest {

    @Test
    fun `a span that is not a whole number of spacings carries a topping band at the far edge`() {
        val a = WafflePlanLayout.axis(5000.0, 600.0)
        assertEquals("5000 at 600 is eight whole spacings, so eight pans", 8, a.panCount)
        assertEquals("and a rib on each edge, so nine ribs", 9, a.ribCount)
        assertEquals("the pitch is the entered spacing, not the span divided by the pans", 600.0, a.pitchMm, 0.0)
        assertEquals("8 x 600 = 4800, so 200 of topping is left at the far edge", 200.0, a.bandMm, 1e-9)
        assertTrue("the pans and the band are the span exactly, so the dimensions close", a.closes())
        assertEquals("and the drawn pitch is not 5000 / 8 = 625", 625.0, 5000.0 / 8, 1e-9)
    }

    @Test
    fun `a span that is a whole number of spacings carries no band`() {
        val a = WafflePlanLayout.axis(6000.0, 600.0)
        assertEquals("6000 at 600 is ten spacings, so ten pans", 10, a.panCount)
        assertEquals("and eleven ribs, one on each edge", 11, a.ribCount)
        assertEquals("nothing is left over", 0.0, a.bandMm, 1e-9)
        assertTrue(a.closes())
    }

    @Test
    fun `the five point three metre case the row was opened on`() {
        val a = WafflePlanLayout.axis(5300.0, 600.0)
        assertEquals("5300 at 600 is eight spacings", 8, a.panCount)
        assertEquals("nine ribs", 9, a.ribCount)
        assertEquals("4800 of pans leaves 500 of topping", 500.0, a.bandMm, 1e-9)
        assertTrue(a.closes())
        assertEquals("the rib centrelines run from the first edge at the entered pitch", listOf(0.0, 600.0, 1200.0, 1800.0, 2400.0, 3000.0, 3600.0, 4200.0, 4800.0), a.ribPositionsMm())
    }

    @Test
    fun `the drawing and the quantity count the same ribs`() {
        for (span in listOf(4000.0, 5000.0, 5300.0, 6000.0, 7350.0)) {
            val a = WafflePlanLayout.axis(span, 600.0)
            assertEquals("ribs at $span mm", SlabTakeOff.ribCount(span / 1000.0, 600.0), a.ribCount)
            assertEquals("pans at $span mm", SlabTakeOff.panCount(span / 1000.0, 600.0), a.panCount)
        }
    }
}
