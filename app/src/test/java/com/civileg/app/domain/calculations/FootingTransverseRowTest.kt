package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.BbsGenerator
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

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

    @Test
    fun `an isolated footing states its transverse row as the same mesh both ways`() {
        val r = isolated()
        val trans = r.transverseBottom
        assertNotNull(
            "an isolated footing is one mesh both ways: the row is stated by the design, not left to a reader's fallback",
            trans
        )
        assertEquals(r.barDiameter, trans!!.diameter)
        assertEquals(r.barsY, trans.numBars)
        assertTrue("the design places bars in the row", trans.numBars > 0)
    }

    @Test
    fun `a result with no transverse row issues no transverse bar mark`() {
        // A combined footing whose design states no transverse row. An isolated pad cannot express this state: its
        // transverse row is the same mesh both ways, and the schedule reads that from barsY and barDiameter when the row
        // itself is absent from an older record.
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
