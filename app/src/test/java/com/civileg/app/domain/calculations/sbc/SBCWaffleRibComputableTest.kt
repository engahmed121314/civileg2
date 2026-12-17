package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.base.WaffleSlabDesign
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.PI

/**
 * The SBC waffle page computes a rib from an ENTERED demand: the moment, d, As and shear are the engineer's, the page
 * does not derive a moment from the area load and never fills a blank with a default. These tests are the pin the row
 * asks for - change the moment and the steel and the verdict move; empty the group and the page says what it needs.
 */
class SBCWaffleRibComputableTest {
    private val engine = SBCWaffleSlabDesign()

    private fun input(
        mu: Double? = 70.0,
        d: Double? = 316.0,
        asPerRib: Double? = 2 * PI * 16 * 16 / 4,
        vu: Double? = 50.0
    ) = WaffleSlabDesign.WaffleSlabInput(
        lx = 6000.0, ly = 7500.0, ribSpacing = 600.0, ribWidth = 150.0, ribHeight = 300.0,
        toppingThickness = 50.0, solidHeadSize = 1000.0, columnWidth = 400.0,
        fcu = 30.0, fy = 400.0, liveLoad = 3.0, deadLoad = 3.0, clearCover = 25.0,
        supportWidthMm = 300.0, designCode = com.civileg.app.domain.entities.DesignCode.SBC,
        analysisMomentKnMPerM = mu, adoptedEffectiveDepthMm = d, adoptedSteelAreaMm2PerRib = asPerRib,
        analysisShearKnPerM = vu
    )

    @Test
    fun `an entered demand produces a rib design and a verdict from the checks that ran`() {
        val r = engine.design(input())
        assertTrue("the page must assess once the demand is entered: ${r.ribDesignNotComputedReason}", r.assessed)
        assertNotNull("a rib design has to be produced", r.ribDesign)
        assertTrue("the rib checks have to appear as rows: ${r.safetyChecks.map { it.name }}",
            r.safetyChecks.any { it.name.startsWith("Rib flexure") } &&
                r.safetyChecks.any { it.name.startsWith("Rib shear") })
        assertTrue("the page has to say the demand was entered, not derived: ${r.codeNotes}",
            r.codeNotes.any { it.contains("entered, not derived") })
    }

    @Test
    fun `a larger moment needs more steel`() {
        val light = engine.design(input(mu = 40.0))
        val heavy = engine.design(input(mu = 90.0))
        assertNotNull(light.ribDesign)
        assertNotNull(heavy.ribDesign)
        val lightSteel = light.ribDesign!!.flexureReinforcement.requiredArea
        val heavySteel = heavy.ribDesign!!.flexureReinforcement.requiredArea
        assertTrue("more moment must need more steel: $lightSteel then $heavySteel", heavySteel > lightSteel)
    }

    @Test
    fun `a shear demand over the capacity turns the verdict`() {
        val ok = engine.design(input(vu = 40.0))
        val over = engine.design(input(vu = 300.0))
        assertTrue("40 kN/m is inside the capacity on this rib: ${ok.warnings}", ok.isSafe)
        assertFalse("300 kN/m is past it", over.isSafe)
        val row = over.safetyChecks.first { it.name.startsWith("Rib shear") }
        assertFalse("the shear row must carry the failure", row.passed)
    }

    @Test
    fun `a blank group leaves the page unassessed and names what is missing`() {
        val r = engine.design(input(mu = null, d = null, asPerRib = null, vu = null))
        assertFalse("no entered demand means no assessment", r.assessed)
        assertNull("and no rib design may be invented", r.ribDesign)
        val reason = r.ribDesignNotComputedReason.orEmpty()
        assertTrue("the reason has to name the moment: $reason", reason.contains("moment"))
        assertTrue("and say the page does not derive one: $reason", reason.contains("does not derive"))
    }

    @Test
    fun `one missing input is named on its own`() {
        val r = engine.design(input(vu = null))
        assertFalse(r.assessed)
        val reason = r.ribDesignNotComputedReason.orEmpty()
        assertTrue("the missing shear has to be named: $reason", reason.contains("shear"))
        assertFalse("and the ones that are present must not be: $reason", reason.contains("adopted effective depth"))
    }

    @Test
    fun `a designed rib says 8_8_1_6 and 8_8_1_7 are not applied, and that the topping minimum is not 8_8_1_7`() {
        val r = engine.design(input())
        assertTrue("the design has to exist for this note to matter", r.assessed)
        val notes = r.codeNotes.joinToString(" | ")
        assertTrue("8.8.1.6 has to be named: $notes", notes.contains("8.8.1.6"))
        assertTrue("8.8.1.7 has to be named: $notes", notes.contains("8.8.1.7"))
        assertTrue(
            "and the note has to say the topping minimum is a different quantity: $notes",
            notes.contains("The topping temperature minimum printed above is not 8.8.1.7")
        )
    }

    @Test
    fun `no code note is printed twice`() {
        val notes = engine.design(input()).codeNotes
        val repeated = notes.groupingBy { it }.eachCount().filterValues { it > 1 }
        assertTrue("these notes appear more than once: ${repeated.keys}", repeated.isEmpty())
    }
}
