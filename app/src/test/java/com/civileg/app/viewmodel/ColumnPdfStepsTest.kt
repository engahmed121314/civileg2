package com.civileg.app.viewmodel

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The column page shows its steps and the PDF prints the same list. Both read one source (columnPdfSteps), so the
 * report cannot show working the page does not, and the page cannot hide working the report shows.
 */
class ColumnPdfStepsTest {
    private val engine = CalculatorEngine(mockk(relaxed = true))

    private fun design(code: DesignCode) = engine.designColumn(
        width = 400.0, depth = 400.0, pu = 1500.0, fcu = 30.0, fy = 420.0, code = code
    )

    @Test fun `the PDF methodology carries exactly the steps the screen card shows`() {
        for (code in DesignCode.values()) {
            val res = design(code)
            assertSame("$code", res.calculationSteps, columnPdfSteps(res))
            assertTrue("$code", columnPdfSteps(res).isNotEmpty())
        }
    }
}
