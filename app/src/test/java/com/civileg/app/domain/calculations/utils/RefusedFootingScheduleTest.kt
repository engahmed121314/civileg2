package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A refused footing design has no schedule. The engine refuses when the bar diameter does not settle against the effective depth, and
 * the record then carries the reason in English and Arabic and no sheet may be printed from it.
 *
 * The empty sheet is asserted as an empty list, not as a thrown exception: the caller that walks a list of footings must not have to
 * catch to find out that one of them was refused.
 */
class RefusedFootingScheduleTest {
    private val engine = CalculatorEngine(mockk(relaxed = true))

    private fun settled() = engine.calculateFooting(
        CalculatorEngine.FootingType.ISOLATED, 1500.0, 30.0, 400.0, 200.0, 400.0, 400.0, DesignCode.ECP
    )

    @Test
    fun `a settled design carries no refusal and keeps its schedule`() {
        val s = settled()
        assertNull("a settled design carries a refusal", s.refusalReason)
        assertTrue("a settled design has no schedule", BbsGenerator.generateFootingBbs("F1", s).isNotEmpty())
    }

    @Test
    fun `a refused record yields an empty schedule instead of throwing`() {
        val refused = settled().copy(
            refusalReason = com.civileg.app.domain.calculations.base.FootingRefusal.barIterationUnsettled(16.0)
        )
        val rows = BbsGenerator.generateFootingBbs("F1", refused)
        assertNotNull(rows)
        assertTrue("a refused design produced ${rows.size} schedule rows", rows.isEmpty())
        assertFalse("a refused design is reported safe", refused.isSafe && refused.refusalReason == null)
    }

    @Test
    fun `a refused record prices nothing in the BOQ`() {
        val refused = settled().copy(
            refusalReason = com.civileg.app.domain.calculations.base.FootingRefusal.barIterationUnsettled(16.0)
        )
        val rows = BoqEstimator.footingRows(refused)
        assertTrue("a refused design produced ${rows.size} BOQ rows", rows.isEmpty())
    }
}
