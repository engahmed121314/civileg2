package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.BbsGenerator
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.calculations.utils.FootingBarCount
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.ceil
import kotlin.math.max

/**
 * The transverse bottom row is stated by the design or it is absent. It is never inferred from a 0.
 *
 * `FootingResult.transverseBarDiameter` was an Int whose 0 was documented as "same as barDiameter", so one value
 * covered two states: the design has a transverse row at the main diameter, and the design has no transverse row at
 * all. Every reader had to pick one - the sheet and the schedule picked "same as main" - which is how a fallback
 * becomes a fabrication. The field is now `transverseBottom: ReinforcementBar?`, the shape the combined engines
 * already carry, and these tests hold the two states apart: a design that has the row states it, and a design that
 * does not carries nothing, so the schedule issues no transverse bar mark instead of one at the main diameter.
 */
class FootingTransverseRowTest {

    private val engine = CalculatorEngine(io.mockk.mockk(relaxed = true))

    private fun isolated() = engine.calculateFooting(
        type = CalculatorEngine.FootingType.ISOLATED,
        p = 1500.0, fcu = 25.0, fy = 360.0, soil = 200.0, colB = 400.0, colT = 400.0,
        code = DesignCode.ECP, coverMm = 50.0, ps = 1000.0
    )

    /**
     * Each direction's row comes from that direction's own design, and the count is the bars that fit at that row's own
     * spacing.
     *
     * This used to assert that the transverse row was the main row - same diameter, and the main count - because the
     * isolated design only ever designed one direction and copied it. It designs both now: the second layer sits above
     * the first, its effective depth is smaller, and it needs more steel, so on a square pad the two rows can
     * legitimately differ (22 one way against 20 the other on this case). Equality is no longer the property to hold;
     * provenance is. What must be true is that each row's count follows its own spacing rather than the other row's,
     * which is what a copy cannot satisfy once the two spacings differ.
     */
    @Test
    fun `an isolated footing states each direction's row from that direction's design`() {
        val r = isolated()
        val trans = r.transverseBottom
        assertNotNull(
            "an isolated footing is two-way: the transverse row is stated by the design, not left to a reader's fallback",
            trans
        )
        assertTrue("the transverse row states a diameter", trans!!.diameter > 0)
        assertTrue("the transverse row states a spacing", trans.spacing > 0.0)
        // Each row's count is the bars that fit at its own spacing, on the dimension its run is perpendicular to, and
        // with the cover the design ran on. This assertion used to restate the formula with a flat 100 mm deduction -
        // a 50 mm cover on each side that nobody entered - which is the number this test was pinning. On a 50 mm
        // cover the two agree, so this case holds the contract and the 25 mm case below is the one that separates them.
        assertTrue(
            "the transverse count is not the bars that fit at the transverse spacing on either dimension: " +
                "${trans.numBars} against ${FootingBarCount.of(r.width, 50.0, trans.spacing)} across the width " +
                "and ${FootingBarCount.of(r.length, 50.0, trans.spacing)} along the length",
            trans.numBars == FootingBarCount.of(r.width, 50.0, trans.spacing) ||
                trans.numBars == FootingBarCount.of(r.length, 50.0, trans.spacing)
        )
        assertTrue(
            "the main count is not the bars that fit at the main row's spacing on either dimension: " +
                "${r.reinforcementBottom.numBars}",
            r.reinforcementBottom.numBars == FootingBarCount.of(r.width, 50.0, r.reinforcementBottom.spacing) ||
                r.reinforcementBottom.numBars == FootingBarCount.of(r.length, 50.0, r.reinforcementBottom.spacing)
        )
    }

    /**
     * On a 25 mm cover the count is the bars that fit inside the cover the design ran on, not the flat 100 mm.
     *
     * This is the case that separates the two conventions: with a 25 mm cover the old deduction was 100 mm where the
     * design's own is 50 mm, so a row counted the old way comes out short by a bar on this pad. A count derived in the
     * adapter cannot satisfy this, and neither can a count that keeps the fabricated 50 mm cover after the design
     * stopped using one.
     */
    @Test
    fun `each row is counted inside the cover the design ran on, not a flat 100 mm`() {
        val r = engine.calculateFooting(
            type = CalculatorEngine.FootingType.ISOLATED,
            p = 1500.0, fcu = 25.0, fy = 360.0, soil = 200.0, colB = 400.0, colT = 800.0,
            code = DesignCode.ECP, coverMm = 25.0, ps = 1000.0
        )
        val trans = r.transverseBottom
        assertNotNull("an isolated footing states its second row", trans)
        assertTrue(
            "the transverse count is not the bars that fit on a 25 mm cover: ${trans!!.numBars} against " +
                "${FootingBarCount.of(r.width, 25.0, trans.spacing)} across the width and " +
                "${FootingBarCount.of(r.length, 25.0, trans.spacing)} along the length",
            trans.numBars == FootingBarCount.of(r.width, 25.0, trans.spacing) ||
                trans.numBars == FootingBarCount.of(r.length, 25.0, trans.spacing)
        )
        assertTrue(
            "the main count is not the bars that fit on a 25 mm cover: ${r.reinforcementBottom.numBars}",
            r.reinforcementBottom.numBars == FootingBarCount.of(r.width, 25.0, r.reinforcementBottom.spacing) ||
                r.reinforcementBottom.numBars == FootingBarCount.of(r.length, 25.0, r.reinforcementBottom.spacing)
        )
    }

    @Test
    fun `a result with no transverse row issues no transverse bar mark`() {
        // A combined footing whose design states no transverse row. An isolated pad cannot express this state any
        // more: it designs both directions and states both rows.
        val r = isolated().copy(isCombined = true, transverseBottom = null, barsY = 0)
        val marks = BbsGenerator.generateFootingBbs("F1", r).map { it.barMark }
        assertFalse("no transverse row: the schedule must not issue bar mark 02, found $marks", marks.contains("02"))
        assertTrue("the longitudinal row is still issued", marks.contains("01"))
    }

    @Test
    fun `a stated transverse row is issued at its own diameter and count`() {
        val r = isolated().copy(transverseBottom = CalculatorEngine.ReinforcementBar(numBars = 7, diameter = 16))
        val entry = BbsGenerator.generateFootingBbs("F1", r).first { it.barMark == "02" }
        assertEquals(16, entry.diameter)
        assertEquals(7, entry.count)
    }
}
