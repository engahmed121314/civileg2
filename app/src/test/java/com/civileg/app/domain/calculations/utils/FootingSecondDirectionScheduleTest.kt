package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The schedule's second row is the second direction's own bar selection, not the first direction's diameter applied twice.
 *
 * CalculatorEngine reads FootingDesignResult.reinforcementSecondary: barsY and the Y bar diameter and spacing come from it, and
 * generateFootingBbs puts that diameter on row 02. The numbers are not pinned here - the point is that the two surfaces read the
 * same selection, which is what the sheet, the drawing and the schedule failed to do when the result carried one direction.
 */
class FootingSecondDirectionScheduleTest {
    private val engine = CalculatorEngine(mockk(relaxed = true))

    private fun footing(code: DesignCode) = engine.calculateFooting(
        CalculatorEngine.FootingType.ISOLATED, 1500.0, 30.0, 400.0, 200.0, 400.0, 400.0, code
    )

    @Test
    fun `the schedule's second row comes from the second direction`() {
        val s = footing(DesignCode.ECP)
        assertTrue("the second direction has no diameter on the record", s.barDiameterY > 0)
        assertTrue("the second direction has no spacing on the record", s.barSpacingY > 0.0)
        val rows = BbsGenerator.generateFootingBbs("F1", s)
        val rowY = rows.first { it.barMark == "02" }
        assertEquals("row 02 is not the second direction's diameter", s.barDiameterY, rowY.diameter)
        assertEquals("row 02 is not the second direction's count", s.barsY, rowY.count)
    }

    @Test
    fun `the two rows carry the two directions`() {
        val s = footing(DesignCode.ECP)
        val rows = BbsGenerator.generateFootingBbs("F1", s)
        val rowX = rows.first { it.barMark == "01" }
        val rowY = rows.first { it.barMark == "02" }
        assertEquals("row 01 is not the first direction's diameter", s.barDiameter, rowX.diameter)
        assertEquals("row 01 is not the first direction's count", s.barsX, rowX.count)
        assertTrue("row 02 has no weight", rowY.totalWeightKg > 0.0)
    }
}
